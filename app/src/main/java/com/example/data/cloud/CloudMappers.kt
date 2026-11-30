package com.example.data.cloud

import com.example.data.local.AuditLogEntity
import com.example.data.local.BillEntity
import com.example.data.local.BillItemEntity
import com.example.data.local.BillPaymentEntity
import com.example.data.local.BillWithDetails
import com.example.data.local.CategoryEntity
import com.example.data.local.CustomerCreditTransactionEntity
import com.example.data.local.CustomerEntity
import com.example.data.local.ProductEntity
import com.example.data.local.StockMovementEntity
import com.example.data.local.SubscriptionPlanEntity
import com.example.data.local.TenantEntity
import com.example.data.local.TenantUsageStats
import com.example.domain.BillStatus
import com.example.domain.PaymentMethod
import com.example.domain.PaymentStatus
import com.example.domain.StockMovementReason
import com.example.domain.SubscriptionStatus
import com.example.domain.SyncStatus
import com.example.domain.UnitType
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Entity <-> cloud document conversion. Values are limited to String/Long/Boolean/List/Map
 * so documents compare reliably. Stock is stored as whole milli-units ("stockMilli") so that
 * simultaneous sales on several phones can be added server-side without rounding errors.
 */
object CloudMappers {
    // Firestore collection layout
    fun tenantPath(tenantId: String) = "tenants/$tenantId"
    fun membersCol(tenantId: String) = "tenants/$tenantId/members"
    fun categoriesCol(tenantId: String) = "tenants/$tenantId/categories"
    fun productsCol(tenantId: String) = "tenants/$tenantId/products"
    fun customersCol(tenantId: String) = "tenants/$tenantId/customers"
    fun creditCol(tenantId: String) = "tenants/$tenantId/creditTransactions"
    fun billsCol(tenantId: String) = "tenants/$tenantId/bills"
    fun stockCol(tenantId: String) = "tenants/$tenantId/stockMovements"
    const val AUDIT = "auditLogs"
    const val PLANS = "plans"
    const val TENANTS = "tenants"
    const val STATS = "tenantStats"
    const val ADMINS = "platformAdmins"

    const val STOCK_FIELD = "stockMilli"
    const val KHATA_FIELD = "khataBalancePaise"

    // --- value readers (Firestore returns Long/Double for numbers) ---
    private fun Map<String, Any?>.str(k: String, d: String = "") = (this[k] as? String) ?: d
    private fun Map<String, Any?>.strOrNull(k: String) = this[k] as? String
    private fun Map<String, Any?>.long(k: String, d: Long = 0L) = (this[k] as? Number)?.toLong() ?: d
    private fun Map<String, Any?>.longOrNull(k: String) = (this[k] as? Number)?.toLong()
    private fun Map<String, Any?>.int(k: String, d: Int = 0) = (this[k] as? Number)?.toInt() ?: d
    private fun Map<String, Any?>.bool(k: String, d: Boolean = false) = (this[k] as? Boolean) ?: d
    private fun Map<String, Any?>.bd(k: String, d: BigDecimal = BigDecimal.ZERO) =
        (this[k] as? String)?.toBigDecimalOrNull() ?: (this[k] as? Number)?.toString()?.toBigDecimalOrNull() ?: d
    private inline fun <reified E : Enum<E>> Map<String, Any?>.enum(k: String, d: E): E =
        (this[k] as? String)?.let { v -> enumValues<E>().firstOrNull { it.name == v } } ?: d
    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.maps(k: String): List<Map<String, Any?>> =
        (this[k] as? List<*>)?.mapNotNull { it as? Map<String, Any?> }.orEmpty()

    private fun BigDecimal.s() = stripTrailingZeros().toPlainString()
    fun toMilli(q: BigDecimal): Long = q.movePointRight(3).setScale(0, RoundingMode.HALF_UP).toLong()
    fun fromMilli(m: Long): BigDecimal = BigDecimal.valueOf(m).movePointLeft(3).stripTrailingZeros()
        .let { if (it.scale() < 0) it.setScale(0) else it }

    // --- Tenant ---
    val TENANT_PROFILE_FIELDS = listOf(
        "name", "ownerName", "phone", "address", "city", "state", "pinCode", "businessType", "gstin",
        "currencyCode", "taxEnabled", "defaultTaxPercent", "invoicePrefix", "receiptFooter",
        "publicCatalogEnabled", "storeHours", "upiId"
    )
    val TENANT_ADMIN_FIELDS = listOf("subscriptionPlanId", "subscriptionStatus", "trialEndsAt", "currentPeriodEndsAt", "isSuspended")

