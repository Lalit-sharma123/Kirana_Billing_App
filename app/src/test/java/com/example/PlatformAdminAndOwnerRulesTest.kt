package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.KiranaDatabase
import com.example.data.repository.CartLineDraft
import com.example.data.repository.KiranaRepository
import com.example.data.repository.PaymentLineDraft
import com.example.data.repository.TenantContext
import com.example.domain.PaymentMethod
import com.example.domain.SubscriptionRules
import com.example.domain.SubscriptionStatus
import com.example.domain.UnitType
import com.example.domain.UserRole
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlatformAdminAndOwnerRulesTest {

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
    fun teardown() = db.close()

    private suspend fun newStore(phone: String = "9000000011", name: String = "Test Kirana"): TenantContext =
        repo.registerOwnerAndStore(
            fullName = "Owner",
            phone = phone,
            email = "",
            password = "owner123",
            storeName = name,
            address = "",
            city = "Jaipur",
            state = "RJ",
            pinCode = "",
            businessType = "Kirana",
            gstin = "",
            invoicePrefix = "TK"
        ).getOrThrow()

    private suspend fun addProduct(ctx: TenantContext, name: String) = repo.saveProduct(
        ctx = ctx, existingId = null, name = name, description = "", sku = "", barcode = null,
        categoryName = "General", brand = "", purchasePricePaise = 800L, sellingPricePaise = 1000L,
        mrpPaise = null, taxRatePercent = BigDecimal.ZERO, rateQuantity = BigDecimal.ONE,
        rateUnit = UnitType.PIECE, baseUnit = UnitType.PIECE, isLoose = false, quickQuantitiesCsv = "",
        initialOrCurrentStock = BigDecimal("10"), minStockLevel = BigDecimal.ONE, isPublicVisible = true
    )

    @Test
    fun `platform admin is seeded and can only sign in through admin login`() = runTest {
        repo.ensurePlatformAdminSeeded()
        assertTrue(repo.isAdminUsingDefaultPassword())

        val admin = repo.loginPlatformAdmin(KiranaRepository.DEFAULT_ADMIN_PHONE, KiranaRepository.DEFAULT_ADMIN_PASSWORD).getOrThrow()
        assertTrue(admin.isSuperAdmin)

        // Store login refuses the admin account; admin login refuses a store owner
        val storeLogin = repo.login(KiranaRepository.DEFAULT_ADMIN_PHONE, KiranaRepository.DEFAULT_ADMIN_PASSWORD)
        assertTrue(storeLogin.exceptionOrNull()?.message!!.contains("Admin Login"))
        newStore()
        assertTrue(repo.loginPlatformAdmin("9000000011", "owner123").isFailure)

        // Admin number cannot be used to register a shop
        val hijack = repo.registerOwnerAndStore("X", KiranaRepository.DEFAULT_ADMIN_PHONE, "", KiranaRepository.DEFAULT_ADMIN_PASSWORD,
            "Fake", "", "", "", "", "", "", "")
        assertTrue(hijack.isFailure)

        repo.changeOwnPassword(admin.id, KiranaRepository.DEFAULT_ADMIN_PASSWORD, "NewSecret9").getOrThrow()
        assertFalse(repo.isAdminUsingDefaultPassword())
        assertTrue(repo.loginPlatformAdmin(KiranaRepository.DEFAULT_ADMIN_PHONE, "NewSecret9").isSuccess)
    }

    @Test
    fun `wrong password and unknown number give the same error`() = runTest {
        newStore()
        val wrongPwd = repo.login("9000000011", "nope").exceptionOrNull()?.message
        val unknown = repo.login("9000009999", "nope").exceptionOrNull()?.message
        assertEquals(wrongPwd, unknown)
    }

    @Test
    fun `plan request is pending until admin approves it`() = runTest {
        repo.ensurePlatformAdminSeeded()
        val admin = repo.loginPlatformAdmin(KiranaRepository.DEFAULT_ADMIN_PHONE, KiranaRepository.DEFAULT_ADMIN_PASSWORD).getOrThrow()
        val ctx = newStore()

        repo.requestPlanChange(ctx, "plan_pro", annualBilling = true).getOrThrow()
        // Requesting does not change the plan by itself
        assertEquals("plan_trial", repo.getTenantById(ctx.tenant.id)!!.subscriptionPlanId)

        val pending = repo.observePendingPlanRequests().first()
        assertEquals(1, pending.size)

        repo.adminApprovePlanRequest(admin, pending.single()).getOrThrow()
        val updated = repo.getTenantById(ctx.tenant.id)!!
        assertEquals("plan_pro", updated.subscriptionPlanId)
        assertEquals(SubscriptionStatus.ACTIVE, updated.subscriptionStatus)
        assertTrue(SubscriptionRules.daysRemaining(updated) in 364..365)
        assertTrue(repo.observePendingPlanRequests().first().isEmpty())
    }

    @Test
    fun `expired subscription blocks billing and admin extension restores it`() = runTest {
        repo.ensurePlatformAdminSeeded()
        val admin = repo.loginPlatformAdmin(KiranaRepository.DEFAULT_ADMIN_PHONE, KiranaRepository.DEFAULT_ADMIN_PASSWORD).getOrThrow()
        val ctx = newStore()
        val product = addProduct(ctx, "Biscuit").getOrThrow()

        val expired = ctx.tenant.copy(currentPeriodEndsAt = System.currentTimeMillis() - 1000)
        db.kiranaDao().updateTenant(expired)
        assertEquals(SubscriptionStatus.EXPIRED, SubscriptionRules.effectiveStatus(expired))

        val line = CartLineDraft(product.id, product.name, BigDecimal.ONE, UnitType.PIECE, 1000L, BigDecimal.ONE, UnitType.PIECE)
        val blocked = repo.completeBill(ctx.copy(tenant = expired), "k1", null, listOf(line), 0L,
            listOf(PaymentLineDraft(PaymentMethod.CASH, 1000L)), false)
        assertTrue(blocked.isFailure)

        repo.adminExtendSubscription(admin, ctx.tenant.id, 30).getOrThrow()
        val renewed = repo.getTenantById(ctx.tenant.id)!!
        val ok = repo.completeBill(ctx.copy(tenant = renewed), "k2", null, listOf(line), 0L,
            listOf(PaymentLineDraft(PaymentMethod.CASH, 1000L)), false)
        assertTrue(ok.isSuccess)
    }

    @Test
    fun `plan limits cap staff and products`() = runTest {
        val ctx = newStore()
        // Trial plan allows 2 team members: the owner plus one
        repo.addStaffMember(ctx, "Cashier A", "9000000021", "1234", UserRole.CASHIER).getOrThrow()
        val third = repo.addStaffMember(ctx, "Cashier B", "9000000022", "1234", UserRole.CASHIER)
        assertTrue(third.exceptionOrNull()?.message!!.contains("allows 2"))

        val plan = db.kiranaDao().getSubscriptionPlanById("plan_trial")!!
        db.kiranaDao().updateSubscriptionPlan(plan.copy(maxProducts = 1))
        addProduct(ctx, "One").getOrThrow()
        assertTrue(addProduct(ctx, "Two").isFailure)
    }

    @Test
    fun `owner cannot deactivate themselves and admin can reset owner password`() = runTest {
        repo.ensurePlatformAdminSeeded()
        val admin = repo.loginPlatformAdmin(KiranaRepository.DEFAULT_ADMIN_PHONE, KiranaRepository.DEFAULT_ADMIN_PASSWORD).getOrThrow()
        val ctx = newStore()
        val self = db.kiranaDao().observeStaffForTenant(ctx.tenant.id).first().single()
        assertTrue(repo.updateStaffRole(ctx, self.membershipId, UserRole.CASHIER, false).isFailure)

        repo.adminResetOwnerPassword(admin, ctx.tenant.id, "fresh123").getOrThrow()
        assertTrue(repo.login("9000000011", "owner123").isFailure)
        assertNotNull(repo.login("9000000011", "fresh123").getOrNull())
    }

    @Test
    fun `admin can onboard a store on a paid plan`() = runTest {
        repo.ensurePlatformAdminSeeded()
        val admin = repo.loginPlatformAdmin(KiranaRepository.DEFAULT_ADMIN_PHONE, KiranaRepository.DEFAULT_ADMIN_PASSWORD).getOrThrow()
        val tenant = repo.adminCreateStore(admin, "Meena", "+91 90000 00031", "temp1234", "Meena Stores",
            "Pune", "MH", "plan_starter", 30, loadStarterCatalog = false).getOrThrow()
        assertEquals("plan_starter", tenant.subscriptionPlanId)
        val (owner, stores) = repo.login("9000000031", "temp1234").getOrThrow()
        assertEquals("Meena", owner.fullName)
        assertEquals(tenant.id, stores.single().id)
    }

    @Test
    fun `store settings save keeps admin plan and validates upi id`() = runTest {
        repo.ensurePlatformAdminSeeded()
        val admin = repo.loginPlatformAdmin(KiranaRepository.DEFAULT_ADMIN_PHONE, KiranaRepository.DEFAULT_ADMIN_PASSWORD).getOrThrow()
        val ctx = newStore()
        // Admin upgrades the store while the owner's screen still holds the old tenant copy
        repo.adminAssignPlan(admin, ctx.tenant.id, "plan_business", 365).getOrThrow()

        assertTrue(repo.updateStoreSettings(ctx, ctx.tenant.copy(upiId = "not a upi")).isFailure)
        repo.updateStoreSettings(ctx, ctx.tenant.copy(upiId = "testkirana@okaxis", receiptFooter = "Dhanyavaad")).getOrThrow()

        val saved = repo.getTenantById(ctx.tenant.id)!!
        assertEquals("testkirana@okaxis", saved.upiId)
        assertEquals("Dhanyavaad", saved.receiptFooter)
        assertEquals("plan_business", saved.subscriptionPlanId)
    }
}
