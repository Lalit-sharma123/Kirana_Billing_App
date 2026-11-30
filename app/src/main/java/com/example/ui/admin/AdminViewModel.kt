package com.example.ui.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.AuditLogEntity
import com.example.data.local.SubscriptionPlanEntity
import com.example.data.local.TenantEntity
import com.example.data.local.TenantUsageStats
import com.example.data.local.UserEntity
import com.example.data.repository.KiranaRepository
import com.example.data.session.SessionPreferences
import com.example.data.cloud.CloudStatus
import com.example.data.cloud.SyncEngine
import com.example.domain.SubscriptionRules
import com.example.domain.SubscriptionStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A store row in the admin console: the tenant, its usage and its derived subscription state. */
data class AdminStoreRow(
    val tenant: TenantEntity,
    val stats: TenantUsageStats?,
    val planName: String,
    val planMonthlyPaise: Long,
    val effectiveStatus: SubscriptionStatus,
    val daysRemaining: Long
) {
    val isPaying: Boolean
        get() = !tenant.isSuspended && planMonthlyPaise > 0 &&
            (effectiveStatus == SubscriptionStatus.ACTIVE || effectiveStatus == SubscriptionStatus.GRACE_PERIOD)
}

data class PlatformSummary(
    val totalStores: Int = 0,
    val payingStores: Int = 0,
    val trialStores: Int = 0,
    val expiredStores: Int = 0,
    val suspendedStores: Int = 0,
    val expiringSoon: Int = 0,
    val newThisMonth: Int = 0,
    val mrrPaise: Long = 0,
    val gmvPaise: Long = 0,
    val totalBills: Int = 0
)