    fun tenantToMap(t: TenantEntity): Map<String, Any?> = mapOf(
        "id" to t.id, "name" to t.name, "ownerName" to t.ownerName, "phone" to t.phone, "address" to t.address,
        "city" to t.city, "state" to t.state, "pinCode" to t.pinCode, "businessType" to t.businessType,
        "gstin" to t.gstin, "currencyCode" to t.currencyCode, "taxEnabled" to t.taxEnabled,
        "defaultTaxPercent" to t.defaultTaxPercent.s(), "invoicePrefix" to t.invoicePrefix,
        "receiptFooter" to t.receiptFooter, "publicCatalogEnabled" to t.publicCatalogEnabled,
        "storeHours" to t.storeHours, "upiId" to t.upiId,
        "subscriptionPlanId" to t.subscriptionPlanId, "subscriptionStatus" to t.subscriptionStatus.name,
        "trialEndsAt" to t.trialEndsAt, "currentPeriodEndsAt" to t.currentPeriodEndsAt,
        "isSuspended" to t.isSuspended, "createdAt" to t.createdAt, "updatedAt" to t.updatedAt
    )

    fun tenantProfile(t: TenantEntity): Map<String, Any?> = tenantToMap(t).filterKeys { it in TENANT_PROFILE_FIELDS }
    fun tenantAdmin(t: TenantEntity): Map<String, Any?> = tenantToMap(t).filterKeys { it in TENANT_ADMIN_FIELDS }

    /** Local-only fields (bill counter) are kept from [existing]. */
    fun tenantFromMap(id: String, m: Map<String, Any?>, existing: TenantEntity?): TenantEntity {
        val base = existing ?: TenantEntity(id = id, name = "", ownerName = "", phone = "", address = "", city = "", state = "", pinCode = "")
        return base.copy(
            name = m.str("name", base.name), ownerName = m.str("ownerName", base.ownerName), phone = m.str("phone", base.phone),
            address = m.str("address", base.address), city = m.str("city", base.city), state = m.str("state", base.state),
            pinCode = m.str("pinCode", base.pinCode), businessType = m.str("businessType", base.businessType),
            gstin = m.str("gstin", base.gstin), currencyCode = m.str("currencyCode", base.currencyCode),
            taxEnabled = m.bool("taxEnabled", base.taxEnabled), defaultTaxPercent = m.bd("defaultTaxPercent", base.defaultTaxPercent),
            invoicePrefix = m.str("invoicePrefix", base.invoicePrefix), receiptFooter = m.str("receiptFooter", base.receiptFooter),
            publicCatalogEnabled = m.bool("publicCatalogEnabled", base.publicCatalogEnabled), storeHours = m.str("storeHours", base.storeHours),
            upiId = m.str("upiId", base.upiId),
            subscriptionPlanId = m.str("subscriptionPlanId", base.subscriptionPlanId),
            subscriptionStatus = m.enum("subscriptionStatus", base.subscriptionStatus),
            trialEndsAt = m.long("trialEndsAt", base.trialEndsAt), currentPeriodEndsAt = m.long("currentPeriodEndsAt", base.currentPeriodEndsAt),
            isSuspended = m.bool("isSuspended", base.isSuspended), createdAt = m.long("createdAt", base.createdAt),
            updatedAt = m.long("updatedAt", base.updatedAt), cloudEnabled = true
        )
    }

    // --- Category ---
    fun categoryToMap(c: CategoryEntity): Map<String, Any?> = mapOf("id" to c.id, "tenantId" to c.tenantId, "name" to c.name, "sortOrder" to c.sortOrder.toLong())
    fun categoryFromMap(id: String, m: Map<String, Any?>) = CategoryEntity(id, m.str("tenantId"), m.str("name"), m.int("sortOrder"))

