package com.example.domain

import com.example.data.local.TenantEntity

/**
 * Single source of truth for whether a store may operate right now.
 * The stored [TenantEntity.subscriptionStatus] is only updated when someone acts on it,
 * so the effective status is derived from the period end date at read time.
 */
object SubscriptionRules {
    const val DAY_MS = 86_400_000L
    private const val GRACE_DAYS = 3L

    fun effectiveStatus(tenant: TenantEntity, now: Long = System.currentTimeMillis()): SubscriptionStatus {
        val stored = tenant.subscriptionStatus
        if (stored == SubscriptionStatus.CANCELLED || stored == SubscriptionStatus.EXPIRED) return stored
        val end = tenant.currentPeriodEndsAt
        return when {
            now <= end -> stored
            stored == SubscriptionStatus.TRIAL -> SubscriptionStatus.EXPIRED
            now <= end + GRACE_DAYS * DAY_MS -> SubscriptionStatus.GRACE_PERIOD
            else -> SubscriptionStatus.EXPIRED
        }
    }

    /** Billing is allowed for active, trial and grace-period stores that are not suspended. */
    fun canBill(tenant: TenantEntity, now: Long = System.currentTimeMillis()): Boolean {
        if (tenant.isSuspended) return false
        return when (effectiveStatus(tenant, now)) {
            SubscriptionStatus.ACTIVE, SubscriptionStatus.TRIAL, SubscriptionStatus.GRACE_PERIOD -> true
            SubscriptionStatus.EXPIRED, SubscriptionStatus.CANCELLED -> false
        }
    }

    fun daysRemaining(tenant: TenantEntity, now: Long = System.currentTimeMillis()): Long {
        val diff = tenant.currentPeriodEndsAt - now
        return if (diff <= 0) 0 else (diff + DAY_MS - 1) / DAY_MS
    }
}
