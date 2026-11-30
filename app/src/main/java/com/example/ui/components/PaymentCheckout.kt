package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.CustomerEntity
import com.example.data.repository.PaymentLineDraft
import com.example.domain.PaymentMethod
import com.example.domain.PricingCalculator
import com.example.ui.theme.JetBrainsMono
import com.example.util.UpiPayment

private enum class CheckoutMode(val label: String, val icon: ImageVector) {
    CASH("Cash", Icons.Default.Payments),
    UPI("UPI QR", Icons.Default.QrCode2),
    CARD("Card", Icons.Default.CreditCard),
    KHATA("Khata", Icons.Default.AccountBalanceWallet),
    SPLIT("Split", Icons.Default.CallSplit)
}

/** Suggested cash notes a customer is likely to hand over for [totalPaise]. */
internal fun suggestedCashNotes(totalPaise: Long): List<Long> {
    if (totalPaise <= 0) return emptyList()
    val steps = listOf(1_000L, 5_000L, 10_000L, 50_000L, 200_000L) // ₹10, 50, 100, 500, 2000
    return steps.map { step -> ((totalPaise + step - 1) / step) * step }
        .filter { it > totalPaise }
        .distinct()
        .sorted()
        .take(4)
}

/**
 * Full-screen checkout: cash with change calculation, UPI QR for the exact amount,
 * card, khata (credit) and split payments.
 *
 * @param paymentRef short reference put on the UPI request so the payment is easy to match in the bank app.
 * @param onSaveUpiId when non-null, lets an owner/manager set the store UPI ID right here.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PaymentDialog(
    grandTotalPaise: Long,
    selectedCustomer: CustomerEntity?,
    storeName: String,
    upiId: String,
    paymentRef: String,
    isSubmitting: Boolean = false,
    onSaveUpiId: ((vpa: String, onDone: () -> Unit, onError: (String) -> Unit) -> Unit)? = null,
    onDismiss: () -> Unit,
    onConfirmPayment: (payments: List<PaymentLineDraft>, notes: String) -> Unit
) {
    var mode by remember { mutableStateOf(CheckoutMode.CASH) }
    var cashText by remember { mutableStateOf("") }
    var upiRef by remember { mutableStateOf("") }
    var cardRef by remember { mutableStateOf("") }
    var splitCash by remember { mutableStateOf("") }
    var splitUpi by remember { mutableStateOf("") }
    var splitCard by remember { mutableStateOf("") }
    var splitKhata by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var upiConfirmed by remember { mutableStateOf(false) }
    val upiReady = UpiPayment.isValidVpa(upiId)

    fun paise(t: String) = PricingCalculator.rupeesStringToPaise(t) ?: 0L

    val cashReceived = if (cashText.isBlank()) grandTotalPaise else paise(cashText)
    val payments: List<PaymentLineDraft> = when (mode) {
        CheckoutMode.CASH -> listOf(PaymentLineDraft(PaymentMethod.CASH, cashReceived))
        CheckoutMode.UPI -> listOf(PaymentLineDraft(PaymentMethod.UPI, grandTotalPaise, upiRef.trim()))
        CheckoutMode.CARD -> listOf(PaymentLineDraft(PaymentMethod.CARD, grandTotalPaise, cardRef.trim()))
        CheckoutMode.KHATA -> listOf(PaymentLineDraft(PaymentMethod.KHATA, grandTotalPaise))
        CheckoutMode.SPLIT -> listOfNotNull(
            paise(splitCash).takeIf { it > 0 }?.let { PaymentLineDraft(PaymentMethod.CASH, it) },
            paise(splitUpi).takeIf { it > 0 }?.let { PaymentLineDraft(PaymentMethod.UPI, it, upiRef.trim()) },
            paise(splitCard).takeIf { it > 0 }?.let { PaymentLineDraft(PaymentMethod.CARD, it, cardRef.trim()) },
            paise(splitKhata).takeIf { it > 0 }?.let { PaymentLineDraft(PaymentMethod.KHATA, it) }
        )
    }
    val totalEntered = payments.sumOf { it.amountPaise }
    val cashPart = payments.filter { it.method == PaymentMethod.CASH }.sumOf { it.amountPaise }
    val changeDue = minOf((totalEntered - grandTotalPaise).coerceAtLeast(0L), cashPart)
    val shortBy = (grandTotalPaise - totalEntered).coerceAtLeast(0L)
    val khataUsed = payments.any { it.method == PaymentMethod.KHATA }
    // Non-cash overpayment can't be returned as change, so block it in split mode
    val nonCashOver = (totalEntered - cashPart) > grandTotalPaise
    val upiPaise = payments.filter { it.method == PaymentMethod.UPI }.sumOf { it.amountPaise }
    val utrOk = upiRef.isBlank() || (upiRef.length == 12 && upiRef.all { it.isDigit() })
    val upiOk = upiPaise == 0L || (upiReady && upiConfirmed && utrOk)
    val valid = shortBy == 0L && (!khataUsed || selectedCustomer != null) && !nonCashOver && grandTotalPaise > 0 && upiOk

    Dialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 640.dp).fillMaxSize().imePadding()) {
                    // Header with amount due
                    Surface(color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Amount to collect", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    PricingCalculator.formatInr(grandTotalPaise),
                                    style = MaterialTheme.typography.displaySmall.copy(fontFamily = JetBrainsMono),
                                    fontWeight = FontWeight.Bold
                                )
                                if (selectedCustomer != null) {
                                    Text("${selectedCustomer.name} • ${selectedCustomer.phone}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            IconButton(onClick = onDismiss, enabled = !isSubmitting) {
                                Icon(Icons.Default.Close, contentDescription = "Close", tint = MaterialTheme.colorScheme.onPrimary)
                            }
                        }
                    }

                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CheckoutMode.entries.forEach { m ->
                                ModeTile(m, selected = mode == m, modifier = Modifier.weight(1f)) { mode = m }
                            }
                        }

                        when (mode) {
                            CheckoutMode.CASH -> {
                                OutlinedTextField(
                                    value = cashText,
                                    onValueChange = { cashText = it.filter { c -> c.isDigit() || c == '.' }.take(9) },
                                    label = { Text("Cash received (₹)") },
                                    placeholder = { Text(PricingCalculator.paiseToRupeesString(grandTotalPaise)) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    textStyle = MaterialTheme.typography.headlineSmall.copy(fontFamily = JetBrainsMono),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("payment_amount_input")
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { cashText = PricingCalculator.paiseToRupeesString(grandTotalPaise) }) { Text("Exact") }
                                    suggestedCashNotes(grandTotalPaise).forEach { amt ->
                                        OutlinedButton(onClick = { cashText = PricingCalculator.paiseToRupeesString(amt) }) {
                                            Text(PricingCalculator.formatInr(amt).substringBefore(".00"))
                                        }
                                    }
                                }
                                BigResult(
                                    label = if (shortBy > 0) "Still to collect" else "Return to customer",
                                    amount = if (shortBy > 0) shortBy else changeDue,
                                    color = if (shortBy > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                                )
                            }

                            CheckoutMode.UPI -> UpiPanel(
                                amountPaise = grandTotalPaise,
                                storeName = storeName,
                                upiId = upiId,
                                upiReady = upiReady,
                                paymentRef = paymentRef,
                                reference = upiRef,
                                onReferenceChange = { upiRef = it },
                                onSaveUpiId = onSaveUpiId,
                                confirmed = upiConfirmed,
                                onConfirmedChange = { upiConfirmed = it }
                            )

                            CheckoutMode.CARD -> {
                                InfoText("Swipe or tap the card on your card machine for ${PricingCalculator.formatInr(grandTotalPaise)}, then confirm here.")
                                OutlinedTextField(
                                    value = cardRef,
                                    onValueChange = { cardRef = it.take(20) },
                                    label = { Text("Approval code / last 4 digits (optional)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            CheckoutMode.KHATA -> {
                                if (selectedCustomer == null) {
                                    WarningText("Select a customer in the cart before billing on Khata (credit).")
                                } else {
                                    KCard {
                                        InfoRow("Customer", selectedCustomer.name)
                                        InfoRow("Current due", PricingCalculator.formatInr(selectedCustomer.khataBalancePaise), mono = true)
                                        InfoRow("This bill", PricingCalculator.formatInr(grandTotalPaise), mono = true)
                                        HorizontalDivider()
                                        InfoRow(
                                            "New due",
                                            PricingCalculator.formatInr(selectedCustomer.khataBalancePaise + grandTotalPaise),
                                            mono = true,
                                            valueColor = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }

                            CheckoutMode.SPLIT -> {
                                InfoText("Enter how much is paid each way. Only cash can be more than the bill (change is returned).")
                                SplitField("Cash", splitCash, "split_cash_input") { splitCash = it }
                                SplitField("UPI", splitUpi, "split_upi_input") { splitUpi = it; upiConfirmed = false }
                                SplitField("Card", splitCard, "split_card_input") { splitCard = it }
                                SplitField("Khata (credit)", splitKhata, "split_khata_input") { splitKhata = it }
                                OutlinedButton(
                                    onClick = {
                                        val others = paise(splitUpi) + paise(splitCard) + paise(splitKhata)
                                        splitCash = PricingCalculator.paiseToRupeesString((grandTotalPaise - others).coerceAtLeast(0))
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Put the remaining amount in cash") }
                                val upiPart = paise(splitUpi)
                                if (upiPart > 0) {
                                    UpiPanel(
                                        amountPaise = upiPart,
                                        storeName = storeName,
                                        upiId = upiId,
                                        upiReady = upiReady,
                                        paymentRef = paymentRef,
                                        reference = upiRef,
                                        onReferenceChange = { upiRef = it },
                                        onSaveUpiId = onSaveUpiId,
                                        confirmed = upiConfirmed,
                                        onConfirmedChange = { upiConfirmed = it }
                                    )
                                }
                                if (khataUsed && selectedCustomer == null) {
                                    WarningText("Select a customer in the cart to use Khata.")
                                }
                                if (nonCashOver) {
                                    WarningText("UPI + card + khata are more than the bill. Reduce them.")
                                }
                                KCard {
                                    InfoRow("Entered", PricingCalculator.formatInr(totalEntered), mono = true)
                                    if (shortBy > 0) InfoRow("Still to collect", PricingCalculator.formatInr(shortBy), mono = true, valueColor = MaterialTheme.colorScheme.error)
                                    if (changeDue > 0) InfoRow("Return to customer", PricingCalculator.formatInr(changeDue), mono = true, valueColor = MaterialTheme.colorScheme.secondary)
                                }
                            }
                        }

                        OutlinedTextField(
                            value = notes,
                            onValueChange = { notes = it.take(120) },
                            label = { Text("Bill note (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Sticky confirm bar
                    Surface(tonalElevation = 3.dp) {
                        Button(
                            onClick = { onConfirmPayment(payments, notes) },
                            enabled = valid && !isSubmitting,
                            modifier = Modifier.fillMaxWidth().padding(16.dp).height(56.dp).testTag("confirm_complete_bill_button")
                        ) {
                            if (isSubmitting) {
                                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            } else {
                                Icon(Icons.Default.CheckCircle, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    when (mode) {
                                        CheckoutMode.UPI -> "UPI received • Complete bill"
                                        CheckoutMode.CASH -> if (changeDue > 0) "Return ${PricingCalculator.formatInr(changeDue)} • Complete" else "Cash received • Complete bill"
                                        CheckoutMode.KHATA -> "Add to Khata • Complete bill"
                                        else -> "Complete bill"
                                    },
                                    style = MaterialTheme.typography.titleSmall
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeTile(mode: CheckoutMode, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Card(
        onClick = onClick,
        modifier = modifier.testTag("payment_method_${mode.name}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = if (selected) scheme.primaryContainer else scheme.surface),
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) scheme.primary else scheme.outline.copy(alpha = 0.4f))
    ) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(mode.icon, contentDescription = null, tint = if (selected) scheme.primary else scheme.onSurfaceVariant)
            Text(mode.label, style = MaterialTheme.typography.labelMedium, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
        }
    }
}

@Composable
private fun UpiPanel(
    amountPaise: Long,
    storeName: String,
    upiId: String,
    upiReady: Boolean,
    paymentRef: String,
    reference: String,
    onReferenceChange: (String) -> Unit,
    onSaveUpiId: ((String, () -> Unit, (String) -> Unit) -> Unit)?,
    confirmed: Boolean,
    onConfirmedChange: (Boolean) -> Unit
) {
    if (!upiReady) {
        var vpa by remember { mutableStateOf(upiId) }
        var error by remember { mutableStateOf<String?>(null) }
        var saving by remember { mutableStateOf(false) }
        KCard {
            Text("Set up UPI to show a payment QR", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (onSaveUpiId == null) {
                Text("Ask the store owner to add the store UPI ID in More → Store profile.", style = MaterialTheme.typography.bodySmall)
            } else {
                Text("Enter the UPI ID where you want to receive money. It is saved for all future bills.", style = MaterialTheme.typography.bodySmall)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                OutlinedTextField(
                    value = vpa,
                    onValueChange = { vpa = it.trim() },
                    label = { Text("UPI ID, e.g. sharmakirana@okaxis") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth().testTag("checkout_upi_setup_input")
                )
                Button(
                    enabled = !saving && vpa.isNotBlank(),
                    onClick = {
                        if (!UpiPayment.isValidVpa(vpa)) {
                            error = "That doesn't look like a UPI ID (name@bank)"
                        } else {
                            saving = true
                            onSaveUpiId(vpa, { saving = false }, { error = it; saving = false })
                        }
                    }
                ) { Text("Save UPI ID") }
            }
        }
        return
    }

    val uri = remember(upiId, amountPaise, paymentRef, storeName) {
        UpiPayment.buildUri(upiId, storeName, amountPaise, "Bill at $storeName", paymentRef)
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Scan & pay with any UPI app", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            QrCodeCanvas(token = uri, sizeDp = 220.dp, modifier = Modifier.testTag("upi_payment_qr"))
            Text(
                PricingCalculator.formatInr(amountPaise),
                style = MaterialTheme.typography.headlineMedium.copy(fontFamily = JetBrainsMono),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text("to $upiId", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "GPay • PhonePe • Paytm • BHIM. The amount is filled in automatically.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
    OutlinedTextField(
        value = reference,
        onValueChange = { onReferenceChange(it.filter(Char::isDigit).take(12)) },
        label = { Text("UPI reference / UTR, 12 digits (optional)") },
        supportingText = {
            Text(
                if (reference.isNotEmpty() && reference.length != 12) "${reference.length}/12 digits" else "Shown in your UPI app or bank SMS. Each UTR can be used only once."
            )
        },
        isError = reference.isNotEmpty() && reference.length != 12,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("upi_utr_input")
    )
    Surface(
        color = if (confirmed) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(12.dp),
        onClick = { onConfirmedChange(!confirmed) },
        modifier = Modifier.fillMaxWidth().testTag("upi_received_check")
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Checkbox(checked = confirmed, onCheckedChange = onConfirmedChange)
            Text(
                "I have received ${PricingCalculator.formatInr(amountPaise)} in my UPI app / bank SMS",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun BigResult(label: String, amount: Long, color: Color) {
    Surface(
        color = color.copy(alpha = 0.12f),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = color)
            Text(
                PricingCalculator.formatInr(amount),
                style = MaterialTheme.typography.displaySmall.copy(fontFamily = JetBrainsMono),
                fontWeight = FontWeight.Bold,
                color = color,
                modifier = Modifier.testTag("change_due_amount")
            )
        }
    }
}

@Composable
private fun SplitField(label: String, value: String, tag: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter { c -> c.isDigit() || c == '.' }.take(9)) },
        label = { Text("$label (₹)") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag(tag)
    )
}

@Composable
private fun InfoText(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun WarningText(text: String, color: Color = MaterialTheme.colorScheme.error) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Info, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = color)
    }
}
