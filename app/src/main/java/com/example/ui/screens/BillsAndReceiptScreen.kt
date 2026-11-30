package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.repository.TenantContext
import com.example.domain.BillStatus
import com.example.domain.Permission
import com.example.domain.PricingCalculator
import com.example.domain.SyncStatus
import com.example.ui.KiranaViewModel
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.QrCodeCanvas
import com.example.ui.components.StatusChip
import com.example.ui.theme.JetBrainsMono
import com.example.util.PdfReceiptGenerator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BillHistoryScreen(
    viewModel: KiranaViewModel,
    tenantContext: TenantContext,
    onOpenBill: (String) -> Unit,
    onBack: () -> Unit
) {
    val bills by viewModel.bills.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf("ALL") }
    val dateFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }

    val filtered = remember(bills, filter) {
        when (filter) {
            "OFFLINE" -> bills.filter { it.bill.syncStatus != SyncStatus.SYNCED }
            "VOIDED" -> bills.filter { it.bill.status != BillStatus.COMPLETED }
            else -> bills
        }
    }
    val offlineCount = remember(bills) { bills.count { it.bill.syncStatus != SyncStatus.SYNCED } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Bill History (${tenantContext.tenant.name})") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (offlineCount > 0) {
                        TextButton(onClick = { viewModel.syncPendingBills() }) {
                            Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Sync ($offlineCount)")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = filter == "ALL", onClick = { filter = "ALL" }, label = { Text("All (${bills.size})") })
                FilterChip(selected = filter == "OFFLINE", onClick = { filter = "OFFLINE" }, label = { Text("Pending Sync ($offlineCount)") })
                FilterChip(selected = filter == "VOIDED", onClick = { filter = "VOIDED" }, label = { Text("Void/Refund") })
            }

            if (filtered.isEmpty()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    EmptyStateCard(
                        icon = Icons.Default.ReceiptLong,
                        title = "No bills recorded yet",
                        description = "Completed POS bills and offline receipts appear here."
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.bill.id }) { details ->
                        val b = details.bill
                        Card(
                            onClick = { onOpenBill(b.id) },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                            modifier = Modifier.testTag("bill_card_${b.billNumber}")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            b.billNumber,
                                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono),
                                            fontWeight = FontWeight.Bold
                                        )
                                        StatusChip(
                                            label = b.syncStatus.label,
                                            containerColor = if (b.syncStatus == SyncStatus.SYNCED) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                                            contentColor = if (b.syncStatus == SyncStatus.SYNCED) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                        if (b.status != BillStatus.COMPLETED) {
                                            StatusChip(
                                                label = b.status.label,
                                                containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                                                contentColor = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                    Text("${b.customerNameSnapshot} • ${details.items.size} item(s)", style = MaterialTheme.typography.bodySmall)
                                    Text(dateFmt.format(Date(b.createdAt)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        PricingCalculator.formatInr(b.grandTotalPaise),
                                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(b.paymentStatus.label, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BillReceiptScreen(
    viewModel: KiranaViewModel,
    tenantContext: TenantContext,
    billId: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val billDetails by viewModel.observeBillDetails(billId).collectAsStateWithLifecycle(null)
    val canVoid = tenantContext.hasPermission(Permission.VOID_OR_REFUND_BILL)
    var showVoidDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(billDetails?.bill?.billNumber ?: "Digital Receipt") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        val details = billDetails
        if (details == null) {
            Column(modifier = Modifier.padding(innerPadding).padding(16.dp)) {
                Text("Loading receipt...")
            }
            return@Scaffold
        }

        val tenant = tenantContext.tenant
        val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        tenant.name.uppercase(),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text("${tenant.address}, ${tenant.city} - ${tenant.pinCode}", style = MaterialTheme.typography.bodySmall)
                    Text(
                        "Ph: ${tenant.phone}" + if (tenant.gstin.isNotBlank()) " • GSTIN: ${tenant.gstin}" else "",
                        style = MaterialTheme.typography.bodySmall
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            "Bill: ${details.bill.billNumber}",
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono),
                            fontWeight = FontWeight.Bold
                        )
                        StatusChip(
                            label = details.bill.status.label,
                            containerColor = if (details.bill.status == BillStatus.COMPLETED) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                            contentColor = if (details.bill.status == BillStatus.COMPLETED) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.error
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Customer: ${details.bill.customerNameSnapshot}", style = MaterialTheme.typography.bodySmall)
                        Text(dateFmt.format(Date(details.bill.createdAt)), style = MaterialTheme.typography.bodySmall)
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    details.items.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.productNameSnapshot, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${PricingCalculator.formatQuantity(item.quantity, item.quantityUnit)} × ${PricingCalculator.formatInr(item.ratePricePaise)}/${item.rateUnit.shortLabel}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                PricingCalculator.formatInr(item.lineTotalPaise),
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    ReceiptSummaryLine("Subtotal", PricingCalculator.formatInr(details.bill.subtotalPaise))
                    val totalDisc = details.bill.itemDiscountPaise + details.bill.billDiscountPaise
                    if (totalDisc > 0L) ReceiptSummaryLine("Discount", "-${PricingCalculator.formatInr(totalDisc)}")
                    if (details.bill.taxPaise > 0L) ReceiptSummaryLine("Tax / GST", PricingCalculator.formatInr(details.bill.taxPaise))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("GRAND TOTAL", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            PricingCalculator.formatInr(details.bill.grandTotalPaise),
                            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = JetBrainsMono),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    Text("Payment Breakdown", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    details.payments.forEach { p ->
                        ReceiptSummaryLine(p.method.label, PricingCalculator.formatInr(p.amountPaise))
                    }
                    if (details.bill.changeDuePaise > 0L) {
                        ReceiptSummaryLine("Change Returned", PricingCalculator.formatInr(details.bill.changeDuePaise))
                    }
                    val duePaise = details.payments.filter { it.method == com.example.domain.PaymentMethod.KHATA }.sumOf { it.amountPaise }
                    if (duePaise > 0L && details.bill.status == com.example.domain.BillStatus.COMPLETED &&
                        com.example.util.UpiPayment.isValidVpa(tenant.upiId)
                    ) {
                        Spacer(Modifier.height(8.dp))
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Pay pending ${PricingCalculator.formatInr(duePaise)} by UPI", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(6.dp))
                            QrCodeCanvas(
                                token = com.example.util.UpiPayment.buildUri(
                                    tenant.upiId, tenant.name, duePaise, "Khata ${details.bill.billNumber}", details.bill.billNumber
                                ),
                                sizeDp = 160.dp
                            )
                            Text(
                                "After it is paid, record it under Customers → Khata.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        QrCodeCanvas(token = details.bill.receiptToken, sizeDp = 110.dp)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Scan to verify • Token: ${details.bill.receiptToken}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(tenant.receiptFooter, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        val pdfUri = PdfReceiptGenerator.generateReceiptPdf(context, tenant, details)
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/pdf"
                            putExtra(Intent.EXTRA_STREAM, pdfUri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share PDF Receipt"))
                    },
                    modifier = Modifier.weight(1f).height(48.dp).testTag("share_pdf_receipt_button")
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("PDF Receipt")
                }

                OutlinedButton(
                    onClick = {
                        val text = PdfReceiptGenerator.buildPlainTextReceipt(tenant, details)
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share Receipt via WhatsApp / SMS"))
                    },
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Share Text")
                }
            }

            if (canVoid && details.bill.status == BillStatus.COMPLETED) {
                OutlinedButton(
                    onClick = { showVoidDialog = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Default.Cancel, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Void / Refund Bill & Restore Stock")
                }
            }
        }
    }

    if (showVoidDialog) {
        var reason by remember { mutableStateOf("") }
        var refundMode by remember { mutableStateOf(BillStatus.VOIDED) }
        AlertDialog(
            onDismissRequest = { showVoidDialog = false },
            title = { Text("Void or Refund Bill") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Stock quantities and any Khata credit will be restored atomically.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = refundMode == BillStatus.VOIDED, onClick = { refundMode = BillStatus.VOIDED }, label = { Text("Void Bill") })
                        FilterChip(selected = refundMode == BillStatus.REFUNDED, onClick = { refundMode = BillStatus.REFUNDED }, label = { Text("Refund") })
                    }
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("Reason") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.voidOrRefundBill(billId, refundMode, reason)
                    showVoidDialog = false
                }) { Text("Confirm") }
            },
            dismissButton = {
                TextButton(onClick = { showVoidDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ReceiptSummaryLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono), fontWeight = FontWeight.Medium)
    }
}
