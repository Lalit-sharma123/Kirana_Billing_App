package com.example.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.SubscriptionPlanEntity
import com.example.data.repository.TenantContext
import com.example.domain.Permission
import com.example.domain.PricingCalculator
import com.example.domain.SubscriptionStatus
import com.example.domain.UserRole
import com.example.ui.KiranaViewModel
import com.example.ui.components.DashboardMetricCard
import com.example.ui.components.StatusChip
import com.example.ui.theme.JetBrainsMono

@Composable
fun MoreHubScreen(
    viewModel: KiranaViewModel,
    tenantContext: TenantContext,
    onOpenCustomers: () -> Unit,
    onOpenBills: () -> Unit,
    onOpenStoreSettings: () -> Unit,
    onOpenStaff: () -> Unit,
    onOpenSubscriptions: () -> Unit,
    onOpenSuperAdmin: () -> Unit,
    onOpenCustomerPortal: () -> Unit
) {
    val session by viewModel.sessionState.collectAsStateWithLifecycle()
    val stores by viewModel.userStores.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(tenantContext.tenant.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        StatusChip(
                            label = tenantContext.tenant.subscriptionStatus.label,
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    Text("${tenantContext.user.fullName} • ${tenantContext.role.label}", style = MaterialTheme.typography.bodyMedium)
                    Text("${tenantContext.tenant.address}, ${tenantContext.tenant.city}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (stores.size > 1) {
            item {
                Text("Switch Store Workspace (Strict Tenant Isolation)", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    stores.forEach { store ->
                        FilterChip(
                            selected = store.id == tenantContext.tenant.id,
                            onClick = { viewModel.switchActiveStore(store.id) },
                            label = { Text(store.name) },
                            modifier = Modifier.testTag("switch_store_${store.invoicePrefix}")
                        )
                    }
                }
            }
        }

        item {
            MoreMenuRow(Icons.Default.People, "Customers & Khata Ledger", "Credit balances, customer bills & collections", onClick = onOpenCustomers, tag = "menu_customers")
        }
        item {
            MoreMenuRow(Icons.Default.ReceiptLong, "Bill History & Digital Receipts", "Search bills, export PDFs & sync offline bills", onClick = onOpenBills, tag = "menu_bills")
        }
        if (tenantContext.hasPermission(Permission.MANAGE_STORE_SETTINGS)) {
            item {
                MoreMenuRow(Icons.Default.Settings, "Store Profile & Receipt Settings", "GSTIN, invoice prefix, footer & public catalog", onClick = onOpenStoreSettings, tag = "menu_settings")
            }
        }
        if (tenantContext.hasPermission(Permission.MANAGE_STAFF)) {
            item {
                MoreMenuRow(Icons.Default.Group, "Staff & Role Permissions", "Add Cashiers, Managers & Inventory Staff", onClick = onOpenStaff, tag = "menu_staff")
            }
        }
        if (tenantContext.hasPermission(Permission.MANAGE_SUBSCRIPTION)) {
            item {
                MoreMenuRow(Icons.Default.WorkspacePremium, "SaaS Subscription & Plan", "Manage trial, Starter, Pro & Business plans", onClick = onOpenSubscriptions, tag = "menu_subscription")
            }
        }
        item {
            MoreMenuRow(Icons.Default.Storefront, "Customer Public Storefront Preview", "Preview public shop catalog & QR receipt lookup", onClick = onOpenCustomerPortal, tag = "menu_customer_portal")
        }
        if (tenantContext.user.isSuperAdmin) {
            item {
                MoreMenuRow(Icons.Default.AdminPanelSettings, "Platform Super Admin Console", "Manage all tenants, MRR, plans & audit logs", onClick = onOpenSuperAdmin, tag = "menu_super_admin")
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Sync, contentDescription = null)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text("Offline POS Mode", fontWeight = FontWeight.SemiBold)
                                Text("Queue bills locally and sync when online", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Switch(checked = session.isOfflineMode, onCheckedChange = { viewModel.toggleOfflineMode(it) })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.DarkMode, contentDescription = null)
                            Spacer(Modifier.width(10.dp))
                            Text("Dark Theme", fontWeight = FontWeight.SemiBold)
                        }
                        Switch(checked = session.darkTheme, onCheckedChange = { viewModel.toggleDarkTheme(it) })
                    }
                }
            }
        }

        item {
            OutlinedButton(
                onClick = { viewModel.logout() },
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("logout_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Sign Out")
            }
        }
    }
}

