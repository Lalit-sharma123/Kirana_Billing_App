package com.example

import com.example.data.local.BillEntity
import com.example.data.local.BillPaymentEntity
import com.example.data.local.BillWithDetails
import com.example.domain.BillStatus
import com.example.domain.DateRange
import com.example.domain.PaymentMethod
import com.example.domain.PaymentStatus
import com.example.domain.SalesAnalytics
import com.example.ui.components.suggestedCashNotes
import com.example.util.QrCodeMatrix
import com.example.util.UpiPayment
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Test

class CheckoutAndDashboardTest {

    @Test
    fun `upi qr decodes back to the exact payment link`() {
        val uri = UpiPayment.buildUri("sharmakirana@okaxis", "Sharma Kirana", 24750L, "Bill at Sharma Kirana", "SH1A2B3C4D")
        val matrix = QrCodeMatrix.generateMatrix(uri)

        // Render with a 4-module quiet zone, 4 px per module, then decode like a phone camera would
        val scale = 4
        val quiet = 4
        val side = (matrix.size + quiet * 2) * scale
        val pixels = IntArray(side * side) { 0xFFFFFFFF.toInt() }
        for (r in matrix.indices) for (c in matrix.indices) if (matrix[r][c]) {
            for (dy in 0 until scale) for (dx in 0 until scale) {
                pixels[((r + quiet) * scale + dy) * side + (c + quiet) * scale + dx] = 0xFF000000.toInt()
            }
        }
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(side, side, pixels)))
        val decoded = QRCodeReader().decode(bitmap).text
        assertEquals(uri, decoded)
        assert(decoded.contains("am=247.50"))
    }

    @Test
    fun `cash note suggestions are above the total and sensible`() {
        assertEquals(listOf(25000L, 30000L, 50000L, 200000L), suggestedCashNotes(24750L)) // ₹247.50 -> ₹250, ₹300, ₹500, ₹2000
        assertEquals(listOf(10_000L, 50_000L), suggestedCashNotes(9_500L).take(2)) // ₹95 -> ₹100, ₹500
        assertEquals(emptyList<Long>(), suggestedCashNotes(0L))
    }

    private fun bill(at: Long, total: Long, customerId: String?, payments: List<Pair<PaymentMethod, Long>>, change: Long = 0, status: BillStatus = BillStatus.COMPLETED): BillWithDetails {
        val id = "b$at$total"
        return BillWithDetails(
            bill = BillEntity(
                id = id, tenantId = "t", billNumber = id, customerId = customerId, cashierUserId = "u", cashierNameSnapshot = "U",
                subtotalPaise = total, grandTotalPaise = total, paidPaise = total, changeDuePaise = change,
                paymentStatus = PaymentStatus.PAID, status = status, receiptToken = id, idempotencyKey = id, createdAt = at
            ),
            items = emptyList(),
            payments = payments.map { (m, a) -> BillPaymentEntity("p$id$m", "t", id, m, a) }
        )
    }

    @Test
    fun `date-wise buckets count sales bills and customers per day`() {
        val day0 = SalesAnalytics.startOfDay(1_750_000_000_000L)
        val day1 = SalesAnalytics.addDays(day0, 1)
        val bills = listOf(
            bill(day0 + 1000, 10000, "c1", listOf(PaymentMethod.CASH to 20000), change = 10000),
            bill(day0 + 2000, 5000, "c1", listOf(PaymentMethod.UPI to 5000)),       // same customer, counted once
            bill(day0 + 3000, 3000, null, listOf(PaymentMethod.CASH to 3000)),      // walk-in
            bill(day1 + 1000, 7000, null, listOf(PaymentMethod.CARD to 7000)),
            bill(day1 + 2000, 9999, "c2", listOf(PaymentMethod.CASH to 9999), status = BillStatus.VOIDED) // excluded
        )
        val buckets = SalesAnalytics.buckets(bills, DateRange(day0, SalesAnalytics.addDays(day0, 2)))
        assertEquals(2, buckets.size)
        assertEquals(18000L, buckets[0].salesPaise)
        assertEquals(3, buckets[0].bills)
        assertEquals(2, buckets[0].customers)
        assertEquals(7000L, buckets[1].salesPaise)
        assertEquals(1, buckets[1].customers)

        // Cash mix is what the store kept: ₹200 + ₹30 tendered minus ₹100 change = ₹130
        val mix = SalesAnalytics.paymentMix(SalesAnalytics.completed(bills))
        assertEquals(13000L, mix[PaymentMethod.CASH])
        assertEquals(5000L, mix[PaymentMethod.UPI])

        // A single-day range is bucketed by hour
        assertEquals(24, SalesAnalytics.buckets(bills, DateRange(day0, day1)).size)
    }
}
