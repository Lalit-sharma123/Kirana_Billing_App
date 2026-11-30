package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CurrencyRupee
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.repository.TenantContext
import com.example.domain.BillStatus
import com.example.domain.DateRange
import com.example.domain.PaymentMethod
import com.example.domain.Permission
import com.example.domain.PricingCalculator
import com.example.domain.SalesAnalytics
import com.example.domain.SalesBucket
import com.example.domain.SyncStatus
import com.example.ui.KiranaViewModel
import com.example.ui.components.DashboardMetricCard
import com.example.ui.components.HeroHeader
import com.example.ui.components.HeroStat
import com.example.ui.components.IconBadge
import com.example.ui.components.InteractiveBarChart
import com.example.ui.components.KCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusChip
import com.example.ui.theme.JetBrainsMono
import com.example.util.Formatters
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private enum class DashRange(val label: String) {
    TODAY("Today"),
    YESTERDAY("Yesterday"),
    LAST_7("7 days"),
    LAST_30("30 days"),
    THIS_MONTH("This month"),
    LAST_MONTH("Last month"),
    CUSTOM("Custom")
}

private enum class ChartMetric(val label: String) { SALES("Sales"), CUSTOMERS("Customers"), BILLS("Bills") }

private const val MAX_CUSTOM_DAYS = 92

private fun monthStart(offsetMonths: Int): Long = Calendar.getInstance().apply {
    timeInMillis = SalesAnalytics.startOfDay()
    set(Calendar.DAY_OF_MONTH, 1)
    add(Calendar.MONTH, offsetMonths)
}.timeInMillis

private fun resolveRange(r: DashRange, customFrom: Long?, customTo: Long?): DateRange {
    val today = SalesAnalytics.startOfDay()
    val tomorrow = SalesAnalytics.addDays(today, 1)
    return when (r) {
        DashRange.TODAY -> DateRange(today, tomorrow)
        DashRange.YESTERDAY -> DateRange(SalesAnalytics.addDays(today, -1), today)
        DashRange.LAST_7 -> DateRange(SalesAnalytics.addDays(today, -6), tomorrow)
        DashRange.LAST_30 -> DateRange(SalesAnalytics.addDays(today, -29), tomorrow)
        DashRange.THIS_MONTH -> DateRange(monthStart(0), tomorrow)
        DashRange.LAST_MONTH -> DateRange(monthStart(-1), monthStart(0))
        DashRange.CUSTOM -> if (customFrom != null && customTo != null) DateRange(customFrom, customTo) else DateRange(today, tomorrow)
    }
}

