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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import java.math.BigDecimal
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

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

class KiranaRepository(private val dao: KiranaDao) {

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
        invoicePrefix: String
    ): Result<TenantContext> = runCatching {
        ensurePlatformPlansSeeded()
        val cleanPhone = phone.trim()
        require(fullName.isNotBlank()) { "Full name is required" }
        require(cleanPhone.length >= 10) { "Enter a valid 10-digit mobile number" }
        require(password.length >= 4) { "Password / PIN must be at least 4 characters" }
        require(storeName.isNotBlank()) { "Store name is required" }

        val existingUser = dao.getUserByPhone(cleanPhone)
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

        val tenantId = UUID.randomUUID().toString()
        val cleanPrefix = invoicePrefix.trim().uppercase().ifBlank {
            storeName.trim().take(2).uppercase().ifBlank { "KH" }
        }
        val tenant = TenantEntity(
            id = tenantId,
            name = storeName.trim(),
            ownerName = fullName.trim(),
            phone = cleanPhone,
            address = address.trim().ifBlank { "Main Market" },
            city = city.trim().ifBlank { "Jaipur" },
            state = state.trim().ifBlank { "Rajasthan" },
            pinCode = pinCode.trim().ifBlank { "302001" },
            businessType = businessType.ifBlank { "Kirana & General Store" },
            gstin = gstin.trim().uppercase(),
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
        TenantContext(user = user, tenant = tenant, role = UserRole.OWNER)
    }

    suspend fun login(phone: String, password: String): Result<Pair<UserEntity, List<TenantEntity>>> = runCatching {
        ensurePlatformPlansSeeded()
        val user = dao.getUserByPhone(phone.trim())
            ?: throw IllegalArgumentException("No account found for mobile number ${phone.trim()}")
        require(verifyPassword(password, user.passwordHash)) { "Incorrect password" }
        val memberships = dao.getActiveMembershipListFallback(user.id)
        if (memberships.isEmpty()) throw IllegalStateException("No active store memberships found")
        val stores = memberships.mapNotNull { dao.getTenantById(it.tenantId) }
        user to stores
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
        dao.updateTenant(tenant.copy(isSuspended = suspended, updatedAt = System.currentTimeMillis()))
        dao.insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                tenantId = tenantId,
                actorUserId = actor.id,
                actorName = actor.fullName,
                action = if (suspended) "TENANT_SUSPENDED" else "TENANT_ACTIVATED",
                entityType = "TENANT",
                entityId = tenantId,
                details = "${tenant.name} status set to ${if (suspended) "Suspended" else "Active"}"
            )
        )
    }

    suspend fun updateSubscriptionPlanConfig(actor: UserEntity, plan: SubscriptionPlanEntity): Result<Unit> = runCatching {
        require(actor.isSuperAdmin) { "Super Admin privileges required" }
        dao.updateSubscriptionPlan(plan)
    }

    // --- Store Settings & Subscription ---
    suspend fun updateStoreSettings(ctx: TenantContext, updated: TenantEntity): Result<Unit> = runCatching {
        ctx.requirePermission(Permission.MANAGE_STORE_SETTINGS)
        require(updated.id == ctx.tenant.id) { "Tenant mismatch" }
        dao.updateTenant(updated.copy(updatedAt = System.currentTimeMillis()))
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

    suspend fun changeSubscriptionPlan(
        ctx: TenantContext,
        planId: String,
        annualBilling: Boolean
    ): Result<Unit> = runCatching {
        ctx.requirePermission(Permission.MANAGE_SUBSCRIPTION)
        val plan = dao.getSubscriptionPlanById(planId) ?: throw IllegalArgumentException("Plan not found")
        val now = System.currentTimeMillis()
        val periodDays = if (plan.code == "TRIAL") plan.trialDays.toLong() else if (annualBilling) 365L else 30L
        val status = if (plan.code == "TRIAL") SubscriptionStatus.TRIAL else SubscriptionStatus.ACTIVE
        dao.updateTenant(
            ctx.tenant.copy(
                subscriptionPlanId = plan.id,
                subscriptionStatus = status,
                currentPeriodEndsAt = now + periodDays * 86_400_000L,
                updatedAt = now
            )
        )
        dao.insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                tenantId = ctx.tenant.id,
                actorUserId = ctx.user.id,
                actorName = ctx.user.fullName,
                action = "SUBSCRIPTION_CHANGED",
                entityType = "SUBSCRIPTION",
                entityId = plan.id,
                details = "Switched to ${plan.name} (${if (annualBilling) "Annual" else "Monthly"})"
            )
        )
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
        require(phone.trim().length >= 10) { "Valid 10-digit phone required" }
        require(password.length >= 4) { "PIN/Password must be at least 4 characters" }

        val cleanPhone = phone.trim()
        val existingUser = dao.getUserByPhone(cleanPhone)
        val staffUser = existingUser ?: UserEntity(
            id = UUID.randomUUID().toString(),
            fullName = fullName.trim(),
            phone = cleanPhone,
            passwordHash = hashPassword(password),
            isSuperAdmin = false
        ).also { dao.insertUser(it) }

        val existingMem = dao.getActiveMembership(ctx.tenant.id, staffUser.id)
        require(existingMem == null) { "User is already an active staff member of this store" }

        dao.insertMembership(
            TenantMembershipEntity(
                id = UUID.randomUUID().toString(),
                tenantId = ctx.tenant.id,
                userId = staffUser.id,
                role = role
            )
        )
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
        val updated = dao.updateMembershipRoleAndStatus(ctx.tenant.id, membershipId, role, isActive)
        require(updated > 0) { "Staff membership not found in active store" }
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
            val conflict = dao.findProductByBarcode(ctx.tenant.id, cleanBarcode)
            if (conflict != null && conflict.id != existingId) {
                throw IllegalArgumentException("Barcode $cleanBarcode is already assigned to ${conflict.name}")
            }
        }

        val now = System.currentTimeMillis()
        if (existingId == null) {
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
            syncStatus = if (isOfflineMode) SyncStatus.OFFLINE else SyncStatus.SYNCED,
            notes = notes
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
            isSuperAdmin = true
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

    private fun hashPassword(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(("kiranahub_salt_v1:$raw").toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun verifyPassword(raw: String, hash: String): Boolean = hashPassword(raw) == hash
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
