package com.example.ui.navigation

import kotlinx.serialization.Serializable

sealed interface AppRoute {
    @Serializable data object Pos : AppRoute
    @Serializable data object Products : AppRoute
    @Serializable data object Inventory : AppRoute
    @Serializable data object Reports : AppRoute
    @Serializable data object More : AppRoute

    // Secondary Routes
    @Serializable data object BillHistory : AppRoute
    @Serializable data class BillReceipt(val billId: String) : AppRoute
    @Serializable data object Customers : AppRoute
    @Serializable data class CustomerDetail(val customerId: String) : AppRoute
    @Serializable data object StaffManagement : AppRoute
    @Serializable data object StoreSettings : AppRoute
    @Serializable data object Subscriptions : AppRoute
    @Serializable data object SuperAdmin : AppRoute
    @Serializable data object CustomerPortal : AppRoute
}