@OptIn(ExperimentalCoroutinesApi::class)
class AdminViewModel(
    private val repository: KiranaRepository,
    private val sessionPreferences: SessionPreferences,
    private val syncEngine: SyncEngine? = null
) : ViewModel() {

    /** Live when the console is connected to the cloud; "Local only" for a phone-only install. */
    val cloudStatus: StateFlow<CloudStatus> = repository.cloud.status

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val events = _events.asSharedFlow()

    private val _admin = MutableStateFlow<UserEntity?>(null)
    val admin: StateFlow<UserEntity?> = _admin.asStateFlow()

    private val _usesDefaultPassword = MutableStateFlow(false)
    val usesDefaultPassword = _usesDefaultPassword.asStateFlow()

    init {
        viewModelScope.launch {
            sessionPreferences.sessionState.collect { session ->
                val id = session.adminUserId
                val user = if (id == null) null else repository.getAdminUser(id)
                if (id != null && user == null) sessionPreferences.clearSession()
                _admin.value = user
                if (user != null) _usesDefaultPassword.value = repository.isAdminUsingDefaultPassword()
                if (user != null) syncEngine?.startAdmin() else syncEngine?.stopAdmin()
            }
        }
    }

    val darkTheme: StateFlow<Boolean> = sessionPreferences.sessionState.map { it.darkTheme }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val plans: StateFlow<List<SubscriptionPlanEntity>> = repository.observeAllSubscriptionPlans()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val tenants: Flow<List<TenantEntity>> = admin.flatMapLatest { a ->
        if (a == null) flowOf(emptyList()) else repository.observeAllTenantsForSuperAdmin(a)
    }

    private val usage: Flow<List<TenantUsageStats>> = admin.flatMapLatest { a ->
        if (a == null) flowOf(emptyList()) else repository.observeTenantUsageStats(a)
    }

    private val cloudStats: Flow<Map<String, TenantUsageStats>> = syncEngine?.cloudStats ?: flowOf(emptyMap())

    val stores: StateFlow<List<AdminStoreRow>> = combine(tenants, usage, plans, cloudStats) { t, u, p, cs ->
        // Cloud stores report their own usage; phone-only stores are counted from this phone's data
        val statsById = u.associateBy { it.tenantId } + cs
        val planById = p.associateBy { it.id }
        val now = System.currentTimeMillis()
        t.map { tenant ->
            val plan = planById[tenant.subscriptionPlanId]
            AdminStoreRow(
                tenant = tenant,
                stats = statsById[tenant.id],
                planName = plan?.name ?: "Unknown plan",
                planMonthlyPaise = plan?.monthlyPricePaise ?: 0L,
                effectiveStatus = SubscriptionRules.effectiveStatus(tenant, now),
                daysRemaining = SubscriptionRules.daysRemaining(tenant, now)
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val summary: StateFlow<PlatformSummary> = stores.map { rows ->
        val monthStart = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.DAY_OF_MONTH, 1)
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        PlatformSummary(
            totalStores = rows.size,
            payingStores = rows.count { it.isPaying },
            trialStores = rows.count { !it.tenant.isSuspended && it.effectiveStatus == SubscriptionStatus.TRIAL },
            expiredStores = rows.count {
                it.effectiveStatus == SubscriptionStatus.EXPIRED || it.effectiveStatus == SubscriptionStatus.CANCELLED
            },
            suspendedStores = rows.count { it.tenant.isSuspended },
            expiringSoon = rows.count {
                !it.tenant.isSuspended && it.daysRemaining in 1..7 &&
                    (it.effectiveStatus == SubscriptionStatus.ACTIVE || it.effectiveStatus == SubscriptionStatus.TRIAL)
            },
            newThisMonth = rows.count { it.tenant.createdAt >= monthStart },
            mrrPaise = rows.filter { it.isPaying }.sumOf { it.planMonthlyPaise },
            gmvPaise = rows.sumOf { it.stats?.gmvPaise ?: 0L },
            totalBills = rows.sumOf { it.stats?.billCount ?: 0 }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PlatformSummary())

    val pendingRequests: StateFlow<List<AuditLogEntity>> = admin.flatMapLatest { a ->
        if (a == null) flowOf(emptyList()) else repository.observePendingPlanRequests()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val auditLogs: StateFlow<List<AuditLogEntity>> = admin.flatMapLatest { a ->
        if (a == null) flowOf(emptyList()) else repository.observeAllAuditLogsForSuperAdmin(a)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun observeStoreActivity(tenantId: String): Flow<List<AuditLogEntity>> = admin.flatMapLatest { a ->
        if (a == null) flowOf(emptyList()) else repository.observeAuditLogsForTenantAdmin(a, tenantId)
    }

    suspend fun getStoreOwner(tenantId: String): UserEntity? {
        val a = _admin.value ?: return null
        return repository.getTenantOwner(a, tenantId)
    }

    private fun withAdmin(
        success: String,
        onDone: () -> Unit = {},
        onError: ((String) -> Unit)? = null,
        block: suspend (UserEntity) -> Result<*>
    ) {
        val a = _admin.value ?: return
        viewModelScope.launch {
            block(a)
                .onSuccess {
                    _events.emit(success)
                    onDone()
                }
                .onFailure { e ->
                    val msg = e.message ?: "Action failed"
                    if (onError != null) onError(msg) else _events.emit(msg)
                }
        }
    }

    fun setSuspended(tenantId: String, suspended: Boolean) =
        withAdmin(if (suspended) "Store suspended" else "Store re-activated") {
            repository.toggleTenantSuspension(it, tenantId, suspended)
        }

    fun assignPlan(tenantId: String, planId: String, days: Int) =
        withAdmin("Plan assigned") { repository.adminAssignPlan(it, tenantId, planId, days) }

    fun extendSubscription(tenantId: String, days: Int) =
        withAdmin("Subscription extended by $days days") { repository.adminExtendSubscription(it, tenantId, days) }

    fun cancelSubscription(tenantId: String) =
        withAdmin("Subscription cancelled") { repository.adminCancelSubscription(it, tenantId) }

    fun resetOwnerPassword(tenantId: String, newPassword: String, onDone: () -> Unit, onError: (String) -> Unit) =
        withAdmin("Owner password reset", onDone, onError) {
            repository.adminResetOwnerPassword(it, tenantId, newPassword)
        }

    fun approveRequest(request: AuditLogEntity) =
        withAdmin("Request approved, plan activated") { repository.adminApprovePlanRequest(it, request) }

    fun rejectRequest(request: AuditLogEntity) =
        withAdmin("Request rejected") { repository.adminRejectPlanRequest(it, request) }

    fun savePlan(plan: SubscriptionPlanEntity, onDone: () -> Unit, onError: (String) -> Unit) =
        withAdmin("Saved ${plan.name}", onDone, onError) { repository.updateSubscriptionPlanConfig(it, plan) }

    fun createStore(
        ownerName: String,
        ownerPhone: String,
        ownerPassword: String,
        storeName: String,
        city: String,
        state: String,
        planId: String,
        periodDays: Int,
        loadStarterCatalog: Boolean,
        onDone: () -> Unit,
        onError: (String) -> Unit
    ) = withAdmin("Store \"$storeName\" created", onDone, onError) {
        repository.adminCreateStore(
            actor = it,
            ownerName = ownerName,
            ownerPhone = ownerPhone,
            ownerPassword = ownerPassword,
            storeName = storeName,
            city = city,
            state = state,
            planId = planId,
            periodDays = periodDays,
            loadStarterCatalog = loadStarterCatalog
        )
    }

    fun changePassword(current: String, new: String, onDone: () -> Unit, onError: (String) -> Unit) {
        val a = _admin.value ?: return
        viewModelScope.launch {
            repository.changeOwnPassword(a.id, current, new)
                .onSuccess {
                    _usesDefaultPassword.value = repository.isAdminUsingDefaultPassword()
                    _events.emit("Admin password updated")
                    onDone()
                }
                .onFailure { onError(it.message ?: "Could not change password") }
        }
    }

    fun updateProfile(fullName: String, email: String, onDone: () -> Unit, onError: (String) -> Unit) {
        val a = _admin.value ?: return
        viewModelScope.launch {
            repository.updateOwnProfile(a.id, fullName, email)
                .onSuccess {
                    _admin.value = repository.getAdminUser(a.id)
                    _events.emit("Profile updated")
                    onDone()
                }
                .onFailure { onError(it.message ?: "Could not update profile") }
        }
    }

    fun setDarkTheme(dark: Boolean) {
        viewModelScope.launch { sessionPreferences.setDarkTheme(dark) }
    }

    fun logout() {
        viewModelScope.launch {
            syncEngine?.stopAll()
            repository.cloud.signOut()
            sessionPreferences.clearSession()
        }
    }

    class Factory(
        private val repository: KiranaRepository,
        private val sessionPreferences: SessionPreferences,
        private val syncEngine: SyncEngine? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            AdminViewModel(repository, sessionPreferences, syncEngine) as T
    }
}
