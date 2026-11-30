package com.example.domain

enum class UserRole(val label: String) {
    OWNER("Store Owner"),
    MANAGER("Store Manager"),
    CASHIER("Cashier"),
    INVENTORY_MANAGER("Inventory Manager")
}

enum class Permission {
    CREATE_BILL,
    EDIT_CART_RATE,
    VOID_OR_REFUND_BILL,
    VIEW_PRODUCTS,
    EDIT_PRODUCTS,
    VIEW_PURCHASE_COSTS,
    ADJUST_INVENTORY,
    MANAGE_CUSTOMERS,
    VIEW_REPORTS,
    MANAGE_STAFF,
    MANAGE_STORE_SETTINGS,
    MANAGE_SUBSCRIPTION
}

object RbacPolicy {
    fun permissionsFor(role: UserRole): Set<Permission> = when (role) {
        UserRole.OWNER -> Permission.entries.toSet()
        UserRole.MANAGER -> setOf(
            Permission.CREATE_BILL,
            Permission.EDIT_CART_RATE,
            Permission.VOID_OR_REFUND_BILL,
            Permission.VIEW_PRODUCTS,
            Permission.EDIT_PRODUCTS,
            Permission.VIEW_PURCHASE_COSTS,
            Permission.ADJUST_INVENTORY,
            Permission.MANAGE_CUSTOMERS,
            Permission.VIEW_REPORTS
        )
        UserRole.CASHIER -> setOf(
            Permission.CREATE_BILL,
            Permission.VIEW_PRODUCTS,
            Permission.MANAGE_CUSTOMERS
        )
        UserRole.INVENTORY_MANAGER -> setOf(
            Permission.VIEW_PRODUCTS,
            Permission.EDIT_PRODUCTS,
            Permission.VIEW_PURCHASE_COSTS,
            Permission.ADJUST_INVENTORY,
            Permission.VIEW_REPORTS
        )
    }

    fun hasPermission(role: UserRole, permission: Permission): Boolean =
        permissionsFor(role).contains(permission)
}

enum class PaymentMethod(val label: String) {
    CASH("Cash"),
    UPI("UPI"),
    CARD("Card"),
    KHATA("Credit / Khata")
}

enum class PaymentStatus(val label: String) {
    PAID("Paid"),
    PARTIALLY_PAID("Partially Paid"),
    UNPAID("Credit / Unpaid"),
    REFUNDED("Refunded")
}

enum class BillStatus(val label: String) {
    COMPLETED("Completed"),
    VOIDED("Voided"),
    REFUNDED("Refunded")
}

enum class SyncStatus(val label: String) {
    SYNCED("Synced"),
    PENDING_SYNC("Pending Sync"),
    SYNC_FAILED("Sync Failed"),
    OFFLINE("Saved Offline")
}

enum class StockMovementReason(val label: String, val isIncoming: Boolean) {
    OPENING("Opening Stock", true),
    PURCHASE("Purchase Restock", true),
    SALE("POS Sale", false),
    RETURN("Customer Return", true),
    DAMAGE("Damaged Goods", false),
    EXPIRED("Expired Stock", false),
    CORRECTION("Manual Correction", true)
}

enum class SubscriptionStatus(val label: String) {
    TRIAL("Free Trial"),
    ACTIVE("Active"),
    GRACE_PERIOD("Grace Period"),
    EXPIRED("Expired"),
    CANCELLED("Cancelled")
}
