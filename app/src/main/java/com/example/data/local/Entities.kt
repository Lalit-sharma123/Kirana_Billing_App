package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.example.domain.BillStatus
import com.example.domain.PaymentMethod
import com.example.domain.PaymentStatus
import com.example.domain.StockMovementReason
import com.example.domain.SubscriptionStatus
import com.example.domain.SyncStatus
import com.example.domain.UnitType
import com.example.domain.UserRole
import java.math.BigDecimal

@Entity(
    tableName = "subscription_plans",
    indices = [Index(value = ["code"], unique = true)]
)
data class SubscriptionPlanEntity(
    @PrimaryKey val id: String,
    val code: String,
    val name: String,
    val monthlyPricePaise: Long,
    val yearlyPricePaise: Long,
    val trialDays: Int,
    val maxStaff: Int,
    val maxProducts: Int,
    val featuresCsv: String,
    val isActive: Boolean = true
)

@Entity(
    tableName = "tenants",
    indices = [Index(value = ["subscriptionPlanId"])]
)
data class TenantEntity(
    @PrimaryKey val id: String,
    val name: String,
    val ownerName: String,
    val phone: String,
    val address: String,
    val city: String,
    val state: String,
    val pinCode: String,
    val businessType: String = "Kirana & General Store",
    val gstin: String = "",
    val currencyCode: String = "INR",
    val taxEnabled: Boolean = false,
    val defaultTaxPercent: BigDecimal = BigDecimal.ZERO,
    val invoicePrefix: String = "KH",
    val nextBillSequence: Int = 1,
    val receiptFooter: String = "Thank you for shopping with us! Visit again.",
    val publicCatalogEnabled: Boolean = true,
    val storeHours: String = "7:00 AM - 10:00 PM",
    /** Store's UPI ID (VPA) used to generate the payment QR at checkout. Added in DB v2. */
    @ColumnInfo(defaultValue = "")
    val upiId: String = "",
    /** True when this store syncs in real time through the cloud. Added in DB v3. */
    @ColumnInfo(defaultValue = "0")
    val cloudEnabled: Boolean = false,
    val subscriptionPlanId: String = "plan_trial",
    val subscriptionStatus: SubscriptionStatus = SubscriptionStatus.TRIAL,
    val trialEndsAt: Long = System.currentTimeMillis() + 14L * 86_400_000L,
    val currentPeriodEndsAt: Long = System.currentTimeMillis() + 14L * 86_400_000L,
    val isSuspended: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "users",
    indices = [Index(value = ["phone"], unique = true)]
)
data class UserEntity(
    @PrimaryKey val id: String,
    val fullName: String,
    val phone: String,
    val email: String = "",
    val passwordHash: String,
    val isSuperAdmin: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "tenant_memberships",
    foreignKeys = [
        ForeignKey(
            entity = TenantEntity::class,
            parentColumns = ["id"],
            childColumns = ["tenantId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["userId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["tenantId"]),
        Index(value = ["userId"]),
        Index(value = ["tenantId", "userId"], unique = true)
    ]
)
data class TenantMembershipEntity(
    @PrimaryKey val id: String,
    val tenantId: String,
    val userId: String,
    val role: UserRole,
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "categories",
    foreignKeys = [
        ForeignKey(
            entity = TenantEntity::class,
            parentColumns = ["id"],
            childColumns = ["tenantId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["tenantId"]),
        Index(value = ["tenantId", "name"], unique = true)
    ]
)
data class CategoryEntity(
    @PrimaryKey val id: String,
    val tenantId: String,
    val name: String,
    val sortOrder: Int = 0
)

@Entity(
    tableName = "products",
    foreignKeys = [
        ForeignKey(
            entity = TenantEntity::class,
            parentColumns = ["id"],
            childColumns = ["tenantId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["tenantId"]),
        Index(value = ["tenantId", "name"]),
        Index(value = ["tenantId", "barcode"], unique = true)
    ]
)
data class ProductEntity(
    @PrimaryKey val id: String,
    val tenantId: String,
    val name: String,
    val description: String = "",
    val sku: String = "",
    val barcode: String? = null,
    val categoryId: String? = null,
    val categoryName: String = "General",
    val brand: String = "",
    val purchasePricePaise: Long = 0L,
    val sellingPricePaise: Long,
    val mrpPaise: Long? = null,
    val taxRatePercent: BigDecimal = BigDecimal.ZERO,
    val rateQuantity: BigDecimal = BigDecimal.ONE,
    val rateUnit: UnitType = UnitType.PIECE,
    val baseUnit: UnitType = UnitType.PIECE,
    val isLoose: Boolean = false,
    val quickQuantitiesCsv: String = "",
    val stockQuantity: BigDecimal = BigDecimal.ZERO,
    val minStockLevel: BigDecimal = BigDecimal("5"),
    val isActive: Boolean = true,
    val isPublicVisible: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "customers",
    foreignKeys = [
        ForeignKey(
            entity = TenantEntity::class,
            parentColumns = ["id"],
            childColumns = ["tenantId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["tenantId"]),
        Index(value = ["tenantId", "phone"])
    ]
)
data class CustomerEntity(
    @PrimaryKey val id: String,
    val tenantId: String,
    val name: String,
    val phone: String,
    val address: String = "",
    val notes: String = "",
    val khataBalancePaise: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "customer_credit_transactions",
    foreignKeys = [
        ForeignKey(
            entity = TenantEntity::class,
            parentColumns = ["id"],
            childColumns = ["tenantId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["tenantId"]),
        Index(value = ["customerId"])
    ]
)
data class CustomerCreditTransactionEntity(
    @PrimaryKey val id: String,
    val tenantId: String,
    val customerId: String,
    val billId: String? = null,
    val isPayment: Boolean,
    val amountPaise: Long,
    val paymentMethod: PaymentMethod = PaymentMethod.CASH,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "bills",
    foreignKeys = [
        ForeignKey(
            entity = TenantEntity::class,
            parentColumns = ["id"],
            childColumns = ["tenantId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["tenantId"]),
        Index(value = ["tenantId", "createdAt"]),
        Index(value = ["tenantId", "billNumber"], unique = true),
        Index(value = ["tenantId", "idempotencyKey"], unique = true),
        Index(value = ["receiptToken"], unique = true)
    ]
)
data class BillEntity(
    @PrimaryKey val id: String,
    val tenantId: String,
    val billNumber: String,
    val customerId: String? = null,
    val customerNameSnapshot: String = "Walk-in Customer",
    val customerPhoneSnapshot: String = "",
    val cashierUserId: String,
    val cashierNameSnapshot: String,
    val subtotalPaise: Long,
    val itemDiscountPaise: Long = 0L,
    val billDiscountPaise: Long = 0L,
    val taxPaise: Long = 0L,
    val grandTotalPaise: Long,
    val paidPaise: Long,
    val changeDuePaise: Long = 0L,
    val paymentStatus: PaymentStatus,
    val status: BillStatus = BillStatus.COMPLETED,
    val receiptToken: String,
    val syncStatus: SyncStatus = SyncStatus.OFFLINE,
    val idempotencyKey: String,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "bill_items",
    foreignKeys = [
        ForeignKey(
            entity = BillEntity::class,
            parentColumns = ["id"],
            childColumns = ["billId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["tenantId"]),
        Index(value = ["billId"])
    ]
)
data class BillItemEntity(
    @PrimaryKey val id: String,
    val tenantId: String,
    val billId: String,
    val productId: String,
    val productNameSnapshot: String,
    val quantity: BigDecimal,
    val quantityUnit: UnitType,
    val ratePricePaise: Long,
    val rateQuantity: BigDecimal,
    val rateUnit: UnitType,
    val discountPaise: Long = 0L,
    val taxRatePercent: BigDecimal = BigDecimal.ZERO,
    val taxPaise: Long = 0L,
    val lineTotalPaise: Long
)

@Entity(
    tableName = "bill_payments",
    foreignKeys = [
        ForeignKey(
            entity = BillEntity::class,
            parentColumns = ["id"],
            childColumns = ["billId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["tenantId"]),
        Index(value = ["billId"])
    ]
)
data class BillPaymentEntity(
    @PrimaryKey val id: String,
    val tenantId: String,
    val billId: String,
    val method: PaymentMethod,
    val amountPaise: Long,
    val reference: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "stock_movements",
    foreignKeys = [
        ForeignKey(
            entity = TenantEntity::class,
            parentColumns = ["id"],
            childColumns = ["tenantId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["tenantId"]),
        Index(value = ["productId"]),
        Index(value = ["tenantId", "createdAt"])
    ]
)
data class StockMovementEntity(
    @PrimaryKey val id: String,
    val tenantId: String,
    val productId: String,
    val productNameSnapshot: String,
    val reason: StockMovementReason,
    val quantityDelta: BigDecimal,
    val balanceAfter: BigDecimal,
    val unit: UnitType,
    val note: String = "",
    val referenceId: String? = null,
    val createdByUserId: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "audit_logs",
    indices = [
        Index(value = ["tenantId"]),
        Index(value = ["createdAt"])
    ]
)
data class AuditLogEntity(
    @PrimaryKey val id: String,
    val tenantId: String,
    val actorUserId: String,
    val actorName: String,
    val action: String,
    val entityType: String,
    val entityId: String,
    val details: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class BillWithDetails(
    @Embedded val bill: BillEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "billId"
    )
    val items: List<BillItemEntity>,
    @Relation(
        parentColumn = "id",
        entityColumn = "billId"
    )
    val payments: List<BillPaymentEntity>
)

/** Per-store usage roll-up shown in the Platform Admin console. */
data class TenantUsageStats(
    val tenantId: String,
    val productCount: Int,
    val billCount: Int,
    val gmvPaise: Long,
    val staffCount: Int,
    val customerCount: Int,
    val lastBillAt: Long?
)

data class StaffMemberSummary(
    val membershipId: String,
    val tenantId: String,
    val userId: String,
    val fullName: String,
    val phone: String,
    val role: UserRole,
    val isActive: Boolean
)
