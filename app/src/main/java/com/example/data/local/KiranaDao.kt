package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import com.example.domain.BillStatus
import com.example.domain.PaymentMethod
import com.example.domain.PaymentStatus
import com.example.domain.PricingCalculator
import com.example.domain.StockMovementReason
import com.example.domain.SubscriptionStatus
import com.example.domain.SyncStatus
import com.example.domain.UserRole
import kotlinx.coroutines.flow.Flow
import java.math.BigDecimal
import java.util.UUID

@Dao
interface KiranaDao {
    // --- Subscription Plans (Platform Level) ---
    @Query("SELECT * FROM subscription_plans WHERE isActive = 1 ORDER BY monthlyPricePaise ASC")
    fun observeSubscriptionPlans(): Flow<List<SubscriptionPlanEntity>>

    @Query("SELECT * FROM subscription_plans ORDER BY monthlyPricePaise ASC")
    fun observeAllSubscriptionPlans(): Flow<List<SubscriptionPlanEntity>>

    @Query("SELECT * FROM subscription_plans WHERE id = :planId LIMIT 1")
    suspend fun getSubscriptionPlanById(planId: String): SubscriptionPlanEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubscriptionPlans(plans: List<SubscriptionPlanEntity>)

    @Update
    suspend fun updateSubscriptionPlan(plan: SubscriptionPlanEntity)

    // --- Users & Memberships ---
    @Query("SELECT * FROM users WHERE phone = :phone LIMIT 1")
    suspend fun getUserByPhone(phone: String): UserEntity?

