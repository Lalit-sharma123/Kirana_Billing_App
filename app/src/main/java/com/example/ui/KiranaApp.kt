package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.PointOfSale
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.ui.navigation.AppRoute
import com.example.ui.screens.AuthAndOnboardingScreen
import com.example.ui.screens.BillHistoryScreen
import com.example.ui.screens.BillReceiptScreen
import com.example.ui.screens.CustomerDetailScreen
import com.example.ui.screens.CustomerStorefrontScreen
import com.example.ui.screens.CustomersScreen
import com.example.ui.screens.InventoryScreen
import com.example.ui.screens.MoreHubScreen
import com.example.ui.screens.PosBillingScreen
import com.example.ui.screens.ProductsScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.StaffManagementScreen
import com.example.ui.screens.StoreSettingsScreen
import com.example.ui.screens.SubscriptionScreen
import com.example.ui.screens.SuperAdminScreen

private data class TopLevelNavItem(
    val route: AppRoute,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val TopLevelDestinations = listOf(
    TopLevelNavItem(
        route = AppRoute.Pos,
        label = "POS",
        selectedIcon = Icons.Filled.PointOfSale,
        unselectedIcon = Icons.Outlined.PointOfSale,
        testTag = "nav_pos"
    ),
    TopLevelNavItem(
        route = AppRoute.Products,
        label = "Products",
        selectedIcon = Icons.Filled.ShoppingBag,
        unselectedIcon = Icons.Outlined.ShoppingBag,
        testTag = "nav_products"
    ),
    TopLevelNavItem(
        route = AppRoute.Inventory,
        label = "Stock",
        selectedIcon = Icons.Filled.Inventory2,
        unselectedIcon = Icons.Outlined.Inventory2,
        testTag = "nav_inventory"
    ),
    TopLevelNavItem(
        route = AppRoute.Reports,
        label = "Reports",
        selectedIcon = Icons.Filled.Assessment,
        unselectedIcon = Icons.Outlined.Assessment,
        testTag = "nav_reports"
    ),
    TopLevelNavItem(
        route = AppRoute.More,
        label = "More",
        selectedIcon = Icons.Filled.Menu,
        unselectedIcon = Icons.Outlined.Menu,
        testTag = "nav_more"
    )
)

@Composable
fun KiranaApp(viewModel: KiranaViewModel) {
    val tenantContext by viewModel.tenantContext.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val ctx = tenantContext
    if (ctx == null) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
            ) {
                AuthAndOnboardingScreen(viewModel = viewModel)
            }
        }
        return
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    var pendingProductBarcode by remember { mutableStateOf<String?>(null) }

    val isTopLevelRoute = TopLevelDestinations.any { item ->
        currentDestination?.hasRoute(item.route::class) == true
    }

    fun navigateTopLevel(route: AppRoute) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useNavigationRail && isTopLevelRoute) {
                    NavigationBar {
                        TopLevelDestinations.forEach { item ->
                            val selected = currentDestination?.hasRoute(item.route::class) == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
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
                        TopLevelDestinations.forEach { item ->
                            val selected = currentDestination?.hasRoute(item.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = AppRoute.Pos,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                ) {
                    composable<AppRoute.Pos> {
                        PosBillingScreen(
                            viewModel = viewModel,
                            tenantContext = ctx,
                            onOpenBillHistory = { navController.navigate(AppRoute.BillHistory) },
                            onBillCompleted = { billId ->
                                navController.navigate(AppRoute.BillReceipt(billId))
                            },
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
                        InventoryScreen(
                            viewModel = viewModel,
                            tenantContext = ctx
                        )
                    }

                    composable<AppRoute.Reports> {
                        ReportsScreen(
                            viewModel = viewModel,
                            tenantContext = ctx
                        )
                    }

                    composable<AppRoute.More> {
                        MoreHubScreen(
                            viewModel = viewModel,
                            tenantContext = ctx,
                            onOpenCustomers = { navController.navigate(AppRoute.Customers) },
                            onOpenBills = { navController.navigate(AppRoute.BillHistory) },
                            onOpenStoreSettings = { navController.navigate(AppRoute.StoreSettings) },
                            onOpenStaff = { navController.navigate(AppRoute.StaffManagement) },
                            onOpenSubscriptions = { navController.navigate(AppRoute.Subscriptions) },
                            onOpenSuperAdmin = { navController.navigate(AppRoute.SuperAdmin) },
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
                            onOpenCustomerDetail = { customerId ->
                                navController.navigate(AppRoute.CustomerDetail(customerId))
                            },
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
                        StaffManagementScreen(
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<AppRoute.StoreSettings> {
                        StoreSettingsScreen(
                            viewModel = viewModel,
                            tenantContext = ctx,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<AppRoute.Subscriptions> {
                        SubscriptionScreen(
                            viewModel = viewModel,
                            tenantContext = ctx,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<AppRoute.SuperAdmin> {
                        SuperAdminScreen(
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<AppRoute.CustomerPortal> {
                        CustomerStorefrontScreen(
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}
