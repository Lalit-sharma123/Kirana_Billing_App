package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CurrencyRupee
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.ui.platform.LocalContext
import com.example.domain.SalesAnalytics
import com.example.ui.components.SimpleBarChart
import com.example.util.CsvExporter
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.repository.TenantContext
import com.example.domain.BillStatus
import com.example.domain.PaymentMethod
import com.example.domain.Permission
import com.example.domain.PricingCalculator
import com.example.ui.KiranaViewModel
import com.example.ui.components.DashboardMetricCard
import com.example.ui.components.EmptyStateCard
import com.example.ui.theme.JetBrainsMono
import java.util.Calendar

private enum class ReportRange(val label: String) {
    TODAY("Today"),
    YESTERDAY("Yesterday"),
    WEEK("Last 7 Days"),
    MONTH("Last 30 Days"),
    ALL("All Time")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    viewModel: KiranaViewModel,
    tenantContext: TenantContext,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sales reports") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                }
            )
        }
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner)) {
            ReportsContent(viewModel, tenantContext)
        }
    }
}

@Composable
private fun ReportsContent(
    viewModel: KiranaViewModel,
    tenantContext: TenantContext
) {
    if (!tenantContext.hasPermission(Permission.VIEW_REPORTS)) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            EmptyStateCard(
                icon = Icons.AutoMirrored.Filled.TrendingUp,
                title = "Analytics Restricted",
                description = "Your current role (${tenantContext.role.label}) does not have permission to view store financial reports."
            )
        }
        return
    }

    val bills by viewModel.bills.collectAsStateWithLifecycle()
    val products by viewModel.activeProducts.collectAsStateWithLifecycle()
    var range by remember { mutableStateOf(ReportRange.TODAY) }

    val filteredBills = remember(bills, range) {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val todayStart = cal.timeInMillis
        val yesterdayStart = todayStart - 86_400_000L

        bills.filter { details ->
            if (details.bill.status != BillStatus.COMPLETED) return@filter false
            val ts = details.bill.createdAt
            when (range) {
                ReportRange.TODAY -> ts >= todayStart
                ReportRange.YESTERDAY -> ts in yesterdayStart until todayStart
                ReportRange.WEEK -> ts >= todayStart - 6L * 86_400_000L
                ReportRange.MONTH -> ts >= todayStart - 29L * 86_400_000L
                ReportRange.ALL -> true
            }
        }
    }

    val totalSales = remember(filteredBills) { filteredBills.sumOf { it.bill.grandTotalPaise } }
    val billCount = filteredBills.size
    val avgBill = if (billCount > 0) totalSales / billCount else 0L

    val paymentTotals = remember(filteredBills) {
        val map = mutableMapOf<PaymentMethod, Long>()
        filteredBills.forEach { d ->
            d.payments.forEach { p ->
                map[p.method] = (map[p.method] ?: 0L) + p.amountPaise
            }
        }
        map
    }

    val topProducts = remember(filteredBills) {
        filteredBills.flatMap { it.items }
            .groupBy { it.productNameSnapshot }
            .map { (name, items) -> name to items.sumOf { it.lineTotalPaise } }
            .sortedByDescending { it.second }
            .take(6)
    }

    val lowStockCount = remember(products) { products.count { it.stockQuantity <= it.minStockLevel } }
    val context = LocalContext.current
    val canSeeCosts = tenantContext.hasPermission(Permission.VIEW_PURCHASE_COSTS)
    val profit = remember(filteredBills, products) { if (canSeeCosts) SalesAnalytics.estimatedProfit(filteredBills, products) else 0L }
    val chartDays = if (range == ReportRange.MONTH || range == ReportRange.ALL) 14 else 7
    val trend = remember(bills, chartDays) { SalesAnalytics.dailyTotals(bills, chartDays) }
    val dayFmt = remember { java.text.SimpleDateFormat("d", java.util.Locale.ENGLISH) }
    val voidedCount = remember(bills, range) { bills.count { it.bill.status != BillStatus.COMPLETED } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tenantContext.tenant.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Completed bills only. Voided and refunded bills are excluded.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                androidx.compose.material3.FilledTonalButton(
                    onClick = {
                        val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.ENGLISH).format(java.util.Date())
                        CsvExporter.share(context, "sales_${range.name.lowercase()}_$stamp.csv", CsvExporter.billsToCsv(filteredBills))
                    },
                    enabled = filteredBills.isNotEmpty()
                ) {
                    Icon(Icons.Default.FileDownload, contentDescription = null)
                    Text(" CSV")
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReportRange.entries.forEach { r ->
                    FilterChip(selected = range == r, onClick = { range = r }, label = { Text(r.label) })
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DashboardMetricCard(
                    title = "Total Sales",
                    value = PricingCalculator.formatInr(totalSales),
                    subtitle = range.label,
                    icon = Icons.Default.CurrencyRupee,
                    modifier = Modifier.weight(1f)
                )
                DashboardMetricCard(
                    title = "Bills",
                    value = billCount.toString(),
                    subtitle = "Avg ${PricingCalculator.formatInr(avgBill)}",
                    icon = Icons.Default.Receipt,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (canSeeCosts) {
            item {
                DashboardMetricCard(
                    title = "Estimated gross profit",
                    value = PricingCalculator.formatInr(profit),
                    subtitle = if (totalSales > 0) "${(profit * 100 / totalSales)}% margin • based on current purchase prices" else "Based on current purchase prices",
                    icon = Icons.Default.Savings,
                    tint = MaterialTheme.colorScheme.tertiary
                )
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Daily sales • last $chartDays days", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    SimpleBarChart(
                        values = trend.map { it.second },
                        labels = trend.map { dayFmt.format(java.util.Date(it.first)) },
                        valueFormatter = { PricingCalculator.formatInr(it) }
                    )
                    if (voidedCount > 0) {
                        Text("$voidedCount voided/refunded bill(s) in history", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(" Payment Collection Mix", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    PaymentMethod.entries.forEach { method ->
                        val amt = paymentTotals[method] ?: 0L
                        val progress = if (totalSales > 0L) (amt.toFloat() / totalSales.toFloat()).coerceIn(0f, 1f) else 0f
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(method.label, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    PricingCalculator.formatInr(amt),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp))
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Top-Selling Products", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (topProducts.isEmpty()) {
                        Text("No completed bills in this date range yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        val maxRev = topProducts.first().second.coerceAtLeast(1L)
                        topProducts.forEach { (name, rev) ->
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    Text(
                                        PricingCalculator.formatInr(rev),
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { (rev.toFloat() / maxRev.toFloat()).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            DashboardMetricCard(
                title = "Inventory Health",
                value = "${products.size} Active SKUs",
                subtitle = "$lowStockCount item(s) need restocking",
                icon = Icons.AutoMirrored.Filled.TrendingUp
            )
        }
    }
}
