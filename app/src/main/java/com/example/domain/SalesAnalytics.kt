package com.example.domain

import com.example.data.local.BillWithDetails
import com.example.data.local.ProductEntity
import java.util.Calendar

/** One chart bucket (an hour for single-day ranges, otherwise a day). */
data class SalesBucket(
    val start: Long,
    val salesPaise: Long,
    val bills: Int,
    val customers: Int
)

/** Half-open time range [from, to). */
data class DateRange(val from: Long, val to: Long) {
    val days: Int get() = (((to - from) + 3_600_000L) / 86_400_000L).toInt().coerceAtLeast(1)
    /** The same-length range immediately before this one, for "vs previous period". */
    fun previous(): DateRange = DateRange(from - (to - from), from)
}

/** Pure functions over bills so the Home and Reports screens agree on every number. */
object SalesAnalytics {

    fun addDays(dayStart: Long, days: Int): Long =
        Calendar.getInstance().apply { timeInMillis = dayStart; add(Calendar.DAY_OF_YEAR, days) }.timeInMillis

    /**
     * Customers served: each named customer once, each walk-in bill counts as one visit.
     */
    fun customersServed(bills: List<BillWithDetails>): Int =
        bills.mapNotNull { it.bill.customerId }.distinct().size + bills.count { it.bill.customerId == null }

    /** Hourly buckets for a single day, daily buckets otherwise. */
    fun buckets(bills: List<BillWithDetails>, range: DateRange): List<SalesBucket> {
        val done = completed(bills)
        val hourly = range.days <= 1
        val starts = mutableListOf<Long>()
        var t = range.from
        while (t < range.to) {
            starts += t
            t = if (hourly) t + 3_600_000L else addDays(t, 1)
        }
        return starts.mapIndexed { i, start ->
            val end = starts.getOrNull(i + 1) ?: range.to
            val inBucket = inRange(done, start, end)
            SalesBucket(start, total(inBucket), inBucket.size, customersServed(inBucket))
        }
    }

    fun paymentMix(bills: List<BillWithDetails>): Map<PaymentMethod, Long> {
        val map = linkedMapOf<PaymentMethod, Long>()
        PaymentMethod.entries.forEach { map[it] = 0L }
        bills.forEach { d ->
            d.payments.forEach { p -> map[p.method] = (map[p.method] ?: 0L) + p.amountPaise }
            // Cash tendered includes change handed back; report what the store actually kept
            if (d.bill.changeDuePaise > 0) map[PaymentMethod.CASH] = (map[PaymentMethod.CASH] ?: 0L) - d.bill.changeDuePaise
        }
        return map
    }

    fun topProducts(bills: List<BillWithDetails>, limit: Int = 5): List<Pair<String, Long>> =
        bills.flatMap { it.items }
            .groupBy { it.productNameSnapshot }
            .map { (name, items) -> name to items.sumOf { it.lineTotalPaise } }
            .sortedByDescending { it.second }
            .take(limit)

    fun startOfDay(ms: Long = System.currentTimeMillis()): Long =
        Calendar.getInstance().apply {
            timeInMillis = ms
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    fun completed(bills: List<BillWithDetails>): List<BillWithDetails> =
        bills.filter { it.bill.status == BillStatus.COMPLETED }

    fun inRange(bills: List<BillWithDetails>, fromInclusive: Long, toExclusive: Long): List<BillWithDetails> =
        bills.filter { it.bill.createdAt in fromInclusive until toExclusive }

    fun total(bills: List<BillWithDetails>): Long = bills.sumOf { it.bill.grandTotalPaise }

    /** Completed sales per day for the last [days] days, oldest first (today is the last element). */
    fun dailyTotals(bills: List<BillWithDetails>, days: Int, now: Long = System.currentTimeMillis()): List<Pair<Long, Long>> {
        val today = startOfDay(now)
        val done = completed(bills)
        return (days - 1 downTo 0).map { offset ->
            val start = dayStartOffset(today, -offset)
            val end = dayStartOffset(today, -offset + 1)
            start to total(inRange(done, start, end))
        }
    }

    /** Calendar-aware day shift so DST changes never skip or double a day. */
    private fun dayStartOffset(todayStart: Long, days: Int): Long =
        Calendar.getInstance().apply {
            timeInMillis = todayStart
            add(Calendar.DAY_OF_YEAR, days)
        }.timeInMillis

    /**
     * Gross profit estimate: line revenue (before tax) minus current purchase cost.
     * Bill lines don't snapshot cost, so this uses today's purchase price and is labelled as an estimate.
     */
    fun estimatedProfit(bills: List<BillWithDetails>, products: List<ProductEntity>): Long {
        val byId = products.associateBy { it.id }
        return bills.sumOf { b ->
            b.items.sumOf { item ->
                val p = byId[item.productId] ?: return@sumOf 0L
                if (p.purchasePricePaise <= 0L) return@sumOf 0L
                val costPerRate = runCatching {
                    PricingCalculator.calculateLine(
                        quantity = item.quantity,
                        quantityUnit = item.quantityUnit,
                        ratePricePaise = p.purchasePricePaise,
                        rateQuantity = p.rateQuantity,
                        rateUnit = p.rateUnit,
                        discountPaise = 0L,
                        taxRatePercent = java.math.BigDecimal.ZERO
                    ).netTotalPaise
                }.getOrDefault(0L)
                (item.lineTotalPaise - item.taxPaise) - costPerRate
            } - b.bill.billDiscountPaise
        }
    }

    fun lowStock(products: List<ProductEntity>): List<ProductEntity> =
        products.filter { it.isActive && it.stockQuantity <= it.minStockLevel }
            .sortedBy { it.stockQuantity }

    fun percentChange(current: Long, previous: Long): Int? =
        if (previous <= 0L) null else (((current - previous) * 100) / previous).toInt()
}