@Composable
private fun MoreMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    tag: String
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth().testTag(tag)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = title, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoreSettingsScreen(
    viewModel: KiranaViewModel,
    tenantContext: TenantContext,
    onBack: () -> Unit
) {
    val tenant = tenantContext.tenant
    var name by remember(tenant.id) { mutableStateOf(tenant.name) }
    var phone by remember(tenant.id) { mutableStateOf(tenant.phone) }
    var address by remember(tenant.id) { mutableStateOf(tenant.address) }
    var city by remember(tenant.id) { mutableStateOf(tenant.city) }
    var pinCode by remember(tenant.id) { mutableStateOf(tenant.pinCode) }
    var gstin by remember(tenant.id) { mutableStateOf(tenant.gstin) }
    var prefix by remember(tenant.id) { mutableStateOf(tenant.invoicePrefix) }
    var footer by remember(tenant.id) { mutableStateOf(tenant.receiptFooter) }
    var hours by remember(tenant.id) { mutableStateOf(tenant.storeHours) }
    var publicCatalog by remember(tenant.id) { mutableStateOf(tenant.publicCatalogEnabled) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Store & Receipt Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Store Name") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Contact Phone") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Address") }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = city, onValueChange = { city = it }, label = { Text("City") }, modifier = Modifier.weight(1f))
                OutlinedTextField(value = pinCode, onValueChange = { pinCode = it }, label = { Text("PIN") }, modifier = Modifier.weight(0.7f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = gstin, onValueChange = { gstin = it }, label = { Text("GSTIN (Optional)") }, modifier = Modifier.weight(1.3f))
                OutlinedTextField(value = prefix, onValueChange = { prefix = it.take(4) }, label = { Text("Bill Prefix") }, modifier = Modifier.weight(0.7f))
            }
            OutlinedTextField(value = hours, onValueChange = { hours = it }, label = { Text("Store Hours") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = footer, onValueChange = { footer = it }, label = { Text("Receipt Footer Message") }, modifier = Modifier.fillMaxWidth())

            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = publicCatalog, onCheckedChange = { publicCatalog = it })
                Text("Enable Public Store Profile & Catalog for Customers")
            }

            Button(
                onClick = {
                    viewModel.updateStoreSettings(
                        tenant.copy(
                            name = name.trim(),
                            phone = phone.trim(),
                            address = address.trim(),
                            city = city.trim(),
                            pinCode = pinCode.trim(),
                            gstin = gstin.trim().uppercase(),
                            invoicePrefix = prefix.trim().uppercase().ifBlank { "KH" },
                            receiptFooter = footer.trim(),
                            storeHours = hours.trim(),
                            publicCatalogEnabled = publicCatalog
                        )
                    )
                    onBack()
                },
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text("Save Settings")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StaffManagementScreen(
    viewModel: KiranaViewModel,
    onBack: () -> Unit
) {
    val staff by viewModel.staffMembers.collectAsStateWithLifecycle()
    var showAddStaff by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Staff & RBAC Roles") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                }
            )
        }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { showAddStaff = true }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Text("Add Cashier / Store Staff")
            }

            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(staff, key = { it.membershipId }) { member ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(member.fullName, fontWeight = FontWeight.Bold)
                                Text(member.phone, style = MaterialTheme.typography.bodySmall)
                            }
                            StatusChip(
                                label = member.role.label,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddStaff) {
        var fullName by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var pin by remember { mutableStateOf("") }
        var role by remember { mutableStateOf(UserRole.CASHIER) }
        var error by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showAddStaff = false },
            title = { Text("Add Store Staff") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = fullName, onValueChange = { fullName = it }, label = { Text("Full Name") }, singleLine = true)
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("Mobile Number") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true
                    )
                    OutlinedTextField(value = pin, onValueChange = { pin = it }, label = { Text("Login PIN / Password") }, singleLine = true)
                    Text("Role", style = MaterialTheme.typography.labelMedium)
                    listOf(UserRole.CASHIER, UserRole.MANAGER, UserRole.INVENTORY_MANAGER).forEach { r ->
                        FilterChip(selected = role == r, onClick = { role = r }, label = { Text(r.label) })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.addStaffMember(fullName, phone, pin, role, { showAddStaff = false }, { error = it })
                }) { Text("Add Staff") }
            },
            dismissButton = {
                TextButton(onClick = { showAddStaff = false }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionScreen(
    viewModel: KiranaViewModel,
    tenantContext: TenantContext,
    onBack: () -> Unit
) {
    val plans by viewModel.subscriptionPlans.collectAsStateWithLifecycle()
    var annual by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("SaaS Subscription Plans") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Current Status: ${tenantContext.tenant.subscriptionStatus.label}", fontWeight = FontWeight.Bold)
                        Text("Billing Cycle", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = !annual, onClick = { annual = false }, label = { Text("Monthly") })
                        FilterChip(selected = annual, onClick = { annual = true }, label = { Text("Yearly (Save)") })
                    }
                }
            }

            items(plans, key = { it.id }) { plan ->
                val isCurrent = tenantContext.tenant.subscriptionPlanId == plan.id
                val price = if (annual) plan.yearlyPricePaise else plan.monthlyPricePaise
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(if (isCurrent) 2.dp else 1.dp, if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(plan.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (price == 0L) "Free" else "${PricingCalculator.formatInr(price)}/${if (annual) "yr" else "mo"}",
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text("Up to ${plan.maxStaff} staff • ${plan.maxProducts} SKUs", style = MaterialTheme.typography.bodySmall)
                        Text(plan.featuresCsv.replace(",", " • "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!isCurrent) {
                            Button(
                                onClick = { viewModel.changeSubscriptionPlan(plan.id, annual) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Switch to ${plan.name}")
                            }
                        } else {
                            StatusChip(
                                label = "Active Plan",
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SuperAdminScreen(
    viewModel: KiranaViewModel,
    onBack: () -> Unit
) {
    val allTenants by viewModel.allTenantsForSuperAdmin.collectAsStateWithLifecycle()
    val plans by viewModel.subscriptionPlans.collectAsStateWithLifecycle()
    val globalBills by viewModel.globalBillCount.collectAsStateWithLifecycle()
    val globalGmv by viewModel.globalGmvPaise.collectAsStateWithLifecycle()
    val auditLogs by viewModel.allAuditLogsForSuperAdmin.collectAsStateWithLifecycle()
    var editingPlan by remember { mutableStateOf<SubscriptionPlanEntity?>(null) }

    val activeSubs = allTenants.count { it.subscriptionStatus == SubscriptionStatus.ACTIVE }
    val trialCount = allTenants.count { it.subscriptionStatus == SubscriptionStatus.TRIAL }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Super Admin SaaS Console") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DashboardMetricCard(
                        title = "Total Stores",
                        value = allTenants.size.toString(),
                        subtitle = "$activeSubs paid • $trialCount trial",
                        icon = Icons.Default.Storefront,
                        modifier = Modifier.weight(1f)
                    )
                    DashboardMetricCard(
                        title = "Platform GMV",
                        value = PricingCalculator.formatInr(globalGmv),
                        subtitle = "$globalBills bills",
                        icon = Icons.Default.ReceiptLong,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                Text("Registered Kirana Tenants", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }

            items(allTenants, key = { it.id }) { tenant ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tenant.name, fontWeight = FontWeight.Bold)
                            Text("${tenant.city} • ${tenant.subscriptionStatus.label}", style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedButton(onClick = { viewModel.toggleTenantSuspension(tenant.id, !tenant.isSuspended) }) {
                            Text(if (tenant.isSuspended) "Activate" else "Suspend")
                        }
                    }
                }
            }

            item {
                Text("Configurable Subscription Plans", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }

            items(plans, key = { it.id }) { plan ->
                Card(
                    onClick = { editingPlan = plan },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(plan.name, fontWeight = FontWeight.Bold)
                            Text("Max ${plan.maxStaff} staff • ${plan.maxProducts} SKUs", style = MaterialTheme.typography.bodySmall)
                        }
                        Text(
                            "${PricingCalculator.formatInr(plan.monthlyPricePaise)}/mo",
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            item {
                Text("Platform Security & Audit Logs", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }

            items(auditLogs.take(15), key = { it.id }) { log ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                        Text("${log.action} • ${log.actorName}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Text(log.details, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    editingPlan?.let { plan ->
        var priceText by remember(plan.id) { mutableStateOf(PricingCalculator.paiseToRupeesString(plan.monthlyPricePaise)) }
        AlertDialog(
            onDismissRequest = { editingPlan = null },
            title = { Text("Edit ${plan.name} Monthly Price") },
            text = {
                OutlinedTextField(
                    value = priceText,
                    onValueChange = { priceText = it },
                    label = { Text("Monthly Price (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    val paise = PricingCalculator.rupeesStringToPaise(priceText) ?: plan.monthlyPricePaise
                    viewModel.updateSubscriptionPlanConfig(plan.copy(monthlyPricePaise = paise))
                    editingPlan = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingPlan = null }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerStorefrontScreen(
    viewModel: KiranaViewModel,
    onBack: () -> Unit
) {
    val publicTenants by viewModel.publicTenants.collectAsStateWithLifecycle()
    var selectedShopId by remember { mutableStateOf(publicTenants.firstOrNull()?.id) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Customer Storefront Preview") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "Participating Public Kirana Shops",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                publicTenants.forEach { shop ->
                    FilterChip(
                        selected = selectedShopId == shop.id,
                        onClick = { selectedShopId = shop.id },
                        label = { Text(shop.name) }
                    )
                }
            }
            val activeShop = publicTenants.firstOrNull { it.id == selectedShopId } ?: publicTenants.firstOrNull()
            if (activeShop != null) {
                val pubProducts by viewModel.observePublicProducts(activeShop.id).collectAsStateWithLifecycle(emptyList())
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                        Text(activeShop.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        Text("${activeShop.address}, ${activeShop.city} • ${activeShop.storeHours}", style = MaterialTheme.typography.bodySmall)
                        Text("Contact: ${activeShop.phone}", style = MaterialTheme.typography.bodySmall)
                    }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(pubProducts, key = { it.id }) { p ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(p.name, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        if (p.stockQuantity > java.math.BigDecimal.ZERO) "In Stock" else "Out of Stock",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (p.stockQuantity > java.math.BigDecimal.ZERO) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                    )
                                }
                                Text(
                                    "${PricingCalculator.formatInr(p.sellingPricePaise)} / ${p.rateUnit.shortLabel}",
                                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