    // --- Product ---
    fun productToMap(p: ProductEntity): Map<String, Any?> = mapOf(
        "id" to p.id, "tenantId" to p.tenantId, "name" to p.name, "description" to p.description, "sku" to p.sku,
        "barcode" to p.barcode, "categoryId" to p.categoryId, "categoryName" to p.categoryName, "brand" to p.brand,
        "purchasePricePaise" to p.purchasePricePaise, "sellingPricePaise" to p.sellingPricePaise, "mrpPaise" to p.mrpPaise,
        "taxRatePercent" to p.taxRatePercent.s(), "rateQuantity" to p.rateQuantity.s(), "rateUnit" to p.rateUnit.name,
        "baseUnit" to p.baseUnit.name, "isLoose" to p.isLoose, "quickQuantitiesCsv" to p.quickQuantitiesCsv,
        STOCK_FIELD to toMilli(p.stockQuantity), "minStockLevel" to p.minStockLevel.s(), "isActive" to p.isActive,
        "isPublicVisible" to p.isPublicVisible, "createdAt" to p.createdAt, "updatedAt" to p.updatedAt
    )

    fun productFromMap(id: String, m: Map<String, Any?>) = ProductEntity(
        id = id, tenantId = m.str("tenantId"), name = m.str("name"), description = m.str("description"), sku = m.str("sku"),
        barcode = m.strOrNull("barcode"), categoryId = m.strOrNull("categoryId"), categoryName = m.str("categoryName", "General"),
        brand = m.str("brand"), purchasePricePaise = m.long("purchasePricePaise"), sellingPricePaise = m.long("sellingPricePaise"),
        mrpPaise = m.longOrNull("mrpPaise"), taxRatePercent = m.bd("taxRatePercent"), rateQuantity = m.bd("rateQuantity", BigDecimal.ONE),
        rateUnit = m.enum("rateUnit", UnitType.PIECE), baseUnit = m.enum("baseUnit", UnitType.PIECE), isLoose = m.bool("isLoose"),
        quickQuantitiesCsv = m.str("quickQuantitiesCsv"), stockQuantity = fromMilli(m.long(STOCK_FIELD)),
        minStockLevel = m.bd("minStockLevel", BigDecimal("5")), isActive = m.bool("isActive", true),
        isPublicVisible = m.bool("isPublicVisible", true), createdAt = m.long("createdAt"), updatedAt = m.long("updatedAt")
    )

    // --- Customer ---
    fun customerToMap(c: CustomerEntity): Map<String, Any?> = mapOf(
        "id" to c.id, "tenantId" to c.tenantId, "name" to c.name, "phone" to c.phone, "address" to c.address,
        "notes" to c.notes, KHATA_FIELD to c.khataBalancePaise, "createdAt" to c.createdAt, "updatedAt" to c.updatedAt
    )

    fun customerFromMap(id: String, m: Map<String, Any?>) = CustomerEntity(
        id = id, tenantId = m.str("tenantId"), name = m.str("name"), phone = m.str("phone"), address = m.str("address"),
        notes = m.str("notes"), khataBalancePaise = m.long(KHATA_FIELD), createdAt = m.long("createdAt"), updatedAt = m.long("updatedAt")
    )

    // --- Credit transactions ---
    fun creditToMap(t: CustomerCreditTransactionEntity): Map<String, Any?> = mapOf(
        "id" to t.id, "tenantId" to t.tenantId, "customerId" to t.customerId, "billId" to t.billId, "isPayment" to t.isPayment,
        "amountPaise" to t.amountPaise, "paymentMethod" to t.paymentMethod.name, "note" to t.note, "createdAt" to t.createdAt
    )

    fun creditFromMap(id: String, m: Map<String, Any?>) = CustomerCreditTransactionEntity(
        id = id, tenantId = m.str("tenantId"), customerId = m.str("customerId"), billId = m.strOrNull("billId"),
        isPayment = m.bool("isPayment"), amountPaise = m.long("amountPaise"), paymentMethod = m.enum("paymentMethod", PaymentMethod.CASH),
        note = m.str("note"), createdAt = m.long("createdAt")
    )

