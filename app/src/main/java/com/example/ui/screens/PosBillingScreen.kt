package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Discount
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Scale
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCartCheckout
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.CustomerEntity
import com.example.data.local.ProductEntity
import com.example.data.local.TenantEntity
import com.example.data.repository.TenantContext
import com.example.domain.Permission
import com.example.domain.PricingCalculator
import com.example.domain.SyncStatus
import com.example.ui.BarcodeScanOutcome
import com.example.ui.KiranaViewModel
import com.example.ui.PosCartState
import com.example.ui.components.BarcodeScannerDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.LooseItemDialog
import com.example.ui.components.PaymentDialog
import com.example.ui.components.StatusChip
import com.example.ui.theme.JetBrainsMono
import kotlinx.coroutines.launch
import java.math.BigDecimal

@Composable
fun PosBillingScreen(
    viewModel: KiranaViewModel,
    tenantContext: TenantContext,
    onOpenBillHistory: () -> Unit,
    onBillCompleted: (String) -> Unit,
    onRequestCreateProductWithBarcode: (String) -> Unit
) {
    val products by viewModel.activeProducts.collectAsStateWithLifecycle()
    val customers by viewModel.customers.collectAsStateWithLifecycle()
    val userStores by viewModel.userStores.collectAsStateWithLifecycle()
    val cartState by viewModel.cartState.collectAsStateWithLifecycle()
    val session by viewModel.sessionState.collectAsStateWithLifecycle()
    val bills by viewModel.bills.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var searchQuery by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf("ALL") } // ALL, LOOSE, PACKAGED
    var showScanner by remember { mutableStateOf(false) }
    var looseDialogProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var showPaymentDialog by remember { mutableStateOf(false) }
    var showCustomerPicker by remember { mutableStateOf(false) }
    var showDiscountDialog by remember { mutableStateOf(false) }
    var showStoreMenu by remember { mutableStateOf(false) }
    var notFoundBarcodePrompt by remember { mutableStateOf<String?>(null) }
    var posError by remember { mutableStateOf<String?>(null) }

    val pendingSyncCount = remember(bills) {
        bills.count { it.bill.syncStatus != SyncStatus.SYNCED }
    }

    val filteredProducts = remember(products, searchQuery, filterMode) {
        products.filter { p ->
            val matchesFilter = when (filterMode) {
                "LOOSE" -> p.isLoose
                "PACKAGED" -> !p.isLoose
                else -> true
            }
            val q = searchQuery.trim()
            val matchesQuery = q.isEmpty() ||
                p.name.contains(q, ignoreCase = true) ||
                p.sku.contains(q, ignoreCase = true) ||
                (p.barcode?.contains(q, ignoreCase = true) == true) ||
                p.categoryName.contains(q, ignoreCase = true)
            matchesFilter && matchesQuery
        }
    }

    val nextBillPreview = "${tenantContext.tenant.invoicePrefix}-${tenantContext.tenant.nextBillSequence.toString().padStart(4, '0')}"

    Column(modifier = Modifier.fillMaxSize()) {
        // POS Header Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clickable(enabled = userStores.size > 1) { showStoreMenu = true }
                                .padding(vertical = 4.dp)
                                .testTag("store_switcher_button")
                        ) {
                            Icon(
                                Icons.Default.Store,
                                contentDescription = "Active Store",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = tenantContext.tenant.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${tenantContext.role.label} • Bill #$nextBillPreview",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showStoreMenu,
                            onDismissRequest = { showStoreMenu = false }
                        ) {
                            userStores.forEach { store ->
                                DropdownMenuItem(
                                    text = { Text("${store.name} (${store.city})") },
                                    onClick = {
                                        showStoreMenu = false
                                        if (store.id != tenantContext.tenant.id) {
                                            viewModel.switchActiveStore(store.id)
                                        }
                                    }
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusChip(
                            label = if (session.isOfflineMode) "Offline ($pendingSyncCount)" else if (pendingSyncCount > 0) "Sync ($pendingSyncCount)" else "Online",
                            containerColor = if (session.isOfflineMode) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primaryContainer,
                            contentColor = if (session.isOfflineMode) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .clickable {
                                    if (session.isOfflineMode) viewModel.toggleOfflineMode(false)
                                    else if (pendingSyncCount > 0) viewModel.syncPendingBills()
                                    else viewModel.toggleOfflineMode(true)
                                }
                                .testTag("offline_sync_chip")
                        )
                        IconButton(
                            onClick = onOpenBillHistory,
                            modifier = Modifier.testTag("bill_history_button")
                        ) {
                            Icon(Icons.Default.ReceiptLong, contentDescription = "Bill History")
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Fast Search + Barcode Scan Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search product, SKU or barcode...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pos_search_input")
                    )
                    Button(
                        onClick = { showScanner = true },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                        modifier = Modifier.height(54.dp).testTag("pos_scan_barcode_button")
                    ) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan Barcode")
                        Spacer(Modifier.width(6.dp))
                        Text("Scan")
                    }
                }

                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = filterMode == "ALL",
                        onClick = { filterMode = "ALL" },
                        label = { Text("All (${products.size})") }
                    )
                    FilterChip(
                        selected = filterMode == "LOOSE",
                        onClick = { filterMode = "LOOSE" },
                        leadingIcon = { Icon(Icons.Default.Scale, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Loose Weight (${products.count { it.isLoose }})") },
                        modifier = Modifier.testTag("pos_filter_loose")
                    )
                    FilterChip(
                        selected = filterMode == "PACKAGED",
                        onClick = { filterMode = "PACKAGED" },
                        label = { Text("Packaged (${products.count { !it.isLoose }})") }
                    )
                    OutlinedButton(
                        onClick = { showCustomerPicker = true },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp).testTag("pos_customer_button")
                    ) {
                        Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            cartState.selectedCustomer?.name ?: "Customer",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (posError != null) {
            Surface(color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f), modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(posError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = { posError = null }) { Text("Dismiss") }
                }
            }
        }

        // Responsive Split Register (Tablet) vs Compact Stacked Register (Phone)
        BoxWithConstraints(modifier = Modifier.weight(1f)) {
            val isWide = maxWidth >= 720.dp
            if (isWide) {
                Row(modifier = Modifier.fillMaxSize()) {
                    ProductPosGrid(
                        products = filteredProducts,
                        onProductClick = { p ->
                            if (p.isLoose) looseDialogProduct = p
                            else viewModel.addPackagedProductToCart(p)
                        },
                        onLoadStarter = { viewModel.loadStarterCatalog() },
                        modifier = Modifier.weight(1.2f).fillMaxHeight()
                    )
                    CartRegisterPane(
                        cartState = cartState,
                        onIncrement = { idx -> viewModel.updateCartLineQuantity(idx, BigDecimal.ONE) },
                        onDecrement = { idx -> viewModel.updateCartLineQuantity(idx, BigDecimal("-1")) },
                        onRemove = { idx -> viewModel.removeCartLine(idx) },
                        onClearCart = { viewModel.clearCart() },
                        onDiscountClick = { showDiscountDialog = true },
                        onCheckoutClick = { showPaymentDialog = true },
                        modifier = Modifier.weight(0.95f).fillMaxHeight()
                    )
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.weight(1f)) {
                        ProductPosGrid(
                            products = filteredProducts,
                            onProductClick = { p ->
                                if (p.isLoose) looseDialogProduct = p
                                else viewModel.addPackagedProductToCart(p)
                            },
                            onLoadStarter = { viewModel.loadStarterCatalog() },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    CompactCartDock(
                        cartState = cartState,
                        onIncrement = { idx -> viewModel.updateCartLineQuantity(idx, BigDecimal.ONE) },
                        onDecrement = { idx -> viewModel.updateCartLineQuantity(idx, BigDecimal("-1")) },
                        onRemove = { idx -> viewModel.removeCartLine(idx) },
                        onClearCart = { viewModel.clearCart() },
                        onDiscountClick = { showDiscountDialog = true },
                        onCheckoutClick = { showPaymentDialog = true }
                    )
                }
            }
        }
    }

    if (showScanner) {
        BarcodeScannerDialog(
            continuousMode = true,
            onBarcodeDetected = { barcode ->
                scope.launch {
                    when (val outcome = viewModel.handleBarcodeScanned(barcode)) {
                        is BarcodeScanOutcome.AddedToCart -> {
                            if (outcome.product.isLoose) {
                                showScanner = false
                                looseDialogProduct = outcome.product
                            }
                        }
                        is BarcodeScanOutcome.NotFound -> {
                            showScanner = false
                            notFoundBarcodePrompt = outcome.barcode
                        }
                    }
                }
            },
            onDismiss = { showScanner = false }
        )
    }

    looseDialogProduct?.let { product ->
        LooseItemDialog(
            product = product,
            canEditRate = tenantContext.hasPermission(Permission.EDIT_CART_RATE),
            onDismiss = { looseDialogProduct = null },
            onAddToCart = { qty, unit, overrideRate ->
                viewModel.addLooseOrCustomLineToCart(product, qty, unit, overrideRate)
                looseDialogProduct = null
            }
        )
    }

    if (showPaymentDialog) {
        var submitting by remember { mutableStateOf(false) }
        PaymentDialog(
            grandTotalPaise = cartState.grandTotalPaise,
            selectedCustomer = cartState.selectedCustomer,
            storeName = tenantContext.tenant.name,
            upiId = tenantContext.tenant.upiId,
            paymentRef = "${tenantContext.tenant.invoicePrefix}${cartState.idempotencyKey.take(8).uppercase()}",
            isSubmitting = submitting,
            onSaveUpiId = if (tenantContext.hasPermission(Permission.MANAGE_STORE_SETTINGS)) {
                { vpa, onDone, onErr -> viewModel.saveUpiId(vpa, onDone, onErr) }
            } else null,
            onDismiss = { showPaymentDialog = false },
            onConfirmPayment = { payments, notes ->
                posError = null
                submitting = true
                viewModel.completeBill(
                    payments = payments,
                    notes = notes,
                    onSuccess = { bill ->
                        submitting = false
                        showPaymentDialog = false
                        onBillCompleted(bill.id)
                    },
                    onError = { err ->
                        submitting = false
                        showPaymentDialog = false
                        posError = err
                    }
                )
            }
        )
    }

    if (showCustomerPicker) {
        CustomerPickerDialog(
            customers = customers,
            selected = cartState.selectedCustomer,
            onSelect = {
                viewModel.selectCustomerForCart(it)
                showCustomerPicker = false
            },
            onQuickAddCustomer = { name, phone ->
                viewModel.addCustomer(
                    name = name,
                    phone = phone,
                    address = "",
                    notes = "",
                    onDone = { created ->
                        viewModel.selectCustomerForCart(created)
                        showCustomerPicker = false
                    },
                    onError = { posError = it }
                )
            },
            onDismiss = { showCustomerPicker = false }
        )
    }

    if (showDiscountDialog) {
        var discText by remember { mutableStateOf(PricingCalculator.paiseToRupeesString(cartState.billDiscountPaise)) }
        AlertDialog(
            onDismissRequest = { showDiscountDialog = false },
            title = { Text("Bill Discount (₹)") },
            text = {
                OutlinedTextField(
                    value = discText,
                    onValueChange = { discText = it },
                    label = { Text("Discount Amount in Rupees") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val paise = PricingCalculator.rupeesStringToPaise(discText) ?: 0L
                    viewModel.setBillDiscountPaise(paise)
                    showDiscountDialog = false
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showDiscountDialog = false }) { Text("Cancel") }
            }
        )
    }

    notFoundBarcodePrompt?.let { missingCode ->
        AlertDialog(
            onDismissRequest = { notFoundBarcodePrompt = null },
            title = { Text("Barcode Not in Catalog") },
            text = { Text("No product matches barcode $missingCode in ${tenantContext.tenant.name}. Would you like to register it now?") },
            confirmButton = {
                Button(onClick = {
                    notFoundBarcodePrompt = null
                    onRequestCreateProductWithBarcode(missingCode)
                }) { Text("Register Product") }
            },
            dismissButton = {
                TextButton(onClick = { notFoundBarcodePrompt = null }) { Text("Dismiss") }
            }
        )
    }
}

