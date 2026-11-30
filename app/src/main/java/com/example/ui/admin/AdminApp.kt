package com.example.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CurrencyRupee
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.local.AuditLogEntity
import com.example.data.local.SubscriptionPlanEntity
import com.example.domain.PricingCalculator
import com.example.ui.components.AvatarInitials
import com.example.ui.components.DashboardMetricCard
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.HeroHeader
import com.example.ui.components.HeroStat
import com.example.ui.components.InfoRow
import com.example.ui.components.KCard
import com.example.ui.components.NoticeBanner
import com.example.ui.components.PasswordField
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusChip
import com.example.ui.components.subscriptionColors
import com.example.ui.theme.JetBrainsMono
import com.example.util.Formatters
import kotlinx.serialization.Serializable

sealed interface AdminRoute {
    @Serializable data object Overview : AdminRoute
    @Serializable data object Stores : AdminRoute
    @Serializable data object Plans : AdminRoute
    @Serializable data object Activity : AdminRoute
    @Serializable data object Account : AdminRoute
    @Serializable data class StoreDetail(val tenantId: String) : AdminRoute
}

private data class AdminNavItem(
    val route: AdminRoute,
    val label: String,
    val selected: ImageVector,
    val unselected: ImageVector
)

private val AdminTabs = listOf(
    AdminNavItem(AdminRoute.Overview, "Overview", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    AdminNavItem(AdminRoute.Stores, "Stores", Icons.Filled.Storefront, Icons.Outlined.Storefront),
    AdminNavItem(AdminRoute.Plans, "Plans", Icons.Filled.WorkspacePremium, Icons.Outlined.WorkspacePremium),
    AdminNavItem(AdminRoute.Activity, "Activity", Icons.Filled.History, Icons.Outlined.History),
    AdminNavItem(AdminRoute.Account, "Account", Icons.Filled.AccountCircle, Icons.Outlined.AccountCircle)
)

@Composable
fun AdminApp(viewModel: AdminViewModel) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) { viewModel.events.collect { snackbar.showSnackbar(it) } }

    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val dest = entry?.destination
    val onTab = AdminTabs.any { dest?.hasRoute(it.route::class) == true }

    fun go(route: AdminRoute) {
        nav.navigate(route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!wide && onTab) {
                    NavigationBar {
                        AdminTabs.forEach { item ->
                            val sel = dest?.hasRoute(item.route::class) == true
                            NavigationBarItem(
                                selected = sel,
                                onClick = { go(item.route) },
                                icon = { Icon(if (sel) item.selected else item.unselected, contentDescription = item.label) },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag("admin_nav_${item.label.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { padding ->
            Row(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                if (wide && onTab) {
                    NavigationRail(Modifier.fillMaxHeight()) {
                        AdminTabs.forEach { item ->
                            val sel = dest?.hasRoute(item.route::class) == true
                            NavigationRailItem(
                                selected = sel,
                                onClick = { go(item.route) },
                                icon = { Icon(if (sel) item.selected else item.unselected, contentDescription = item.label) },
                                label = { Text(item.label) }
                            )
                        }
                    }
                }
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                    NavHost(
                        navController = nav,
                        startDestination = AdminRoute.Overview,
                        modifier = Modifier.widthIn(max = 900.dp).fillMaxSize()
                    ) {
                        composable<AdminRoute.Overview> {
                            AdminOverviewScreen(
                                viewModel = viewModel,
                                onOpenStore = { nav.navigate(AdminRoute.StoreDetail(it)) },
                                onOpenStores = { go(AdminRoute.Stores) },
                                onOpenAccount = { go(AdminRoute.Account) }
                            )
                        }
                        composable<AdminRoute.Stores> {
                            AdminStoresScreen(viewModel, onOpenStore = { nav.navigate(AdminRoute.StoreDetail(it)) })
                        }
                        composable<AdminRoute.Plans> { AdminPlansScreen(viewModel) }
                        composable<AdminRoute.Activity> { AdminActivityScreen(viewModel) }
                        composable<AdminRoute.Account> { AdminAccountScreen(viewModel) }
                        composable<AdminRoute.StoreDetail> { e ->
                            AdminStoreDetailScreen(
                                viewModel = viewModel,
                                tenantId = e.toRoute<AdminRoute.StoreDetail>().tenantId,
                                onBack = { nav.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Overview

@Composable
private fun AdminOverviewScreen(
    viewModel: AdminViewModel,
    onOpenStore: (String) -> Unit,
    onOpenStores: () -> Unit,
    onOpenAccount: () -> Unit
) {
    val admin by viewModel.admin.collectAsStateWithLifecycle()
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    val stores by viewModel.stores.collectAsStateWithLifecycle()
    val requests by viewModel.pendingRequests.collectAsStateWithLifecycle()
    val defaultPwd by viewModel.usesDefaultPassword.collectAsStateWithLifecycle()
    val cloudStatus by viewModel.cloudStatus.collectAsStateWithLifecycle()
    val storeNames = remember(stores) { stores.associate { it.tenant.id to it.tenant.name } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            HeroHeader(
                title = "Platform Console",
                subtitle = "Hello, ${admin?.fullName ?: "Admin"}",
                trailing = { com.example.ui.components.CloudStatusPill(cloudStatus, onDark = true) }
            ) {
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth()) {
                    HeroStat("Monthly recurring revenue", PricingCalculator.formatInr(summary.mrrPaise), Modifier.weight(1f))
                    HeroStat("Paying stores", "${summary.payingStores} / ${summary.totalStores}", Modifier.weight(0.8f))
                }
            }
        }

        if (defaultPwd) {
            item {
                NoticeBanner(
                    icon = Icons.Default.Warning,
                    title = "Change the default admin password",
                    message = "You are still using the first-run password. Anyone who knows it can control every store.",
                    container = MaterialTheme.colorScheme.errorContainer,
                    content = MaterialTheme.colorScheme.onErrorContainer,
                    actionLabel = "Change",
                    onAction = onOpenAccount
                )
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DashboardMetricCard("Total stores", summary.totalStores.toString(), "+${summary.newThisMonth} this month", Icons.Default.Storefront, modifier = Modifier.weight(1f))
                DashboardMetricCard("On free trial", summary.trialStores.toString(), "Convert to paid", Icons.Default.WorkspacePremium, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DashboardMetricCard("Expiring ≤ 7 days", summary.expiringSoon.toString(), "Follow up for renewal", Icons.Default.EventBusy, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.weight(1f))
                DashboardMetricCard("Expired / suspended", "${summary.expiredStores} / ${summary.suspendedStores}", "Billing blocked", Icons.Default.Warning, tint = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
            }
        }
        item {
            DashboardMetricCard(
                "Sales processed across all stores",
                PricingCalculator.formatInr(summary.gmvPaise),
                "${summary.totalBills} completed bills",
                Icons.Default.CurrencyRupee
            )
        }

        item {
            SectionHeader(
                "Plan requests",
                subtitle = if (requests.isEmpty()) "No pending requests" else "${requests.size} waiting for approval"
            )
        }
        items(requests, key = { it.id }) { req ->
            PlanRequestCard(
                request = req,
                storeName = storeNames[req.tenantId] ?: "Unknown store",
                onApprove = { viewModel.approveRequest(req) },
                onReject = { viewModel.rejectRequest(req) }
            )
        }

        val attention = stores.filter {
            it.tenant.isSuspended || it.daysRemaining in 0..7
        }.sortedBy { it.daysRemaining }.take(5)
        if (attention.isNotEmpty()) {
            item { SectionHeader("Needs attention", actionLabel = "All stores", onAction = onOpenStores) }
            items(attention, key = { "att_" + it.tenant.id }) { row -> AdminStoreCard(row) { onOpenStore(row.tenant.id) } }
        }

        val top = stores.filter { (it.stats?.gmvPaise ?: 0) > 0 }.sortedByDescending { it.stats?.gmvPaise ?: 0 }.take(5)
        if (top.isNotEmpty()) {
            item { SectionHeader("Top stores by sales") }
            items(top, key = { "top_" + it.tenant.id }) { row -> AdminStoreCard(row) { onOpenStore(row.tenant.id) } }
        }

        if (stores.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Storefront,
                    title = "No stores yet",
                    description = "Shopkeepers who register appear here. You can also onboard a store yourself from the Stores tab.",
                    actionLabel = "Go to Stores",
                    onAction = onOpenStores
                )
            }
        }
    }
}

@Composable
private fun PlanRequestCard(
    request: AuditLogEntity,
    storeName: String,
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    KCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(storeName, fontWeight = FontWeight.Bold)
                Text(request.details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    "By ${request.actorName} • ${Formatters.relative(request.createdAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onReject, modifier = Modifier.weight(1f)) { Text("Reject") }
            Button(onClick = onApprove, modifier = Modifier.weight(1f).testTag("approve_request")) { Text("Approve") }
        }
        Text(
            "Approve only after you have received the payment.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun AdminStoreCard(row: AdminStoreRow, onClick: () -> Unit) {
    val (bg, fg) = subscriptionColors(row.effectiveStatus, row.tenant.isSuspended)
    KCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AvatarInitials(row.tenant.name)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(row.tenant.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(
                    listOf(row.tenant.ownerName, row.tenant.city).filter { it.isNotBlank() }.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Text(
                    "${row.planName} • " + when {
                        row.tenant.isSuspended -> "Suspended"
                        row.daysRemaining > 0 -> "${row.daysRemaining} days left"
                        else -> "Period ended"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StatusChip(if (row.tenant.isSuspended) "Suspended" else row.effectiveStatus.label, bg, fg)
                Text(
                    PricingCalculator.formatInr(row.stats?.gmvPaise ?: 0L),
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Plans

@Composable
private fun AdminPlansScreen(viewModel: AdminViewModel) {
    val plans by viewModel.plans.collectAsStateWithLifecycle()
    val stores by viewModel.stores.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<SubscriptionPlanEntity?>(null) }
    val counts = remember(stores) { stores.groupingBy { it.tenant.subscriptionPlanId }.eachCount() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Subscription plans", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "Prices and limits apply to every store on the plan. Limits are enforced when staff or products are added.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        items(plans, key = { it.id }) { plan ->
            KCard(onClick = { editing = plan }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(plan.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("${counts[plan.id] ?: 0} stores on this plan", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!plan.isActive) {
                        StatusChip("Hidden", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                HorizontalDivider()
                InfoRow("Monthly", if (plan.monthlyPricePaise == 0L) "Free" else PricingCalculator.formatInr(plan.monthlyPricePaise), mono = true)
                InfoRow("Yearly", if (plan.yearlyPricePaise == 0L) "Free" else PricingCalculator.formatInr(plan.yearlyPricePaise), mono = true)
                InfoRow("Team members", plan.maxStaff.toString())
                InfoRow("Products", plan.maxProducts.toString())
                Text(plan.featuresCsv.replace(",", " • "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Tap to edit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }

    editing?.let { plan -> PlanEditorDialog(plan, viewModel) { editing = null } }
}

@Composable
private fun PlanEditorDialog(plan: SubscriptionPlanEntity, viewModel: AdminViewModel, onDismiss: () -> Unit) {
    var name by remember(plan.id) { mutableStateOf(plan.name) }
    var monthly by remember(plan.id) { mutableStateOf(PricingCalculator.paiseToRupeesString(plan.monthlyPricePaise)) }
    var yearly by remember(plan.id) { mutableStateOf(PricingCalculator.paiseToRupeesString(plan.yearlyPricePaise)) }
    var staff by remember(plan.id) { mutableStateOf(plan.maxStaff.toString()) }
    var products by remember(plan.id) { mutableStateOf(plan.maxProducts.toString()) }
    var features by remember(plan.id) { mutableStateOf(plan.featuresCsv) }
    var active by remember(plan.id) { mutableStateOf(plan.isActive) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit ${plan.name}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                OutlinedTextField(name, { name = it }, label = { Text("Plan name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(monthly, { monthly = it }, label = { Text("₹ / month") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(yearly, { yearly = it }, label = { Text("₹ / year") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(staff, { staff = it.filter(Char::isDigit) }, label = { Text("Max staff") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                    OutlinedTextField(products, { products = it.filter(Char::isDigit) }, label = { Text("Max products") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                }
                OutlinedTextField(features, { features = it }, label = { Text("Features (comma separated)") }, modifier = Modifier.fillMaxWidth())
                if (plan.code != "TRIAL") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = active, onCheckedChange = { active = it })
                        Text("Offer this plan to stores")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val m = PricingCalculator.rupeesStringToPaise(monthly)
                val y = PricingCalculator.rupeesStringToPaise(yearly)
                if (m == null || y == null) {
                    error = "Enter valid prices"
                    return@Button
                }
                viewModel.savePlan(
                    plan.copy(
                        name = name.trim(),
                        monthlyPricePaise = m,
                        yearlyPricePaise = y,
                        maxStaff = staff.toIntOrNull() ?: 0,
                        maxProducts = products.toIntOrNull() ?: 0,
                        featuresCsv = features.split(",").map { it.trim() }.filter { it.isNotEmpty() }.joinToString(","),
                        isActive = active
                    ),
                    onDone = onDismiss,
                    onError = { error = it }
                )
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

// ---------------------------------------------------------------- Activity

@Composable
private fun AdminActivityScreen(viewModel: AdminViewModel) {
    val logs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val stores by viewModel.stores.collectAsStateWithLifecycle()
    val names = remember(stores) { stores.associate { it.tenant.id to it.tenant.name } }
    var query by remember { mutableStateOf("") }
    var adminOnly by remember { mutableStateOf(false) }
    val filtered = remember(logs, query, adminOnly) {
        logs.filter { log ->
            (!adminOnly || log.action.startsWith("ADMIN_") || log.action.startsWith("TENANT_")) &&
                (query.isBlank() || listOf(log.action, log.details, log.actorName, names[log.tenantId].orEmpty())
                    .any { it.contains(query.trim(), ignoreCase = true) })
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Text("Activity log", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("Latest 150 security and business events across the platform", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                placeholder = { Text("Search store, person or action") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = adminOnly, onCheckedChange = { adminOnly = it })
                Text("Only admin actions", style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (filtered.isEmpty()) {
            item { EmptyStateCard(Icons.Default.History, "Nothing to show", "No events match this filter.") }
        }
        items(filtered, key = { it.id }) { log ->
            KCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(Formatters.actionLabel(log.action), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(Formatters.relative(log.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(log.details, style = MaterialTheme.typography.bodySmall)
                Text(
                    "${log.actorName}${names[log.tenantId]?.let { " • $it" } ?: ""}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Account

@Composable
private fun AdminAccountScreen(viewModel: AdminViewModel) {
    val admin by viewModel.admin.collectAsStateWithLifecycle()
    val defaultPwd by viewModel.usesDefaultPassword.collectAsStateWithLifecycle()
    var showPassword by remember { mutableStateOf(false) }
    var showProfile by remember { mutableStateOf(false) }
    val dark by viewModel.darkTheme.collectAsStateWithLifecycle()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Account", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        KCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AvatarInitials(admin?.fullName ?: "Admin", size = 52)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(admin?.fullName ?: "", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(admin?.phone ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!admin?.email.isNullOrBlank()) {
                        Text(admin?.email ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                StatusChip("Platform Admin", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)
            }
        }
        if (defaultPwd) {
            NoticeBanner(
                icon = Icons.Default.Warning,
                title = "Default password in use",
                message = "Set your own password now.",
                container = MaterialTheme.colorScheme.errorContainer,
                content = MaterialTheme.colorScheme.onErrorContainer
            )
        }
        com.example.ui.components.SettingsRow(Icons.Default.Person, "Edit profile", "Name and email", onClick = { showProfile = true })
        com.example.ui.components.SettingsRow(Icons.Default.Key, "Change password", "Use at least 6 characters", onClick = { showPassword = true })
        KCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.DarkMode, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                Text("Dark theme", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Switch(checked = dark, onCheckedChange = { viewModel.setDarkTheme(it) })
            }
        }
        OutlinedButton(onClick = { viewModel.logout() }, modifier = Modifier.fillMaxWidth().height(48.dp).testTag("admin_logout")) {
            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Sign out")
        }
    }

    if (showPassword) {
        ChangePasswordDialog(
            onSubmit = { cur, new, onErr -> viewModel.changePassword(cur, new, { showPassword = false }, onErr) },
            onDismiss = { showPassword = false }
        )
    }
    if (showProfile) {
        var name by remember { mutableStateOf(admin?.fullName ?: "") }
        var email by remember { mutableStateOf(admin?.email ?: "") }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showProfile = false },
            title = { Text("Edit profile") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    OutlinedTextField(name, { name = it }, label = { Text("Full name") }, singleLine = true)
                    OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                }
            },
            confirmButton = { Button(onClick = { viewModel.updateProfile(name, email, { showProfile = false }, { error = it }) }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { showProfile = false }) { Text("Cancel") } }
        )
    }
}

/** Shared by the admin console and the store owner's settings. */
@Composable
fun ChangePasswordDialog(
    onSubmit: (current: String, new: String, onError: (String) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var current by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Change password") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                PasswordField(current, { current = it }, "Current password")
                PasswordField(new, { new = it }, "New password (min 6)")
                PasswordField(confirm, { confirm = it }, "Confirm new password")
            }
        },
        confirmButton = {
            Button(
                enabled = current.isNotBlank() && new.isNotBlank(),
                onClick = {
                    if (new != confirm) {
                        error = "New passwords do not match"
                    } else {
                        error = null
                        onSubmit(current, new) { error = it }
                    }
                }
            ) { Text("Update") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