/** The date picker returns UTC midnight; convert to the start of that calendar day in local time. */
private fun utcDateToLocalDayStart(utcMillis: Long): Long {
    val u = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMillis }
    return Calendar.getInstance().apply {
        clear()
        set(u.get(Calendar.YEAR), u.get(Calendar.MONTH), u.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeDashboardScreen(
    viewModel: KiranaViewModel,
    tenantContext: TenantContext,
    onNewBill: () -> Unit,
    onOpenReports: () -> Unit,
    onOpenStock: () -> Unit,
    onOpenCustomers: () -> Unit,
    onOpenBills: () -> Unit,
    onOpenBill: (String) -> Unit
) {
    val bills by viewModel.bills.collectAsStateWithLifecycle()
    val products by viewModel.activeProducts.collectAsStateWithLifecycle()
    val customers by viewModel.customers.collectAsStateWithLifecycle()
    val cloud by viewModel.cloudState.collectAsStateWithLifecycle()

    var rangeKey by rememberSaveable { mutableStateOf(DashRange.TODAY) }
    var customFrom by rememberSaveable { mutableStateOf<Long?>(null) }
    var customTo by rememberSaveable { mutableStateOf<Long?>(null) }
    var metric by rememberSaveable { mutableStateOf(ChartMetric.SALES) }
    var selectedBucket by remember { mutableStateOf<Int?>(null) }
    var showPicker by remember { mutableStateOf(false) }
    var showAllDays by remember { mutableStateOf(false) }

    val range = remember(rangeKey, customFrom, customTo) { resolveRange(rangeKey, customFrom, customTo) }
    val hourly = range.days <= 1

    val completed = remember(bills) { SalesAnalytics.completed(bills) }
    val inRange = remember(completed, range) { SalesAnalytics.inRange(completed, range.from, range.to) }
    val prev = remember(completed, range) { range.previous().let { SalesAnalytics.inRange(completed, it.from, it.to) } }
    val buckets = remember(bills, range) { SalesAnalytics.buckets(bills, range) }

    val sales = SalesAnalytics.total(inRange)
    val billCount = inRange.size
    val served = remember(inRange) { SalesAnalytics.customersServed(inRange) }
    val namedCustomers = remember(inRange) { inRange.mapNotNull { it.bill.customerId }.distinct().size }
    val newCustomers = remember(customers, range) { customers.count { it.createdAt in range.from until range.to } }
    val itemsSold = remember(inRange) { inRange.sumOf { it.items.size } }
    val salesChange = SalesAnalytics.percentChange(sales, SalesAnalytics.total(prev))
    val servedChange = SalesAnalytics.percentChange(served.toLong(), SalesAnalytics.customersServed(prev).toLong())
    val canSeeCosts = tenantContext.hasPermission(Permission.VIEW_PURCHASE_COSTS)
    val profit = remember(inRange, products) { if (canSeeCosts) SalesAnalytics.estimatedProfit(inRange, products) else 0L }
    val mix = remember(inRange) { SalesAnalytics.paymentMix(inRange) }
    val top = remember(inRange) { SalesAnalytics.topProducts(inRange) }
    val lowStock = remember(products) { SalesAnalytics.lowStock(products) }
    val khataDue = remember(customers) { customers.sumOf { it.khataBalancePaise.coerceAtLeast(0L) } }
    val unsynced = remember(bills) { bills.count { it.bill.syncStatus != SyncStatus.SYNCED } }

    val dayFmt = remember { SimpleDateFormat("d MMM", Locale.ENGLISH) }
    val dayLongFmt = remember { SimpleDateFormat("EEE, d MMM", Locale.ENGLISH) }
    val hourFmt = remember { SimpleDateFormat("h a", Locale.ENGLISH) }
    fun bucketLabel(b: SalesBucket) = if (hourly) hourFmt.format(Date(b.start)).lowercase() else dayFmt.format(Date(b.start)).substringBefore(" ")
    fun bucketTitle(b: SalesBucket) = if (hourly) hourFmt.format(Date(b.start)) + " – " + hourFmt.format(Date(b.start + 3_600_000L)) else dayLongFmt.format(Date(b.start))

    val rangeTitle = when (rangeKey) {
        DashRange.CUSTOM, DashRange.THIS_MONTH, DashRange.LAST_MONTH, DashRange.LAST_7, DashRange.LAST_30 ->
            "${dayFmt.format(Date(range.from))} – ${dayFmt.format(Date(range.to - 1))}"
        else -> dayLongFmt.format(Date(range.from))
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("home_dashboard"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            HeroHeader(
                title = tenantContext.tenant.name,
                subtitle = "${rangeKey.label} • $rangeTitle",
                trailing = { com.example.ui.components.CloudStatusPill(cloud.status, onDark = true, modifier = Modifier.testTag("cloud_status")) }
            ) {
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth()) {
                    HeroStat("Sales", PricingCalculator.formatInr(sales), Modifier.weight(1.3f))
                    HeroStat("Bills", billCount.toString(), Modifier.weight(0.6f))
                    HeroStat("Customers", served.toString(), Modifier.weight(0.8f))
                }
                if (salesChange != null) {
                    Text(
                        (if (salesChange >= 0) "▲ $salesChange%" else "▼ ${-salesChange}%") + " sales vs previous ${if (hourly) "day" else "${range.days} days"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.9f)
                    )
                }
            }
        }

        // Date filter
        item {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DashRange.entries.filter { it != DashRange.CUSTOM }.forEach { r ->
                    FilterChip(
                        selected = rangeKey == r,
                        onClick = { rangeKey = r; selectedBucket = null },
                        label = { Text(r.label) },
                        modifier = Modifier.testTag("range_${r.name}")
                    )
                }
                FilterChip(
                    selected = rangeKey == DashRange.CUSTOM,
                    onClick = { showPicker = true },
                    leadingIcon = { Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) },
                    label = {
                        Text(
                            if (rangeKey == DashRange.CUSTOM && customFrom != null && customTo != null)
                                "${dayFmt.format(Date(customFrom!!))} – ${dayFmt.format(Date(customTo!! - 1))}"
                            else "Pick dates"
                        )
                    },
                    modifier = Modifier.testTag("range_CUSTOM")
                )
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (tenantContext.hasPermission(Permission.CREATE_BILL)) {
                    QuickAction(Icons.Default.Add, "New bill", MaterialTheme.colorScheme.primary, Modifier.weight(1f), onNewBill)
                }
                if (tenantContext.hasPermission(Permission.ADJUST_INVENTORY)) {
                    QuickAction(Icons.Default.Inventory2, "Stock", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f), onOpenStock)
                }
                if (tenantContext.hasPermission(Permission.MANAGE_CUSTOMERS)) {
                    QuickAction(Icons.Default.People, "Khata", MaterialTheme.colorScheme.secondary, Modifier.weight(1f), onOpenCustomers)
                }
                QuickAction(Icons.AutoMirrored.Filled.TrendingUp, "Reports", MaterialTheme.colorScheme.primary, Modifier.weight(1f), onOpenReports)
            }
        }

        // KPI grid
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DashboardMetricCard(
                    "Avg bill",
                    PricingCalculator.formatInr(if (billCount == 0) 0 else sales / billCount),
                    "$itemsSold line items sold",
                    Icons.AutoMirrored.Filled.ReceiptLong,
                    modifier = Modifier.weight(1f)
                )
                DashboardMetricCard(
                    "Customers served",
                    served.toString(),
                    servedChange?.let { (if (it >= 0) "▲ $it%" else "▼ ${-it}%") + " vs previous" } ?: "$namedCustomers regulars",
                    Icons.Default.Groups,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DashboardMetricCard(
                    "New customers",
                    newCustomers.toString(),
                    "${customers.size} total on record",
                    Icons.Default.PersonAdd,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.weight(1f)
                )
                if (canSeeCosts) {
                    DashboardMetricCard(
                        "Est. profit",
                        PricingCalculator.formatInr(profit),
                        if (sales > 0) "${profit * 100 / sales}% margin" else "No sales yet",
                        Icons.Default.Savings,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    DashboardMetricCard(
                        "Khata due",
                        PricingCalculator.formatInr(khataDue),
                        "All customers",
                        Icons.Default.AccountBalanceWallet,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Chart
        item {
            KCard {
                SectionHeader(
                    if (hourly) "Hour-wise ${metric.label.lowercase()}" else "Date-wise ${metric.label.lowercase()}",
                    subtitle = "Tap a bar for details"
                )
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    ChartMetric.entries.forEachIndexed { i, m ->
                        SegmentedButton(
                            selected = metric == m,
                            onClick = { metric = m },
                            shape = SegmentedButtonDefaults.itemShape(i, ChartMetric.entries.size),
                            modifier = Modifier.testTag("chart_metric_${m.name}")
                        ) { Text(m.label) }
                    }
                }
                val values = buckets.map {
                    when (metric) {
                        ChartMetric.SALES -> it.salesPaise
                        ChartMetric.CUSTOMERS -> it.customers.toLong()
                        ChartMetric.BILLS -> it.bills.toLong()
                    }
                }
                val sel = selectedBucket?.takeIf { it in buckets.indices }
                val detail = sel?.let { buckets[it] }
                DetailLine(detail) { b ->
                    if (b == null) {
                        val peak = buckets.maxByOrNull { it.salesPaise }
                        Text(
                            if (peak == null || peak.salesPaise == 0L) "No sales in this period yet"
                            else "Best ${if (hourly) "hour" else "day"}: ${bucketTitle(peak)} • ${PricingCalculator.formatInr(peak.salesPaise)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column {
                            Text(bucketTitle(b), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            Text(
                                "${PricingCalculator.formatInr(b.salesPaise)} • ${b.bills} bill${if (b.bills == 1) "" else "s"} • ${b.customers} customer${if (b.customers == 1) "" else "s"}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                InteractiveBarChart(
                    values = values,
                    labels = buckets.map { bucketLabel(it) },
                    selectedIndex = sel,
                    onSelect = { selectedBucket = it },
                    barColor = when (metric) {
                        ChartMetric.SALES -> MaterialTheme.colorScheme.primary
                        ChartMetric.CUSTOMERS -> MaterialTheme.colorScheme.tertiary
                        ChartMetric.BILLS -> MaterialTheme.colorScheme.secondary
                    },
                    modifier = Modifier.testTag("sales_chart")
                )
            }
        }

        // Payment mix
        item {
            KCard {
                SectionHeader("How customers paid", subtitle = "Cash shown after change returned")
                val mixTotal = mix.values.sum().coerceAtLeast(1L)
                PaymentMethod.entries.forEach { m ->
                    val amt = mix[m] ?: 0L
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(m.label, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${PricingCalculator.formatInr(amt)}  ${if (mix.values.sum() > 0) "${amt * 100 / mixTotal}%" else ""}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (amt.toFloat() / mixTotal).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                            color = when (m) {
                                PaymentMethod.CASH -> MaterialTheme.colorScheme.primary
                                PaymentMethod.UPI -> MaterialTheme.colorScheme.tertiary
                                PaymentMethod.CARD -> MaterialTheme.colorScheme.secondary
                                PaymentMethod.KHATA -> MaterialTheme.colorScheme.error
                            }
                        )
                    }
                }
            }
        }

        // Date-wise table
        if (!hourly) {
            val rows = buckets.reversed()
            val shown = if (showAllDays) rows else rows.take(7)
            item {
                KCard {
                    SectionHeader(
                        "Date-wise summary",
                        subtitle = "${buckets.count { it.bills > 0 }} of ${buckets.size} days had sales",
                        actionLabel = if (rows.size > 7) (if (showAllDays) "Show less" else "Show all") else null,
                        onAction = { showAllDays = !showAllDays }
                    )
                    TableRow("Date", "Bills", "Customers", "Sales", header = true)
                    HorizontalDivider()
                    shown.forEach { b ->
                        TableRow(
                            dayLongFmt.format(Date(b.start)),
                            b.bills.toString(),
                            b.customers.toString(),
                            PricingCalculator.formatInr(b.salesPaise),
                            muted = b.bills == 0
                        )
                    }
                    HorizontalDivider()
                    TableRow("Total", billCount.toString(), served.toString(), PricingCalculator.formatInr(sales), header = true)
                }
            }
        }

        if (top.isNotEmpty()) {
            item {
                KCard {
                    SectionHeader("Top products", subtitle = rangeKey.label)
                    val maxRev = top.first().second.coerceAtLeast(1L)
                    top.forEachIndexed { i, (name, rev) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(20.dp))
                            Column(Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                LinearProgressIndicator(
                                    progress = { (rev.toFloat() / maxRev).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(PricingCalculator.formatInr(rev), style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        if (unsynced > 0) {
            item {
                KCard(onClick = onOpenBills) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Default.CloudOff, tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("$unsynced bill${if (unsynced == 1) "" else "s"} saved offline", fontWeight = FontWeight.SemiBold)
                            Text("Open bill history to sync", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        item {
            SectionHeader(
                "Low stock",
                subtitle = if (lowStock.isEmpty()) "All products are above their minimum level" else "${lowStock.size} product${if (lowStock.size == 1) "" else "s"} to reorder",
                actionLabel = if (lowStock.isEmpty() || !tenantContext.hasPermission(Permission.ADJUST_INVENTORY)) null else "Restock",
                onAction = onOpenStock
            )
        }
        items(lowStock.take(5), key = { "low_" + it.id }) { p ->
            KCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Default.Warning, tint = if (p.stockQuantity.signum() <= 0) MaterialTheme.colorScheme.error else com.example.ui.theme.WarningAmber, size = 36)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Min ${PricingCalculator.formatQuantity(p.minStockLevel, p.baseUnit)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        PricingCalculator.formatQuantity(p.stockQuantity, p.baseUnit),
                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono),
                        fontWeight = FontWeight.Bold,
                        color = if (p.stockQuantity.signum() <= 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        item { SectionHeader("Recent bills", actionLabel = "View all", onAction = onOpenBills) }
        if (bills.isEmpty()) {
            item {
                Text("No bills yet. Tap New bill to make your first sale.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(bills.take(5), key = { "bill_" + it.bill.id }) { d ->
            val b = d.bill
            KCard(onClick = { onOpenBill(b.id) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Default.ShoppingCart, size = 36)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(b.billNumber, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono))
                        Text(
                            "${b.customerNameSnapshot} • ${d.payments.joinToString("+") { it.method.label }} • ${Formatters.relative(b.createdAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(PricingCalculator.formatInr(b.grandTotalPaise), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono))
                        if (b.status != BillStatus.COMPLETED) {
                            StatusChip(b.status.label, MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                }
            }
        }
    }

    if (showPicker) {
        val todayUtcEnd = System.currentTimeMillis()
        val pickerState = rememberDateRangePickerState(
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= todayUtcEnd
            }
        )
        val start = pickerState.selectedStartDateMillis
        val end = pickerState.selectedEndDateMillis ?: start
        val tooLong = start != null && end != null && (end - start) / 86_400_000L + 1 > MAX_CUSTOM_DAYS
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    enabled = start != null && !tooLong,
                    onClick = {
                        val from = utcDateToLocalDayStart(start!!)
                        val to = SalesAnalytics.addDays(utcDateToLocalDayStart(end!!), 1)
                        customFrom = from
                        customTo = to
                        rangeKey = DashRange.CUSTOM
                        selectedBucket = null
                        showPicker = false
                    }
                ) { Text(if (tooLong) "Max $MAX_CUSTOM_DAYS days" else "Apply") }
            },
            dismissButton = { TextButton(onClick = { showPicker = false }) { Text("Cancel") } }
        ) {
            DateRangePicker(
                state = pickerState,
                title = { Text("Select dates", modifier = Modifier.padding(start = 24.dp, top = 16.dp)) },
                showModeToggle = true,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** Tiny helper so the chart detail line can switch content without extra state. */
@Composable
private fun <T> DetailLine(value: T, content: @Composable (T) -> Unit) = content(value)

@Composable
private fun TableRow(date: String, bills: String, customers: String, sales: String, header: Boolean = false, muted: Boolean = false) {
    val style = if (header) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium
    val color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f) else MaterialTheme.colorScheme.onSurface
    val weight = if (header) FontWeight.Bold else FontWeight.Normal
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(date, Modifier.weight(1.4f), style = style, color = color, fontWeight = weight, maxLines = 1)
        Text(bills, Modifier.weight(0.6f), style = style, color = color, fontWeight = weight, textAlign = TextAlign.End)
        Text(customers, Modifier.weight(0.9f), style = style, color = color, fontWeight = weight, textAlign = TextAlign.End)
        Text(
            sales,
            Modifier.weight(1.3f),
            style = if (header) style else style.copy(fontFamily = JetBrainsMono),
            color = color,
            fontWeight = if (header) FontWeight.Bold else FontWeight.SemiBold,
            textAlign = TextAlign.End,
            maxLines = 1
        )
    }
}

@Composable
private fun QuickAction(icon: ImageVector, label: String, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconBadge(icon, tint = tint, size = 40)
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1)
        }
    }
}