    // --- Bills (items and payments are stored inside the bill document) ---
    fun billToMap(d: BillWithDetails): Map<String, Any?> {
        val b = d.bill
        return mapOf(
            "id" to b.id, "tenantId" to b.tenantId, "billNumber" to b.billNumber, "customerId" to b.customerId,
            "customerNameSnapshot" to b.customerNameSnapshot, "customerPhoneSnapshot" to b.customerPhoneSnapshot,
            "cashierUserId" to b.cashierUserId, "cashierNameSnapshot" to b.cashierNameSnapshot,
            "subtotalPaise" to b.subtotalPaise, "itemDiscountPaise" to b.itemDiscountPaise, "billDiscountPaise" to b.billDiscountPaise,
            "taxPaise" to b.taxPaise, "grandTotalPaise" to b.grandTotalPaise, "paidPaise" to b.paidPaise,
            "changeDuePaise" to b.changeDuePaise, "paymentStatus" to b.paymentStatus.name, "status" to b.status.name,
            "receiptToken" to b.receiptToken, "idempotencyKey" to b.idempotencyKey, "notes" to b.notes, "createdAt" to b.createdAt,
            "items" to d.items.sortedBy { it.id }.map { i ->
                mapOf(
                    "id" to i.id, "productId" to i.productId, "productNameSnapshot" to i.productNameSnapshot,
                    "quantity" to i.quantity.s(), "quantityUnit" to i.quantityUnit.name, "ratePricePaise" to i.ratePricePaise,
                    "rateQuantity" to i.rateQuantity.s(), "rateUnit" to i.rateUnit.name, "discountPaise" to i.discountPaise,
                    "taxRatePercent" to i.taxRatePercent.s(), "taxPaise" to i.taxPaise, "lineTotalPaise" to i.lineTotalPaise
                )
            },
            "payments" to d.payments.sortedBy { it.id }.map { p ->
                mapOf("id" to p.id, "method" to p.method.name, "amountPaise" to p.amountPaise, "reference" to p.reference, "createdAt" to p.createdAt)
            }
        )
    }

    fun billFromMap(id: String, m: Map<String, Any?>): BillWithDetails {
        val tenantId = m.str("tenantId")
        val bill = BillEntity(
            id = id, tenantId = tenantId, billNumber = m.str("billNumber"), customerId = m.strOrNull("customerId"),
            customerNameSnapshot = m.str("customerNameSnapshot", "Walk-in Customer"), customerPhoneSnapshot = m.str("customerPhoneSnapshot"),
            cashierUserId = m.str("cashierUserId"), cashierNameSnapshot = m.str("cashierNameSnapshot"),
            subtotalPaise = m.long("subtotalPaise"), itemDiscountPaise = m.long("itemDiscountPaise"), billDiscountPaise = m.long("billDiscountPaise"),
            taxPaise = m.long("taxPaise"), grandTotalPaise = m.long("grandTotalPaise"), paidPaise = m.long("paidPaise"),
            changeDuePaise = m.long("changeDuePaise"), paymentStatus = m.enum("paymentStatus", PaymentStatus.PAID),
            status = m.enum("status", BillStatus.COMPLETED), receiptToken = m.str("receiptToken"),
            syncStatus = SyncStatus.SYNCED, idempotencyKey = m.str("idempotencyKey", id), notes = m.str("notes"),
            createdAt = m.long("createdAt")
        )
        val items = m.maps("items").map { i ->
            BillItemEntity(
                id = i.str("id"), tenantId = tenantId, billId = id, productId = i.str("productId"),
                productNameSnapshot = i.str("productNameSnapshot"), quantity = i.bd("quantity"), quantityUnit = i.enum("quantityUnit", UnitType.PIECE),
                ratePricePaise = i.long("ratePricePaise"), rateQuantity = i.bd("rateQuantity", BigDecimal.ONE), rateUnit = i.enum("rateUnit", UnitType.PIECE),
                discountPaise = i.long("discountPaise"), taxRatePercent = i.bd("taxRatePercent"), taxPaise = i.long("taxPaise"),
                lineTotalPaise = i.long("lineTotalPaise")
            )
        }
        val payments = m.maps("payments").map { p ->
            BillPaymentEntity(
                id = p.str("id"), tenantId = tenantId, billId = id, method = p.enum("method", PaymentMethod.CASH),
                amountPaise = p.long("amountPaise"), reference = p.str("reference"), createdAt = p.long("createdAt")
            )
        }
        return BillWithDetails(bill, items, payments)
    }

    // --- Stock movements ---
    fun stockToMap(s: StockMovementEntity): Map<String, Any?> = mapOf(
        "id" to s.id, "tenantId" to s.tenantId, "productId" to s.productId, "productNameSnapshot" to s.productNameSnapshot,
        "reason" to s.reason.name, "quantityDelta" to s.quantityDelta.s(), "balanceAfter" to s.balanceAfter.s(), "unit" to s.unit.name,
        "note" to s.note, "referenceId" to s.referenceId, "createdByUserId" to s.createdByUserId, "createdAt" to s.createdAt
    )

