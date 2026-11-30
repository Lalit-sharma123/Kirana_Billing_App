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
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.People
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
import androidx.compose.material3.HorizontalDivider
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
import com.example.data.local.StaffMemberSummary
import com.example.data.repository.TenantContext
import com.example.domain.Permission
import com.example.domain.PricingCalculator
import com.example.domain.SubscriptionRules
import com.example.domain.SubscriptionStatus
import com.example.domain.UserRole
import com.example.ui.KiranaViewModel
import com.example.ui.admin.ChangePasswordDialog
import com.example.ui.components.AvatarInitials
import com.example.ui.components.ConfirmDialog
import com.example.ui.components.InfoRow
import com.example.ui.components.KCard
import com.example.ui.components.NoticeBanner
import com.example.ui.components.PasswordField
import com.example.ui.components.SectionHeader
import com.example.ui.components.SettingsRow
import com.example.ui.components.StatusChip
import com.example.ui.components.UsageMeter
import com.example.ui.components.subscriptionColors
import com.example.ui.theme.JetBrainsMono
import com.example.util.Formatters

@Composable
fun MoreHubScreen(
    viewModel: KiranaViewModel,
    tenantContext: TenantContext,
    onOpenCustomers: () -> Unit,
    onOpenBills: () -> Unit,
    onOpenReports: () -> Unit,
    onOpenStoreSettings: () -> Unit,
    onOpenStaff: () -> Unit,
    onOpenSubscriptions: () -> Unit,
    onOpenCustomerPortal: () -> Unit
) {
    val session by viewModel.sessionState.collectAsStateWithLifecycle()
    val stores by viewModel.userStores.collectAsStateWithLifecycle()
    val plans by viewModel.subscriptionPlans.collectAsStateWithLifecycle()
    var showPassword by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }
    var showMoveToCloud by remember { mutableStateOf(false) }
    val cloud by viewModel.cloudState.collectAsStateWithLifecycle()
    val tenant = tenantContext.tenant
    val status = SubscriptionRules.effectiveStatus(tenant)
    val (chipBg, chipFg) = subscriptionColors(status)
    val planName = plans.firstOrNull { it.id == tenant.subscriptionPlanId }?.name ?: "Plan"

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            KCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AvatarInitials(tenant.name, size = 52)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(tenant.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("${tenantContext.user.fullName} • ${tenantContext.role.label}", style = MaterialTheme.typography.bodyMedium)
                        val place = listOf(tenant.address, tenant.city).filter { it.isNotBlank() }.joinToString(", ")
                        if (place.isNotBlank()) {
                            Text(place, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(planName, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    StatusChip(status.label, chipBg, chipFg)
                }
                val days = SubscriptionRules.daysRemaining(tenant)
                Text(
                    if (days > 0) "Renews or ends on ${Formatters.date(tenant.currentPeriodEndsAt)} ($days days)" else "Period ended ${Formatters.date(tenant.currentPeriodEndsAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (stores.size > 1) {
            item {
                SectionHeader("Your stores", subtitle = "Each store's data is kept separate")
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    stores.forEach { store ->
                        FilterChip(
                            selected = store.id == tenant.id,
                            onClick = { viewModel.switchActiveStore(store.id) },
                            label = { Text(store.name) },
                            modifier = Modifier.testTag("switch_store_${store.invoicePrefix}")
                        )
                    }
                }
            }
        }

        item { SectionHeader("Business") }
        item { SettingsRow(Icons.Default.People, "Customers & Khata", "Credit balances, collections and reminders", onClick = onOpenCustomers, modifier = Modifier.testTag("menu_customers")) }
        item { SettingsRow(Icons.AutoMirrored.Filled.ReceiptLong, "Bill history", "Search bills, share receipts, sync offline bills", onClick = onOpenBills, modifier = Modifier.testTag("menu_bills")) }
        if (tenantContext.hasPermission(Permission.VIEW_REPORTS)) {
            item { SettingsRow(Icons.AutoMirrored.Filled.TrendingUp, "Sales reports", "Trends, payment mix, top products, CSV export", onClick = onOpenReports, modifier = Modifier.testTag("menu_reports")) }
        }
        item { SettingsRow(Icons.Default.Storefront, "Customer storefront", "Preview your public catalog and receipt lookup", onClick = onOpenCustomerPortal, modifier = Modifier.testTag("menu_customer_portal")) }

        if (tenantContext.hasPermission(Permission.MANAGE_STORE_SETTINGS) ||
            tenantContext.hasPermission(Permission.MANAGE_STAFF) ||
            tenantContext.hasPermission(Permission.MANAGE_SUBSCRIPTION)
        ) {
            item { SectionHeader("Store administration") }
        }
        if (tenantContext.hasPermission(Permission.MANAGE_STORE_SETTINGS)) {
            item { SettingsRow(Icons.Default.Settings, "Store profile & receipts", "GSTIN, bill prefix, receipt footer, hours", onClick = onOpenStoreSettings, modifier = Modifier.testTag("menu_settings")) }
        }
        if (tenantContext.hasPermission(Permission.MANAGE_STAFF)) {
            item { SettingsRow(Icons.Default.Group, "Staff & roles", "Add cashiers and managers, change access", onClick = onOpenStaff, modifier = Modifier.testTag("menu_staff")) }
        }
        if (tenantContext.hasPermission(Permission.MANAGE_SUBSCRIPTION)) {
            item {
                SettingsRow(
                    Icons.Default.WorkspacePremium,
                    "Subscription & plan",
                    "Usage, limits and upgrades",
                    badge = if (status == SubscriptionStatus.EXPIRED || status == SubscriptionStatus.GRACE_PERIOD) "Renew" else null,
                    onClick = onOpenSubscriptions,
                    modifier = Modifier.testTag("menu_subscription")
                )
            }
        }

        if (cloud.available) {
            item { SectionHeader("Cloud sync") }
            item {
                KCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Sync, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if (cloud.storeOnCloud) "Real-time sync is on" else "This store is only on this phone", fontWeight = FontWeight.SemiBold)
                            Text(
                                if (cloud.storeOnCloud) "Bills, stock, customers and staff update live on every phone of this store."
                                else "Move it to the cloud to bill from several phones and keep a backup.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        com.example.ui.components.CloudStatusPill(cloud.status)
                    }
                    if (!cloud.storeOnCloud && tenantContext.role == UserRole.OWNER) {
                        Button(onClick = { showMoveToCloud = true }, modifier = Modifier.fillMaxWidth().testTag("move_to_cloud_button")) {
                            Text("Move store to cloud")
                        }
                    }
                }
            }
        }

        item { SectionHeader("App") }
        item { SettingsRow(Icons.Default.Key, "Change password", "Your login for all stores", onClick = { showPassword = true }) }
        item {
            KCard {
                ToggleRow(Icons.Default.Sync, "Offline billing mode", "Save bills on this phone and sync later", session.isOfflineMode) { viewModel.toggleOfflineMode(it) }
                HorizontalDivider()
                ToggleRow(Icons.Default.DarkMode, "Dark theme", null, session.darkTheme) { viewModel.toggleDarkTheme(it) }
            }
        }

        item {
            OutlinedButton(
                onClick = { confirmLogout = true },
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("logout_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Sign out")
            }
        }
    }

    if (showPassword) {
        ChangePasswordDialog(
            onSubmit = { cur, new, onErr -> viewModel.changeOwnPassword(cur, new, { showPassword = false }, onErr) },
            onDismiss = { showPassword = false }
        )
    }
    if (showMoveToCloud) {
        var pwd by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!busy) showMoveToCloud = false },
            title = { Text("Move ${tenant.name} to the cloud?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    Text("• All products, customers, khata and bills are uploaded and kept in sync.", style = MaterialTheme.typography.bodySmall)
                    Text("• You can sign in on any phone with your mobile number and password.", style = MaterialTheme.typography.bodySmall)
                    Text("• Staff need a cloud PIN: open Staff & roles and set one for each person.", style = MaterialTheme.typography.bodySmall)
                    Text("• Your plan restarts as a 14-day trial; request your plan and the KiranaHub team approves it.", style = MaterialTheme.typography.bodySmall)
                    PasswordField(pwd, { pwd = it }, "Your password")
                }
            },
            confirmButton = {
                Button(enabled = !busy && pwd.isNotBlank(), onClick = {
                    busy = true
                    viewModel.moveStoreToCloud(pwd, { busy = false; showMoveToCloud = false }, { error = it; busy = false })
                }) { Text(if (busy) "Moving…" else "Move to cloud") }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { showMoveToCloud = false }) { Text("Cancel") } }
        )
    }

    if (confirmLogout) {
        ConfirmDialog(
            title = "Sign out?",
            message = "Any items in the current bill will be cleared.",
            confirmLabel = "Sign out",
            onConfirm = { viewModel.logout() },
            onDismiss = { confirmLogout = false }
        )
    }
}

