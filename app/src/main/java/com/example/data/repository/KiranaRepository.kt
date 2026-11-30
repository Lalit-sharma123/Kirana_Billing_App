package com.example.data.repository

import com.example.data.local.AuditLogEntity
import com.example.data.local.BillEntity
import com.example.data.local.BillItemEntity
import com.example.data.local.BillPaymentEntity
import com.example.data.local.BillWithDetails
import com.example.data.local.CategoryEntity
import com.example.data.local.CustomerCreditTransactionEntity
import com.example.data.local.CustomerEntity
import com.example.data.local.KiranaDao
import com.example.data.local.ProductEntity
import com.example.data.local.StaffMemberSummary
import com.example.data.local.StockMovementEntity
import com.example.data.local.SubscriptionPlanEntity
import com.example.data.local.TenantEntity
import com.example.data.local.TenantMembershipEntity
import com.example.data.local.UserEntity
import com.example.domain.BillStatus
import com.example.domain.PaymentMethod
import com.example.domain.PaymentStatus
import com.example.domain.Permission
import com.example.domain.PricingCalculator
import com.example.domain.RbacPolicy
import com.example.domain.StockMovementReason
import com.example.domain.SubscriptionStatus
import com.example.domain.SyncStatus
import com.example.domain.UnitType
import com.example.domain.UserRole
import com.example.data.local.TenantUsageStats
import com.example.data.cloud.CloudAuthException
import com.example.data.cloud.CloudBackend
import com.example.data.cloud.CloudMappers
import com.example.data.cloud.CloudMember
import com.example.data.cloud.CloudQuery
import com.example.data.cloud.NoCloudBackend
import com.example.domain.SubscriptionRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import java.math.BigDecimal
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class TenantContext(
    val user: UserEntity,
    val tenant: TenantEntity,
    val role: UserRole
) {
    fun hasPermission(permission: Permission): Boolean = RbacPolicy.hasPermission(role, permission)
    fun requirePermission(permission: Permission) {
        if (!hasPermission(permission)) {
            throw SecurityException("Role ${role.label} lacks permission: ${permission.name}")
        }
    }
}

data class CartLineDraft(
    val productId: String,
    val productName: String,
    val quantity: BigDecimal,
    val quantityUnit: UnitType,
    val ratePricePaise: Long,
    val rateQuantity: BigDecimal,
    val rateUnit: UnitType,
    val discountPaise: Long = 0L,
    val taxRatePercent: BigDecimal = BigDecimal.ZERO
)

data class PaymentLineDraft(
    val method: PaymentMethod,
    val amountPaise: Long,
    val reference: String = ""
)

/**
 * @param cloud real-time cloud (Firebase) or [NoCloudBackend] for a phone-only install.
 * @param deviceCode short per-phone code used in bill numbers of cloud stores (several phones bill at once).
 */
