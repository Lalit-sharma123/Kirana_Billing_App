package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.ProductEntity
import com.example.data.repository.TenantContext
import com.example.domain.Permission
import com.example.domain.PricingCalculator
import com.example.domain.StockMovementReason
import com.example.ui.KiranaViewModel
import com.example.ui.components.DashboardMetricCard
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusChip
import com.example.ui.theme.JetBrainsMono
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun InventoryScreen(
    viewModel: KiranaViewModel,
    tenantContext: TenantContext
) {
    val products by viewModel.activeProducts.collectAsStateWithLifecycle()
    val movements by viewModel.stockMovements.collectAsStateWithLifecycle()
    val canAdjust = tenantContext.hasPermission(Permission.ADJUST_INVENTORY)

    var selectedTab by remember { mutableIntStateOf(0) }
    var lowStockOnly by remember { mutableStateOf(false) }
    var adjustingProduct by remember { mutableStateOf<ProductEntity?>(null) }

    val lowStockCount = remember(products) { products.count { it.stockQuantity <= it.minStockLevel } }
    val totalRetailValuationPaise = remember(products) {
        products.sumOf { p ->
            PricingCalculator.calculateLine(
                quantity = p.stockQuantity,
                quantityUnit = p.baseUnit,
                ratePricePaise = p.sellingPricePaise,
                rateQuantity = p.rateQuantity,
                rateUnit = p.rateUnit
            ).grossPaise
        }
    }

    val visibleProducts = remember(products, lowStockOnly) {
        if (lowStockOnly) products.filter { it.stockQuantity <= it.minStockLevel } else products
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Inventory & Stock Ledger", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DashboardMetricCard(
                    title = "Stock Value",
                    value = PricingCalculator.formatInr(totalRetailValuationPaise),
                    subtitle = "${products.size} active SKUs",
                    icon = Icons.Default.Inventory2,
                    modifier = Modifier.weight(1f)
                )
                DashboardMetricCard(
                    title = "Low Stock",
                    value = lowStockCount.toString(),
                    subtitle = "Below min level",
                    icon = Icons.Default.WarningAmber,
                    tint = if (lowStockCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        TabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Current Stock") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Movements (${movements.size})") })
        }

        if (selectedTab == 0) {
            Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !lowStockOnly, onClick = { lowStockOnly = false }, label = { Text("All (${products.size})") })
                FilterChip(selected = lowStockOnly, onClick = { lowStockOnly = true }, label = { Text("Low Stock ($lowStockCount)") })
            }
            if (visibleProducts.isEmpty()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    EmptyStateCard(
                        icon = Icons.Default.Inventory2,
                        title = "No stock items",
                        description = if (lowStockOnly) "All products are above minimum stock levels." else "Add products to track inventory."
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(visibleProducts, key = { it.id }) { p ->
                        val isLow = p.stockQuantity <= p.minStockLevel
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(
                                1.dp,
                                if (isLow) MaterialTheme.colorScheme.error.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(p.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        "On hand: ${PricingCalculator.formatQuantity(p.stockQuantity, p.baseUnit)} (Min: ${PricingCalculator.formatQuantity(p.minStockLevel, p.baseUnit)})",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                                        color = if (isLow) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (canAdjust) {
                                    OutlinedButton(
                                        onClick = { adjustingProduct = p },
                                        modifier = Modifier.testTag("adjust_stock_${p.sku}")
                                    ) {
                                        Icon(Icons.Default.SwapVert, contentDescription = null)
                                        Text(" Adjust")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val dateFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(movements, key = { it.id }) { mv ->
                    val isPositive = mv.quantityDelta >= BigDecimal.ZERO
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    StatusChip(
                                        label = mv.reason.label,
                                        containerColor = if (isPositive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = if (isPositive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Text(dateFmt.format(Date(mv.createdAt)), style = MaterialTheme.typography.bodySmall)
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(mv.productNameSnapshot, fontWeight = FontWeight.SemiBold)
                                if (mv.note.isNotBlank()) {
                                    Text(mv.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                val sign = if (isPositive) "+" else ""
                                Text(
                                    "$sign${PricingCalculator.formatQuantity(mv.quantityDelta, mv.unit)}",
                                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono),
                                    fontWeight = FontWeight.Bold,
                                    color = if (isPositive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                )
                                Text(
                                    "Bal: ${PricingCalculator.formatQuantity(mv.balanceAfter, mv.unit)}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    adjustingProduct?.let { prod ->
        StockAdjustmentDialog(
            product = prod,
            onDismiss = { adjustingProduct = null },
            onConfirm = { reason, delta, note ->
                viewModel.adjustStock(prod.id, reason, delta, note) {
                    adjustingProduct = null
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StockAdjustmentDialog(
    product: ProductEntity,
    onDismiss: () -> Unit,
    onConfirm: (StockMovementReason, BigDecimal, String) -> Unit
) {
    val reasons = listOf(
        StockMovementReason.PURCHASE,
        StockMovementReason.DAMAGE,
        StockMovementReason.EXPIRED,
        StockMovementReason.RETURN,
        StockMovementReason.CORRECTION
    )
    var selectedReason by remember { mutableStateOf(StockMovementReason.PURCHASE) }
    var qtyText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var subtractMode by remember { mutableStateOf(false) }

    val parsed = qtyText.toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Adjust Stock: ${product.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Current Stock: ${PricingCalculator.formatQuantity(product.stockQuantity, product.baseUnit)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    reasons.forEach { reason ->
                        FilterChip(
                            selected = selectedReason == reason,
                            onClick = {
                                selectedReason = reason
                                subtractMode = !reason.isIncoming
                            },
                            label = { Text(reason.label) }
                        )
                    }
                }
                if (selectedReason == StockMovementReason.CORRECTION) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !subtractMode, onClick = { subtractMode = false }, label = { Text("Add (+)") })
                        FilterChip(selected = subtractMode, onClick = { subtractMode = true }, label = { Text("Deduct (-)") })
                    }
                }
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it },
                    label = { Text("Quantity (${product.baseUnit.shortLabel})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("stock_adjust_qty_input")
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Reason / Invoice Note") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (parsed != null) {
                        val delta = if (subtractMode) parsed.negate() else parsed
                        onConfirm(selectedReason, delta, note)
                    }
                },
                enabled = parsed != null,
                modifier = Modifier.testTag("confirm_stock_adjust_button")
            ) { Text("Record Movement") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
