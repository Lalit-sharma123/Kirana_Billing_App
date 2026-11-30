package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.example.domain.UnitType
import com.example.ui.KiranaViewModel
import com.example.ui.components.BarcodeScannerDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusChip
import com.example.ui.theme.JetBrainsMono
import java.math.BigDecimal

@Composable
fun ProductsScreen(
    viewModel: KiranaViewModel,
    tenantContext: TenantContext,
    prefillBarcode: String? = null,
    onClearPrefillBarcode: () -> Unit = {}
) {
    val products by viewModel.allProducts.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val canEdit = tenantContext.hasPermission(Permission.EDIT_PRODUCTS)
    val canViewCost = tenantContext.hasPermission(Permission.VIEW_PURCHASE_COSTS)

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var editingProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var showProductForm by remember { mutableStateOf(false) }
    var prefillCodeForForm by remember { mutableStateOf<String?>(null) }
    var showCsvImport by remember { mutableStateOf(false) }
    var labelProduct by remember { mutableStateOf<ProductEntity?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val missingBarcodes = products.count { it.isActive && it.barcode.isNullOrBlank() }

    LaunchedEffect(prefillBarcode) {
        if (!prefillBarcode.isNullOrBlank() && canEdit) {
            editingProduct = null
            prefillCodeForForm = prefillBarcode
            showProductForm = true
            onClearPrefillBarcode()
        }
    }

    val filtered = remember(products, searchQuery, selectedCategory) {
        products.filter { p ->
            val catOk = selectedCategory == "All" || p.categoryName == selectedCategory
            val q = searchQuery.trim()
            val queryOk = q.isEmpty() ||
                p.name.contains(q, ignoreCase = true) ||
                (p.barcode?.contains(q, ignoreCase = true) == true) ||
                p.sku.contains(q, ignoreCase = true)
            catOk && queryOk
        }
    }

    Scaffold(
        floatingActionButton = {
            if (canEdit) {
                FloatingActionButton(
                    onClick = {
                        editingProduct = null
                        prefillCodeForForm = null
                        showProductForm = true
                    },
                    modifier = Modifier.testTag("add_product_fab")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add Product")
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Product Catalog", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("${products.count { it.isActive }} active items in ${tenantContext.tenant.name}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (canEdit) {
                        OutlinedButton(
                            onClick = { showCsvImport = true },
                            modifier = Modifier.testTag("csv_import_button")
                        ) {
                            Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("CSV Import")
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (canEdit && missingBarcodes > 0) {
                        androidx.compose.material3.FilledTonalButton(
                            onClick = { viewModel.assignMissingBarcodes() },
                            modifier = Modifier.weight(1f).testTag("generate_missing_barcodes")
                        ) {
                            Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Barcodes for $missingBarcodes", maxLines = 1)
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            val withCodes = filtered.filter { it.isActive && !it.barcode.isNullOrBlank() }
                            runCatching {
                                com.example.util.BarcodeTools.shareLabelSheet(context, tenantContext.tenant.name, withCodes.map { it to 1 })
                            }.onFailure { viewModel.showMessage(it.message ?: "Could not create labels") }
                        },
                        modifier = Modifier.weight(1f).testTag("print_all_labels")
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Print labels", maxLines = 1)
                    }
                }

                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search name, barcode or SKU...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("products_search_input")
                )

                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedCategory == "All",
                        onClick = { selectedCategory = "All" },
                        label = { Text("All") }
                    )
                    categories.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat.name,
                            onClick = { selectedCategory = cat.name },
                            label = { Text(cat.name) }
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    EmptyStateCard(
                        icon = Icons.Default.Add,
                        title = "No products yet",
                        description = "Add packaged barcode products or loose weight staples like Toor Dal, Rice, or Sugar.",
                        actionLabel = if (canEdit) "Load Starter Kirana Items" else null,
                        onAction = if (canEdit) { { viewModel.loadStarterCatalog() } } else null
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.id }) { p ->
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (p.isActive) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        StatusChip(
                                            label = if (p.isLoose) "LOOSE" else "PACKAGED",
                                            containerColor = if (p.isLoose) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = if (p.isLoose) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        StatusChip(
                                            label = p.categoryName,
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (!p.isActive) {
                                            StatusChip(
                                                label = "Archived",
                                                containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                                                contentColor = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                    Text(p.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "Sell: ${PricingCalculator.formatInr(p.sellingPricePaise)} / ${PricingCalculator.formatQuantity(p.rateQuantity, p.rateUnit)}" +
                                            if (canViewCost) " • Cost: ${PricingCalculator.formatInr(p.purchasePricePaise)}" else "",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "Stock: ${PricingCalculator.formatQuantity(p.stockQuantity, p.baseUnit)}" +
                                            (p.barcode?.let { " • Barcode: $it" } ?: " • SKU: ${p.sku}"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Column {
                                    if (!p.barcode.isNullOrBlank()) {
                                        IconButton(onClick = { labelProduct = p }) {
                                            Icon(Icons.Default.Print, contentDescription = "Barcode label for ${p.name}")
                                        }
                                    }
                                }
                                if (canEdit) {
                                    Column {
                                        IconButton(onClick = {
                                            editingProduct = p
                                            prefillCodeForForm = null
                                            showProductForm = true
                                        }) {
                                            Icon(Icons.Default.Edit, contentDescription = "Edit ${p.name}")
                                        }
                                        IconButton(onClick = { viewModel.archiveProduct(p.id, !p.isActive) }) {
                                            Icon(
                                                if (p.isActive) Icons.Default.Archive else Icons.Default.Restore,
                                                contentDescription = if (p.isActive) "Archive" else "Restore"
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    labelProduct?.let { p ->
        var copies by remember(p.id) { mutableStateOf("1") }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { labelProduct = null },
            title = { Text(p.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    com.example.ui.components.BarcodeImage(p.barcode!!, modifier = Modifier.fillMaxWidth())
                    Text(
                        "${PricingCalculator.formatInr(p.sellingPricePaise)} / ${PricingCalculator.formatQuantity(p.rateQuantity, p.rateUnit)}",
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono),
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedTextField(
                        value = copies,
                        onValueChange = { copies = it.filter(Char::isDigit).take(3) },
                        label = { Text("Number of labels") },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)
                    )
                    Text("Prints on A4 (24 labels per page). Stick them on the shelf or pack and scan at billing.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                androidx.compose.material3.Button(onClick = {
                    runCatching {
                        com.example.util.BarcodeTools.shareLabelSheet(context, tenantContext.tenant.name, listOf(p to (copies.toIntOrNull() ?: 1)))
                    }.onFailure { viewModel.showMessage(it.message ?: "Could not create labels") }
                    labelProduct = null
                }) { Text("Print / share") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { labelProduct = null }) { Text("Close") } }
        )
    }

    if (showProductForm) {
        ProductEditorDialog(
            existing = editingProduct,
            initialBarcode = prefillCodeForForm,
            onGenerateBarcode = { cb -> viewModel.generateBarcode(cb) },
            categories = categories.map { it.name }.ifEmpty { listOf("General") },
            onDismiss = { showProductForm = false },
            onSave = { name, desc, sku, barcode, category, brand, cost, sell, mrp, tax, rateQty, rateUnit, baseUnit, isLoose, stock, minStock, pubVisible, onErr ->
                viewModel.saveProduct(
                    existingId = editingProduct?.id,
                    name = name,
                    description = desc,
                    sku = sku,
                    barcode = barcode,
                    categoryName = category,
                    brand = brand,
                    purchasePricePaise = cost,
                    sellingPricePaise = sell,
                    mrpPaise = mrp,
                    taxRatePercent = tax,
                    rateQuantity = rateQty,
                    rateUnit = rateUnit,
                    baseUnit = baseUnit,
                    isLoose = isLoose,
                    quickQuantitiesCsv = if (isLoose) "100g,250g,500g,1kg,2kg" else "",
                    stockQuantity = stock,
                    minStockLevel = minStock,
                    isPublicVisible = pubVisible,
                    onDone = { showProductForm = false },
                    onError = onErr
                )
            }
        )
    }

    if (showCsvImport) {
        CsvImportDialog(
            onImport = { csvText, onErr ->
                viewModel.importProductsCsv(
                    csvText = csvText,
                    onSuccess = { showCsvImport = false },
                    onError = onErr
                )
            },
            onDismiss = { showCsvImport = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProductEditorDialog(
    existing: ProductEntity?,
    initialBarcode: String?,
    onGenerateBarcode: (onResult: (String) -> Unit) -> Unit,
    categories: List<String>,
    onDismiss: () -> Unit,
    onSave: (
        name: String, desc: String, sku: String, barcode: String?, category: String, brand: String,
        costPaise: Long, sellPaise: Long, mrpPaise: Long?, taxPercent: BigDecimal,
        rateQty: BigDecimal, rateUnit: UnitType, baseUnit: UnitType, isLoose: Boolean,
        stock: BigDecimal, minStock: BigDecimal, pubVisible: Boolean, onErr: (String) -> Unit
    ) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var desc by remember { mutableStateOf(existing?.description ?: "") }
    var sku by remember { mutableStateOf(existing?.sku ?: "") }
    var barcode by remember { mutableStateOf(existing?.barcode ?: initialBarcode.orEmpty()) }
    var category by remember { mutableStateOf(existing?.categoryName ?: categories.first()) }
    var brand by remember { mutableStateOf(existing?.brand ?: "") }
    var costText by remember { mutableStateOf(existing?.let { PricingCalculator.paiseToRupeesString(it.purchasePricePaise) } ?: "0") }
    var sellText by remember { mutableStateOf(existing?.let { PricingCalculator.paiseToRupeesString(it.sellingPricePaise) } ?: "") }
    var mrpText by remember { mutableStateOf(existing?.mrpPaise?.let { PricingCalculator.paiseToRupeesString(it) } ?: "") }
    var taxText by remember { mutableStateOf(existing?.taxRatePercent?.stripTrailingZeros()?.toPlainString() ?: "0") }
    var isLoose by remember { mutableStateOf(existing?.isLoose ?: false) }
    var rateQtyText by remember { mutableStateOf(existing?.rateQuantity?.stripTrailingZeros()?.toPlainString() ?: "1") }
    var rateUnit by remember { mutableStateOf(existing?.rateUnit ?: UnitType.PIECE) }
    var baseUnit by remember { mutableStateOf(existing?.baseUnit ?: UnitType.PIECE) }
    var stockText by remember { mutableStateOf(existing?.stockQuantity?.stripTrailingZeros()?.toPlainString() ?: "20") }
    var minStockText by remember { mutableStateOf(existing?.minStockLevel?.stripTrailingZeros()?.toPlainString() ?: "5") }
    var pubVisible by remember { mutableStateOf(existing?.isPublicVisible ?: true) }
    var showBarcodeScanner by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Product" else "Edit Product", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (errorMsg != null) {
                    Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Product Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("prod_name_input")
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = isLoose, onCheckedChange = {
                        isLoose = it
                        if (it && rateUnit == UnitType.PIECE) {
                            rateUnit = UnitType.KILOGRAM
                            baseUnit = UnitType.KILOGRAM
                        }
                    })
                    Text("Loose Product (sold by weight/volume without barcode)")
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = barcode,
                        onValueChange = { barcode = it.trim() },
                        label = { Text(if (isLoose) "Shelf barcode (optional)" else "Barcode (EAN/UPC)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("prod_barcode_input")
                    )
                    IconButton(onClick = { showBarcodeScanner = true }) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan Barcode")
                    }
                }
                if (barcode.isBlank()) {
                    androidx.compose.material3.TextButton(
                        onClick = { onGenerateBarcode { barcode = it } },
                        modifier = Modifier.testTag("generate_barcode_button")
                    ) { Text("No barcode? Generate one for this product") }
                } else {
                    com.example.ui.components.BarcodeImage(barcode, modifier = Modifier.fillMaxWidth(), height = 50)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = sellText,
                        onValueChange = { sellText = it },
                        label = { Text("Selling Price (₹) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("prod_sell_price_input")
                    )
                    OutlinedTextField(
                        value = costText,
                        onValueChange = { costText = it },
                        label = { Text("Cost Price (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = rateQtyText,
                        onValueChange = { rateQtyText = it },
                        label = { Text("Per Qty") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(0.5f)
                    )
                    OutlinedTextField(
                        value = taxText,
                        onValueChange = { taxText = it },
                        label = { Text("GST %") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(0.5f)
                    )
                }

                Text("Rate & Stock Unit", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    UnitType.entries.forEach { u ->
                        FilterChip(
                            selected = rateUnit == u,
                            onClick = {
                                rateUnit = u
                                if (baseUnit.dimension != u.dimension) baseUnit = u
                            },
                            label = { Text(u.shortLabel) }
                        )
                    }
                }

                Text("Category", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat) }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (existing == null) {
                        OutlinedTextField(
                            value = stockText,
                            onValueChange = { stockText = it },
                            label = { Text("Opening Stock (${baseUnit.shortLabel})") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = minStockText,
                        onValueChange = { minStockText = it },
                        label = { Text("Low Stock Alert") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = pubVisible, onCheckedChange = { pubVisible = it })
                    Text("Show in Public Customer Storefront", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val sellPaise = PricingCalculator.rupeesStringToPaise(sellText)
                    val costPaise = PricingCalculator.rupeesStringToPaise(costText) ?: 0L
                    val mrpPaise = PricingCalculator.rupeesStringToPaise(mrpText)
                    val tax = taxText.toBigDecimalOrNull() ?: BigDecimal.ZERO
                    val rateQty = rateQtyText.toBigDecimalOrNull() ?: BigDecimal.ONE
                    val stock = stockText.toBigDecimalOrNull() ?: BigDecimal.ZERO
                    val minStock = minStockText.toBigDecimalOrNull() ?: BigDecimal("5")
                    if (sellPaise == null || sellPaise <= 0L) {
                        errorMsg = "Enter a valid selling price"
                        return@Button
                    }
                    onSave(
                        name, desc, sku, barcode.ifBlank { null }, category, brand,
                        costPaise, sellPaise, mrpPaise, tax, rateQty, rateUnit, baseUnit,
                        isLoose, stock, minStock, pubVisible
                    ) { errorMsg = it }
                },
                modifier = Modifier.testTag("save_product_button")
            ) { Text("Save Product") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )

    if (showBarcodeScanner) {
        BarcodeScannerDialog(
            title = "Scan Product Barcode",
            continuousMode = false,
            onBarcodeDetected = {
                barcode = it
                showBarcodeScanner = false
            },
            onDismiss = { showBarcodeScanner = false }
        )
    }
}

@Composable
private fun CsvImportDialog(
    onImport: (String, (String) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var csvText by remember {
        mutableStateOf(
            "name,price,unit,isLoose,stock,barcode,category\n" +
                "Moong Dal Yellow,130,kg,true,30,,Loose Grains & Pulses\n" +
                "Tata Salt 1kg,28,pkt,false,50,8901058852203,Loose Grains & Pulses"
        )
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import Products via CSV", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Format: name,price,unit,isLoose,stock,barcode,category",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (errorMsg != null) {
                    Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(
                    value = csvText,
                    onValueChange = { csvText = it },
                    minLines = 5,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onImport(csvText) { errorMsg = it } }) {
                Text("Import Rows")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
