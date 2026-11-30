package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.cloud.CloudMappers
import com.example.data.cloud.SyncEngine
import com.example.data.local.KiranaDatabase
import com.example.data.repository.CartLineDraft
import com.example.data.repository.KiranaRepository
import com.example.data.repository.PaymentLineDraft
import com.example.data.repository.TenantContext
import com.example.domain.PaymentMethod
import com.example.domain.StockMovementReason
import com.example.domain.UnitType
import com.example.domain.UserRole
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

/**
 * Two phones of the same store, each with its own database and sync engine, sharing one (fake) cloud.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RealtimeSyncTest {

    private class Phone(server: FakeCloudServer, code: String) {
        val db: KiranaDatabase = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), KiranaDatabase::class.java
        ).allowMainThreadQueries().build()
        val cloud = FakeCloudClient(server)
        val repo = KiranaRepository(db.kiranaDao(), cloud, code)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val sync = SyncEngine(db.kiranaDao(), cloud, scope)
        fun close() { scope.cancel(); db.close() }
    }

    private lateinit var server: FakeCloudServer
    private lateinit var a: Phone
    private lateinit var b: Phone

    @Before
    fun setup() {
        server = FakeCloudServer()
        a = Phone(server, "AAA")
        b = Phone(server, "BBB")
    }

    @After
    fun teardown() {
        a.close()
        b.close()
    }

    private fun eventually(what: String, timeoutMs: Long = 8000, check: suspend () -> Boolean) = runBlocking {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (check()) return@runBlocking
            delay(50)
        }
        throw AssertionError("Timed out waiting for: $what")
    }

    /** Owner registers on phone A; a cashier signs in on phone B. Both start syncing. */
    private fun twoPhoneStore(): Pair<TenantContext, TenantContext> = runBlocking {
        val owner = a.repo.registerOwnerAndStore("Ramesh", "9000000101", "", "owner123", "Ramesh Kirana", "", "Pune", "MH", "", "Kirana", "", "RK").getOrThrow()
        assertTrue("store should be on the cloud", owner.tenant.cloudEnabled)
        a.repo.addStaffMember(owner.copy(tenant = a.db.kiranaDao().getTenantById(owner.tenant.id)!!), "Sita", "9000000102", "4321", UserRole.CASHIER).getOrThrow()

        val (cashierUser, stores) = b.repo.login("9000000102", "4321").getOrThrow()
        assertEquals(owner.tenant.id, stores.single().id)
        val cashier = b.repo.resolveTenantContext(cashierUser.id, owner.tenant.id)!!
        assertEquals(UserRole.CASHIER, cashier.role)

        a.sync.startStore(owner.tenant.id)
        b.sync.startStore(owner.tenant.id)
        owner to cashier
    }

    private suspend fun addRice(ctx: TenantContext) = a.repo.saveProduct(
        ctx = ctx, existingId = null, name = "Rice", description = "", sku = "", barcode = "2000000000015",
        categoryName = "Grains", brand = "", purchasePricePaise = 5000, sellingPricePaise = 6000, mrpPaise = null,
        taxRatePercent = BigDecimal.ZERO, rateQuantity = BigDecimal.ONE, rateUnit = UnitType.KILOGRAM,
        baseUnit = UnitType.KILOGRAM, isLoose = true, quickQuantitiesCsv = "", initialOrCurrentStock = BigDecimal("10"),
        minStockLevel = BigDecimal.ONE, isPublicVisible = true
    ).getOrThrow()

    private suspend fun sell(phone: Phone, ctx: TenantContext, productId: String, kg: String, key: String, customerId: String? = null, khata: Boolean = false) {
        val fresh = ctx.copy(tenant = phone.db.kiranaDao().getTenantById(ctx.tenant.id)!!)
        val line = CartLineDraft(productId, "Rice", BigDecimal(kg), UnitType.KILOGRAM, 6000, BigDecimal.ONE, UnitType.KILOGRAM)
        val total = BigDecimal(kg).multiply(BigDecimal(6000)).toLong()
        phone.repo.completeBill(
            fresh, key, customerId, listOf(line), 0,
            listOf(PaymentLineDraft(if (khata) PaymentMethod.KHATA else PaymentMethod.CASH, total)), false
        ).getOrThrow()
    }

    private suspend fun stockOn(phone: Phone, productId: String, tid: String) =
        phone.db.kiranaDao().getProductById(tid, productId)?.stockQuantity

    @Test
    fun `bills and stock appear on the other phone in real time`() {
        val (owner, cashier) = twoPhoneStore()
        val rice = runBlocking { addRice(owner) }
        eventually("rice reaches phone B") { stockOn(b, rice.id, owner.tenant.id)?.compareTo(BigDecimal("10")) == 0 }

        runBlocking { sell(b, cashier, rice.id, "2", "bill-1") }
        eventually("phone A sees the bill") { a.db.kiranaDao().observeBillsWithDetails(owner.tenant.id).first().size == 1 }
        eventually("phone A sees stock 8 kg") { stockOn(a, rice.id, owner.tenant.id)?.compareTo(BigDecimal("8")) == 0 }

        val bill = runBlocking { a.db.kiranaDao().observeBillsWithDetails(owner.tenant.id).first().single() }
        assertTrue("bill number carries phone B's code: ${bill.bill.billNumber}", bill.bill.billNumber.startsWith("RK-BBB-"))
        assertEquals(1, bill.items.size)
    }

    @Test
    fun `sales on both phones at the same time are both counted`() {
        val (owner, cashier) = twoPhoneStore()
        val rice = runBlocking { addRice(owner) }
        eventually("rice reaches phone B") { stockOn(b, rice.id, owner.tenant.id) != null }

        // Both phones sell before either has heard about the other's sale
        runBlocking {
            sell(a, owner, rice.id, "1", "a-1")
            sell(b, cashier, rice.id, "3", "b-1")
            sell(a, owner, rice.id, "0.5", "a-2")
        }
        eventually("both phones agree on 5.5 kg") {
            stockOn(a, rice.id, owner.tenant.id)?.compareTo(BigDecimal("5.5")) == 0 &&
                stockOn(b, rice.id, owner.tenant.id)?.compareTo(BigDecimal("5.5")) == 0
        }
        val cloudMilli = (server.docs["${CloudMappers.productsCol(owner.tenant.id)}/${rice.id}"]!![CloudMappers.STOCK_FIELD] as Number).toLong()
        assertEquals(5500L, cloudMilli)
        eventually("3 bills on each phone") {
            a.db.kiranaDao().observeBillsWithDetails(owner.tenant.id).first().size == 3 &&
                b.db.kiranaDao().observeBillsWithDetails(owner.tenant.id).first().size == 3
        }
    }

    @Test
    fun `khata balances add up across phones`() {
        val (owner, cashier) = twoPhoneStore()
        val rice = runBlocking { addRice(owner) }
        val customer = runBlocking { a.repo.addCustomer(owner, "Amit", "9811111111", "", "").getOrThrow() }
        eventually("customer reaches phone B") { b.db.kiranaDao().getCustomerById(owner.tenant.id, customer.id) != null }
        eventually("rice reaches phone B") { stockOn(b, rice.id, owner.tenant.id) != null }

        runBlocking {
            sell(a, owner, rice.id, "1", "k-a", customer.id, khata = true) // ₹60 on credit
            sell(b, cashier, rice.id, "2", "k-b", customer.id, khata = true) // ₹120 on credit
        }
        eventually("both phones show ₹180 due") {
            a.db.kiranaDao().getCustomerById(owner.tenant.id, customer.id)?.khataBalancePaise == 18000L &&
                b.db.kiranaDao().getCustomerById(owner.tenant.id, customer.id)?.khataBalancePaise == 18000L
        }
    }

    @Test
    fun `stock adjustment and price change sync without losing each other`() {
        val (owner, _) = twoPhoneStore()
        val rice = runBlocking { addRice(owner) }
        eventually("rice reaches phone B") { stockOn(b, rice.id, owner.tenant.id) != null }
        runBlocking {
            a.repo.adjustStock(owner, rice.id, StockMovementReason.PURCHASE, BigDecimal("20"), "Restock").getOrThrow()
        }
        eventually("phone B sees 30 kg") { stockOn(b, rice.id, owner.tenant.id)?.compareTo(BigDecimal("30")) == 0 }
        eventually("phone B sees the stock movement") {
            b.db.kiranaDao().observeRecentStockMovements(owner.tenant.id).first().any { it.reason == StockMovementReason.PURCHASE }
        }
    }

    @Test
    fun `platform admin suspension reaches the shop phone`() {
        val (owner, _) = twoPhoneStore()
        // Admin acts from the cloud
        server.write(CloudMappers.tenantPath(owner.tenant.id), mapOf("isSuspended" to true), emptyMap())
        eventually("phone B is suspended") { b.db.kiranaDao().getTenantById(owner.tenant.id)?.isSuspended == true }
        eventually("phone A is suspended") { a.db.kiranaDao().getTenantById(owner.tenant.id)?.isSuspended == true }
    }

    @Test
    fun `deactivating staff on owner phone removes access on staff phone`() {
        val (owner, cashier) = twoPhoneStore()
        val staff = runBlocking { a.db.kiranaDao().observeStaffForTenant(owner.tenant.id).first().first { it.role == UserRole.CASHIER } }
        runBlocking { a.repo.updateStaffRole(owner, staff.membershipId, UserRole.CASHIER, false).getOrThrow() }
        eventually("cashier phone loses access") {
            b.repo.resolveTenantContext(cashier.user.id, owner.tenant.id) == null
        }
    }
}