@Composable
private fun ProductPosGrid(
    products: List<ProductEntity>,
    onProductClick: (ProductEntity) -> Unit,
    onLoadStarter: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (products.isEmpty()) {
        Box(modifier = modifier.padding(16.dp), contentAlignment = Alignment.Center) {
            EmptyStateCard(
                icon = Icons.Default.Scale,
                title = "No matching products",
                description = "Add packaged barcode products or loose weight items to start billing.",
                actionLabel = "Load Starter Kirana Items",
                onAction = onLoadStarter
            )
        }
    } else {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 152.dp),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = modifier
        ) {
            items(products, key = { it.id }) { product ->
                val isLowStock = product.stockQuantity <= product.minStockLevel
                Card(
                    onClick = { onProductClick(product) },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        1.dp,
                        if (product.isLoose) MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier.testTag("pos_product_card_${product.sku}")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusChip(
                                label = if (product.isLoose) "LOOSE" else product.rateUnit.shortLabel.uppercase(),
                                containerColor = if (product.isLoose) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primaryContainer,
                                contentColor = if (product.isLoose) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = PricingCalculator.formatQuantity(product.stockQuantity, product.baseUnit),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                color = if (isLowStock) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = product.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            minLines = 2
                        )
                        Text(
                            text = "${PricingCalculator.formatInr(product.sellingPricePaise)} / ${PricingCalculator.formatQuantity(product.rateQuantity, product.rateUnit)}",
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactCartDock(
    cartState: PosCartState,
    onIncrement: (Int) -> Unit,
    onDecrement: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onClearCart: () -> Unit,
    onDiscountClick: () -> Unit,
    onCheckoutClick: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
            if (expanded && cartState.lines.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(190.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(cartState.lines) { index, line ->
                        val calc = cartState.lineCalculations[index]
                        CartLineRow(
                            name = line.productName,
                            qtyText = PricingCalculator.formatQuantity(line.quantity, line.quantityUnit),
                            rateText = "${PricingCalculator.formatInr(line.ratePricePaise)}/${line.rateUnit.shortLabel}",
                            totalText = PricingCalculator.formatInr(calc.netTotalPaise),
                            canStep = !line.quantityUnit.name.let { it == "GRAM" || it == "MILLILITER" },
                            onIncrement = { onIncrement(index) },
                            onDecrement = { onDecrement(index) },
                            onRemove = { onRemove(index) }
                        )
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(enabled = cartState.lines.isNotEmpty()) { expanded = !expanded }
                ) {
                    Text(
                        text = if (cartState.lines.isEmpty()) "Cart Empty — Tap items to bill"
                        else "${cartState.lines.size} item(s) • ${if (expanded) "Hide Cart" else "View Cart"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = PricingCalculator.formatInr(cartState.grandTotalPaise),
                        style = MaterialTheme.typography.headlineSmall.copy(fontFamily = JetBrainsMono),
                        fontWeight = FontWeight.Bold
                    )
                }

                if (cartState.lines.isNotEmpty()) {
                    IconButton(onClick = onDiscountClick) {
                        Icon(Icons.Default.Discount, contentDescription = "Bill Discount")
                    }
                    IconButton(onClick = onClearCart) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Clear Cart")
                    }
                }

                Button(
                    onClick = onCheckoutClick,
                    enabled = cartState.lines.isNotEmpty(),
                    modifier = Modifier.height(48.dp).testTag("pos_checkout_button")
                ) {
                    Icon(Icons.Default.ShoppingCartCheckout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Pay")
                }
            }
        }
    }
}

@Composable
private fun CartRegisterPane(
    cartState: PosCartState,
    onIncrement: (Int) -> Unit,
    onDecrement: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onClearCart: () -> Unit,
    onDiscountClick: () -> Unit,
    onCheckoutClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Current Bill (${cartState.lines.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (cartState.lines.isNotEmpty()) {
                    TextButton(onClick = onClearCart) { Text("Clear") }
                }
            }
            HorizontalDivider()
            Spacer(Modifier.height(6.dp))

            if (cartState.lines.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        "Scan a barcode or tap any item to build the bill.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(cartState.lines) { index, line ->
                        val calc = cartState.lineCalculations[index]
                        CartLineRow(
                            name = line.productName,
                            qtyText = PricingCalculator.formatQuantity(line.quantity, line.quantityUnit),
                            rateText = "${PricingCalculator.formatInr(line.ratePricePaise)}/${line.rateUnit.shortLabel}",
                            totalText = PricingCalculator.formatInr(calc.netTotalPaise),
                            canStep = !line.quantityUnit.name.let { it == "GRAM" || it == "MILLILITER" },
                            onIncrement = { onIncrement(index) },
                            onDecrement = { onDecrement(index) },
                            onRemove = { onRemove(index) }
                        )
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            SummaryRow("Subtotal", PricingCalculator.formatInr(cartState.subtotalPaise))
            if (cartState.taxPaise > 0L) SummaryRow("Tax / GST", PricingCalculator.formatInr(cartState.taxPaise))
            if (cartState.effectiveBillDiscountPaise > 0L) {
                SummaryRow("Bill Discount", "-${PricingCalculator.formatInr(cartState.effectiveBillDiscountPaise)}")
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Grand Total", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    PricingCalculator.formatInr(cartState.grandTotalPaise),
                    style = MaterialTheme.typography.headlineSmall.copy(fontFamily = JetBrainsMono),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onDiscountClick,
                    enabled = cartState.lines.isNotEmpty(),
                    modifier = Modifier.weight(0.42f).height(48.dp)
                ) {
                    Text("Discount")
                }
                Button(
                    onClick = onCheckoutClick,
                    enabled = cartState.lines.isNotEmpty(),
                    modifier = Modifier.weight(0.58f).height(48.dp).testTag("pos_checkout_button")
                ) {
                    Text("Collect Payment")
                }
            }
        }
    }
}

@Composable
private fun CartLineRow(
    name: String,
    qtyText: String,
    rateText: String,
    totalText: String,
    canStep: Boolean,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("$qtyText @ $rateText", style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (canStep) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDecrement, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Remove, contentDescription = "Decrease", modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = onIncrement, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Add, contentDescription = "Increase", modifier = Modifier.size(16.dp))
                }
            }
        }
        Text(
            text = totalText,
            style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono),
            fontWeight = FontWeight.Bold
        )
        IconButton(onClick = onRemove, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Default.Close, contentDescription = "Remove item", modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono), fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun CustomerPickerDialog(
    customers: List<CustomerEntity>,
    selected: CustomerEntity?,
    onSelect: (CustomerEntity?) -> Unit,
    onQuickAddCustomer: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var addingNew by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (addingNew) "Quick Add Customer" else "Attach Customer to Bill") },
        text = {
            if (!addingNew) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onSelect(null) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Walk-in Customer (No Khata)")
                    }
                    customers.forEach { c ->
                        Card(
                            onClick = { onSelect(c) },
                            colors = CardDefaults.cardColors(
                                containerColor = if (selected?.id == c.id) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(c.name, fontWeight = FontWeight.SemiBold)
                                    Text(c.phone, style = MaterialTheme.typography.bodySmall)
                                }
                                if (c.khataBalancePaise > 0L) {
                                    Text(
                                        "Due ${PricingCalculator.formatInr(c.khataBalancePaise)}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                    TextButton(onClick = { addingNew = true }) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("New Customer")
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Customer Name") }, singleLine = true)
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("Mobile Number") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true
                    )
                }
            }
        },
        confirmButton = {
            if (addingNew) {
                Button(
                    onClick = { onQuickAddCustomer(name, phone) },
                    enabled = name.isNotBlank() && phone.trim().length >= 10
                ) { Text("Save & Attach") }
            }
        },
        dismissButton = {
            TextButton(onClick = { if (addingNew) addingNew = false else onDismiss() }) {
                Text(if (addingNew) "Back" else "Close")
            }
        }
    )
}
