package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.KiranaDatabase
import com.example.data.repository.CartLineDraft
import com.example.data.repository.KiranaRepository
import com.example.data.repository.PaymentLineDraft
import com.example.data.repository.TenantContext
import com.example.domain.BillStatus
import com.example.domain.PaymentMethod
import com.example.domain.StockMovementReason
import com.example.domain.UnitType
import com.example.domain.UserRole
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MultiTenantIsolationTest {

    private lateinit var db: KiranaDatabase
    private lateinit var repo: KiranaRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, KiranaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = KiranaRepository(db.kiranaDao())
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `tenants have strictly isolated catalogs, customers, bills, and mutations`() = runTest {
        val storeA = repo.registerOwnerAndStore(
            fullName = "Owner A",
            phone = "9000000001",
            email = "a@example.com",
            password = "passA",
            storeName = "Alpha Kirana",
            address = "1 Main Rd",
            city = "Jaipur",
            state = "RJ",
            pinCode = "302001",
            businessType = "Kirana",
            gstin = "",
            invoicePrefix = "AL"
        ).getOrThrow()

        val storeB = repo.registerOwnerAndStore(
            fullName = "Owner B",
            phone = "9000000002",
            email = "b@example.com",
            password = "passB",
            storeName = "Beta Mart",
            address = "2 Market Rd",
            city = "Pune",
            state = "MH",
            pinCode = "411001",
            businessType = "Kirana",
            gstin = "",
            invoicePrefix = "BT"
        ).getOrThrow()

        val prodA = repo.saveProduct(
            ctx = storeA,
            existingId = null,
            name = "Toor Dal Loose",
            description = "",
            sku = "A-DAL",
            barcode = "8901111111111",
            categoryName = "Pulses",
            brand = "Loose",
            purchasePricePaise = 11000L,
            sellingPricePaise = 14000L,
            mrpPaise = null,
            taxRatePercent = BigDecimal.ZERO,
            rateQuantity = BigDecimal.ONE,
            rateUnit = UnitType.KILOGRAM,
            baseUnit = UnitType.KILOGRAM,
            isLoose = true,
            quickQuantitiesCsv = "250g,500g,1kg",
            initialOrCurrentStock = BigDecimal("25"),
            minStockLevel = BigDecimal("5"),
            isPublicVisible = true
        ).getOrThrow()

        // Store B cannot see Store A's product via list or barcode lookup
        val storeBProducts = repo.observeAllProducts(storeB.tenant.id).first()
        assertTrue(storeBProducts.isEmpty())
        assertNull(repo.findProductByBarcode(storeB, "8901111111111"))

        // Store B cannot modify or adjust Store A's product
        val crossTenantEdit = repo.saveProduct(
            ctx = storeB,
            existingId = prodA.id,
            name = "Tampered",
            description = "",
            sku = "X",
            barcode = null,
            categoryName = "General",
            brand = "",
            purchasePricePaise = 100L,
            sellingPricePaise = 200L,
            mrpPaise = null,
            taxRatePercent = BigDecimal.ZERO,
            rateQuantity = BigDecimal.ONE,
            rateUnit = UnitType.KILOGRAM,
            baseUnit = UnitType.KILOGRAM,
            isLoose = true,
            quickQuantitiesCsv = "",
            initialOrCurrentStock = BigDecimal.TEN,
            minStockLevel = BigDecimal.ONE,
            isPublicVisible = false
        )
        assertTrue(crossTenantEdit.isFailure)

        val crossTenantAdjust = repo.adjustStock(
            ctx = storeB,
            productId = prodA.id,
            reason = StockMovementReason.DAMAGE,
            quantityDelta = BigDecimal("-5"),
            note = "Unauthorized"
        )
        assertTrue(crossTenantAdjust.isFailure)

        // Complete a 500g loose bill in Store A (₹70.00) with idempotency key and Cash change
        val custA = repo.addCustomer(storeA, "Ravi", "9888888888", "Street 5", "").getOrThrow()
        val idempKey = "bill-key-001"
        val billA = repo.completeBill(
            ctx = storeA,
            idempotencyKey = idempKey,
            customerId = custA.id,
            lines = listOf(
                CartLineDraft(
                    productId = prodA.id,
                    productName = prodA.name,
                    quantity = BigDecimal("500"),
                    quantityUnit = UnitType.GRAM,
                    ratePricePaise = 14000L,
                    rateQuantity = BigDecimal.ONE,
                    rateUnit = UnitType.KILOGRAM
                )
            ),
            billDiscountPaise = 0L,
            payments = listOf(PaymentLineDraft(PaymentMethod.CASH, 10000L)),
            isOfflineMode = false
        ).getOrThrow()

        assertEquals(7000L, billA.grandTotalPaise)
        assertEquals(3000L, billA.changeDuePaise)

        // Duplicate idempotency key returns the exact same bill without double-deducting stock
        val duplicateBill = repo.completeBill(
            ctx = storeA,
            idempotencyKey = idempKey,
            customerId = custA.id,
            lines = listOf(
                CartLineDraft(
                    productId = prodA.id,
                    productName = prodA.name,
                    quantity = BigDecimal("500"),
                    quantityUnit = UnitType.GRAM,
                    ratePricePaise = 14000L,
                    rateQuantity = BigDecimal.ONE,
                    rateUnit = UnitType.KILOGRAM
                )
            ),
            billDiscountPaise = 0L,
            payments = listOf(PaymentLineDraft(PaymentMethod.CASH, 10000L)),
            isOfflineMode = false
        ).getOrThrow()
        assertEquals(billA.id, duplicateBill.id)

        // Stock deducted once: 25 kg - 0.5 kg = 24.5 kg
        val updatedProdA = repo.observeAllProducts(storeA.tenant.id).first().single()
        assertEquals(0, updatedProdA.stockQuantity.compareTo(BigDecimal("24.5")))

        // Store B cannot void Store A's bill or view Store A's bills
        assertTrue(repo.observeBillsWithDetails(storeB.tenant.id).first().isEmpty())
        val crossTenantVoid = repo.voidOrRefundBill(storeB, billA.id, BillStatus.VOIDED, "Hack")
        assertTrue(crossTenantVoid.isFailure)
    }

    @Test
    fun `cashier role cannot void bills or manage subscriptions`() = runTest {
        val ownerCtx = repo.registerOwnerAndStore(
            fullName = "Owner",
            phone = "9111111111",
            email = "",
            password = "pass",
            storeName = "Role Test Store",
            address = "Addr",
            city = "Delhi",
            state = "DL",
            pinCode = "110001",
            businessType = "Kirana",
            gstin = "",
            invoicePrefix = "RT"
        ).getOrThrow()

        repo.addStaffMember(ownerCtx, "Cashier One", "9222222222", "1234", UserRole.CASHIER).getOrThrow()
        val (cashierUser, _) = repo.login("9222222222", "1234").getOrThrow()
        val cashierCtx = TenantContext(cashierUser, ownerCtx.tenant, UserRole.CASHIER)

        val voidRes = repo.voidOrRefundBill(cashierCtx, "non-existent", BillStatus.VOIDED, "test")
        assertTrue(voidRes.exceptionOrNull() is SecurityException)

        val subRes = repo.changeSubscriptionPlan(cashierCtx, "plan_pro", annualBilling = false)
        assertTrue(subRes.exceptionOrNull() is SecurityException)
    }
}
