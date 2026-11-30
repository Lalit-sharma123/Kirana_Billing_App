package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.PointOfSale
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.repository.TenantContext
import com.example.domain.Permission
import com.example.domain.SubscriptionRules
import com.example.domain.SubscriptionStatus
import com.example.ui.admin.AdminApp
import com.example.ui.admin.AdminViewModel
import com.example.ui.components.NoticeBanner
import com.example.ui.navigation.AppRoute
import com.example.ui.screens.AuthAndOnboardingScreen
import com.example.ui.screens.BillHistoryScreen
import com.example.ui.screens.BillReceiptScreen
import com.example.ui.screens.CustomerDetailScreen
import com.example.ui.screens.CustomerStorefrontScreen
import com.example.ui.screens.CustomersScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.InventoryScreen
import com.example.ui.screens.MoreHubScreen
import com.example.ui.screens.PosBillingScreen
import com.example.ui.screens.ProductsScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.StaffManagementScreen
import com.example.ui.screens.StoreSettingsScreen
import com.example.ui.screens.SubscriptionScreen

private data class TopLevelNavItem(
    val route: AppRoute,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
    val permission: Permission?
)

private val AllTopLevelDestinations = listOf(
    TopLevelNavItem(AppRoute.Home, "Home", Icons.Filled.Home, Icons.Outlined.Home, "nav_home", Permission.VIEW_REPORTS),
    TopLevelNavItem(AppRoute.Pos, "Billing", Icons.Filled.PointOfSale, Icons.Outlined.PointOfSale, "nav_pos", Permission.CREATE_BILL),
    TopLevelNavItem(AppRoute.Products, "Products", Icons.Filled.ShoppingBag, Icons.Outlined.ShoppingBag, "nav_products", Permission.VIEW_PRODUCTS),
    TopLevelNavItem(AppRoute.Inventory, "Stock", Icons.Filled.Inventory2, Icons.Outlined.Inventory2, "nav_inventory", Permission.ADJUST_INVENTORY),
    TopLevelNavItem(AppRoute.More, "More", Icons.Filled.Menu, Icons.Outlined.Menu, "nav_more", null)
)

@Composable
fun KiranaApp(viewModel: KiranaViewModel, adminViewModel: AdminViewModel) {
    val session by viewModel.sessionState.collectAsStateWithLifecycle()
    val tenantContext by viewModel.tenantContext.collectAsStateWithLifecycle()
    val adminUser by adminViewModel.admin.collectAsStateWithLifecycle()

    when {
        !session.isLoaded -> LoadingScreen()
        session.adminUserId != null -> if (adminUser == null) LoadingScreen() else AdminApp(adminViewModel)
        tenantContext != null -> {
            val ctx = tenantContext!!
            // Fresh navigation graph per store + role so start destination and tabs always match permissions
            key(ctx.tenant.id, ctx.role) { StoreApp(viewModel, ctx) }
        }
        session.activeUserId != null -> LoadingScreen()
        else -> AuthShell(viewModel)
    }
}

@Composable
private fun LoadingScreen() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("KiranaHub", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
        }
    }
}

@Composable
private fun AuthShell(viewModel: KiranaViewModel) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) { viewModel.events.collect { snackbar.showSnackbar(it) } }
    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, contentWindowInsets = WindowInsets.safeDrawing) { inner ->
        Box(Modifier.fillMaxSize().padding(inner).consumeWindowInsets(inner)) {
            AuthAndOnboardingScreen(viewModel = viewModel)
        }
    }
}

/** Shown instead of the store when the platform admin has suspended it. */
@Composable
private fun StoreSuspendedScreen(viewModel: KiranaViewModel, ctx: TenantContext) {
    val stores by viewModel.userStores.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 480.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.Default.Block, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(56.dp))
            Text("${ctx.tenant.name} is suspended", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(
                "The platform admin has paused access to this store. Your data is safe. Contact KiranaHub support to restore access.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            val others = stores.filter { it.id != ctx.tenant.id && !it.isSuspended }
            if (others.isNotEmpty()) {
                Text("Switch to another store", style = MaterialTheme.typography.labelLarge)
                others.forEach { s -> FilterChip(selected = false, onClick = { viewModel.switchActiveStore(s.id) }, label = { Text(s.name) }) }
            }
            OutlinedButton(onClick = { viewModel.logout() }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                Text("  Sign out")
            }
        }
    }
}