@Composable
private fun ToggleRow(icon: ImageVector, title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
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
    var state by remember(tenant.id) { mutableStateOf(tenant.state) }
    var pinCode by remember(tenant.id) { mutableStateOf(tenant.pinCode) }
    var gstin by remember(tenant.id) { mutableStateOf(tenant.gstin) }
    var prefix by remember(tenant.id) { mutableStateOf(tenant.invoicePrefix) }
    var footer by remember(tenant.id) { mutableStateOf(tenant.receiptFooter) }
    var hours by remember(tenant.id) { mutableStateOf(tenant.storeHours) }
    var upiId by remember(tenant.id) { mutableStateOf(tenant.upiId) }
    var publicCatalog by remember(tenant.id) { mutableStateOf(tenant.publicCatalogEnabled) }
    var error by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Store profile & receipts") },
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
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            SectionHeader("Store details")
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Store name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it.filter(Char::isDigit).take(10) },
                label = { Text("Contact phone (printed on receipts)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Address") }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = city, onValueChange = { city = it }, label = { Text("City") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = state, onValueChange = { state = it }, label = { Text("State") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = pinCode,
                    onValueChange = { pinCode = it.filter(Char::isDigit).take(6) },
                    label = { Text("PIN code") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(0.8f)
                )
                OutlinedTextField(value = hours, onValueChange = { hours = it }, label = { Text("Store hours") }, singleLine = true, modifier = Modifier.weight(1.2f))
            }

            SectionHeader("UPI payments", subtitle = "Customers scan a QR with the exact bill amount at checkout")
            OutlinedTextField(
                value = upiId,
                onValueChange = { upiId = it.trim() },
                label = { Text("Store UPI ID (e.g. sharmakirana@okaxis)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                supportingText = { Text("Find it in your GPay / PhonePe / Paytm / BHIM app profile") },
                modifier = Modifier.fillMaxWidth().testTag("settings_upi_input")
            )

            SectionHeader("Billing & receipts")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = gstin,
                    onValueChange = { gstin = it.uppercase().filter(Char::isLetterOrDigit).take(15) },
                    label = { Text("GSTIN (optional)") },
                    singleLine = true,
                    modifier = Modifier.weight(1.3f)
                )
                OutlinedTextField(
                    value = prefix,
                    onValueChange = { prefix = it.uppercase().filter(Char::isLetterOrDigit).take(4) },
                    label = { Text("Bill prefix") },
                    singleLine = true,
                    modifier = Modifier.weight(0.7f)
                )
            }
            OutlinedTextField(value = footer, onValueChange = { footer = it.take(160) }, label = { Text("Receipt footer message") }, modifier = Modifier.fillMaxWidth())

            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = publicCatalog, onCheckedChange = { publicCatalog = it })
                Text("Show my store and price list to customers")
            }

            Button(
                onClick = {
                    error = when {
                        name.isBlank() -> "Store name is required"
                        gstin.isNotEmpty() && gstin.length != 15 -> "GSTIN must be 15 characters"
                        pinCode.isNotEmpty() && pinCode.length != 6 -> "PIN code must be 6 digits"
                        upiId.isNotEmpty() && !com.example.util.UpiPayment.isValidVpa(upiId) -> "Enter a valid UPI ID, e.g. yourname@okaxis"
                        else -> null
                    }
                    if (error == null) {
                        viewModel.updateStoreSettings(
                            tenant.copy(
                                name = name.trim(),
                                phone = phone.trim(),
                                address = address.trim(),
                                city = city.trim(),
                                state = state.trim(),
                                pinCode = pinCode.trim(),
                                gstin = gstin.trim(),
                                invoicePrefix = prefix.trim().ifBlank { "KH" },
                                receiptFooter = footer.trim(),
                                storeHours = hours.trim(),
                                upiId = upiId.trim(),
                                publicCatalogEnabled = publicCatalog
                            )
                        )
                        onBack()
                    }
                },
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text("Save settings")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StaffManagementScreen(
    viewModel: KiranaViewModel,
    tenantContext: TenantContext,
    onBack: () -> Unit
) {
    val staff by viewModel.staffMembers.collectAsStateWithLifecycle()
    val plans by viewModel.subscriptionPlans.collectAsStateWithLifecycle()
    val plan = plans.firstOrNull { it.id == tenantContext.tenant.subscriptionPlanId }
    var showAddStaff by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<StaffMemberSummary?>(null) }
    val activeCount = staff.count { it.isActive }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Staff & roles") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (plan != null) {
                item { KCard { UsageMeter("Team members on ${plan.name}", activeCount, plan.maxStaff) } }
            }
            item {
                Button(
                    onClick = { showAddStaff = true },
                    enabled = plan == null || activeCount < plan.maxStaff,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("add_staff_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (plan != null && activeCount >= plan.maxStaff) "Staff limit reached. Upgrade plan" else "Add staff member")
                }
            }
            item {
                KCard {
                    Text("What each role can do", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("Cashier: billing, products list, customers", style = MaterialTheme.typography.bodySmall)
                    Text("Manager: everything except staff, settings and subscription", style = MaterialTheme.typography.bodySmall)
                    Text("Inventory Manager: products, stock, purchase prices, reports", style = MaterialTheme.typography.bodySmall)
                }
            }
            items(staff, key = { it.membershipId }) { member ->
                val isSelf = member.userId == tenantContext.user.id
                val editable = !isSelf && member.role != UserRole.OWNER
                KCard(onClick = if (editable) ({ editing = member }) else null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AvatarInitials(
                            member.fullName,
                            container = if (member.isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(member.fullName + if (isSelf) " (you)" else "", fontWeight = FontWeight.Bold)
                            Text(member.phone, style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            StatusChip(member.role.label, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                            if (!member.isActive) {
                                StatusChip("Deactivated", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                            }
                        }
                    }
                    if (editable) {
                        Text("Tap to change role or access", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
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
            title = { Text("Add staff member") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = fullName, onValueChange = { fullName = it }, label = { Text("Full name") }, singleLine = true)
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it.filter(Char::isDigit).take(10) },
                        label = { Text("Mobile number (their login)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true
                    )
                    PasswordField(pin, { pin = it }, "Login PIN / password (min 4)", numeric = false)
                    Text("Role", style = MaterialTheme.typography.labelMedium)
                    listOf(UserRole.CASHIER, UserRole.MANAGER, UserRole.INVENTORY_MANAGER).forEach { r ->
                        FilterChip(selected = role == r, onClick = { role = r }, label = { Text(r.label) }, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.addStaffMember(fullName, phone, pin, role, { showAddStaff = false }, { error = it })
                }) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddStaff = false }) { Text("Cancel") }
            }
        )
    }

    editing?.let { member ->
        var role by remember(member.membershipId) { mutableStateOf(member.role) }
        var active by remember(member.membershipId) { mutableStateOf(member.isActive) }
        var cloudPin by remember(member.membershipId) { mutableStateOf("") }
        var cloudMsg by remember(member.membershipId) { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(member.fullName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Role", style = MaterialTheme.typography.labelMedium)
                    listOf(UserRole.CASHIER, UserRole.MANAGER, UserRole.INVENTORY_MANAGER).forEach { r ->
                        FilterChip(selected = role == r, onClick = { role = r }, label = { Text(r.label) }, modifier = Modifier.fillMaxWidth())
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Can sign in", modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        Switch(checked = active, onCheckedChange = { active = it })
                    }
                    if (!active) {
                        Text("They will be signed out and cannot use this store.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    if (tenantContext.tenant.cloudEnabled) {
                        HorizontalDivider()
                        Text("Cloud login", style = MaterialTheme.typography.labelMedium)
                        Text("Set a PIN so ${member.fullName} can sign in on any phone. Needed once after moving the store to the cloud.", style = MaterialTheme.typography.bodySmall)
                        cloudMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                        PasswordField(cloudPin, { cloudPin = it }, "Login PIN (min 4)", numeric = true)
                        OutlinedButton(enabled = cloudPin.length >= 4, onClick = {
                            viewModel.enableStaffOnCloud(member.membershipId, cloudPin, { cloudMsg = "Cloud login ready"; cloudPin = "" }, { cloudMsg = it })
                        }) { Text("Set cloud PIN") }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateStaffRole(member.membershipId, role, active)
                    editing = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } }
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
    val pending by viewModel.pendingPlanRequests.collectAsStateWithLifecycle()
    val products by viewModel.activeProducts.collectAsStateWithLifecycle()
    val staff by viewModel.staffMembers.collectAsStateWithLifecycle()
    var annual by remember { mutableStateOf(false) }
    var confirmPlan by remember { mutableStateOf<com.example.data.local.SubscriptionPlanEntity?>(null) }
    val tenant = tenantContext.tenant
    val status = SubscriptionRules.effectiveStatus(tenant)
    val (chipBg, chipFg) = subscriptionColors(status)
    val current = plans.firstOrNull { it.id == tenant.subscriptionPlanId }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Subscription & plan") },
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
                KCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(current?.name ?: "Current plan", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(
                                "Period ends ${Formatters.date(tenant.currentPeriodEndsAt)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StatusChip(status.label, chipBg, chipFg)
                    }
                    if (current != null) {
                        HorizontalDivider()
                        UsageMeter("Products", products.size, current.maxProducts)
                        UsageMeter("Team members", staff.count { it.isActive }, current.maxStaff)
                    }
                }
            }

            if (pending.isNotEmpty()) {
                item {
                    NoticeBanner(
                        icon = Icons.Default.HourglassTop,
                        title = "Upgrade request pending",
                        message = pending.first().details + ". It activates as soon as the KiranaHub team confirms your payment.",
                        container = MaterialTheme.colorScheme.tertiaryContainer,
                        content = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Choose a plan", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    FilterChip(selected = !annual, onClick = { annual = false }, label = { Text("Monthly") })
                    Spacer(Modifier.width(6.dp))
                    FilterChip(selected = annual, onClick = { annual = true }, label = { Text("Yearly") })
                }
            }

            items(plans.filter { it.code != "TRIAL" }, key = { it.id }) { plan ->
                val isCurrent = tenant.subscriptionPlanId == plan.id
                val price = if (annual) plan.yearlyPricePaise else plan.monthlyPricePaise
                val saving = plan.monthlyPricePaise * 12 - plan.yearlyPricePaise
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
                                text = "${PricingCalculator.formatInr(price)}/${if (annual) "yr" else "mo"}",
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (annual && saving > 0) {
                            Text("Save ${PricingCalculator.formatInr(saving)} a year", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                        }
                        Text("Up to ${plan.maxStaff} team members • ${plan.maxProducts} products", style = MaterialTheme.typography.bodySmall)
                        plan.featuresCsv.split(",").filter { it.isNotBlank() }.forEach {
                            Text("✓ ${it.trim()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button(
                            onClick = { confirmPlan = plan },
                            enabled = pending.isEmpty(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (isCurrent) "Renew ${plan.name}" else "Request ${plan.name}")
                        }
                    }
                }
            }
        }
    }

    confirmPlan?.let { plan ->
        val price = if (annual) plan.yearlyPricePaise else plan.monthlyPricePaise
        ConfirmDialog(
            title = "Request ${plan.name}?",
            message = "We'll send your request for ${PricingCalculator.formatInr(price)} (${if (annual) "yearly" else "monthly"}) to the KiranaHub team. Your plan activates after payment is confirmed.",
            confirmLabel = "Send request",
            onConfirm = { viewModel.requestPlanChange(plan.id, annual) },
            onDismiss = { confirmPlan = null }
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