    @Query("SELECT * FROM users WHERE id = :userId LIMIT 1")
    suspend fun getUserById(userId: String): UserEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertUser(user: UserEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTenant(tenant: TenantEntity)

    @Update
    suspend fun updateTenant(tenant: TenantEntity)

    @Query("SELECT * FROM tenants WHERE id = :tenantId LIMIT 1")
    fun observeTenant(tenantId: String): Flow<TenantEntity?>

    @Query("SELECT * FROM tenants WHERE id = :tenantId LIMIT 1")
    suspend fun getTenantById(tenantId: String): TenantEntity?

    @Query("SELECT * FROM tenants WHERE publicCatalogEnabled = 1 AND isSuspended = 0 ORDER BY name ASC")
    fun observePublicTenants(): Flow<List<TenantEntity>>

    @Query("SELECT * FROM tenants ORDER BY createdAt DESC")
    fun observeAllTenantsForSuperAdmin(): Flow<List<TenantEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMembership(membership: TenantMembershipEntity)

    @Query("SELECT * FROM tenant_memberships WHERE userId = :userId AND isActive = 1")
    fun observeMembershipsForUser(userId: String): Flow<List<TenantMembershipEntity>>

    @Query("SELECT * FROM tenant_memberships WHERE tenantId = :tenantId AND userId = :userId AND isActive = 1 LIMIT 1")
    suspend fun getActiveMembership(tenantId: String, userId: String): TenantMembershipEntity?

    @Query(
        """
        SELECT t.* FROM tenants t
        INNER JOIN tenant_memberships m ON m.tenantId = t.id
        WHERE m.userId = :userId AND m.isActive = 1
        ORDER BY t.createdAt ASC
        """
    )
    fun observeStoresForUser(userId: String): Flow<List<TenantEntity>>

    @Query(
        """
        SELECT m.id AS membershipId, m.tenantId, m.userId, u.fullName, u.phone, m.role, m.isActive
        FROM tenant_memberships m
        INNER JOIN users u ON u.id = m.userId
        WHERE m.tenantId = :tenantId
        ORDER BY m.createdAt ASC
        """
    )
    fun observeStaffForTenant(tenantId: String): Flow<List<StaffMemberSummary>>

    @Query("UPDATE tenant_memberships SET role = :role, isActive = :isActive WHERE id = :membershipId AND tenantId = :tenantId")
    suspend fun updateMembershipRoleAndStatus(
        tenantId: String,
        membershipId: String,
        role: UserRole,
        isActive: Boolean
    ): Int

    // --- Categories (Tenant-Scoped) ---
    @Query("SELECT * FROM categories WHERE tenantId = :tenantId ORDER BY sortOrder ASC, name ASC")
    fun observeCategories(tenantId: String): Flow<List<CategoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategory(category: CategoryEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCategories(categories: List<CategoryEntity>)

    @Query("DELETE FROM categories WHERE id = :categoryId AND tenantId = :tenantId")
    suspend fun deleteCategory(tenantId: String, categoryId: String): Int

    // --- Products (Tenant-Scoped) ---
    @Query("SELECT * FROM products WHERE tenantId = :tenantId AND isActive = 1 ORDER BY name ASC")
    fun observeActiveProducts(tenantId: String): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE tenantId = :tenantId ORDER BY isActive DESC, name ASC")
    fun observeAllProducts(tenantId: String): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE tenantId = :tenantId AND isActive = 1 AND isPublicVisible = 1 ORDER BY name ASC")
    fun observePublicProductsForTenant(tenantId: String): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE id = :productId AND tenantId = :tenantId LIMIT 1")
    suspend fun getProductById(tenantId: String, productId: String): ProductEntity?

    /** Includes archived products, because the (tenantId, barcode) unique index covers them too. */
    @Query("SELECT * FROM products WHERE barcode = :barcode AND tenantId = :tenantId LIMIT 1")
    suspend fun findAnyProductByBarcode(tenantId: String, barcode: String): ProductEntity?

    @Query("SELECT * FROM products WHERE barcode = :barcode AND tenantId = :tenantId AND isActive = 1 LIMIT 1")
    suspend fun findProductByBarcode(tenantId: String, barcode: String): ProductEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertProduct(product: ProductEntity)

    @Update
    suspend fun updateProduct(product: ProductEntity)

    @Query("UPDATE products SET isActive = :isActive, updatedAt = :updatedAt WHERE id = :productId AND tenantId = :tenantId")
    suspend fun setProductActive(tenantId: String, productId: String, isActive: Boolean, updatedAt: Long): Int

    @Query("UPDATE products SET stockQuantity = :newStock, updatedAt = :updatedAt WHERE id = :productId AND tenantId = :tenantId")
    suspend fun updateProductStock(tenantId: String, productId: String, newStock: BigDecimal, updatedAt: Long): Int

    // --- Customers & Khata (Tenant-Scoped) ---
    @Query("SELECT * FROM customers WHERE tenantId = :tenantId ORDER BY name ASC")
    fun observeCustomers(tenantId: String): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers WHERE id = :customerId AND tenantId = :tenantId LIMIT 1")
    suspend fun getCustomerById(tenantId: String, customerId: String): CustomerEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCustomer(customer: CustomerEntity)

    @Update
    suspend fun updateCustomer(customer: CustomerEntity)

    @Query("UPDATE customers SET khataBalancePaise = khataBalancePaise + :deltaPaise, updatedAt = :updatedAt WHERE id = :customerId AND tenantId = :tenantId")
    suspend fun adjustCustomerKhataBalance(tenantId: String, customerId: String, deltaPaise: Long, updatedAt: Long): Int

    @Query("SELECT * FROM customer_credit_transactions WHERE tenantId = :tenantId AND customerId = :customerId ORDER BY createdAt DESC")
    fun observeCustomerCreditTransactions(tenantId: String, customerId: String): Flow<List<CustomerCreditTransactionEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCreditTransaction(tx: CustomerCreditTransactionEntity)

    // --- Bills & Digital Receipts (Tenant-Scoped + Token-based public receipt) ---
    @Transaction
    @Query("SELECT * FROM bills WHERE tenantId = :tenantId ORDER BY createdAt DESC")
    fun observeBillsWithDetails(tenantId: String): Flow<List<BillWithDetails>>

    @Transaction
    @Query("SELECT * FROM bills WHERE id = :billId AND tenantId = :tenantId LIMIT 1")
    suspend fun getBillWithDetails(tenantId: String, billId: String): BillWithDetails?

    @Transaction
    @Query("SELECT * FROM bills WHERE id = :billId AND tenantId = :tenantId LIMIT 1")
    fun observeBillWithDetails(tenantId: String, billId: String): Flow<BillWithDetails?>

    @Transaction
    @Query("SELECT * FROM bills WHERE receiptToken = :receiptToken LIMIT 1")
    suspend fun getBillByReceiptToken(receiptToken: String): BillWithDetails?

    /** Bill number that already used this UPI reference (UTR), if any. Voided/refunded bills are ignored. */
    @Query(
        """
        SELECT b.billNumber FROM bill_payments p INNER JOIN bills b ON b.id = p.billId
        WHERE p.tenantId = :tenantId AND p.method = 'UPI' AND p.reference = :reference AND b.status = 'COMPLETED'
        LIMIT 1
        """
    )
    suspend fun findBillNumberByUpiReference(tenantId: String, reference: String): String?

    @Query("SELECT * FROM bills WHERE tenantId = :tenantId AND idempotencyKey = :idempotencyKey LIMIT 1")
    suspend fun findBillByIdempotencyKey(tenantId: String, idempotencyKey: String): BillEntity?

    @Query("SELECT * FROM bills WHERE tenantId = :tenantId AND customerId = :customerId ORDER BY createdAt DESC")
    fun observeCustomerBills(tenantId: String, customerId: String): Flow<List<BillEntity>>

    @Query("UPDATE bills SET syncStatus = :status WHERE id = :billId AND tenantId = :tenantId")
    suspend fun updateBillSyncStatus(tenantId: String, billId: String, status: SyncStatus): Int

    @Query("UPDATE bills SET status = :status, paymentStatus = :paymentStatus WHERE id = :billId AND tenantId = :tenantId")
    suspend fun updateBillStatus(tenantId: String, billId: String, status: BillStatus, paymentStatus: PaymentStatus): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBill(bill: BillEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBillItems(items: List<BillItemEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBillPayments(payments: List<BillPaymentEntity>)

    // --- Inventory Movements (Tenant-Scoped) ---
    @Query("SELECT * FROM stock_movements WHERE tenantId = :tenantId ORDER BY createdAt DESC LIMIT 200")
    fun observeStockMovements(tenantId: String): Flow<List<StockMovementEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertStockMovement(movement: StockMovementEntity)

    // --- Audit Logs ---
    @Query("SELECT * FROM audit_logs WHERE tenantId = :tenantId ORDER BY createdAt DESC LIMIT 100")
    fun observeTenantAuditLogs(tenantId: String): Flow<List<AuditLogEntity>>

    @Query("SELECT * FROM audit_logs ORDER BY createdAt DESC LIMIT 150")
    fun observeAllAuditLogsForSuperAdmin(): Flow<List<AuditLogEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAuditLog(log: AuditLogEntity)

    @Query("SELECT COUNT(*) FROM bills")
    fun observeGlobalBillCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(grandTotalPaise), 0) FROM bills WHERE status = 'COMPLETED'")
    fun observeGlobalGmvPaise(): Flow<Long>

    // --- Cloud sync: insert-or-update without deleting children (never use REPLACE on parents) ---
    @Upsert suspend fun upsertTenant(tenant: TenantEntity)
    @Upsert suspend fun upsertUser(user: UserEntity)
    @Upsert suspend fun upsertMembership(membership: TenantMembershipEntity)
    @Upsert suspend fun upsertProduct(product: ProductEntity)
    @Upsert suspend fun upsertCustomer(customer: CustomerEntity)
    @Upsert suspend fun upsertCreditTransaction(tx: CustomerCreditTransactionEntity)
    @Upsert suspend fun upsertBill(bill: BillEntity)
    @Upsert suspend fun upsertBillItems(items: List<BillItemEntity>)
    @Upsert suspend fun upsertBillPayments(payments: List<BillPaymentEntity>)
    @Upsert suspend fun upsertStockMovement(movement: StockMovementEntity)
    @Upsert suspend fun upsertAuditLog(log: AuditLogEntity)

    @Query("SELECT * FROM tenant_memberships WHERE tenantId = :tenantId AND userId = :userId LIMIT 1")
    suspend fun getMembershipAnyStatus(tenantId: String, userId: String): TenantMembershipEntity?

    @Query("SELECT * FROM tenant_memberships WHERE id = :membershipId LIMIT 1")
    suspend fun getMembershipById(membershipId: String): TenantMembershipEntity?

    @Query("SELECT * FROM customer_credit_transactions WHERE tenantId = :tenantId ORDER BY createdAt DESC")
    fun observeCreditTransactionsForTenant(tenantId: String): Flow<List<CustomerCreditTransactionEntity>>

    @Query("SELECT * FROM stock_movements WHERE tenantId = :tenantId ORDER BY createdAt DESC LIMIT 300")
    fun observeRecentStockMovements(tenantId: String): Flow<List<StockMovementEntity>>

    @Query("SELECT * FROM audit_logs WHERE tenantId = :tenantId ORDER BY createdAt DESC LIMIT 200")
    fun observeAuditLogsForSync(tenantId: String): Flow<List<AuditLogEntity>>

    @Query("SELECT * FROM tenants WHERE cloudEnabled = 1")
    fun observeCloudTenants(): Flow<List<TenantEntity>>

    @Query("UPDATE tenants SET cloudEnabled = :enabled WHERE id = :tenantId")
    suspend fun setTenantCloudEnabled(tenantId: String, enabled: Boolean)

    // --- Platform Admin & Plan Limits ---
    @Query("SELECT * FROM users WHERE isSuperAdmin = 1 ORDER BY createdAt ASC LIMIT 1")
    suspend fun getFirstSuperAdmin(): UserEntity?

    /** Older builds flagged the demo store owner as super admin; the platform admin is now a separate account. */
    @Query("UPDATE users SET isSuperAdmin = 0 WHERE phone = :phone AND isSuperAdmin = 1")
    suspend fun demoteSuperAdminByPhone(phone: String): Int

    @Query("UPDATE users SET passwordHash = :passwordHash WHERE id = :userId")
    suspend fun updateUserPassword(userId: String, passwordHash: String): Int

    @Query("UPDATE users SET fullName = :fullName, email = :email WHERE id = :userId")
    suspend fun updateUserProfile(userId: String, fullName: String, email: String): Int

    @Query("SELECT COUNT(*) FROM products WHERE tenantId = :tenantId AND isActive = 1")
    suspend fun countActiveProducts(tenantId: String): Int

    @Query("SELECT COUNT(*) FROM tenant_memberships WHERE tenantId = :tenantId AND isActive = 1")
    suspend fun countActiveMembers(tenantId: String): Int

    @Query(
        """
        SELECT u.* FROM users u
        INNER JOIN tenant_memberships m ON m.userId = u.id
        WHERE m.tenantId = :tenantId AND m.role = 'OWNER'
        ORDER BY m.createdAt ASC LIMIT 1
        """
    )
    suspend fun getOwnerForTenant(tenantId: String): UserEntity?

    @Query(
        """
        SELECT t.id AS tenantId,
            (SELECT COUNT(*) FROM products p WHERE p.tenantId = t.id AND p.isActive = 1) AS productCount,
            (SELECT COUNT(*) FROM bills b WHERE b.tenantId = t.id AND b.status = 'COMPLETED') AS billCount,
            (SELECT COALESCE(SUM(b.grandTotalPaise), 0) FROM bills b WHERE b.tenantId = t.id AND b.status = 'COMPLETED') AS gmvPaise,
            (SELECT COUNT(*) FROM tenant_memberships m WHERE m.tenantId = t.id AND m.isActive = 1) AS staffCount,
            (SELECT COUNT(*) FROM customers c WHERE c.tenantId = t.id) AS customerCount,
            (SELECT MAX(b.createdAt) FROM bills b WHERE b.tenantId = t.id) AS lastBillAt
        FROM tenants t
        """
    )
    fun observeTenantUsageStats(): Flow<List<TenantUsageStats>>

    @Query("SELECT * FROM audit_logs WHERE tenantId = :tenantId ORDER BY createdAt DESC LIMIT 50")
    fun observeAuditLogsForTenantAdmin(tenantId: String): Flow<List<AuditLogEntity>>

    /** A plan request is pending until an admin assigns a plan or rejects it after the request time. */
    @Query(
        """
        SELECT r.* FROM audit_logs r
        WHERE r.action = 'PLAN_UPGRADE_REQUESTED'
        AND NOT EXISTS (
            SELECT 1 FROM audit_logs a
            WHERE a.tenantId = r.tenantId
            AND a.action IN ('ADMIN_PLAN_ASSIGNED', 'ADMIN_PLAN_REQUEST_REJECTED')
            AND a.createdAt >= r.createdAt
        )
        ORDER BY r.createdAt DESC
        """
    )
    fun observePendingPlanRequests(): Flow<List<AuditLogEntity>>

    @Query(
        """
        SELECT r.* FROM audit_logs r
        WHERE r.tenantId = :tenantId AND r.action = 'PLAN_UPGRADE_REQUESTED'
        AND NOT EXISTS (
            SELECT 1 FROM audit_logs a
            WHERE a.tenantId = r.tenantId
            AND a.action IN ('ADMIN_PLAN_ASSIGNED', 'ADMIN_PLAN_REQUEST_REJECTED')
            AND a.createdAt >= r.createdAt
        )
        ORDER BY r.createdAt DESC
        """
    )
    fun observePendingPlanRequestsForTenant(tenantId: String): Flow<List<AuditLogEntity>>

    // --- Atomic Transactional Workflows ---

    @Transaction
    suspend fun createStoreWithOwnerAtomic(
        tenant: TenantEntity,
        owner: UserEntity,
        membership: TenantMembershipEntity,
        starterCategories: List<CategoryEntity>
    ) {
        if (getUserByPhone(owner.phone) == null) {
            insertUser(owner)
        }
        insertTenant(tenant)
        insertMembership(membership)
        insertCategories(starterCategories)
        insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                tenantId = tenant.id,
                actorUserId = owner.id,
                actorName = owner.fullName,
                action = "STORE_CREATED",
                entityType = "TENANT",
                entityId = tenant.id,
                details = "Registered store ${tenant.name} in ${tenant.city}"
            )
        )
    }

    @Transaction
    suspend fun adjustStockAtomic(
        tenantId: String,
        productId: String,
        reason: StockMovementReason,
        quantityDelta: BigDecimal,
        note: String,
        actorUserId: String,
        actorName: String,
        referenceId: String? = null
    ) {
        val product = getProductById(tenantId, productId)
            ?: throw SecurityException("Product not found in active tenant")
        val newStock = (product.stockQuantity + quantityDelta).coerceAtLeast(BigDecimal.ZERO)
        val now = System.currentTimeMillis()
        updateProductStock(tenantId, productId, newStock, now)
        insertStockMovement(
            StockMovementEntity(
                id = UUID.randomUUID().toString(),
                tenantId = tenantId,
                productId = product.id,
                productNameSnapshot = product.name,
                reason = reason,
                quantityDelta = quantityDelta,
                balanceAfter = newStock,
                unit = product.baseUnit,
                note = note,
                referenceId = referenceId,
                createdByUserId = actorUserId,
                createdAt = now
            )
        )
        insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                tenantId = tenantId,
                actorUserId = actorUserId,
                actorName = actorName,
                action = "STOCK_${reason.name}",
                entityType = "PRODUCT",
                entityId = product.id,
                details = "${product.name}: delta ${quantityDelta.stripTrailingZeros().toPlainString()} ${product.baseUnit.shortLabel} -> balance ${newStock.stripTrailingZeros().toPlainString()}",
                createdAt = now
            )
        )
    }

    @Transaction
    suspend fun completeBillAtomic(
        tenantId: String,
        idempotencyKey: String,
        cashierUserId: String,
        cashierName: String,
        customerId: String?,
        items: List<BillItemEntity>,
        payments: List<BillPaymentEntity>,
        subtotalPaise: Long,
        itemDiscountPaise: Long,
        billDiscountPaise: Long,
        taxPaise: Long,
        grandTotalPaise: Long,
        paidPaise: Long,
        changeDuePaise: Long,
        paymentStatus: PaymentStatus,
        syncStatus: SyncStatus,
        notes: String,
        deviceCode: String? = null
    ): BillEntity {
        // Idempotency check prevents duplicate bill submissions or double inventory deduction
        val existing = findBillByIdempotencyKey(tenantId, idempotencyKey)
        if (existing != null) return existing

        require(items.isNotEmpty()) { "Cannot complete an empty bill" }
        val tenant = getTenantById(tenantId) ?: throw IllegalStateException("Store not found")

        val customer = if (customerId != null) {
            getCustomerById(tenantId, customerId)
                ?: throw SecurityException("Customer does not belong to active store")
        } else {
            null
        }

        val seq = tenant.nextBillSequence
        // Cloud stores bill from several phones at once; a per-phone code keeps numbers unique
        val billNumber = if (deviceCode.isNullOrBlank()) {
            "${tenant.invoicePrefix}-${seq.toString().padStart(4, '0')}"
        } else {
            "${tenant.invoicePrefix}-$deviceCode-${seq.toString().padStart(4, '0')}"
        }
        val billId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()

        val bill = BillEntity(
            id = billId,
            tenantId = tenantId,
            billNumber = billNumber,
            customerId = customer?.id,
            customerNameSnapshot = customer?.name ?: "Walk-in Customer",
            customerPhoneSnapshot = customer?.phone ?: "",
            cashierUserId = cashierUserId,
            cashierNameSnapshot = cashierName,
            subtotalPaise = subtotalPaise,
            itemDiscountPaise = itemDiscountPaise,
            billDiscountPaise = billDiscountPaise,
            taxPaise = taxPaise,
            grandTotalPaise = grandTotalPaise,
            paidPaise = paidPaise,
            changeDuePaise = changeDuePaise,
            paymentStatus = paymentStatus,
            status = BillStatus.COMPLETED,
            receiptToken = UUID.randomUUID().toString().replace("-", ""),
            syncStatus = syncStatus,
            idempotencyKey = idempotencyKey,
            notes = notes,
            createdAt = now
        )

        insertBill(bill)
        insertBillItems(items.map { it.copy(billId = billId, tenantId = tenantId) })
        insertBillPayments(payments.map { it.copy(billId = billId, tenantId = tenantId) })
        updateTenant(tenant.copy(nextBillSequence = seq + 1, updatedAt = now))

        // Deduct stock atomically in product baseUnit
        for (item in items) {
            val product = getProductById(tenantId, item.productId)
                ?: throw SecurityException("Product ${item.productNameSnapshot} does not belong to active store")
            val deductQty = PricingCalculator.convertQuantity(
                quantity = item.quantity,
                fromUnit = item.quantityUnit,
                toUnit = product.baseUnit
            )
            val newStock = (product.stockQuantity - deductQty).coerceAtLeast(BigDecimal.ZERO)
            updateProductStock(tenantId, product.id, newStock, now)
            insertStockMovement(
                StockMovementEntity(
                    id = UUID.randomUUID().toString(),
                    tenantId = tenantId,
                    productId = product.id,
                    productNameSnapshot = product.name,
                    reason = StockMovementReason.SALE,
                    quantityDelta = deductQty.negate(),
                    balanceAfter = newStock,
                    unit = product.baseUnit,
                    note = "Bill $billNumber",
                    referenceId = billId,
                    createdByUserId = cashierUserId,
                    createdAt = now
                )
            )
        }

        // Update customer Khata if credit payment was recorded
        val khataAmount = payments.filter { it.method == PaymentMethod.KHATA }.sumOf { it.amountPaise }
        if (khataAmount > 0L) {
            val targetCustomer = customer
                ?: throw IllegalArgumentException("Please select a customer for Credit/Khata payment")
            adjustCustomerKhataBalance(tenantId, targetCustomer.id, khataAmount, now)
            insertCreditTransaction(
                CustomerCreditTransactionEntity(
                    id = UUID.randomUUID().toString(),
                    tenantId = tenantId,
                    customerId = targetCustomer.id,
                    billId = billId,
                    isPayment = false,
                    amountPaise = khataAmount,
                    paymentMethod = PaymentMethod.KHATA,
                    note = "Credit charge on Bill $billNumber",
                    createdAt = now
                )
            )
        }

        insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                tenantId = tenantId,
                actorUserId = cashierUserId,
                actorName = cashierName,
                action = "BILL_COMPLETED",
                entityType = "BILL",
                entityId = billId,
                details = "Completed $billNumber (${PricingCalculator.formatInr(grandTotalPaise)})",
                createdAt = now
            )
        )

        return bill
    }

    @Transaction
    suspend fun voidOrRefundBillAtomic(
        tenantId: String,
        billId: String,
        newStatus: BillStatus,
        actorUserId: String,
        actorName: String,
        reasonNote: String
    ) {
        val details = getBillWithDetails(tenantId, billId)
            ?: throw SecurityException("Bill not found in active tenant")
        if (details.bill.status != BillStatus.COMPLETED) {
            throw IllegalStateException("Only completed bills can be voided or refunded")
        }
        val now = System.currentTimeMillis()
        updateBillStatus(tenantId, billId, newStatus, PaymentStatus.REFUNDED)

        for (item in details.items) {
            val product = getProductById(tenantId, item.productId) ?: continue
            val restoreQty = PricingCalculator.convertQuantity(
                quantity = item.quantity,
                fromUnit = item.quantityUnit,
                toUnit = product.baseUnit
            )
            val newStock = product.stockQuantity + restoreQty
            updateProductStock(tenantId, product.id, newStock, now)
            insertStockMovement(
                StockMovementEntity(
                    id = UUID.randomUUID().toString(),
                    tenantId = tenantId,
                    productId = product.id,
                    productNameSnapshot = product.name,
                    reason = StockMovementReason.RETURN,
                    quantityDelta = restoreQty,
                    balanceAfter = newStock,
                    unit = product.baseUnit,
                    note = "${newStatus.label} ${details.bill.billNumber}: $reasonNote",
                    referenceId = billId,
                    createdByUserId = actorUserId,
                    createdAt = now
                )
            )
        }

        val khataAmount = details.payments.filter { it.method == PaymentMethod.KHATA }.sumOf { it.amountPaise }
        if (khataAmount > 0L && details.bill.customerId != null) {
            adjustCustomerKhataBalance(tenantId, details.bill.customerId, -khataAmount, now)
            insertCreditTransaction(
                CustomerCreditTransactionEntity(
                    id = UUID.randomUUID().toString(),
                    tenantId = tenantId,
                    customerId = details.bill.customerId,
                    billId = billId,
                    isPayment = true,
                    amountPaise = khataAmount,
                    paymentMethod = PaymentMethod.KHATA,
                    note = "Reversed credit for ${newStatus.label} ${details.bill.billNumber}",
                    createdAt = now
                )
            )
        }

        insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                tenantId = tenantId,
                actorUserId = actorUserId,
                actorName = actorName,
                action = "BILL_${newStatus.name}",
                entityType = "BILL",
                entityId = billId,
                details = "${newStatus.label} ${details.bill.billNumber}: $reasonNote",
                createdAt = now
            )
        )
    }

    @Transaction
    suspend fun recordKhataPaymentAtomic(
        tenantId: String,
        customerId: String,
        amountPaise: Long,
        method: PaymentMethod,
        note: String,
        actorUserId: String,
        actorName: String
    ) {
        require(amountPaise > 0L) { "Payment amount must be positive" }
        val customer = getCustomerById(tenantId, customerId)
            ?: throw SecurityException("Customer not found in active tenant")
        val now = System.currentTimeMillis()
        adjustCustomerKhataBalance(tenantId, customer.id, -amountPaise, now)
        insertCreditTransaction(
            CustomerCreditTransactionEntity(
                id = UUID.randomUUID().toString(),
                tenantId = tenantId,
                customerId = customer.id,
                billId = null,
                isPayment = true,
                amountPaise = amountPaise,
                paymentMethod = method,
                note = note.ifBlank { "Khata payment received (${method.label})" },
                createdAt = now
            )
        )
        insertAuditLog(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                tenantId = tenantId,
                actorUserId = actorUserId,
                actorName = actorName,
                action = "KHATA_PAYMENT",
                entityType = "CUSTOMER",
                entityId = customer.id,
                details = "Received ${PricingCalculator.formatInr(amountPaise)} from ${customer.name}",
                createdAt = now
            )
        )
    }
}