    fun stockFromMap(id: String, m: Map<String, Any?>) = StockMovementEntity(
        id = id, tenantId = m.str("tenantId"), productId = m.str("productId"), productNameSnapshot = m.str("productNameSnapshot"),
        reason = m.enum("reason", StockMovementReason.CORRECTION), quantityDelta = m.bd("quantityDelta"), balanceAfter = m.bd("balanceAfter"),
        unit = m.enum("unit", UnitType.PIECE), note = m.str("note"), referenceId = m.strOrNull("referenceId"),
        createdByUserId = m.str("createdByUserId"), createdAt = m.long("createdAt")
    )

    // --- Audit logs ---
    fun auditToMap(a: AuditLogEntity): Map<String, Any?> = mapOf(
        "id" to a.id, "tenantId" to a.tenantId, "actorUserId" to a.actorUserId, "actorName" to a.actorName, "action" to a.action,
        "entityType" to a.entityType, "entityId" to a.entityId, "details" to a.details, "createdAt" to a.createdAt
    )

    fun auditFromMap(id: String, m: Map<String, Any?>) = AuditLogEntity(
        id = id, tenantId = m.str("tenantId"), actorUserId = m.str("actorUserId"), actorName = m.str("actorName"),
        action = m.str("action"), entityType = m.str("entityType"), entityId = m.str("entityId"), details = m.str("details"),
        createdAt = m.long("createdAt")
    )

    // --- Plans ---
    fun planToMap(p: SubscriptionPlanEntity): Map<String, Any?> = mapOf(
        "id" to p.id, "code" to p.code, "name" to p.name, "monthlyPricePaise" to p.monthlyPricePaise,
        "yearlyPricePaise" to p.yearlyPricePaise, "trialDays" to p.trialDays.toLong(), "maxStaff" to p.maxStaff.toLong(),
        "maxProducts" to p.maxProducts.toLong(), "featuresCsv" to p.featuresCsv, "isActive" to p.isActive
    )

    fun planFromMap(id: String, m: Map<String, Any?>) = SubscriptionPlanEntity(
        id = id, code = m.str("code"), name = m.str("name"), monthlyPricePaise = m.long("monthlyPricePaise"),
        yearlyPricePaise = m.long("yearlyPricePaise"), trialDays = m.int("trialDays"), maxStaff = m.int("maxStaff", 1),
        maxProducts = m.int("maxProducts", 1), featuresCsv = m.str("featuresCsv"), isActive = m.bool("isActive", true)
    )

    // --- Usage stats (one small doc per store, read by the admin console) ---
    fun statsToMap(s: TenantUsageStats): Map<String, Any?> = mapOf(
        "tenantId" to s.tenantId, "productCount" to s.productCount.toLong(), "billCount" to s.billCount.toLong(),
        "gmvPaise" to s.gmvPaise, "staffCount" to s.staffCount.toLong(), "customerCount" to s.customerCount.toLong(),
        "lastBillAt" to s.lastBillAt
    )

    fun statsFromMap(id: String, m: Map<String, Any?>) = TenantUsageStats(
        tenantId = id, productCount = m.int("productCount"), billCount = m.int("billCount"), gmvPaise = m.long("gmvPaise"),
        staffCount = m.int("staffCount"), customerCount = m.int("customerCount"), lastBillAt = m.longOrNull("lastBillAt")
    )
}

/** A store member as stored in the cloud (document id = the member's Firebase account id). */
data class CloudMember(
    val authUid: String,
    val membershipId: String,
    val tenantId: String,
    val userId: String,
    val fullName: String,
    val phone: String,
    val role: String,
    val isActive: Boolean,
    val createdAt: Long
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "authUid" to authUid, "membershipId" to membershipId, "tenantId" to tenantId, "userId" to userId,
        "fullName" to fullName, "phone" to phone, "role" to role, "isActive" to isActive, "createdAt" to createdAt
    )

    companion object {
        fun from(doc: CloudDoc): CloudMember = CloudMember(
            authUid = doc.id,
            membershipId = doc.data["membershipId"] as? String ?: doc.id,
            tenantId = doc.data["tenantId"] as? String ?: "",
            userId = doc.data["userId"] as? String ?: "",
            fullName = doc.data["fullName"] as? String ?: "",
            phone = doc.data["phone"] as? String ?: "",
            role = doc.data["role"] as? String ?: "CASHIER",
            isActive = doc.data["isActive"] as? Boolean ?: true,
            createdAt = (doc.data["createdAt"] as? Number)?.toLong() ?: 0L
        )
    }
}
