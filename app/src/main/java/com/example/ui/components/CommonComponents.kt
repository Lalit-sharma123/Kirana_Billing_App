package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.local.CustomerEntity
import com.example.data.local.ProductEntity
import com.example.data.repository.PaymentLineDraft
import com.example.domain.PaymentMethod
import com.example.domain.PricingCalculator
import com.example.domain.UnitDimension
import com.example.domain.UnitType
import com.example.ui.theme.JetBrainsMono
import com.example.util.QrCodeMatrix
import java.math.BigDecimal

@Composable
fun StatusChip(
    label: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun DashboardMetricCard(
    title: String,
    value: String,
    subtitle: String? = null,
    icon: ImageVector,
    tint: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = tint,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMono),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    description: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(14.dp))
                Button(onClick = onAction) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LooseItemDialog(
    product: ProductEntity,
    canEditRate: Boolean,
    onDismiss: () -> Unit,
    onAddToCart: (quantity: BigDecimal, unit: UnitType, overrideRatePaise: Long?) -> Unit
) {
    val compatibleUnits = remember(product.id) { product.rateUnit.compatibleUnits() }
    var selectedUnit by remember(product.id) {
        mutableStateOf(
            when (product.rateUnit.dimension) {
                UnitDimension.WEIGHT -> UnitType.GRAM
                UnitDimension.VOLUME -> UnitType.MILLILITER
                else -> product.rateUnit
            }
        )
    }
    var qtyText by remember(product.id) {
        mutableStateOf(
            when (selectedUnit) {
                UnitType.GRAM -> "500"
                UnitType.MILLILITER -> "500"
                else -> "1"
            }
        )
    }
    var rateText by remember(product.id) {
        mutableStateOf(PricingCalculator.paiseToRupeesString(product.sellingPricePaise))
    }

    val parsedQty = qtyText.toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO }
    val parsedRatePaise = PricingCalculator.rupeesStringToPaise(rateText) ?: product.sellingPricePaise
    val calculated = remember(parsedQty, selectedUnit, parsedRatePaise) {
        if (parsedQty != null) {
            runCatching {
                PricingCalculator.calculateLine(
                    quantity = parsedQty,
                    quantityUnit = selectedUnit,
                    ratePricePaise = parsedRatePaise,
                    rateQuantity = product.rateQuantity,
                    rateUnit = product.rateUnit,
                    discountPaise = 0L,
                    taxRatePercent = product.taxRatePercent
                )
            }.getOrNull()
        } else null
    }

    val presets: List<Pair<String, Pair<String, UnitType>>> = remember(product.rateUnit) {
        when (product.rateUnit.dimension) {
            UnitDimension.WEIGHT -> listOf(
                "100 g" to ("100" to UnitType.GRAM),
                "250 g" to ("250" to UnitType.GRAM),
                "500 g" to ("500" to UnitType.GRAM),
                "750 g" to ("750" to UnitType.GRAM),
                "1 kg" to ("1" to UnitType.KILOGRAM),
                "2 kg" to ("2" to UnitType.KILOGRAM),
                "5 kg" to ("5" to UnitType.KILOGRAM)
            )
            UnitDimension.VOLUME -> listOf(
                "100 ml" to ("100" to UnitType.MILLILITER),
                "250 ml" to ("250" to UnitType.MILLILITER),
                "500 ml" to ("500" to UnitType.MILLILITER),
                "1 L" to ("1" to UnitType.LITER),
                "2 L" to ("2" to UnitType.LITER)
            )
            else -> listOf(
                "1" to ("1" to product.rateUnit),
                "2" to ("2" to product.rateUnit),
                "5" to ("5" to product.rateUnit),
                "10" to ("10" to product.rateUnit)
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(product.name, fontWeight = FontWeight.Bold)
                Text(
                    text = "Rate: ${PricingCalculator.formatInr(product.sellingPricePaise)} / ${PricingCalculator.formatQuantity(product.rateQuantity, product.rateUnit)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Quick Quantity", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { (label, pair) ->
                        val (q, u) = pair
                        val isSelected = qtyText == q && selectedUnit == u
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                qtyText = q
                                selectedUnit = u
                            },
                            label = { Text(label) },
                            modifier = Modifier.testTag("loose_preset_$label")
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = {
                            val step = if (selectedUnit == UnitType.GRAM || selectedUnit == UnitType.MILLILITER) BigDecimal("50") else BigDecimal("0.5")
                            val cur = parsedQty ?: BigDecimal.ZERO
                            val next = (cur - step).coerceAtLeast(BigDecimal.ONE)
                            qtyText = next.stripTrailingZeros().toPlainString()
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Remove, contentDescription = "Decrease quantity")
                    }
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it },
                        label = { Text("Custom Qty") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("loose_custom_qty_input")
                    )
                    IconButton(
                        onClick = {
                            val step = if (selectedUnit == UnitType.GRAM || selectedUnit == UnitType.MILLILITER) BigDecimal("50") else BigDecimal("0.5")
                            val cur = parsedQty ?: BigDecimal.ZERO
                            qtyText = (cur + step).stripTrailingZeros().toPlainString()
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Increase quantity")
                    }
                }

                if (compatibleUnits.size > 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        compatibleUnits.forEach { u ->
                            FilterChip(
                                selected = selectedUnit == u,
                                onClick = { selectedUnit = u },
                                label = { Text("${u.displayName} (${u.shortLabel})") }
                            )
                        }
                    }
                }

                if (canEditRate) {
                    OutlinedTextField(
                        value = rateText,
                        onValueChange = { rateText = it },
                        label = { Text("Selling Rate (₹ per ${PricingCalculator.formatQuantity(product.rateQuantity, product.rateUnit)})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Calculated Amount", style = MaterialTheme.typography.labelMedium)
                            if (parsedQty != null) {
                                Text(
                                    text = "${PricingCalculator.formatQuantity(parsedQty, selectedUnit)} selected",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        Text(
                            text = calculated?.let { PricingCalculator.formatInr(it.netTotalPaise) } ?: "—",
                            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = JetBrainsMono),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (parsedQty != null) {
                        onAddToCart(
                            parsedQty,
                            selectedUnit,
                            if (canEditRate) parsedRatePaise else null
                        )
                    }
                },
                enabled = parsedQty != null && calculated != null,
                modifier = Modifier.testTag("loose_add_to_cart_button")
            ) {
                Text("Add to Bill")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/** Draws a real, scannable QR code for [token] (any text: receipt token, UPI link...). */
@Composable
fun QrCodeCanvas(
    token: String,
    sizeDp: Dp = 120.dp,
    modifier: Modifier = Modifier
) {
    val matrix = remember(token) { runCatching { QrCodeMatrix.generateMatrix(token) }.getOrNull() }
    Box(
        modifier = modifier
            .background(Color.White, RoundedCornerShape(10.dp))
            .padding(10.dp)
            .size(sizeDp)
    ) {
        if (matrix == null) return@Box
        Canvas(modifier = Modifier.matchParentSize()) {
            // Two-module quiet zone inside the white padding keeps phone scanners happy
            val quiet = 2
            val cellSize = size.width / (matrix.size + quiet * 2)
            for (r in matrix.indices) {
                for (c in matrix[r].indices) {
                    if (matrix[r][c]) {
                        drawRect(
                            color = Color.Black,
                            topLeft = Offset((c + quiet) * cellSize, (r + quiet) * cellSize),
                            size = Size(cellSize + 0.5f, cellSize + 0.5f)
                        )
                    }
                }
            }
        }
    }
}
