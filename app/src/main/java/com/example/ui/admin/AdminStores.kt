package com.example.ui.admin

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import com.example.data.local.UserEntity
import com.example.domain.PricingCalculator
import com.example.domain.SubscriptionStatus
import com.example.ui.components.AvatarInitials
import com.example.ui.components.ConfirmDialog
import com.example.ui.components.DashboardMetricCard
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.InfoRow
import com.example.ui.components.KCard
import com.example.ui.components.PasswordField
import com.example.ui.components.SectionHeader
import com.example.ui.components.SettingsRow
import com.example.ui.components.StatusChip
import com.example.ui.components.subscriptionColors
import com.example.util.Formatters

private enum class StoreFilter(val label: String) {
    ALL("All"), PAYING("Paying"), TRIAL("Trial"), EXPIRING("Expiring soon"), EXPIRED("Expired"), SUSPENDED("Suspended")
}

@Composable
fun AdminStoresScreen(viewModel: AdminViewModel, onOpenStore: (String) -> Unit) {
    val stores by viewModel.stores.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(StoreFilter.ALL) }
    var showCreate by remember { mutableStateOf(false) }

    val filtered = remember(stores, query, filter) {
        stores.filter { row ->
            val t = row.tenant
            val matchesQuery = query.isBlank() || listOf(t.name, t.ownerName, t.phone, t.city)
                .any { it.contains(query.trim(), ignoreCase = true) }
            val matchesFilter = when (filter) {
                StoreFilter.ALL -> true
                StoreFilter.PAYING -> row.isPaying
                StoreFilter.TRIAL -> !t.isSuspended && row.effectiveStatus == SubscriptionStatus.TRIAL
                StoreFilter.EXPIRING -> !t.isSuspended && row.daysRemaining in 1..7
                StoreFilter.EXPIRED -> row.effectiveStatus == SubscriptionStatus.EXPIRED || row.effectiveStatus == SubscriptionStatus.CANCELLED
                StoreFilter.SUSPENDED -> t.isSuspended
            }
            matchesQuery && matchesFilter
        }
    }

    Scaffold(
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreate = true },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Onboard store") },
                modifier = Modifier.testTag("admin_onboard_store")
            )
        }
    ) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text("Stores", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("${stores.size} registered Kirana stores", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    placeholder = { Text("Search by store, owner, phone or city") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_store_search")
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StoreFilter.entries.forEach { f ->
                        FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) })
                    }
                }
            }
            if (filtered.isEmpty()) {
                item { EmptyStateCard(Icons.Default.Storefront, "No stores found", "Try another search or filter.") }
            }
            items(filtered, key = { it.tenant.id }) { row -> AdminStoreCard(row) { onOpenStore(row.tenant.id) } }
        }
    }

    if (showCreate) CreateStoreDialog(viewModel) { showCreate = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminStoreDetailScreen(viewModel: AdminViewModel, tenantId: String, onBack: () -> Unit) {
    val stores by viewModel.stores.collectAsStateWithLifecycle()
    val plans by viewModel.plans.collectAsStateWithLifecycle()
    val row = stores.firstOrNull { it.tenant.id == tenantId }
    val activity by remember(tenantId) { viewModel.observeStoreActivity(tenantId) }.collectAsStateWithLifecycle(emptyList())
    var owner by remember { mutableStateOf<UserEntity?>(null) }
    LaunchedEffect(tenantId) { owner = viewModel.getStoreOwner(tenantId) }

    var showAssign by remember { mutableStateOf(false) }
    var showExtend by remember { mutableStateOf(false) }
    var showReset by remember { mutableStateOf(false) }
    var confirmSuspend by remember { mutableStateOf(false) }
    var confirmCancel by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(row?.tenant?.name ?: "Store") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { inner ->
        if (row == null) {
            Box(Modifier.fillMaxSize().padding(inner).padding(16.dp)) {
                EmptyStateCard(Icons.Default.Storefront, "Store not found", "It may have been removed.")
            }
            return@Scaffold
        }
        val t = row.tenant
        val (bg, fg) = subscriptionColors(row.effectiveStatus, t.isSuspended)
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                KCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AvatarInitials(t.name, size = 52)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(t.businessType, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusChip(if (t.isSuspended) "Suspended" else row.effectiveStatus.label, bg, fg)
                    }
                    HorizontalDivider()
                    InfoRow("Plan", row.planName)
                    InfoRow("Period ends", Formatters.date(t.currentPeriodEndsAt) + if (row.daysRemaining > 0) " (${row.daysRemaining} d)" else "")
                    InfoRow("Registered", Formatters.date(t.createdAt))
                    InfoRow("Owner", t.ownerName)
                    InfoRow("Login phone", owner?.phone ?: t.phone, mono = true)
                    val address = listOf(t.address, t.city, t.state, t.pinCode).filter { it.isNotBlank() }.joinToString(", ")
                    if (address.isNotBlank()) InfoRow("Address", address)
                    if (t.gstin.isNotBlank()) InfoRow("GSTIN", t.gstin, mono = true)
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DashboardMetricCard("Sales", PricingCalculator.formatInr(row.stats?.gmvPaise ?: 0), "${row.stats?.billCount ?: 0} bills", Icons.Default.CheckCircle, modifier = Modifier.weight(1f))
                    DashboardMetricCard(
                        "Last bill",
                        row.stats?.lastBillAt?.let { Formatters.relative(it) } ?: "Never",
                        "${row.stats?.customerCount ?: 0} customers",
                        Icons.Default.EventRepeat,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            item {
                val plan = plans.firstOrNull { it.id == t.subscriptionPlanId }
                KCard {
                    Text("Plan usage", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    com.example.ui.components.UsageMeter("Products", row.stats?.productCount ?: 0, plan?.maxProducts ?: 0)
                    com.example.ui.components.UsageMeter("Team members", row.stats?.staffCount ?: 0, plan?.maxStaff ?: 0)
                }
            }

            item { SectionHeader("Manage") }
            item { SettingsRow(Icons.Default.SwapHoriz, "Change plan", "Assign a plan and billing period", onClick = { showAssign = true }) }
            item { SettingsRow(Icons.Default.EventRepeat, "Extend subscription", "Add days to the current period", onClick = { showExtend = true }) }
            item { SettingsRow(Icons.Default.Key, "Reset owner password", "When the shopkeeper forgets their login", onClick = { showReset = true }) }
            if ((owner?.phone ?: t.phone).isNotBlank()) {
                item {
                    val context = androidx.compose.ui.platform.LocalContext.current
                    SettingsRow(Icons.Default.Call, "Call owner", owner?.phone ?: t.phone, onClick = {
                        val intent = android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + (owner?.phone ?: t.phone)))
                        runCatching { context.startActivity(intent) }
                    })
                }
            }
            item {
                SettingsRow(
                    Icons.Default.Block,
                    if (t.isSuspended) "Re-activate store" else "Suspend store",
                    if (t.isSuspended) "Restore access for the owner and staff" else "Blocks the store from using the app",
                    tint = if (t.isSuspended) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    onClick = { confirmSuspend = true }
                )
            }
            if (row.effectiveStatus != SubscriptionStatus.CANCELLED) {
                item {
                    SettingsRow(Icons.Default.Block, "Cancel subscription", "Stops billing until a new plan is assigned",
                        tint = MaterialTheme.colorScheme.error, onClick = { confirmCancel = true })
                }
            }

            item { SectionHeader("Recent activity") }
            if (activity.isEmpty()) {
                item { Text("No activity recorded yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(activity.take(20), key = { it.id }) { log ->
                KCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(Formatters.actionLabel(log.action), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(Formatters.relative(log.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(log.details, style = MaterialTheme.typography.bodySmall)
                    Text(log.actorName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        if (showAssign) {
            AssignPlanDialog(
                plans = plans.filter { it.isActive },
                currentPlanId = t.subscriptionPlanId,
                onAssign = { planId, days -> viewModel.assignPlan(t.id, planId, days); showAssign = false },
                onDismiss = { showAssign = false }
            )
        }
        if (showExtend) {
            ExtendDialog(onExtend = { days -> viewModel.extendSubscription(t.id, days); showExtend = false }, onDismiss = { showExtend = false })
        }
        if (showReset) {
            ResetPasswordDialog(
                ownerName = owner?.fullName ?: t.ownerName,
                onReset = { pwd, onErr -> viewModel.resetOwnerPassword(t.id, pwd, { showReset = false }, onErr) },
                onDismiss = { showReset = false }
            )
        }
        if (confirmSuspend) {
            ConfirmDialog(
                title = if (t.isSuspended) "Re-activate ${t.name}?" else "Suspend ${t.name}?",
                message = if (t.isSuspended) "The owner and staff can use the store again." else "The owner and staff will be locked out until you re-activate the store. Their data is kept.",
                confirmLabel = if (t.isSuspended) "Re-activate" else "Suspend",
                destructive = !t.isSuspended,
                onConfirm = { viewModel.setSuspended(t.id, !t.isSuspended) },
                onDismiss = { confirmSuspend = false }
            )
        }
        if (confirmCancel) {
            ConfirmDialog(
                title = "Cancel subscription?",
                message = "${t.name} will not be able to create bills until you assign a plan again.",
                confirmLabel = "Cancel subscription",
                destructive = true,
                onConfirm = { viewModel.cancelSubscription(t.id) },
                onDismiss = { confirmCancel = false }
            )
        }
    }
}

@Composable
private fun AssignPlanDialog(
    plans: List<com.example.data.local.SubscriptionPlanEntity>,
    currentPlanId: String,
    onAssign: (String, Int) -> Unit,
    onDismiss: () -> Unit
) {
    var planId by remember { mutableStateOf(currentPlanId) }
    var days by remember { mutableStateOf("30") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Assign plan") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                plans.forEach { p ->
                    FilterChip(
                        selected = planId == p.id,
                        onClick = {
                            planId = p.id
                            if (p.code == "TRIAL") days = p.trialDays.toString()
                        },
                        label = { Text("${p.name} • ${if (p.monthlyPricePaise == 0L) "Free" else PricingCalculator.formatInr(p.monthlyPricePaise) + "/mo"}") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("30", "90", "365").forEach { d ->
                        FilterChip(selected = days == d, onClick = { days = d }, label = { Text("$d days") })
                    }
                }
                OutlinedTextField(days, { days = it.filter(Char::isDigit).take(4) }, label = { Text("Period (days)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Text("The new period starts today.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            Button(enabled = (days.toIntOrNull() ?: 0) > 0, onClick = { onAssign(planId, days.toInt()) }) { Text("Assign") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ExtendDialog(onExtend: (Int) -> Unit, onDismiss: () -> Unit) {
    var days by remember { mutableStateOf("30") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Extend subscription") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("7", "30", "365").forEach { d -> FilterChip(selected = days == d, onClick = { days = d }, label = { Text("+$d") }) }
                }
                OutlinedTextField(days, { days = it.filter(Char::isDigit).take(4) }, label = { Text("Days to add") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Text("Days are added to the current end date, or to today if it has already passed.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { Button(enabled = (days.toIntOrNull() ?: 0) > 0, onClick = { onExtend(days.toInt()) }) { Text("Extend") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ResetPasswordDialog(ownerName: String, onReset: (String, (String) -> Unit) -> Unit, onDismiss: () -> Unit) {
    var pwd by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reset password for $ownerName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                PasswordField(pwd, { pwd = it }, "New password (min 6)")
                Text("Share the new password with the owner directly. Ask them to change it after signing in.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { Button(onClick = { onReset(pwd) { error = it } }) { Text("Reset") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun CreateStoreDialog(viewModel: AdminViewModel, onDismiss: () -> Unit) {
    val plans by viewModel.plans.collectAsStateWithLifecycle()
    var ownerName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var storeName by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var state by remember { mutableStateOf("") }
    var planId by remember { mutableStateOf("plan_trial") }
    var days by remember { mutableStateOf("14") }
    var starter by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Onboard a new store") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                OutlinedTextField(storeName, { storeName = it }, label = { Text("Store name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(ownerName, { ownerName = it }, label = { Text("Owner name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(phone, { phone = it.filter(Char::isDigit).take(12) }, label = { Text("Owner mobile (login) *") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
                PasswordField(password, { password = it }, "Temporary password (min 6) *")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(city, { city = it }, label = { Text("City") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(state, { state = it }, label = { Text("State") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Text("Plan", style = MaterialTheme.typography.labelLarge)
                plans.filter { it.isActive }.forEach { p ->
                    FilterChip(
                        selected = planId == p.id,
                        onClick = {
                            planId = p.id
                            days = if (p.code == "TRIAL") p.trialDays.toString() else "30"
                        },
                        label = { Text(p.name) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(days, { days = it.filter(Char::isDigit).take(4) }, label = { Text("Period (days)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = starter, onCheckedChange = { starter = it })
                    Text("Add starter Kirana products", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                viewModel.createStore(
                    ownerName = ownerName,
                    ownerPhone = phone,
                    ownerPassword = password,
                    storeName = storeName,
                    city = city,
                    state = state,
                    planId = planId,
                    periodDays = days.toIntOrNull() ?: 0,
                    loadStarterCatalog = starter,
                    onDone = onDismiss,
                    onError = { error = it }
                )
            }) { Text("Create store") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