class KiranaRepository(
    private val dao: KiranaDao,
    val cloud: CloudBackend = NoCloudBackend,
    private val deviceCode: String? = null
) {

    // --- Cloud helpers ---
    private val cloudSignedIn: Boolean get() = cloud.isAvailable && cloud.currentUid() != null

    private fun mirrorTenantAdminFields(t: TenantEntity) {
        if (t.cloudEnabled && cloudSignedIn) {
            cloud.write(CloudMappers.tenantPath(t.id), CloudMappers.tenantAdmin(t) + ("updatedAt" to System.currentTimeMillis()))
        }
    }

    private fun mirrorAudit(log: AuditLogEntity) {
        if (cloudSignedIn) cloud.write("${CloudMappers.AUDIT}/${log.id}", CloudMappers.auditToMap(log))
    }

    /** Publishes a store and its owner membership; afterwards the store syncs in real time. */
    private suspend fun publishStoreToCloud(tenant: TenantEntity, owner: UserEntity, membershipId: String, ownerUid: String) {
        cloud.writeAndWait(
            CloudMappers.tenantPath(tenant.id),
            CloudMappers.tenantToMap(tenant) + ("ownerAuthUid" to ownerUid)
        )
        cloud.writeAndWait(
            "${CloudMappers.membersCol(tenant.id)}/$ownerUid",
            CloudMember(ownerUid, membershipId, tenant.id, owner.id, owner.fullName, owner.phone, UserRole.OWNER.name, true, System.currentTimeMillis()).toMap()
        )
        dao.setTenantCloudEnabled(tenant.id, true)
    }

    /** After a cloud sign-in: brings this person's stores and memberships onto this phone. */
    private suspend fun hydrateFromCloud(uid: String, phone: String, password: String) {
        val members = cloud.query("members", CloudQuery(whereEqual = "authUid" to uid), collectionGroup = true).map(CloudMember::from)
        val localUser = dao.getUserByPhone(phone)
        val hash = hashPassword(password)
        val user = if (localUser == null) {
            UserEntity(
                id = members.firstOrNull()?.userId?.ifBlank { null } ?: UUID.randomUUID().toString(),
                fullName = members.firstOrNull()?.fullName.orEmpty(),
                phone = phone,
                passwordHash = hash
            ).also { dao.insertUser(it) }
        } else {
            // Keep the offline password in step with the cloud password
            dao.updateUserPassword(localUser.id, hash)
            localUser
        }
        for (m in members) {
            val doc = cloud.get(CloudMappers.tenantPath(m.tenantId)) ?: continue
            val existingTenant = dao.getTenantById(m.tenantId)
            dao.upsertTenant(CloudMappers.tenantFromMap(m.tenantId, doc.data, existingTenant))
            val existing = dao.getMembershipById(m.membershipId) ?: dao.getMembershipAnyStatus(m.tenantId, user.id)
            dao.upsertMembership(
                TenantMembershipEntity(
                    id = existing?.id ?: m.membershipId,
                    tenantId = m.tenantId,
                    userId = user.id,
                    role = UserRole.entries.firstOrNull { it.name == m.role } ?: UserRole.CASHIER,
                    isActive = m.isActive,
                    createdAt = existing?.createdAt ?: m.createdAt
                )
            )
        }
    }

    /** Owner moves an existing phone-only store to the cloud so other phones and the admin see it live. */
    suspend fun moveStoreToCloud(ctx: TenantContext, password: String): Result<Unit> = runCatching {
        require(ctx.role == UserRole.OWNER) { "Only the store owner can move the store to the cloud" }
        require(cloud.isAvailable) { "Cloud is not set up in this app yet" }
        require(!ctx.tenant.cloudEnabled) { "This store is already on the cloud" }
        require(verifyPassword(password, ctx.user.passwordHash)) { "Password is incorrect" }
        val uid = try {
            cloud.signUp(ctx.user.phone, password)
        } catch (e: CloudAuthException) {
            when (e.kind) {
                CloudAuthException.Kind.ACCOUNT_EXISTS -> cloud.signIn(ctx.user.phone, password)
                CloudAuthException.Kind.NETWORK -> throw IllegalStateException("Connect to the internet to move the store to the cloud")
                else -> throw IllegalStateException(e.message)
            }
        }
        // The platform admin controls plans in the cloud: the store starts on a fresh trial until a plan is approved
        val now = System.currentTimeMillis()
        val tenant = (dao.getTenantById(ctx.tenant.id) ?: ctx.tenant).copy(
            subscriptionPlanId = "plan_trial",
            subscriptionStatus = SubscriptionStatus.TRIAL,
            trialEndsAt = now + 14 * SubscriptionRules.DAY_MS,
            currentPeriodEndsAt = now + 14 * SubscriptionRules.DAY_MS,
            isSuspended = false,
            updatedAt = now
        )
        dao.updateTenant(tenant)
        val membership = dao.getActiveMembership(ctx.tenant.id, ctx.user.id) ?: throw IllegalStateException("Owner membership missing")
        publishStoreToCloud(tenant.copy(cloudEnabled = true), ctx.user, membership.id, uid)
        dao.insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(), tenantId = tenant.id, actorUserId = ctx.user.id, actorName = ctx.user.fullName,
                action = "STORE_MOVED_TO_CLOUD", entityType = "TENANT", entityId = tenant.id,
                details = "${tenant.name} now syncs in real time"
            )
        )
    }

    /** Gives an existing staff member a cloud login (needed after a store moves to the cloud). */
    suspend fun enableStaffOnCloud(ctx: TenantContext, membershipId: String, pin: String): Result<Unit> = runCatching {
        ctx.requirePermission(Permission.MANAGE_STAFF)
        require(ctx.tenant.cloudEnabled) { "This store is not on the cloud" }
        require(pin.length >= 4) { "PIN must be at least 4 characters" }
        val member = dao.getMembershipById(membershipId)?.takeIf { it.tenantId == ctx.tenant.id }
            ?: throw IllegalArgumentException("Staff member not found")
        val user = dao.getUserById(member.userId) ?: throw IllegalArgumentException("Staff member not found")
        val uid = cloudAccountFor(user.phone, pin)
        cloud.write(
            "${CloudMappers.membersCol(ctx.tenant.id)}/$uid",
            CloudMember(uid, member.id, ctx.tenant.id, user.id, user.fullName, user.phone, member.role.name, member.isActive, member.createdAt).toMap()
        )
        dao.updateUserPassword(user.id, hashPassword(pin))
    }

    private suspend fun cloudAccountFor(phone: String, pin: String): String = try {
        cloud.createOrVerifyOtherAccount(phone, pin)
    } catch (e: CloudAuthException) {
        throw IllegalArgumentException(
            when (e.kind) {
                CloudAuthException.Kind.INVALID_CREDENTIALS -> "$phone already has a KiranaHub login with a different PIN. Enter their existing PIN."
                CloudAuthException.Kind.NETWORK -> "Connect to the internet to add staff to a cloud store"
                else -> e.message ?: "Could not create the staff login"
            }
        )
    }


    suspend fun ensurePlatformPlansSeeded() {
        val existing = dao.getSubscriptionPlanById("plan_trial")
        if (existing != null) return
        val plans = listOf(
            SubscriptionPlanEntity(
                id = "plan_trial",
                code = "TRIAL",
                name = "14-Day Free Trial",
                monthlyPricePaise = 0L,
                yearlyPricePaise = 0L,
                trialDays = 14,
                maxStaff = 2,
                maxProducts = 250,
                featuresCsv = "POS Billing,Barcode Scanner,Loose Weight Items,Basic Reports"
            ),
            SubscriptionPlanEntity(
                id = "plan_starter",
                code = "STARTER",
                name = "Starter Kirana",
                monthlyPricePaise = 29900L,
                yearlyPricePaise = 299900L,
                trialDays = 0,
                maxStaff = 2,
                maxProducts = 1000,
                featuresCsv = "Barcode Billing,Loose Items,Bill History,Digital & PDF Receipts"
            ),
            SubscriptionPlanEntity(
                id = "plan_pro",
                code = "PRO",
                name = "Pro Smart Store",
                monthlyPricePaise = 59900L,
                yearlyPricePaise = 599900L,
                trialDays = 0,
                maxStaff = 5,
                maxProducts = 5000,
                featuresCsv = "Full Inventory Audit,Customer Khata,Sales Analytics,CSV Bulk Import"
            ),
            SubscriptionPlanEntity(
                id = "plan_business",
                code = "BUSINESS",
                name = "Business Multi-Counter",
                monthlyPricePaise = 99900L,
                yearlyPricePaise = 999900L,
                trialDays = 0,
                maxStaff = 25,
                maxProducts = 50000,
                featuresCsv = "Multi-Staff RBAC,Public Store Catalog,Priority Sync,Audit Logs"
            )
        )
        dao.upsertSubscriptionPlans(plans)
    }

    // --- Authentication & Registration ---
    fun generateDevOtp(): String {
        val code = 100000 + SecureRandom().nextInt(900000)
        return code.toString()
    }

    suspend fun registerOwnerAndStore(
        fullName: String,
        phone: String,
        email: String,
        password: String,
        storeName: String,
        address: String,
        city: String,
        state: String,
        pinCode: String,
        businessType: String,
        gstin: String,
        invoicePrefix: String,
        useCloud: Boolean = true
    ): Result<TenantContext> = runCatching {
        ensurePlatformPlansSeeded()
        require(fullName.isNotBlank()) { "Full name is required" }
        val cleanPhone = normalizePhone(phone)
        require(password.length >= 4) { "Password / PIN must be at least 4 characters" }
        require(storeName.isNotBlank()) { "Store name is required" }
        val cleanGstin = gstin.trim().uppercase()
        require(cleanGstin.isEmpty() || GSTIN_REGEX.matches(cleanGstin)) { "GSTIN must be 15 characters, e.g. 08AABCS1429B1Z5" }
        val cleanPin = pinCode.trim()
        require(cleanPin.isEmpty() || (cleanPin.length == 6 && cleanPin.all { it.isDigit() })) { "PIN code must be 6 digits" }

        val existingUser = dao.getUserByPhone(cleanPhone)
        require(existingUser?.isSuperAdmin != true) { "This mobile number is reserved for the platform admin" }
        val user = if (existingUser != null) {
            require(verifyPassword(password, existingUser.passwordHash)) {
                "Account already exists for this phone number with a different password"
            }
            existingUser
        } else {
            UserEntity(
                id = UUID.randomUUID().toString(),
                fullName = fullName.trim(),
                phone = cleanPhone,
                email = email.trim(),
                passwordHash = hashPassword(password),
                isSuperAdmin = false
            )
        }

        // Cloud account first; if there's no internet the store is created on this phone and can move to the cloud later
        val ownerUid: String? = if (useCloud && cloud.isAvailable) {
            try {
                cloud.signUp(cleanPhone, password)
            } catch (e: CloudAuthException) {
                when (e.kind) {
                    CloudAuthException.Kind.ACCOUNT_EXISTS -> try {
                        cloud.signIn(cleanPhone, password)
                    } catch (_: CloudAuthException) {
                        throw IllegalArgumentException("This mobile number is already registered. Use your existing password.")
                    }
                    CloudAuthException.Kind.NETWORK -> null
                    else -> throw IllegalStateException(e.message)
                }
            }
        } else null

        val tenantId = UUID.randomUUID().toString()
        val cleanPrefix = invoicePrefix.trim().uppercase().ifBlank {
            storeName.trim().take(2).uppercase().ifBlank { "KH" }
        }
        val tenant = TenantEntity(
            id = tenantId,
            name = storeName.trim(),
            ownerName = fullName.trim(),
            phone = cleanPhone,
            address = address.trim(),
            city = city.trim(),
            state = state.trim(),
            pinCode = cleanPin,
            businessType = businessType.ifBlank { "Kirana & General Store" },
            gstin = cleanGstin,
            invoicePrefix = cleanPrefix,
            subscriptionPlanId = "plan_trial",
            subscriptionStatus = SubscriptionStatus.TRIAL
        )
        val membership = TenantMembershipEntity(
            id = UUID.randomUUID().toString(),
            tenantId = tenantId,
            userId = user.id,
            role = UserRole.OWNER
        )
        val defaultCategories = defaultCategoriesForTenant(tenantId)
        dao.createStoreWithOwnerAtomic(tenant, user, membership, defaultCategories)
        var finalTenant = tenant
        if (ownerUid != null) {
            runCatching { publishStoreToCloud(tenant.copy(cloudEnabled = true), user, membership.id, ownerUid) }
                .onSuccess { finalTenant = tenant.copy(cloudEnabled = true) }
        }
        TenantContext(user = user, tenant = finalTenant, role = UserRole.OWNER)
    }

    suspend fun login(phone: String, password: String): Result<Pair<UserEntity, List<TenantEntity>>> = runCatching {
        ensurePlatformPlansSeeded()
        val cleanPhone = normalizePhone(phone)
        if (cloud.isAvailable) {
            // Online: the cloud is the source of truth for who can sign in and which stores they belong to.
            // Offline or wrong cloud password: fall back to this phone's copy.
            try {
                val uid = cloud.signIn(cleanPhone, password)
                hydrateFromCloud(uid, cleanPhone, password)
            } catch (_: CloudAuthException) {
            }
        }
        val user = dao.getUserByPhone(cleanPhone)
        // Same message for unknown number and wrong password, so the form doesn't reveal which numbers are registered
        if (user == null || !verifyPassword(password, user.passwordHash)) {
            throw IllegalArgumentException("Incorrect mobile number or password")
        }
        val memberships = dao.getActiveMembershipListFallback(user.id)
        if (memberships.isEmpty()) {
            if (user.isSuperAdmin) throw IllegalStateException("This is a platform admin account. Use Admin Login.")
            throw IllegalStateException("Your staff access has been deactivated. Contact the store owner.")
        }
        upgradeLegacyHashIfNeeded(user, password)
        val stores = memberships.mapNotNull { dao.getTenantById(it.tenantId) }
        user to stores
    }

    // --- Platform Admin (app owner) ---

    /** Creates the platform admin on first launch so the console is reachable on a fresh install. */
    suspend fun ensurePlatformAdminSeeded() {
        dao.demoteSuperAdminByPhone(DEMO_OWNER_PHONE)
        if (dao.getFirstSuperAdmin() != null) return
        if (dao.getUserByPhone(DEFAULT_ADMIN_PHONE) != null) return
        dao.insertUser(
            UserEntity(
                id = UUID.randomUUID().toString(),
                fullName = "Platform Admin",
                phone = DEFAULT_ADMIN_PHONE,
                email = "",
                passwordHash = hashPassword(DEFAULT_ADMIN_PASSWORD),
                isSuperAdmin = true
            )
        )
    }

    suspend fun isAdminUsingDefaultPassword(): Boolean {
        if (cloud.isAvailable) return false // cloud admins set their own password in Firebase
        val admin = dao.getFirstSuperAdmin() ?: return false
        return admin.phone == DEFAULT_ADMIN_PHONE && verifyPassword(DEFAULT_ADMIN_PASSWORD, admin.passwordHash)
    }

    suspend fun loginPlatformAdmin(phone: String, password: String): Result<UserEntity> = runCatching {
        ensurePlatformAdminSeeded()
        val cleanPhone = normalizePhone(phone)
        if (cloud.isAvailable) {
            // With the cloud set up, admin access is decided by the cloud (platformAdmins collection), never by this phone
            val uid = try {
                cloud.signIn(cleanPhone, password)
            } catch (e: CloudAuthException) {
                throw IllegalArgumentException(
                    if (e.kind == CloudAuthException.Kind.NETWORK) "Admin sign-in needs internet" else "Invalid admin credentials"
                )
            }
            if (cloud.get("${CloudMappers.ADMINS}/$uid") == null) {
                cloud.signOut()
                throw IllegalArgumentException("This account is not a platform admin")
            }
            val local = dao.getUserByPhone(cleanPhone)
            return@runCatching if (local == null) {
                UserEntity(
                    id = UUID.randomUUID().toString(), fullName = "Platform Admin", phone = cleanPhone,
                    passwordHash = hashPassword(password), isSuperAdmin = true
                ).also { dao.insertUser(it) }
            } else {
                require(local.isSuperAdmin) { "This mobile number is used by a store account on this phone" }
                dao.updateUserPassword(local.id, hashPassword(password))
                dao.getUserById(local.id)!!
            }
        }
        val user = dao.getUserByPhone(cleanPhone)
        if (user == null || !user.isSuperAdmin || !verifyPassword(password, user.passwordHash)) {
            throw IllegalArgumentException("Invalid admin credentials")
        }
        upgradeLegacyHashIfNeeded(user, password)
        user
    }

    suspend fun getAdminUser(userId: String): UserEntity? =
        dao.getUserById(userId)?.takeIf { it.isSuperAdmin }

    suspend fun changeOwnPassword(userId: String, currentPassword: String, newPassword: String): Result<Unit> = runCatching {
        val user = dao.getUserById(userId) ?: throw IllegalStateException("Account not found")
        require(verifyPassword(currentPassword, user.passwordHash)) { "Current password is incorrect" }
        validatePassword(newPassword)
        require(newPassword != currentPassword) { "New password must be different from the current one" }
        if (cloudSignedIn) {
            try {
                cloud.changePassword(user.phone, currentPassword, newPassword)
            } catch (e: CloudAuthException) {
                throw IllegalStateException(if (e.kind == CloudAuthException.Kind.NETWORK) "Connect to the internet to change your password" else e.message)
            }
        }
        dao.updateUserPassword(user.id, hashPassword(newPassword))
    }

    suspend fun updateOwnProfile(userId: String, fullName: String, email: String): Result<Unit> = runCatching {
        require(fullName.isNotBlank()) { "Name is required" }
        dao.updateUserProfile(userId, fullName.trim(), email.trim())
    }

    fun observeTenantUsageStats(actor: UserEntity): Flow<List<TenantUsageStats>> {
        require(actor.isSuperAdmin) { "Super Admin privileges required" }
        return dao.observeTenantUsageStats()
    }

    fun observeAuditLogsForTenantAdmin(actor: UserEntity, tenantId: String): Flow<List<AuditLogEntity>> {
        require(actor.isSuperAdmin) { "Super Admin privileges required" }
        return dao.observeAuditLogsForTenantAdmin(tenantId)
    }

    suspend fun getTenantOwner(actor: UserEntity, tenantId: String): UserEntity? {
        require(actor.isSuperAdmin) { "Super Admin privileges required" }
        dao.getOwnerForTenant(tenantId)?.let { return it }
        if (!cloudSignedIn) return null
        val owner = runCatching {
            cloud.query(CloudMappers.membersCol(tenantId), CloudQuery(whereEqual = "role" to UserRole.OWNER.name))
        }.getOrNull()?.firstOrNull()?.let(CloudMember::from) ?: return null
        return UserEntity(id = owner.userId, fullName = owner.fullName, phone = owner.phone, passwordHash = "")
    }

    suspend fun adminAssignPlan(
        actor: UserEntity,
        tenantId: String,
        planId: String,
        periodDays: Int
    ): Result<Unit> = runCatching {
        require(actor.isSuperAdmin) { "Super Admin privileges required" }
        require(periodDays in 1..3650) { "Period must be between 1 and 3650 days" }
        val tenant = dao.getTenantById(tenantId) ?: throw IllegalArgumentException("Store not found")
        val plan = dao.getSubscriptionPlanById(planId) ?: throw IllegalArgumentException("Plan not found")
        val now = System.currentTimeMillis()
        val isTrial = plan.code == "TRIAL"
        val end = now + periodDays * SubscriptionRules.DAY_MS
        val updated = tenant.copy(
            subscriptionPlanId = plan.id,
            subscriptionStatus = if (isTrial) SubscriptionStatus.TRIAL else SubscriptionStatus.ACTIVE,
            currentPeriodEndsAt = end,
            trialEndsAt = if (isTrial) end else tenant.trialEndsAt,
            updatedAt = now
        )
        dao.updateTenant(updated)
        mirrorTenantAdminFields(updated)
        logAdminAction(actor, tenantId, "ADMIN_PLAN_ASSIGNED", "SUBSCRIPTION", plan.id,
            "${tenant.name}: assigned ${plan.name} for $periodDays days")
    }

    suspend fun adminExtendSubscription(actor: UserEntity, tenantId: String, days: Int): Result<Unit> = runCatching {
        require(actor.isSuperAdmin) { "Super Admin privileges required" }
        require(days in 1..3650) { "Days must be between 1 and 3650" }
        val tenant = dao.getTenantById(tenantId) ?: throw IllegalArgumentException("Store not found")
        val now = System.currentTimeMillis()
        val base = maxOf(now, tenant.currentPeriodEndsAt)
        val status = when (tenant.subscriptionStatus) {
            SubscriptionStatus.TRIAL -> SubscriptionStatus.TRIAL
            else -> SubscriptionStatus.ACTIVE
        }
        val updated = tenant.copy(
            currentPeriodEndsAt = base + days * SubscriptionRules.DAY_MS,
            subscriptionStatus = status,
            updatedAt = now
        )
        dao.updateTenant(updated)
        mirrorTenantAdminFields(updated)
        logAdminAction(actor, tenantId, "ADMIN_SUBSCRIPTION_EXTENDED", "SUBSCRIPTION", tenantId,
            "${tenant.name}: extended by $days days")
    }

    suspend fun adminCancelSubscription(actor: UserEntity, tenantId: String): Result<Unit> = runCatching {
        require(actor.isSuperAdmin) { "Super Admin privileges required" }
        val tenant = dao.getTenantById(tenantId) ?: throw IllegalArgumentException("Store not found")
        val updated = tenant.copy(subscriptionStatus = SubscriptionStatus.CANCELLED, updatedAt = System.currentTimeMillis())
        dao.updateTenant(updated)
        mirrorTenantAdminFields(updated)
        logAdminAction(actor, tenantId, "ADMIN_SUBSCRIPTION_CANCELLED", "SUBSCRIPTION", tenantId,
            "${tenant.name}: subscription cancelled")
    }

    suspend fun adminResetOwnerPassword(actor: UserEntity, tenantId: String, newPassword: String): Result<Unit> = runCatching {
        require(actor.isSuperAdmin) { "Super Admin privileges required" }
        validatePassword(newPassword)
        val tenant = dao.getTenantById(tenantId) ?: throw IllegalArgumentException("Store not found")
        require(!tenant.cloudEnabled) {
            "Cloud stores: passwords are held by Firebase and can only be reset with a server function, which isn't set up yet. The owner can change it from More → Change password."
        }
        val owner = dao.getOwnerForTenant(tenantId) ?: throw IllegalStateException("Store owner not found")
        require(!owner.isSuperAdmin) { "Cannot reset another admin's password" }
        dao.updateUserPassword(owner.id, hashPassword(newPassword))
        logAdminAction(actor, tenantId, "ADMIN_OWNER_PASSWORD_RESET", "USER", owner.id,
            "Password reset for ${owner.fullName} (${owner.phone})")
    }

    /** Admin onboards a shop on the owner's behalf. The owner logs in with the phone and password given here. */
    suspend fun adminCreateStore(
        actor: UserEntity,
        ownerName: String,
        ownerPhone: String,
        ownerPassword: String,
        storeName: String,
        city: String,
        state: String,
        planId: String,
        periodDays: Int,
        loadStarterCatalog: Boolean
    ): Result<TenantEntity> = runCatching {
        require(actor.isSuperAdmin) { "Super Admin privileges required" }
        validatePassword(ownerPassword)
        val cleanPhone = normalizePhone(ownerPhone)
        require(dao.getUserByPhone(cleanPhone) == null) { "An account already exists for $cleanPhone" }
        // Create the owner's cloud login without signing the admin out
        val ownerUid: String? = if (cloudSignedIn) cloudAccountFor(cleanPhone, ownerPassword) else null
        val ctx = registerOwnerAndStore(
            fullName = ownerName,
            phone = cleanPhone,
            email = "",
            password = ownerPassword,
            storeName = storeName,
            address = "",
            city = city,
            state = state,
            pinCode = "",
            businessType = "Kirana & General Store",
            gstin = "",
            invoicePrefix = "",
            useCloud = false
        ).getOrThrow()
        if (loadStarterCatalog) populateStarterKiranaCatalog(ctx)
        adminAssignPlan(actor, ctx.tenant.id, planId, periodDays).getOrThrow()
        if (ownerUid != null) {
            val t = dao.getTenantById(ctx.tenant.id)!!.copy(cloudEnabled = true)
            val membership = dao.getActiveMembership(t.id, ctx.user.id)!!
            publishStoreToCloud(t, ctx.user, membership.id, ownerUid)
            dao.observeCategories(t.id).first().forEach {
                cloud.write("${CloudMappers.categoriesCol(t.id)}/${it.id}", CloudMappers.categoryToMap(it))
            }
            dao.observeAllProducts(t.id).first().forEach {
                cloud.write("${CloudMappers.productsCol(t.id)}/${it.id}", CloudMappers.productToMap(it))
            }
        }
        logAdminAction(actor, ctx.tenant.id, "ADMIN_STORE_CREATED", "TENANT", ctx.tenant.id,
            "Onboarded ${ctx.tenant.name} for ${ctx.user.fullName} (${ctx.user.phone})")
        dao.getTenantById(ctx.tenant.id) ?: ctx.tenant
    }

    private suspend fun logAdminAction(
        actor: UserEntity,
        tenantId: String,
        action: String,
        entityType: String,
        entityId: String,
        details: String
    ) {
        val log = AuditLogEntity(
            id = UUID.randomUUID().toString(),
            tenantId = tenantId,
            actorUserId = actor.id,
            actorName = actor.fullName,
            action = action,
            entityType = entityType,
            entityId = entityId,
            details = details
        )
        dao.insertAuditLog(log)
        mirrorAudit(log)
    }

    suspend fun resolveTenantContext(userId: String, tenantId: String): TenantContext? {
        val user = dao.getUserById(userId) ?: return null
        val tenant = dao.getTenantById(tenantId) ?: return null
        val membership = dao.getActiveMembership(tenantId, userId) ?: return null
        return TenantContext(user = user, tenant = tenant, role = membership.role)
    }

    fun observeStoresForUser(userId: String): Flow<List<TenantEntity>> = dao.observeStoresForUser(userId)
    fun observeTenant(tenantId: String): Flow<TenantEntity?> = dao.observeTenant(tenantId)
    fun observeCategories(tenantId: String): Flow<List<CategoryEntity>> = dao.observeCategories(tenantId)
    fun observeActiveProducts(tenantId: String): Flow<List<ProductEntity>> = dao.observeActiveProducts(tenantId)
    fun observeAllProducts(tenantId: String): Flow<List<ProductEntity>> = dao.observeAllProducts(tenantId)
    fun observeCustomers(tenantId: String): Flow<List<CustomerEntity>> = dao.observeCustomers(tenantId)
    fun observeCustomerCreditTransactions(tenantId: String, customerId: String): Flow<List<CustomerCreditTransactionEntity>> =
        dao.observeCustomerCreditTransactions(tenantId, customerId)
    fun observeCustomerBills(tenantId: String, customerId: String): Flow<List<BillEntity>> =
        dao.observeCustomerBills(tenantId, customerId)
    fun observeBillsWithDetails(tenantId: String): Flow<List<BillWithDetails>> = dao.observeBillsWithDetails(tenantId)
    fun observeBillWithDetails(tenantId: String, billId: String): Flow<BillWithDetails?> =
        dao.observeBillWithDetails(tenantId, billId)
    fun observeStockMovements(tenantId: String): Flow<List<StockMovementEntity>> = dao.observeStockMovements(tenantId)
    fun observeStaffForTenant(tenantId: String): Flow<List<StaffMemberSummary>> = dao.observeStaffForTenant(tenantId)
    fun observeTenantAuditLogs(tenantId: String): Flow<List<AuditLogEntity>> = dao.observeTenantAuditLogs(tenantId)
    fun observeSubscriptionPlans(): Flow<List<SubscriptionPlanEntity>> = dao.observeSubscriptionPlans()
    fun observeAllSubscriptionPlans(): Flow<List<SubscriptionPlanEntity>> = dao.observeAllSubscriptionPlans()

    // Public Customer View (strictly public catalog & token-authorized receipt)
    fun observePublicTenants(): Flow<List<TenantEntity>> = dao.observePublicTenants()
    fun observePublicProductsForTenant(tenantId: String): Flow<List<ProductEntity>> =
        dao.observePublicProductsForTenant(tenantId)
    suspend fun getPublicReceiptByToken(token: String): BillWithDetails? = dao.getBillByReceiptToken(token)
    suspend fun getTenantById(tenantId: String): TenantEntity? = dao.getTenantById(tenantId)

    // Super Admin
    fun observeAllTenantsForSuperAdmin(actor: UserEntity): Flow<List<TenantEntity>> {
        require(actor.isSuperAdmin) { "Super Admin privileges required" }
        return dao.observeAllTenantsForSuperAdmin()
    }
    fun observeAllAuditLogsForSuperAdmin(actor: UserEntity): Flow<List<AuditLogEntity>> {
        require(actor.isSuperAdmin) { "Super Admin privileges required" }
        return dao.observeAllAuditLogsForSuperAdmin()
    }
    fun observeGlobalBillCount(): Flow<Int> = dao.observeGlobalBillCount()
    fun observeGlobalGmvPaise(): Flow<Long> = dao.observeGlobalGmvPaise()

    suspend fun toggleTenantSuspension(actor: UserEntity, tenantId: String, suspended: Boolean): Result<Unit> = runCatching {
        require(actor.isSuperAdmin) { "Super Admin privileges required" }
        val tenant = dao.getTenantById(tenantId) ?: throw IllegalArgumentException("Store not found")
        val updated = tenant.copy(isSuspended = suspended, updatedAt = System.currentTimeMillis())
        dao.updateTenant(updated)
        mirrorTenantAdminFields(updated)
        logAdminAction(
            actor, tenantId,
            if (suspended) "TENANT_SUSPENDED" else "TENANT_ACTIVATED",
            "TENANT", tenantId,
            "${tenant.name} status set to ${if (suspended) "Suspended" else "Active"}"
        )
    }

    suspend fun updateSubscriptionPlanConfig(actor: UserEntity, plan: SubscriptionPlanEntity): Result<Unit> = runCatching {
        require(actor.isSuperAdmin) { "Super Admin privileges required" }
        require(plan.name.isNotBlank()) { "Plan name is required" }
        require(plan.monthlyPricePaise >= 0 && plan.yearlyPricePaise >= 0) { "Prices cannot be negative" }
        require(plan.maxStaff >= 1) { "Plan must allow at least 1 team member" }
        require(plan.maxProducts >= 1) { "Plan must allow at least 1 product" }
        require(plan.code != "TRIAL" || plan.isActive) { "The free trial plan cannot be deactivated" }
        dao.updateSubscriptionPlan(plan)
        if (cloudSignedIn) cloud.write("${CloudMappers.PLANS}/${plan.id}", CloudMappers.planToMap(plan))
        logAdminAction(actor, "platform", "ADMIN_PLAN_UPDATED", "PLAN", plan.id,
            "${plan.name}: ${PricingCalculator.formatInr(plan.monthlyPricePaise)}/mo, ${plan.maxStaff} staff, ${plan.maxProducts} SKUs")
    }

    // --- Store Settings & Subscription ---
    suspend fun updateStoreSettings(ctx: TenantContext, updated: TenantEntity): Result<Unit> = runCatching {
        ctx.requirePermission(Permission.MANAGE_STORE_SETTINGS)
        require(updated.id == ctx.tenant.id) { "Tenant mismatch" }
        require(updated.upiId.isBlank() || com.example.util.UpiPayment.isValidVpa(updated.upiId)) {
            "Enter a valid UPI ID, e.g. yourname@okaxis or 9876543210@paytm"
        }
        // Subscription and suspension are controlled by the platform admin, never by store settings
        val current = dao.getTenantById(ctx.tenant.id) ?: throw IllegalStateException("Store not found")
        dao.updateTenant(
            updated.copy(
                upiId = updated.upiId.trim(),
                subscriptionPlanId = current.subscriptionPlanId,
                subscriptionStatus = current.subscriptionStatus,
                trialEndsAt = current.trialEndsAt,
                currentPeriodEndsAt = current.currentPeriodEndsAt,
                isSuspended = current.isSuspended,
                nextBillSequence = current.nextBillSequence,
                cloudEnabled = current.cloudEnabled,
                updatedAt = System.currentTimeMillis()
            )
        )
        dao.insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                tenantId = ctx.tenant.id,
                actorUserId = ctx.user.id,
                actorName = ctx.user.fullName,
                action = "STORE_SETTINGS_UPDATED",
                entityType = "TENANT",
                entityId = ctx.tenant.id,
                details = "Updated settings for ${updated.name}"
            )
        )
    }

    /**
     * Store owners request a plan; the platform admin approves it after payment is received.
     * entityId carries "planId:periodDays" so the admin can approve in one tap.
     */
    suspend fun requestPlanChange(
        ctx: TenantContext,
        planId: String,
        annualBilling: Boolean
    ): Result<Unit> = runCatching {
        ctx.requirePermission(Permission.MANAGE_SUBSCRIPTION)
        val plan = dao.getSubscriptionPlanById(planId) ?: throw IllegalArgumentException("Plan not found")
        require(plan.code != "TRIAL") { "The free trial cannot be requested again" }
        val days = if (annualBilling) 365 else 30
        val price = if (annualBilling) plan.yearlyPricePaise else plan.monthlyPricePaise
        dao.insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                tenantId = ctx.tenant.id,
                actorUserId = ctx.user.id,
                actorName = ctx.user.fullName,
                action = PLAN_REQUEST_ACTION,
                entityType = "SUBSCRIPTION_REQUEST",
                entityId = "${plan.id}:$days",
                details = "${ctx.tenant.name} requested ${plan.name} (${if (annualBilling) "Yearly" else "Monthly"}, ${PricingCalculator.formatInr(price)})"
            )
        )
    }

    fun observePendingPlanRequests(): Flow<List<AuditLogEntity>> = dao.observePendingPlanRequests()
    fun observePendingPlanRequestsForTenant(tenantId: String): Flow<List<AuditLogEntity>> =
        dao.observePendingPlanRequestsForTenant(tenantId)

    suspend fun adminRejectPlanRequest(actor: UserEntity, request: AuditLogEntity): Result<Unit> = runCatching {
        require(actor.isSuperAdmin) { "Super Admin privileges required" }
        logAdminAction(actor, request.tenantId, "ADMIN_PLAN_REQUEST_REJECTED", "SUBSCRIPTION_REQUEST", request.id,
            "Rejected: ${request.details}")
    }

    suspend fun adminApprovePlanRequest(actor: UserEntity, request: AuditLogEntity): Result<Unit> = runCatching {
        val (planId, days) = request.entityId.split(":").let { it[0] to (it.getOrNull(1)?.toIntOrNull() ?: 30) }
        adminAssignPlan(actor, request.tenantId, planId, days).getOrThrow()
    }

    // --- Staff Management ---
    suspend fun addStaffMember(
        ctx: TenantContext,
        fullName: String,
        phone: String,
        password: String,
        role: UserRole
    ): Result<Unit> = runCatching {
        ctx.requirePermission(Permission.MANAGE_STAFF)
        require(fullName.isNotBlank()) { "Staff name is required" }
        val cleanPhone = normalizePhone(phone)
        require(password.length >= 4) { "PIN/Password must be at least 4 characters" }
        val plan = dao.getSubscriptionPlanById(ctx.tenant.subscriptionPlanId)
        if (plan != null) {
            require(dao.countActiveMembers(ctx.tenant.id) < plan.maxStaff) {
                "Your ${plan.name} plan allows ${plan.maxStaff} team members. Upgrade your plan to add more."
            }
        }

        val existingUser = dao.getUserByPhone(cleanPhone)
        require(existingUser?.isSuperAdmin != true) { "This mobile number cannot be added as staff" }
        val staffUser = existingUser ?: UserEntity(
            id = UUID.randomUUID().toString(),
            fullName = fullName.trim(),
            phone = cleanPhone,
            passwordHash = hashPassword(password),
            isSuperAdmin = false
        ).also { dao.insertUser(it) }

        val existingMem = dao.getMembershipAnyStatus(ctx.tenant.id, staffUser.id)
        require(existingMem == null || !existingMem.isActive) { "User is already an active staff member of this store" }

        // Cloud stores: the staff member needs their own cloud login so they can sign in on any phone
        val staffUid: String? = if (ctx.tenant.cloudEnabled && cloud.isAvailable) cloudAccountFor(cleanPhone, password) else null

        val membership = TenantMembershipEntity(
            id = existingMem?.id ?: UUID.randomUUID().toString(),
            tenantId = ctx.tenant.id,
            userId = staffUser.id,
            role = role,
            isActive = true,
            createdAt = existingMem?.createdAt ?: System.currentTimeMillis()
        )
        // A previously deactivated person is re-activated instead of hitting the unique (store, user) rule
        if (existingMem != null) dao.upsertMembership(membership) else dao.insertMembership(membership)
        if (staffUid != null) {
            cloud.write(
                "${CloudMappers.membersCol(ctx.tenant.id)}/$staffUid",
                CloudMember(staffUid, membership.id, ctx.tenant.id, staffUser.id, staffUser.fullName, staffUser.phone, role.name, true, membership.createdAt).toMap()
            )
        }
        dao.insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                tenantId = ctx.tenant.id,
                actorUserId = ctx.user.id,
                actorName = ctx.user.fullName,
                action = "STAFF_ADDED",
                entityType = "USER",
                entityId = staffUser.id,
                details = "Added ${staffUser.fullName} as ${role.label}"
            )
        )
    }

    suspend fun updateStaffRole(
        ctx: TenantContext,
        membershipId: String,
        role: UserRole,
        isActive: Boolean
    ): Result<Unit> = runCatching {
        ctx.requirePermission(Permission.MANAGE_STAFF)
        val target = dao.observeStaffForTenant(ctx.tenant.id).firstOrNull().orEmpty()
            .firstOrNull { it.membershipId == membershipId }
            ?: throw IllegalArgumentException("Staff membership not found in active store")
        require(target.userId != ctx.user.id) { "You cannot change your own role or access" }
        require(target.role != UserRole.OWNER) { "The store owner's access cannot be changed here" }
        require(role != UserRole.OWNER) { "Only one owner is allowed per store" }
        if (isActive && !target.isActive) {
            val plan = dao.getSubscriptionPlanById(ctx.tenant.subscriptionPlanId)
            if (plan != null) {
                require(dao.countActiveMembers(ctx.tenant.id) < plan.maxStaff) {
                    "Your ${plan.name} plan allows ${plan.maxStaff} team members"
                }
            }
        }
        val updated = dao.updateMembershipRoleAndStatus(ctx.tenant.id, membershipId, role, isActive)
        require(updated > 0) { "Staff membership not found in active store" }
        if (ctx.tenant.cloudEnabled && cloudSignedIn) {
            // Works offline too: the query falls back to the phone's cache and the write is queued
            runCatching {
                cloud.query(CloudMappers.membersCol(ctx.tenant.id), CloudQuery(whereEqual = "membershipId" to membershipId))
            }.getOrNull()?.forEach { doc ->
                cloud.write("${CloudMappers.membersCol(ctx.tenant.id)}/${doc.id}", mapOf("role" to role.name, "isActive" to isActive))
            }
        }
        dao.insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                tenantId = ctx.tenant.id,
                actorUserId = ctx.user.id,
                actorName = ctx.user.fullName,
                action = "STAFF_UPDATED",
                entityType = "USER",
                entityId = target.userId,
                details = "${target.fullName}: ${role.label}, ${if (isActive) "active" else "deactivated"}"
            )
        )
    }

    // --- Categories & Products ---
    suspend fun addCategory(ctx: TenantContext, name: String): Result<Unit> = runCatching {
        ctx.requirePermission(Permission.EDIT_PRODUCTS)
        require(name.isNotBlank()) { "Category name cannot be empty" }
        dao.upsertCategory(
            CategoryEntity(
                id = UUID.randomUUID().toString(),
                tenantId = ctx.tenant.id,
                name = name.trim()
            )
        )
    }

    /** A fresh in-store EAN-13 that no product in this store uses yet. */
    suspend fun generateUniqueBarcode(ctx: TenantContext): String {
        repeat(20) {
            val code = com.example.util.BarcodeTools.newInStoreEan13()
            if (dao.findAnyProductByBarcode(ctx.tenant.id, code) == null) return code
        }
        throw IllegalStateException("Could not generate a unique barcode, please try again")
    }

    /** Gives every active product without a barcode its own in-store barcode. Returns how many were assigned. */
    suspend fun assignMissingBarcodes(ctx: TenantContext): Result<Int> = runCatching {
        ctx.requirePermission(Permission.EDIT_PRODUCTS)
        val missing = dao.observeActiveProducts(ctx.tenant.id).firstOrNull().orEmpty().filter { it.barcode.isNullOrBlank() }
        missing.forEach { p ->
            dao.updateProduct(p.copy(barcode = generateUniqueBarcode(ctx), updatedAt = System.currentTimeMillis()))
        }
        if (missing.isNotEmpty()) {
            dao.insertAuditLog(
                AuditLogEntity(
                    id = UUID.randomUUID().toString(),
                    tenantId = ctx.tenant.id,
                    actorUserId = ctx.user.id,
                    actorName = ctx.user.fullName,
                    action = "BARCODES_GENERATED",
                    entityType = "PRODUCT",
                    entityId = ctx.tenant.id,
                    details = "Generated barcodes for ${missing.size} products"
                )
            )
        }
        missing.size
    }

    suspend fun findProductByBarcode(ctx: TenantContext, barcode: String): ProductEntity? {
        return dao.findProductByBarcode(ctx.tenant.id, barcode.trim())
    }

    suspend fun saveProduct(
        ctx: TenantContext,
        existingId: String?,
        name: String,
        description: String,
        sku: String,
        barcode: String?,
        categoryName: String,
        brand: String,
        purchasePricePaise: Long,
        sellingPricePaise: Long,
        mrpPaise: Long?,
        taxRatePercent: BigDecimal,
        rateQuantity: BigDecimal,
        rateUnit: UnitType,
        baseUnit: UnitType,
        isLoose: Boolean,
        quickQuantitiesCsv: String,
        initialOrCurrentStock: BigDecimal,
        minStockLevel: BigDecimal,
        isPublicVisible: Boolean
    ): Result<ProductEntity> = runCatching {
        ctx.requirePermission(Permission.EDIT_PRODUCTS)
        require(name.isNotBlank()) { "Product name is required" }
        require(sellingPricePaise > 0L) { "Selling price must be greater than zero" }
        require(rateQuantity > BigDecimal.ZERO) { "Rate quantity must be positive" }
        require(rateUnit.dimension == baseUnit.dimension) {
            "Rate unit (${rateUnit.displayName}) must match stock unit (${baseUnit.displayName})"
        }
        val cleanBarcode = barcode?.trim()?.ifBlank { null }
        if (cleanBarcode != null) {
            val conflict = dao.findAnyProductByBarcode(ctx.tenant.id, cleanBarcode)
            if (conflict != null && conflict.id != existingId) {
                throw IllegalArgumentException("Barcode $cleanBarcode is already assigned to ${conflict.name}")
            }
        }

        val now = System.currentTimeMillis()
        if (existingId == null) {
            val plan = dao.getSubscriptionPlanById(ctx.tenant.subscriptionPlanId)
            if (plan != null) {
                require(dao.countActiveProducts(ctx.tenant.id) < plan.maxProducts) {
                    "Your ${plan.name} plan allows ${plan.maxProducts} products. Upgrade to add more."
                }
            }
            val product = ProductEntity(
                id = UUID.randomUUID().toString(),
                tenantId = ctx.tenant.id,
                name = name.trim(),
                description = description.trim(),
                sku = sku.trim().ifBlank { "SKU-${now % 100000}" },
                barcode = cleanBarcode,
                categoryName = categoryName.trim().ifBlank { "General" },
                brand = brand.trim(),
                purchasePricePaise = purchasePricePaise,
                sellingPricePaise = sellingPricePaise,
                mrpPaise = mrpPaise,
                taxRatePercent = taxRatePercent,
                rateQuantity = rateQuantity,
                rateUnit = rateUnit,
                baseUnit = baseUnit,
                isLoose = isLoose,
                quickQuantitiesCsv = quickQuantitiesCsv,
                stockQuantity = initialOrCurrentStock.coerceAtLeast(BigDecimal.ZERO),
                minStockLevel = minStockLevel.coerceAtLeast(BigDecimal.ZERO),
                isActive = true,
                isPublicVisible = isPublicVisible,
                createdAt = now,
                updatedAt = now
            )
            dao.insertProduct(product)
            if (product.stockQuantity > BigDecimal.ZERO) {
                dao.insertStockMovement(
                    StockMovementEntity(
                        id = UUID.randomUUID().toString(),
                        tenantId = ctx.tenant.id,
                        productId = product.id,
                        productNameSnapshot = product.name,
                        reason = StockMovementReason.OPENING,
                        quantityDelta = product.stockQuantity,
                        balanceAfter = product.stockQuantity,
                        unit = product.baseUnit,
                        note = "Opening inventory",
                        createdByUserId = ctx.user.id,
                        createdAt = now
                    )
                )
            }
            product
        } else {
            val existing = dao.getProductById(ctx.tenant.id, existingId)
                ?: throw SecurityException("Product does not belong to active store")
            val updated = existing.copy(
                name = name.trim(),
                description = description.trim(),
                sku = sku.trim(),
                barcode = cleanBarcode,
                categoryName = categoryName.trim().ifBlank { "General" },
                brand = brand.trim(),
                purchasePricePaise = purchasePricePaise,
                sellingPricePaise = sellingPricePaise,
                mrpPaise = mrpPaise,
                taxRatePercent = taxRatePercent,
                rateQuantity = rateQuantity,
                rateUnit = rateUnit,
                baseUnit = baseUnit,
                isLoose = isLoose,
                quickQuantitiesCsv = quickQuantitiesCsv,
                minStockLevel = minStockLevel.coerceAtLeast(BigDecimal.ZERO),
                isPublicVisible = isPublicVisible,
                updatedAt = now
            )
            dao.updateProduct(updated)
            updated
        }
    }

    suspend fun archiveProduct(ctx: TenantContext, productId: String, active: Boolean): Result<Unit> = runCatching {
        ctx.requirePermission(Permission.EDIT_PRODUCTS)
        val rows = dao.setProductActive(ctx.tenant.id, productId, active, System.currentTimeMillis())
        require(rows > 0) { "Product not found in active store" }
    }

    suspend fun importProductsCsv(ctx: TenantContext, csvText: String): Result<Int> = runCatching {
        ctx.requirePermission(Permission.EDIT_PRODUCTS)
        val lines = csvText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        require(lines.isNotEmpty()) { "CSV content is empty" }
        var imported = 0
        for ((index, line) in lines.withIndex()) {
            if (index == 0 && line.lowercase().startsWith("name,")) continue
            val cols = line.split(",").map { it.trim() }
            if (cols.size < 3) continue
            val name = cols[0]
            val sellingPaise = PricingCalculator.rupeesStringToPaise(cols[1]) ?: continue
            val unitStr = cols.getOrNull(2)?.uppercase() ?: "PIECE"
            val unit = UnitType.entries.firstOrNull {
                it.name == unitStr || it.shortLabel.equals(unitStr, ignoreCase = true)
            } ?: UnitType.PIECE
            val isLoose = cols.getOrNull(3)?.equals("true", ignoreCase = true)
                ?: (unit == UnitType.KILOGRAM || unit == UnitType.GRAM || unit == UnitType.LITER)
            val stock = cols.getOrNull(4)?.toBigDecimalOrNull() ?: BigDecimal("20")
            val barcode = cols.getOrNull(5)?.ifBlank { null }
            val category = cols.getOrNull(6)?.ifBlank { "General" } ?: "General"
            val res = saveProduct(
                ctx = ctx,
                existingId = null,
                name = name,
                description = "",
                sku = "",
                barcode = barcode,
                categoryName = category,
                brand = "",
                purchasePricePaise = (sellingPaise * 85) / 100,
                sellingPricePaise = sellingPaise,
                mrpPaise = null,
                taxRatePercent = BigDecimal.ZERO,
                rateQuantity = BigDecimal.ONE,
                rateUnit = unit,
                baseUnit = unit,
                isLoose = isLoose,
                quickQuantitiesCsv = if (isLoose && unit.dimension == com.example.domain.UnitDimension.WEIGHT) "100g,250g,500g,1kg,2kg" else "",
                initialOrCurrentStock = stock,
                minStockLevel = BigDecimal("5"),
                isPublicVisible = true
            )
            if (res.isSuccess) imported++
        }
        require(imported > 0) { "No valid product rows found. Format: name,price,unit,isLoose,stock,barcode,category" }
        imported
    }

    // --- Inventory Adjustments ---
    suspend fun adjustStock(
        ctx: TenantContext,
        productId: String,
        reason: StockMovementReason,
        quantityDelta: BigDecimal,
        note: String
    ): Result<Unit> = runCatching {
        ctx.requirePermission(Permission.ADJUST_INVENTORY)
        require(quantityDelta.compareTo(BigDecimal.ZERO) != 0) { "Stock adjustment cannot be zero" }
        dao.adjustStockAtomic(
            tenantId = ctx.tenant.id,
            productId = productId,
            reason = reason,
            quantityDelta = quantityDelta,
            note = note.trim(),
            actorUserId = ctx.user.id,
            actorName = ctx.user.fullName
        )
    }

    // --- Customers & Khata ---
    suspend fun addCustomer(
        ctx: TenantContext,
        name: String,
        phone: String,
        address: String,
        notes: String
    ): Result<CustomerEntity> = runCatching {
        ctx.requirePermission(Permission.MANAGE_CUSTOMERS)
        require(name.isNotBlank()) { "Customer name is required" }
        require(phone.trim().length >= 10) { "Valid 10-digit phone number is required" }
        val now = System.currentTimeMillis()
        val customer = CustomerEntity(
            id = UUID.randomUUID().toString(),
            tenantId = ctx.tenant.id,
            name = name.trim(),
            phone = phone.trim(),
            address = address.trim(),
            notes = notes.trim(),
            createdAt = now,
            updatedAt = now
        )
        dao.insertCustomer(customer)
        customer
    }

    suspend fun recordKhataPayment(
        ctx: TenantContext,
        customerId: String,
        amountPaise: Long,
        method: PaymentMethod,
        note: String
    ): Result<Unit> = runCatching {
        ctx.requirePermission(Permission.MANAGE_CUSTOMERS)
        dao.recordKhataPaymentAtomic(
            tenantId = ctx.tenant.id,
            customerId = customerId,
            amountPaise = amountPaise,
            method = method,
            note = note,
            actorUserId = ctx.user.id,
            actorName = ctx.user.fullName
        )
    }

    // --- Billing / POS ---
    suspend fun completeBill(
        ctx: TenantContext,
        idempotencyKey: String,
        customerId: String?,
        lines: List<CartLineDraft>,
        billDiscountPaise: Long,
        payments: List<PaymentLineDraft>,
        isOfflineMode: Boolean,
        notes: String = ""
    ): Result<BillEntity> = runCatching {
        ctx.requirePermission(Permission.CREATE_BILL)
        require(lines.isNotEmpty()) { "Add at least one item to complete the bill" }
        require(!ctx.tenant.isSuspended) { "Store access is suspended. Contact platform support." }
        require(SubscriptionRules.canBill(ctx.tenant)) {
            "Your subscription has expired. Renew your plan to continue billing."
        }

        val billItems = lines.map { line ->
            val calc = PricingCalculator.calculateLine(
                quantity = line.quantity,
                quantityUnit = line.quantityUnit,
                ratePricePaise = line.ratePricePaise,
                rateQuantity = line.rateQuantity,
                rateUnit = line.rateUnit,
                discountPaise = line.discountPaise,
                taxRatePercent = line.taxRatePercent
            )
            BillItemEntity(
                id = UUID.randomUUID().toString(),
                tenantId = ctx.tenant.id,
                billId = "",
                productId = line.productId,
                productNameSnapshot = line.productName,
                quantity = line.quantity,
                quantityUnit = line.quantityUnit,
                ratePricePaise = line.ratePricePaise,
                rateQuantity = line.rateQuantity,
                rateUnit = line.rateUnit,
                discountPaise = calc.discountPaise,
                taxRatePercent = line.taxRatePercent,
                taxPaise = calc.taxPaise,
                lineTotalPaise = calc.netTotalPaise
            )
        }

        val subtotal = billItems.sumOf { it.lineTotalPaise + it.discountPaise - it.taxPaise }
        val itemDiscounts = billItems.sumOf { it.discountPaise }
        val taxTotal = billItems.sumOf { it.taxPaise }
        val preBillDiscountTotal = (subtotal - itemDiscounts + taxTotal).coerceAtLeast(0L)
        val appliedBillDiscount = minOf(billDiscountPaise.coerceAtLeast(0L), preBillDiscountTotal)
        val grandTotal = (preBillDiscountTotal - appliedBillDiscount).coerceAtLeast(0L)

        val validPayments = payments.filter { it.amountPaise > 0L }
        // UPI reference (UTR/RRN) is 12 digits; the same UTR can't pay for two bills
        validPayments.filter { it.method == PaymentMethod.UPI && it.reference.isNotBlank() }.forEach { p ->
            val utr = p.reference.trim()
            require(utr.length == 12 && utr.all { it.isDigit() }) { "UPI reference (UTR) must be 12 digits" }
            if (dao.findBillByIdempotencyKey(ctx.tenant.id, idempotencyKey) == null) {
                dao.findBillNumberByUpiReference(ctx.tenant.id, utr)?.let { used ->
                    throw IllegalArgumentException("UTR $utr was already used for bill $used. Check the payment again.")
                }
            }
        }
        require(validPayments.isNotEmpty()) { "Enter at least one payment amount" }
        val totalTendered = validPayments.sumOf { it.amountPaise }
        val khataTendered = validPayments.filter { it.method == PaymentMethod.KHATA }.sumOf { it.amountPaise }
        val nonKhataTendered = totalTendered - khataTendered

        if (khataTendered > 0L && customerId == null) {
            throw IllegalArgumentException("Select a customer to record Credit / Khata payment")
        }
        require(totalTendered >= grandTotal) {
            "Payment total (${PricingCalculator.formatInr(totalTendered)}) is less than Grand Total (${PricingCalculator.formatInr(grandTotal)})"
        }

        val cashTendered = validPayments.filter { it.method == PaymentMethod.CASH }.sumOf { it.amountPaise }
        val excess = (totalTendered - grandTotal).coerceAtLeast(0L)
        val changeDue = minOf(excess, cashTendered)
        val netPaidNonKhata = (nonKhataTendered - changeDue).coerceAtLeast(0L)

        val paymentStatus = when {
            khataTendered == grandTotal -> PaymentStatus.UNPAID
            khataTendered > 0L -> PaymentStatus.PARTIALLY_PAID
            else -> PaymentStatus.PAID
        }

        val paymentEntities = validPayments.map {
            BillPaymentEntity(
                id = UUID.randomUUID().toString(),
                tenantId = ctx.tenant.id,
                billId = "",
                method = it.method,
                amountPaise = it.amountPaise,
                reference = it.reference
            )
        }

        dao.completeBillAtomic(
            tenantId = ctx.tenant.id,
            idempotencyKey = idempotencyKey,
            cashierUserId = ctx.user.id,
            cashierName = ctx.user.fullName,
            customerId = customerId,
            items = billItems,
            payments = paymentEntities,
            subtotalPaise = subtotal,
            itemDiscountPaise = itemDiscounts,
            billDiscountPaise = appliedBillDiscount,
            taxPaise = taxTotal,
            grandTotalPaise = grandTotal,
            paidPaise = netPaidNonKhata,
            changeDuePaise = changeDue,
            paymentStatus = paymentStatus,
            syncStatus = if (ctx.tenant.cloudEnabled) SyncStatus.PENDING_SYNC else if (isOfflineMode) SyncStatus.OFFLINE else SyncStatus.SYNCED,
            notes = notes,
            deviceCode = if (ctx.tenant.cloudEnabled) deviceCode else null
        )
    }

    suspend fun voidOrRefundBill(
        ctx: TenantContext,
        billId: String,
        newStatus: BillStatus,
        reasonNote: String
    ): Result<Unit> = runCatching {
        ctx.requirePermission(Permission.VOID_OR_REFUND_BILL)
        dao.voidOrRefundBillAtomic(
            tenantId = ctx.tenant.id,
            billId = billId,
            newStatus = newStatus,
            actorUserId = ctx.user.id,
            actorName = ctx.user.fullName,
            reasonNote = reasonNote.ifBlank { "Bill ${newStatus.label}" }
        )
    }

    suspend fun syncPendingOfflineBills(ctx: TenantContext): Result<Int> = runCatching {
        val bills = dao.getOfflineBillsSnapshot(ctx.tenant.id)
        var synced = 0
        for (bill in bills) {
            dao.updateBillSyncStatus(ctx.tenant.id, bill.id, SyncStatus.SYNCED)
            synced++
        }
        synced
    }

    // --- Optional Starter Kirana Catalog & Multi-Tenant Demo Sandbox ---
    suspend fun populateStarterKiranaCatalog(ctx: TenantContext): Result<Int> = runCatching {
        ctx.requirePermission(Permission.EDIT_PRODUCTS)
        val items = starterKiranaProducts(ctx.tenant.id)
        var added = 0
        for (p in items) {
            val res = saveProduct(
                ctx = ctx,
                existingId = null,
                name = p.name,
                description = p.description,
                sku = p.sku,
                barcode = p.barcode,
                categoryName = p.categoryName,
                brand = p.brand,
                purchasePricePaise = p.purchasePricePaise,
                sellingPricePaise = p.sellingPricePaise,
                mrpPaise = p.mrpPaise,
                taxRatePercent = p.taxRatePercent,
                rateQuantity = p.rateQuantity,
                rateUnit = p.rateUnit,
                baseUnit = p.baseUnit,
                isLoose = p.isLoose,
                quickQuantitiesCsv = p.quickQuantitiesCsv,
                initialOrCurrentStock = p.stockQuantity,
                minStockLevel = p.minStockLevel,
                isPublicVisible = true
            )
            if (res.isSuccess) added++
        }
        added
    }

    /**
     * Explicit Multi-Tenant Sandbox Setup (user-initiated from Auth screen)
     * Creates two isolated tenants ("Sharma Kirana Store" & "Gupta General Store") + Super Admin capability
     * so users can test multi-store switching, loose-item POS, barcode scanning, and strict tenant isolation.
     */
    suspend fun initializeMultiTenantDemoSandbox(): Result<TenantContext> = runCatching {
        ensurePlatformPlansSeeded()
        val ownerPhone = "9876543210"
        val existingOwner = dao.getUserByPhone(ownerPhone)
        if (existingOwner != null) {
            val stores = dao.getActiveMembershipListFallback(existingOwner.id)
            val firstTenantId = stores.firstOrNull()?.tenantId
                ?: throw IllegalStateException("Demo store missing")
            return@runCatching resolveTenantContext(existingOwner.id, firstTenantId)
                ?: throw IllegalStateException("Cannot resolve demo tenant context")
        }

        val ownerId = UUID.randomUUID().toString()
        val owner = UserEntity(
            id = ownerId,
            fullName = "Rajesh Sharma",
            phone = ownerPhone,
            email = "rajesh@sharmakirana.in",
            passwordHash = hashPassword("1234"),
            isSuperAdmin = false
        )
        dao.insertUser(owner)

        // Tenant A: Sharma Kirana Store
        val tenantAId = UUID.randomUUID().toString()
        val tenantA = TenantEntity(
            id = tenantAId,
            name = "Sharma Kirana Store",
            ownerName = "Rajesh Sharma",
            phone = ownerPhone,
            address = "14, Johari Bazar Road",
            city = "Jaipur",
            state = "Rajasthan",
            pinCode = "302003",
            gstin = "08AABCS1429B1Z5",
            invoicePrefix = "SH",
            subscriptionPlanId = "plan_pro",
            subscriptionStatus = SubscriptionStatus.ACTIVE
        )
        dao.insertTenant(tenantA)
        dao.insertMembership(
            TenantMembershipEntity(
                id = UUID.randomUUID().toString(),
                tenantId = tenantAId,
                userId = ownerId,
                role = UserRole.OWNER
            )
        )
        dao.insertCategories(defaultCategoriesForTenant(tenantAId))

        // Tenant B: Gupta General Store (isolated store with different catalog & prices)
        val tenantBId = UUID.randomUUID().toString()
        val tenantB = TenantEntity(
            id = tenantBId,
            name = "Gupta General Store",
            ownerName = "Rajesh Sharma",
            phone = "9876500001",
            address = "88, Civil Lines Market",
            city = "Lucknow",
            state = "Uttar Pradesh",
            pinCode = "226001",
            invoicePrefix = "GG",
            subscriptionPlanId = "plan_trial",
            subscriptionStatus = SubscriptionStatus.TRIAL
        )
        dao.insertTenant(tenantB)
        dao.insertMembership(
            TenantMembershipEntity(
                id = UUID.randomUUID().toString(),
                tenantId = tenantBId,
                userId = ownerId,
                role = UserRole.MANAGER
            )
        )
        dao.insertCategories(defaultCategoriesForTenant(tenantBId))

        val ctxA = TenantContext(user = owner, tenant = tenantA, role = UserRole.OWNER)
        populateStarterKiranaCatalog(ctxA)
        addCustomer(ctxA, "Amit Verma", "9811223344", "Sector 4, Malviya Nagar", "Monthly Khata customer")
        addCustomer(ctxA, "Sunita Devi", "9822334455", "Bapu Nagar", "Prefers WhatsApp bill")

        // Give Tenant B distinct products so switching tenants clearly demonstrates strict isolation
        val ctxB = TenantContext(user = owner, tenant = tenantB, role = UserRole.MANAGER)
        saveProduct(
            ctx = ctxB,
            existingId = null,
            name = "Basmati Rice Classic",
            description = "Aged long-grain rice",
            sku = "GG-RICE",
            barcode = null,
            categoryName = "Loose Grains & Pulses",
            brand = "Loose",
            purchasePricePaise = 8500L,
            sellingPricePaise = 11000L,
            mrpPaise = null,
            taxRatePercent = BigDecimal.ZERO,
            rateQuantity = BigDecimal.ONE,
            rateUnit = UnitType.KILOGRAM,
            baseUnit = UnitType.KILOGRAM,
            isLoose = true,
            quickQuantitiesCsv = "250g,500g,1kg,5kg",
            initialOrCurrentStock = BigDecimal("80"),
            minStockLevel = BigDecimal("10"),
            isPublicVisible = true
        )
        saveProduct(
            ctx = ctxB,
            existingId = null,
            name = "Tata Tea Gold 250g",
            description = "Assam leaf blend",
            sku = "GG-TEA",
            barcode = "8901058852241",
            categoryName = "Snacks & Beverages",
            brand = "Tata",
            purchasePricePaise = 12800L,
            sellingPricePaise = 14800L,
            mrpPaise = 15500L,
            taxRatePercent = BigDecimal("5"),
            rateQuantity = BigDecimal.ONE,
            rateUnit = UnitType.PACKET,
            baseUnit = UnitType.PACKET,
            isLoose = false,
            quickQuantitiesCsv = "",
            initialOrCurrentStock = BigDecimal("24"),
            minStockLevel = BigDecimal("5"),
            isPublicVisible = true
        )

        ctxA
    }

    private fun defaultCategoriesForTenant(tenantId: String): List<CategoryEntity> = listOf(
        CategoryEntity(UUID.randomUUID().toString(), tenantId, "Loose Grains & Pulses", 1),
        CategoryEntity(UUID.randomUUID().toString(), tenantId, "Cooking Oil & Ghee", 2),
        CategoryEntity(UUID.randomUUID().toString(), tenantId, "Snacks & Beverages", 3),
        CategoryEntity(UUID.randomUUID().toString(), tenantId, "Dairy & Bakery", 4),
        CategoryEntity(UUID.randomUUID().toString(), tenantId, "Personal & Home Care", 5)
    )

    private fun starterKiranaProducts(tenantId: String): List<ProductEntity> = listOf(
        ProductEntity(
            id = UUID.randomUUID().toString(),
            tenantId = tenantId,
            name = "Toor Dal (Arhar)",
            description = "Unpolished farm-grade Toor Dal",
            sku = "LOOSE-TOOR",
            barcode = null,
            categoryName = "Loose Grains & Pulses",
            brand = "Loose",
            purchasePricePaise = 11800L,
            sellingPricePaise = 14000L,
            taxRatePercent = BigDecimal.ZERO,
            rateQuantity = BigDecimal.ONE,
            rateUnit = UnitType.KILOGRAM,
            baseUnit = UnitType.KILOGRAM,
            isLoose = true,
            quickQuantitiesCsv = "100g,250g,500g,750g,1kg,2kg,5kg",
            stockQuantity = BigDecimal("45.0"),
            minStockLevel = BigDecimal("8.0")
        ),
        ProductEntity(
            id = UUID.randomUUID().toString(),
            tenantId = tenantId,
            name = "Sharbati Wheat Flour (Atta)",
            description = "Fresh chakki ground loose atta",
            sku = "LOOSE-ATTA",
            barcode = null,
            categoryName = "Loose Grains & Pulses",
            brand = "Loose",
            purchasePricePaise = 3600L,
            sellingPricePaise = 4400L,
            taxRatePercent = BigDecimal.ZERO,
            rateQuantity = BigDecimal.ONE,
            rateUnit = UnitType.KILOGRAM,
            baseUnit = UnitType.KILOGRAM,
            isLoose = true,
            quickQuantitiesCsv = "500g,1kg,2kg,5kg",
            stockQuantity = BigDecimal("120.0"),
            minStockLevel = BigDecimal("20.0")
        ),
        ProductEntity(
            id = UUID.randomUUID().toString(),
            tenantId = tenantId,
            name = "Parmal Rice",
            description = "Daily steam rice",
            sku = "LOOSE-RICE",
            barcode = null,
            categoryName = "Loose Grains & Pulses",
            brand = "Loose",
            purchasePricePaise = 4800L,
            sellingPricePaise = 6000L,
            taxRatePercent = BigDecimal.ZERO,
            rateQuantity = BigDecimal.ONE,
            rateUnit = UnitType.KILOGRAM,
            baseUnit = UnitType.KILOGRAM,
            isLoose = true,
            quickQuantitiesCsv = "250g,500g,1kg,2kg,5kg",
            stockQuantity = BigDecimal("50.0"),
            minStockLevel = BigDecimal("10.0")
        ),
        ProductEntity(
            id = UUID.randomUUID().toString(),
            tenantId = tenantId,
            name = "Refined Sugar (Cheeni)",
            description = "Medium crystal loose sugar",
            sku = "LOOSE-SUGAR",
            barcode = null,
            categoryName = "Loose Grains & Pulses",
            brand = "Loose",
            purchasePricePaise = 3900L,
            sellingPricePaise = 4600L,
            taxRatePercent = BigDecimal.ZERO,
            rateQuantity = BigDecimal.ONE,
            rateUnit = UnitType.KILOGRAM,
            baseUnit = UnitType.KILOGRAM,
            isLoose = true,
            quickQuantitiesCsv = "250g,500g,1kg,2kg",
            stockQuantity = BigDecimal("60.0"),
            minStockLevel = BigDecimal("10.0")
        ),
        ProductEntity(
            id = UUID.randomUUID().toString(),
            tenantId = tenantId,
            name = "Mustard Oil (Loose)",
            description = "Cold-pressed kachi ghani mustard oil",
            sku = "LOOSE-OIL",
            barcode = null,
            categoryName = "Cooking Oil & Ghee",
            brand = "Loose",
            purchasePricePaise = 14500L,
            sellingPricePaise = 17000L,
            taxRatePercent = BigDecimal("5"),
            rateQuantity = BigDecimal.ONE,
            rateUnit = UnitType.LITER,
            baseUnit = UnitType.LITER,
            isLoose = true,
            quickQuantitiesCsv = "250ml,500ml,1L,2L",
            stockQuantity = BigDecimal("25.0"),
            minStockLevel = BigDecimal("5.0")
        ),
        ProductEntity(
            id = UUID.randomUUID().toString(),
            tenantId = tenantId,
            name = "Parle-G Gold 250g",
            description = "Original glucose biscuits",
            sku = "PKG-PARLE",
            barcode = "8901719110016",
            categoryName = "Snacks & Beverages",
            brand = "Parle",
            purchasePricePaise = 2200L,
            sellingPricePaise = 2500L,
            mrpPaise = 2500L,
            taxRatePercent = BigDecimal.ZERO,
            rateQuantity = BigDecimal.ONE,
            rateUnit = UnitType.PACKET,
            baseUnit = UnitType.PACKET,
            isLoose = false,
            stockQuantity = BigDecimal("42"),
            minStockLevel = BigDecimal("8")
        ),
        ProductEntity(
            id = UUID.randomUUID().toString(),
            tenantId = tenantId,
            name = "Maggi 2-Minute Noodles 70g",
            description = "Masala instant noodles",
            sku = "PKG-MAGGI",
            barcode = "8901058852197",
            categoryName = "Snacks & Beverages",
            brand = "Nestle",
            purchasePricePaise = 1200L,
            sellingPricePaise = 1400L,
            mrpPaise = 1400L,
            taxRatePercent = BigDecimal.ZERO,
            rateQuantity = BigDecimal.ONE,
            rateUnit = UnitType.PACKET,
            baseUnit = UnitType.PACKET,
            isLoose = false,
            stockQuantity = BigDecimal("60"),
            minStockLevel = BigDecimal("12")
        ),
        ProductEntity(
            id = UUID.randomUUID().toString(),
            tenantId = tenantId,
            name = "Amul Taaza Toned Milk 500ml",
            description = "Fresh toned milk pouch",
            sku = "PKG-AMUL",
            barcode = "8901262010016",
            categoryName = "Dairy & Bakery",
            brand = "Amul",
            purchasePricePaise = 2500L,
            sellingPricePaise = 2700L,
            mrpPaise = 2700L,
            taxRatePercent = BigDecimal.ZERO,
            rateQuantity = BigDecimal.ONE,
            rateUnit = UnitType.PACKET,
            baseUnit = UnitType.PACKET,
            isLoose = false,
            stockQuantity = BigDecimal("3"),
            minStockLevel = BigDecimal("10")
        ),
        ProductEntity(
            id = UUID.randomUUID().toString(),
            tenantId = tenantId,
            name = "Dettol Original Soap 125g",
            description = "Germ protection bathing bar",
            sku = "PKG-DETTOL",
            barcode = "8901396320012",
            categoryName = "Personal & Home Care",
            brand = "Dettol",
            purchasePricePaise = 4400L,
            sellingPricePaise = 5200L,
            mrpPaise = 5500L,
            taxRatePercent = BigDecimal("18"),
            rateQuantity = BigDecimal.ONE,
            rateUnit = UnitType.PIECE,
            baseUnit = UnitType.PIECE,
            isLoose = false,
            stockQuantity = BigDecimal("18"),
            minStockLevel = BigDecimal("5")
        )
    )

    /** PBKDF2 with a per-user random salt. Format: pbkdf2$iterations$saltHex$hashHex */
    private suspend fun hashPassword(raw: String): String = withContext(Dispatchers.Default) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        listOf("pbkdf2", PBKDF2_ITERATIONS.toString(), salt.toHex(), pbkdf2(raw, salt, PBKDF2_ITERATIONS).toHex())
            .joinToString(HASH_SEPARATOR)
    }

    private suspend fun verifyPassword(raw: String, stored: String): Boolean = withContext(Dispatchers.Default) {
        if (stored.startsWith("pbkdf2" + HASH_SEPARATOR)) {
            val parts = stored.split(HASH_SEPARATOR)
            if (parts.size != 4) return@withContext false
            val iterations = parts[1].toIntOrNull() ?: return@withContext false
            val salt = parts[2].hexToBytes()
            val expected = parts[3].hexToBytes()
            MessageDigest.isEqual(pbkdf2(raw, salt, iterations), expected)
        } else {
            // Accounts created before the PBKDF2 upgrade
            MessageDigest.isEqual(legacyHash(raw).toByteArray(), stored.toByteArray())
        }
    }

    /** Re-hash legacy passwords with PBKDF2 after a successful login. */
    private suspend fun upgradeLegacyHashIfNeeded(user: UserEntity, raw: String) {
        if (!user.passwordHash.startsWith("pbkdf2" + HASH_SEPARATOR)) {
            dao.updateUserPassword(user.id, hashPassword(raw))
        }
    }

    private fun pbkdf2(raw: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(raw.toCharArray(), salt, iterations, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun legacyHash(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(("kiranahub_salt_v1:" + raw).toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val PBKDF2_ITERATIONS = 40_000
        const val PLAN_REQUEST_ACTION = "PLAN_UPGRADE_REQUESTED"
        private val GSTIN_REGEX = Regex("^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$")
        private const val HASH_SEPARATOR = "\u0024"

        /** First-run platform admin credentials. The console asks the admin to change them. */
        const val DEFAULT_ADMIN_PHONE = "9999999999"
        const val DEFAULT_ADMIN_PASSWORD = "Admin@123"
        private const val DEMO_OWNER_PHONE = "9876543210"

        fun validatePassword(password: String) {
            require(password.length >= 6) { "Password must be at least 6 characters" }
        }

        fun normalizePhone(phone: String): String {
            val digits = phone.filter { it.isDigit() }
            val local = if (digits.length == 12 && digits.startsWith("91")) digits.drop(2) else digits
            require(local.length == 10) { "Enter a valid 10-digit mobile number" }
            return local
        }
    }
}

// Helper extensions on KiranaDao for suspend snapshots
private suspend fun KiranaDao.getActiveMembershipListFallback(userId: String): List<TenantMembershipEntity> {
    return observeMembershipsForUser(userId).firstOrNull().orEmpty()
}

private suspend fun KiranaDao.getOfflineBillsSnapshot(tenantId: String): List<BillEntity> {
    val all = observeBillsWithDetails(tenantId).firstOrNull().orEmpty()
    return all.map { it.bill }.filter {
        it.syncStatus == SyncStatus.OFFLINE || it.syncStatus == SyncStatus.PENDING_SYNC || it.syncStatus == SyncStatus.SYNC_FAILED
    }
}

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

private fun String.hexToBytes(): ByteArray =
    ByteArray(length / 2) { i -> substring(i * 2, i * 2 + 2).toInt(16).toByte() }
