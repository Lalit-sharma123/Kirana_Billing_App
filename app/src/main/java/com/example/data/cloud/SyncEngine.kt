package com.example.data.cloud

import android.util.Log
import com.example.data.local.KiranaDao
import com.example.data.local.TenantMembershipEntity
import com.example.data.local.TenantUsageStats
import com.example.data.local.UserEntity
import com.example.domain.SyncStatus
import com.example.domain.UserRole
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Two-way, real-time sync between the phone's Room database and the cloud.
 *
 * Pull: cloud listeners write remote changes into Room (the UI already observes Room, so screens update live).
 * Push: Room observers send local changes to the cloud. The cloud SDK queues writes while offline.
 *
 * Conflict rules:
 *  - Stock ("stockMilli") and khata balance are counters: local changes are sent as increments, so
 *    sales made at the same time on two phones are both counted.
 *  - Other fields: last writer wins, and a local edit that hasn't been sent yet is never overwritten
 *    by an older cloud copy.
 *
 * [known] holds, per document path, the last state both sides agreed on.
 */
class SyncEngine(
    private val dao: KiranaDao,
    private val cloud: CloudBackend,
    private val scope: CoroutineScope
) {
    private val mutex = Mutex()
    private val known = HashMap<String, Map<String, Any?>>()
    private val rawSeen = HashMap<String, Map<String, Any?>>()

    private var storeJob: Job? = null
    private var storeTenantId: String? = null
    private var adminJob: Job? = null

    private val _cloudStats = MutableStateFlow<Map<String, TenantUsageStats>>(emptyMap())
    /** Usage per store reported by each store's phones (admin console). */
    val cloudStats: StateFlow<Map<String, TenantUsageStats>> = _cloudStats.asStateFlow()

    private val _activeStore = MutableStateFlow<String?>(null)
    val activeStore: StateFlow<String?> = _activeStore.asStateFlow()

    // ------------------------------------------------------------------ lifecycle

    fun startStore(tenantId: String) {
        if (!cloud.isAvailable || cloud.currentUid() == null) return
        if (storeTenantId == tenantId && storeJob?.isActive == true) return
        stopStore()
        storeTenantId = tenantId
        _activeStore.value = tenantId
        storeJob = scope.launch { runStore(tenantId) }
    }

    fun stopStore() {
        storeJob?.cancel()
        storeJob = null
        storeTenantId = null
        _activeStore.value = null
    }

    fun startAdmin() {
        if (!cloud.isAvailable || cloud.currentUid() == null) return
        if (adminJob?.isActive == true) return
        adminJob = scope.launch { runAdmin() }
    }

    fun stopAdmin() {
        adminJob?.cancel()
        adminJob = null
        _cloudStats.value = emptyMap()
    }

    fun stopAll() {
        stopStore()
        stopAdmin()
        scope.launch { mutex.withLock { known.clear(); rawSeen.clear() } }
    }

    // ------------------------------------------------------------------ store phone

    private suspend fun runStore(tid: String) = kotlinx.coroutines.coroutineScope {
        // Parents first, so rows that reference them (stock movements -> products, khata -> customers) never break foreign keys
        val productsReady = CompletableDeferred<Unit>()
        val customersReady = CompletableDeferred<Unit>()

        launch { pullTenantDoc(tid) }
        launch { pushTenantProfile(tid) }
        launch { pullMembers(tid) }
        launch { listenPlans() }

        syncCollection(
            scope = this, collection = CloudMappers.categoriesCol(tid),
            local = dao.observeCategories(tid), idOf = { it.id }, toMap = CloudMappers::categoryToMap,
            fromMap = CloudMappers::categoryFromMap, save = { dao.upsertCategory(it) }
        )
        syncCollection(
            scope = this, collection = CloudMappers.productsCol(tid),
            local = dao.observeAllProducts(tid), idOf = { it.id }, toMap = CloudMappers::productToMap,
            fromMap = CloudMappers::productFromMap, save = { dao.upsertProduct(it) },
            counterField = CloudMappers.STOCK_FIELD, firstPull = productsReady
        )
        syncCollection(
            scope = this, collection = CloudMappers.customersCol(tid),
            local = dao.observeCustomers(tid), idOf = { it.id }, toMap = CloudMappers::customerToMap,
            fromMap = CloudMappers::customerFromMap, save = { dao.upsertCustomer(it) },
            counterField = CloudMappers.KHATA_FIELD, firstPull = customersReady
        )

        productsReady.await()
        customersReady.await()

        syncCollection(
            scope = this, collection = CloudMappers.creditCol(tid),
            local = dao.observeCreditTransactionsForTenant(tid), idOf = { it.id }, toMap = CloudMappers::creditToMap,
            fromMap = CloudMappers::creditFromMap, save = { dao.upsertCreditTransaction(it) }
        )
        syncCollection(
            scope = this, collection = CloudMappers.stockCol(tid),
            local = dao.observeRecentStockMovements(tid), idOf = { it.id }, toMap = CloudMappers::stockToMap,
            fromMap = CloudMappers::stockFromMap, save = { dao.upsertStockMovement(it) },
            query = CloudQuery(orderByDesc = "createdAt", limit = 300)
        )
        syncCollection(
            scope = this, collection = CloudMappers.billsCol(tid),
            local = dao.observeBillsWithDetails(tid), idOf = { it.bill.id }, toMap = CloudMappers::billToMap,
            fromMap = CloudMappers::billFromMap,
            save = { d ->
                dao.upsertBill(d.bill)
                dao.upsertBillItems(d.items)
                dao.upsertBillPayments(d.payments)
            },
            afterPush = { d ->
                if (d.bill.syncStatus != SyncStatus.SYNCED) dao.updateBillSyncStatus(d.bill.tenantId, d.bill.id, SyncStatus.SYNCED)
            }
        )
        // Audit logs live in one top-level collection so the admin can read every store's events
        syncCollection(
            scope = this, collection = CloudMappers.AUDIT,
            local = dao.observeAuditLogsForSync(tid), idOf = { it.id }, toMap = CloudMappers::auditToMap,
            fromMap = CloudMappers::auditFromMap, save = { dao.upsertAuditLog(it) },
            query = CloudQuery(whereEqual = "tenantId" to tid)
        )
        launch { pushStats(tid) }
    }

    private suspend fun pullTenantDoc(tid: String) {
        val path = CloudMappers.tenantPath(tid)
        val profileKey = "$path#profile"
        cloud.listenDoc(path).collect { doc ->
            if (doc == null) return@collect
            mutex.withLock {
                val existing = dao.getTenantById(tid)
                val remote = CloudMappers.tenantFromMap(tid, doc.data, existing)
                val remoteProfile = CloudMappers.tenantProfile(remote)
                val localProfile = existing?.let { CloudMappers.tenantProfile(it) }
                val k = known[profileKey]
                // Keep an unsent local profile edit; always take admin-controlled fields from the cloud
                val merged = if (existing != null && k != null && localProfile != k) {
                    existing.copy(
                        subscriptionPlanId = remote.subscriptionPlanId, subscriptionStatus = remote.subscriptionStatus,
                        trialEndsAt = remote.trialEndsAt, currentPeriodEndsAt = remote.currentPeriodEndsAt,
                        isSuspended = remote.isSuspended, cloudEnabled = true
                    )
                } else remote
                if (merged != existing) dao.upsertTenant(merged)
                known[profileKey] = remoteProfile
            }
        }
    }

    private suspend fun pushTenantProfile(tid: String) {
        val path = CloudMappers.tenantPath(tid)
        val profileKey = "$path#profile"
        dao.observeTenant(tid).collect { t ->
            if (t == null) return@collect
            mutex.withLock {
                val m = CloudMappers.tenantProfile(t)
                val k = known[profileKey] ?: return@withLock // wait until the cloud copy has been seen once
                if (m != k) {
                    cloud.write(path, m + ("updatedAt" to System.currentTimeMillis()))
                    known[profileKey] = m
                }
            }
        }
    }

    private suspend fun pullMembers(tid: String) {
        cloud.listen(CloudMappers.membersCol(tid)).collect { docs ->
            mutex.withLock {
                docs.forEach { doc ->
                    val m = CloudMember.from(doc)
                    if (rawSeen["${CloudMappers.membersCol(tid)}/${doc.id}"] == doc.data) return@forEach
                    try {
                        applyMember(tid, m)
                        rawSeen["${CloudMappers.membersCol(tid)}/${doc.id}"] = doc.data
                    } catch (e: Exception) {
                        Log.w(TAG, "Skipping member ${m.phone}: ${e.message}")
                    }
                }
            }
        }
    }

    /** Ensures a local user + membership exists for a cloud member. User ids are per phone; the phone number links them. */
    private suspend fun applyMember(tid: String, m: CloudMember) {
        val user = dao.getUserByPhone(m.phone) ?: UserEntity(
            id = m.userId.ifBlank { m.authUid },
            fullName = m.fullName,
            phone = m.phone,
            passwordHash = "" // can only sign in on this phone after an online sign-in
        ).also { dao.upsertUser(it) }
        if (user.fullName != m.fullName && m.fullName.isNotBlank()) dao.updateUserProfile(user.id, m.fullName, user.email)
        val existing = dao.getMembershipById(m.membershipId) ?: dao.getMembershipAnyStatus(tid, user.id)
        val role = UserRole.entries.firstOrNull { it.name == m.role } ?: UserRole.CASHIER
        val updated = TenantMembershipEntity(
            id = existing?.id ?: m.membershipId,
            tenantId = tid,
            userId = user.id,
            role = role,
            isActive = m.isActive,
            createdAt = existing?.createdAt ?: m.createdAt
        )
        if (updated != existing) dao.upsertMembership(updated)
    }

    private suspend fun listenPlans() {
        cloud.listen(CloudMappers.PLANS).collect { docs ->
            if (docs.isEmpty()) return@collect
            mutex.withLock {
                dao.upsertSubscriptionPlans(docs.map { CloudMappers.planFromMap(it.id, it.data) })
            }
        }
    }

    private suspend fun pushStats(tid: String) {
        val path = "${CloudMappers.STATS}/$tid"
        dao.observeTenantUsageStats().map { all -> all.firstOrNull { it.tenantId == tid } }.collect { s ->
            if (s == null) return@collect
            mutex.withLock {
                val m = CloudMappers.statsToMap(s)
                if (known[path] != m) {
                    cloud.write(path, m)
                    known[path] = m
                }
            }
        }
    }

    // ------------------------------------------------------------------ platform admin phone

    private suspend fun runAdmin() = kotlinx.coroutines.coroutineScope {
        // First admin sign-in seeds the plan catalogue into the cloud
        launch {
            runCatching {
                if (cloud.query(CloudMappers.PLANS).isEmpty()) {
                    dao.observeAllSubscriptionPlans().first().forEach { p ->
                        cloud.write("${CloudMappers.PLANS}/${p.id}", CloudMappers.planToMap(p))
                    }
                }
            }.onFailure { Log.w(TAG, "Plan seed skipped: ${it.message}") }
        }
        launch { listenPlans() }
        launch {
            cloud.listen(CloudMappers.TENANTS).collect { docs ->
                mutex.withLock {
                    docs.forEach { doc ->
                        val path = CloudMappers.tenantPath(doc.id)
                        if (rawSeen[path] == doc.data) return@forEach
                        val existing = dao.getTenantById(doc.id)
                        val remote = CloudMappers.tenantFromMap(doc.id, doc.data, existing)
                        if (remote != existing) dao.upsertTenant(remote)
                        rawSeen[path] = doc.data
                    }
                }
            }
        }
        launch {
            cloud.listen(CloudMappers.STATS).collect { docs ->
                _cloudStats.value = docs.associate { it.id to CloudMappers.statsFromMap(it.id, it.data) }
            }
        }
        launch {
            cloud.listen(CloudMappers.AUDIT, CloudQuery(orderByDesc = "createdAt", limit = 200)).collect { docs ->
                mutex.withLock {
                    docs.forEach { doc ->
                        val path = "${CloudMappers.AUDIT}/${doc.id}"
                        if (rawSeen[path] == doc.data) return@forEach
                        // The tenant row may not exist yet on this phone; skip until it does
                        runCatching { dao.upsertAuditLog(CloudMappers.auditFromMap(doc.id, doc.data)) }
                        rawSeen[path] = doc.data
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ generic two-way collection sync

    private fun <T> syncCollection(
        scope: CoroutineScope,
        collection: String,
        local: Flow<List<T>>,
        idOf: (T) -> String,
        toMap: (T) -> Map<String, Any?>,
        fromMap: (String, Map<String, Any?>) -> T,
        save: suspend (T) -> Unit,
        counterField: String? = null,
        query: CloudQuery = CloudQuery(),
        firstPull: CompletableDeferred<Unit>? = null,
        afterPush: (suspend (T) -> Unit)? = null
    ) {
        val pulledOnce = CompletableDeferred<Unit>()

        // Pull
        scope.launch {
            cloud.listen(collection, query).collect { docs ->
                mutex.withLock {
                    val changed = docs.filter { rawSeen["$collection/${it.id}"] != it.data }
                    val localById = if (changed.isEmpty()) emptyMap() else local.first().associateBy(idOf)
                    changed.forEach { doc ->
                        val path = "$collection/${doc.id}"
                        try {
                            applyRemote(path, doc, toMap, fromMap, save, counterField, localById[doc.id])
                            rawSeen[path] = doc.data
                        } catch (e: Exception) {
                            Log.w(TAG, "Pull $path failed: ${e.message}")
                        }
                    }
                }
                if (!pulledOnce.isCompleted) {
                    pulledOnce.complete(Unit)
                    firstPull?.complete(Unit)
                }
            }
        }

        // Push (only after the first pull, so stale local values never overwrite the cloud)
        scope.launch {
            pulledOnce.await()
            local.collect { rows ->
                mutex.withLock {
                    rows.forEach { row ->
                        val path = "$collection/${idOf(row)}"
                        val m = toMap(row)
                        val k = known[path]
                        if (k == m) return@forEach
                        if (k == null) {
                            cloud.write(path, m)
                        } else if (counterField != null) {
                            val delta = ((m[counterField] as? Long) ?: 0L) - ((k[counterField] as? Long) ?: 0L)
                            val changed = m.filter { (key, v) -> key != counterField && k[key] != v }
                            cloud.write(path, changed, if (delta != 0L) mapOf(counterField to delta) else emptyMap())
                        } else {
                            cloud.write(path, m.filter { (key, v) -> k[key] != v })
                        }
                        known[path] = m
                        afterPush?.invoke(row)
                    }
                }
            }
        }
    }

    private suspend fun <T> applyRemote(
        path: String,
        doc: CloudDoc,
        toMap: (T) -> Map<String, Any?>,
        fromMap: (String, Map<String, Any?>) -> T,
        save: suspend (T) -> Unit,
        counterField: String?,
        localRow: T?
    ) {
        val remote = toMap(fromMap(doc.id, doc.data)) // normalised
        val localMap = localRow?.let(toMap)
        val k = known[path]

        val merged: Map<String, Any?> = when {
            localMap == null -> remote
            k != null && localMap != k -> {
                // Local has unsent changes: keep them, but take the server counter plus our pending delta
                if (counterField != null) {
                    val pending = ((localMap[counterField] as? Long) ?: 0L) - ((k[counterField] as? Long) ?: 0L)
                    localMap + (counterField to ((remote[counterField] as? Long) ?: 0L) + pending)
                } else localMap
            }
            else -> remote
        }
        if (merged != localMap) save(fromMap(doc.id, merged))
        known[path] = remote
    }

    companion object {
        private const val TAG = "KiranaSync"
    }
}