@Composable
private fun SubscriptionBanner(ctx: TenantContext, onRenew: (() -> Unit)?) {
    val status = SubscriptionRules.effectiveStatus(ctx.tenant)
    val days = SubscriptionRules.daysRemaining(ctx.tenant)
    val scheme = MaterialTheme.colorScheme
    when {
        !SubscriptionRules.canBill(ctx.tenant) -> NoticeBanner(
            icon = Icons.Default.Warning,
            title = if (status == SubscriptionStatus.CANCELLED) "Subscription cancelled" else "Subscription expired",
            message = "Billing is paused. Your products, customers and reports are still available.",
            container = scheme.errorContainer,
            content = scheme.onErrorContainer,
            actionLabel = if (onRenew != null) "Renew" else null,
            onAction = onRenew,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
        status == SubscriptionStatus.GRACE_PERIOD -> NoticeBanner(
            icon = Icons.Default.Warning,
            title = "Payment overdue",
            message = "Renew now to avoid billing being paused.",
            container = scheme.secondaryContainer,
            content = scheme.onSecondaryContainer,
            actionLabel = if (onRenew != null) "Renew" else null,
            onAction = onRenew,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
        status == SubscriptionStatus.TRIAL && days in 1..3 -> NoticeBanner(
            icon = Icons.Default.Warning,
            title = "Free trial ends in $days day${if (days == 1L) "" else "s"}",
            message = "Choose a plan to keep billing without interruption.",
            container = scheme.tertiaryContainer,
            content = scheme.onTertiaryContainer,
            actionLabel = if (onRenew != null) "See plans" else null,
            onAction = onRenew,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun StoreApp(viewModel: KiranaViewModel, ctx: TenantContext) {
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) { viewModel.events.collect { snackbarHostState.showSnackbar(it) } }

    if (ctx.tenant.isSuspended) {
        StoreSuspendedScreen(viewModel, ctx)
        return
    }

    val destinations = remember(ctx.role) {
        AllTopLevelDestinations.filter { it.permission == null || ctx.hasPermission(it.permission) }
    }
    val startDestination: AppRoute = destinations.first().route

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    var pendingProductBarcode by remember { mutableStateOf<String?>(null) }

    val isTopLevelRoute = destinations.any { item -> currentDestination?.hasRoute(item.route::class) == true }

    fun navigateTopLevel(route: AppRoute) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val onRenew: (() -> Unit)? = if (ctx.hasPermission(Permission.MANAGE_SUBSCRIPTION)) {
        { navController.navigate(AppRoute.Subscriptions) }
    } else null

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useNavigationRail && isTopLevelRoute) {
                    NavigationBar {
                        destinations.forEach { item ->
                            val selected = currentDestination?.hasRoute(item.route::class) == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                icon = { Icon(if (selected) item.selectedIcon else item.unselectedIcon, contentDescription = item.label) },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
            ) {
                if (useNavigationRail && isTopLevelRoute) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        destinations.forEach { item ->
                            val selected = currentDestination?.hasRoute(item.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                icon = { Icon(if (selected) item.selectedIcon else item.unselectedIcon, contentDescription = item.label) },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                    }
                }

                Column(Modifier.weight(1f).fillMaxHeight()) {
                    if (isTopLevelRoute) SubscriptionBanner(ctx, onRenew)

                    NavHost(
                        navController = navController,
                        startDestination = startDestination,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    ) {
                        composable<AppRoute.Home> {
                            HomeDashboardScreen(
                                viewModel = viewModel,
                                tenantContext = ctx,
                                onNewBill = { navigateTopLevel(AppRoute.Pos) },
                                onOpenReports = { navController.navigate(AppRoute.Reports) },
                                onOpenStock = { navigateTopLevel(AppRoute.Inventory) },
                                onOpenCustomers = { navController.navigate(AppRoute.Customers) },
                                onOpenBills = { navController.navigate(AppRoute.BillHistory) },
                                onOpenBill = { navController.navigate(AppRoute.BillReceipt(it)) }
                            )
                        }

                        composable<AppRoute.Pos> {
                            PosBillingScreen(
                                viewModel = viewModel,
                                tenantContext = ctx,
                                onOpenBillHistory = { navController.navigate(AppRoute.BillHistory) },
                                onBillCompleted = { billId -> navController.navigate(AppRoute.BillReceipt(billId)) },
                                onRequestCreateProductWithBarcode = { barcode ->
                                    pendingProductBarcode = barcode
                                    navigateTopLevel(AppRoute.Products)
                                }
                            )
                        }

                        composable<AppRoute.Products> {
                            ProductsScreen(
                                viewModel = viewModel,
                                tenantContext = ctx,
                                prefillBarcode = pendingProductBarcode,
                                onClearPrefillBarcode = { pendingProductBarcode = null }
                            )
                        }

                        composable<AppRoute.Inventory> {
                            InventoryScreen(viewModel = viewModel, tenantContext = ctx)
                        }

                        composable<AppRoute.Reports> {
                            ReportsScreen(viewModel = viewModel, tenantContext = ctx, onBack = { navController.popBackStack() })
                        }

                        composable<AppRoute.More> {
                            MoreHubScreen(
                                viewModel = viewModel,
                                tenantContext = ctx,
                                onOpenCustomers = { navController.navigate(AppRoute.Customers) },
                                onOpenBills = { navController.navigate(AppRoute.BillHistory) },
                                onOpenReports = { navController.navigate(AppRoute.Reports) },
                                onOpenStoreSettings = { navController.navigate(AppRoute.StoreSettings) },
                                onOpenStaff = { navController.navigate(AppRoute.StaffManagement) },
                                onOpenSubscriptions = { navController.navigate(AppRoute.Subscriptions) },
                                onOpenCustomerPortal = { navController.navigate(AppRoute.CustomerPortal) }
                            )
                        }

                        composable<AppRoute.BillHistory> {
                            BillHistoryScreen(
                                viewModel = viewModel,
                                tenantContext = ctx,
                                onOpenBill = { billId -> navController.navigate(AppRoute.BillReceipt(billId)) },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<AppRoute.BillReceipt> { backStackEntry ->
                            val route = backStackEntry.toRoute<AppRoute.BillReceipt>()
                            BillReceiptScreen(
                                viewModel = viewModel,
                                tenantContext = ctx,
                                billId = route.billId,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<AppRoute.Customers> {
                            CustomersScreen(
                                viewModel = viewModel,
                                tenantContext = ctx,
                                onOpenCustomerDetail = { customerId -> navController.navigate(AppRoute.CustomerDetail(customerId)) },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<AppRoute.CustomerDetail> { backStackEntry ->
                            val route = backStackEntry.toRoute<AppRoute.CustomerDetail>()
                            CustomerDetailScreen(
                                viewModel = viewModel,
                                customerId = route.customerId,
                                onOpenBill = { billId -> navController.navigate(AppRoute.BillReceipt(billId)) },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<AppRoute.StaffManagement> {
                            StaffManagementScreen(viewModel = viewModel, tenantContext = ctx, onBack = { navController.popBackStack() })
                        }

                        composable<AppRoute.StoreSettings> {
                            StoreSettingsScreen(viewModel = viewModel, tenantContext = ctx, onBack = { navController.popBackStack() })
                        }

                        composable<AppRoute.Subscriptions> {
                            SubscriptionScreen(viewModel = viewModel, tenantContext = ctx, onBack = { navController.popBackStack() })
                        }

                        composable<AppRoute.CustomerPortal> {
                            CustomerStorefrontScreen(viewModel = viewModel, onBack = { navController.popBackStack() })
                        }
                    }
                }
            }
        }
    }
}
