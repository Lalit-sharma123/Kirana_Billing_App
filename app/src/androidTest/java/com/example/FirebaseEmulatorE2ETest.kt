package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.data.cloud.CloudMappers
import com.example.data.cloud.FirebaseCloudBackend
import com.example.data.cloud.SyncEngine
import com.example.data.local.KiranaDatabase
import com.example.data.repository.CartLineDraft
import com.example.data.repository.KiranaRepository
import com.example.data.repository.PaymentLineDraft
import com.example.domain.PaymentMethod
import com.example.domain.UnitType
import com.example.domain.UserRole
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.net.HttpURLConnection
import java.net.URL

/**
 * End-to-end against the Firebase Emulator Suite with the real Firebase SDK and the real security rules.
 * Runs only in builds made with firebase.emulator.host / FIREBASE_EMULATOR_HOST set.
 */
@RunWith(AndroidJUnit4::class)
class FirebaseEmulatorE2ETest {

    private val host = BuildConfig.FIREBASE_EMULATOR_HOST

    private fun eventually(what: String, timeoutMs: Long = 20000, check: suspend () -> Boolean) = runBlocking {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (check()) return@runBlocking
            delay(200)
        }
        throw AssertionError("Timed out waiting for: $what")
    }

    /** Emulator-only admin write that bypasses security rules ("Bearer owner"). */
    private fun adminPatch(docPath: String, field: String, jsonValue: String) {
        val url = URL("http://$host:8080/v1/projects/demo-kiranahub/databases/(default)/documents/$docPath?updateMask.fieldPaths=$field")
        (url.openConnection() as HttpURLConnection).run {
            requestMethod = "PATCH"
            setRequestProperty("Authorization", "Bearer owner")
            setRequestProperty("Content-Type", "application/json")
            doOutput = true
            outputStream.use { it.write("""{"fields":{"$field":$jsonValue}}""".toByteArray()) }
            check(responseCode in 200..299) { "PATCH $docPath -> $responseCode" }
            disconnect()
        }
    }

    private fun newPhone(): Pair<KiranaDatabase, KiranaRepository> {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), KiranaDatabase::class.java).build()
        return db to KiranaRepository(db.kiranaDao(), cloud, "E2E")
    }

    private val cloud by lazy { FirebaseCloudBackend.create(ApplicationProvider.getApplicationContext()) }

    @Test
    fun storeOwnerStaffBillingAndAdminSuspensionRoundTrip() {
        assumeTrue("Needs a build with FIREBASE_EMULATOR_HOST", host.isNotBlank())
        assertTrue(cloud.isAvailable)
        val suffix = (System.currentTimeMillis() % 100_000_000).toString().padStart(8, '0')
        val ownerPhone = "91$suffix"
        val staffPhone = "92$suffix"

        // --- Phone A: owner registers; store is published to the cloud (rules: trial only)
        val (dbA, repoA) = newPhone()
        val owner = runBlocking {
            repoA.registerOwnerAndStore("E2E Owner", ownerPhone, "", "owner123", "E2E Kirana", "", "Pune", "MH", "", "Kirana", "", "EK").getOrThrow()
        }
        assertTrue("store published to cloud", owner.tenant.cloudEnabled)
        val tid = owner.tenant.id
        assertNotNull(runBlocking { cloud.get(CloudMappers.tenantPath(tid)) })

        val sync = SyncEngine(dbA.kiranaDao(), cloud, CoroutineScope(SupervisorJob() + Dispatchers.IO))
        sync.startStore(tid)

        // Product + bill on phone A reach the cloud, stock as a server-side counter
        val fresh = owner.copy(tenant = runBlocking { dbA.kiranaDao().getTenantById(tid)!! })
        val rice = runBlocking {
            repoA.saveProduct(fresh, null, "Rice", "", "", null, "Grains", "", 5000, 6000, null, BigDecimal.ZERO,
                BigDecimal.ONE, UnitType.KILOGRAM, UnitType.KILOGRAM, true, "", BigDecimal("10"), BigDecimal.ONE, true).getOrThrow()
        }
        eventually("product in cloud") { cloud.get("${CloudMappers.productsCol(tid)}/${rice.id}") != null }
        runBlocking {
            repoA.completeBill(
                fresh, "e2e-bill-1", null,
                listOf(CartLineDraft(rice.id, "Rice", BigDecimal("2.5"), UnitType.KILOGRAM, 6000, BigDecimal.ONE, UnitType.KILOGRAM)),
                0, listOf(PaymentLineDraft(PaymentMethod.CASH, 15000)), false
            ).getOrThrow()
        }
        eventually("bill in cloud") { cloud.query(CloudMappers.billsCol(tid)).size == 1 }
        eventually("cloud stock is 7.5 kg") {
            (cloud.get("${CloudMappers.productsCol(tid)}/${rice.id}")?.data?.get(CloudMappers.STOCK_FIELD) as? Number)?.toLong() == 7500L
        }
        eventually("usage stats reported") {
            (cloud.get("${CloudMappers.STATS}/$tid")?.data?.get("billCount") as? Number)?.toLong() == 1L
        }

        // Owner adds a cashier: their cloud login is created without signing the owner out
        runBlocking { repoA.addStaffMember(fresh, "E2E Cashier", staffPhone, "4321", UserRole.CASHIER).getOrThrow() }
        val ownerUid = cloud.currentUid()
        assertNotNull(ownerUid)

        // --- Admin suspends the store in the cloud -> phone A sees it live
        adminPatch(CloudMappers.tenantPath(tid), "isSuspended", """{"booleanValue":true}""")
        eventually("phone A sees suspension") { dbA.kiranaDao().getTenantById(tid)?.isSuspended == true }
        adminPatch(CloudMappers.tenantPath(tid), "isSuspended", """{"booleanValue":false}""")
        eventually("phone A sees re-activation") { dbA.kiranaDao().getTenantById(tid)?.isSuspended == false }
        sync.stopAll()

        // --- Phone B: cashier signs in for the first time and gets the store from the cloud
        runBlocking { cloud.signOut() }
        val (dbB, repoB) = newPhone()
        val (cashierUser, stores) = runBlocking { repoB.login(staffPhone, "4321").getOrThrow() }
        assertEquals(tid, stores.single().id)
        val cashierCtx = runBlocking { repoB.resolveTenantContext(cashierUser.id, tid) }
        assertEquals(UserRole.CASHIER, cashierCtx?.role)
        val syncB = SyncEngine(dbB.kiranaDao(), cloud, CoroutineScope(SupervisorJob() + Dispatchers.IO))
        syncB.startStore(tid)
        eventually("phone B receives the bill") { dbB.kiranaDao().observeBillsWithDetails(tid).first().size == 1 }
        eventually("phone B sees 7.5 kg") { dbB.kiranaDao().getProductById(tid, rice.id)?.stockQuantity?.compareTo(BigDecimal("7.5")) == 0 }

        // Rules: a cashier may not change prices; the write is rejected and the cloud keeps the real price
        cloud.write("${CloudMappers.productsCol(tid)}/${rice.id}", mapOf("sellingPricePaise" to 1L))
        runBlocking { delay(1500) }
        val serverPrice = runBlocking {
            val url = URL("http://$host:8080/v1/projects/demo-kiranahub/databases/(default)/documents/${CloudMappers.productsCol(tid)}/${rice.id}")
            (url.openConnection() as HttpURLConnection).run {
                setRequestProperty("Authorization", "Bearer owner")
                inputStream.bufferedReader().readText().also { disconnect() }
            }
        }
        val price = org.json.JSONObject(serverPrice).getJSONObject("fields").getJSONObject("sellingPricePaise").getString("integerValue")
        assertEquals("cashier's price change must be rejected by the rules", "6000", price)
        syncB.stopAll()
        runBlocking { cloud.signOut() }
        dbA.close()
        dbB.close()
    }

    /** Creates a Firebase Auth user in the emulator (as you would in the Firebase console). Returns its uid. */
    private fun createAuthUser(phone: String, password: String): String {
        val url = URL("http://$host:9099/identitytoolkit.googleapis.com/v1/accounts:signUp?key=demo")
        val body = """{"email":"${com.example.data.cloud.CloudAccounts.emailFor(phone)}","password":"${com.example.data.cloud.CloudAccounts.passwordFor(password)}","returnSecureToken":true}"""
        return (url.openConnection() as HttpURLConnection).run {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json")
            doOutput = true
            outputStream.use { it.write(body.toByteArray()) }
            val text = inputStream.bufferedReader().readText()
            disconnect()
            org.json.JSONObject(text).getString("localId")
        }
    }

    @Test
    fun platformAdminSignsInThroughCloudOnly() {
        assumeTrue("Needs a build with FIREBASE_EMULATOR_HOST", host.isNotBlank())
        val suffix = (System.currentTimeMillis() % 100_000_000).toString().padStart(8, '0')
        val adminPhone = "93$suffix"
        val plainPhone = "94$suffix"
        val adminUid = createAuthUser(adminPhone, "AdminPass1")
        createAuthUser(plainPhone, "UserPass1")
        // Console step: add the uid to platformAdmins
        adminPatch("${CloudMappers.ADMINS}/$adminUid", "name", """{"stringValue":"Owner"}""")

        val (db, repo) = newPhone()
        // The built-in default admin must not work once the cloud is set up
        assertTrue(runBlocking { repo.loginPlatformAdmin(KiranaRepository.DEFAULT_ADMIN_PHONE, KiranaRepository.DEFAULT_ADMIN_PASSWORD) }.isFailure)
        // A normal account is not an admin
        val notAdmin = runBlocking { repo.loginPlatformAdmin(plainPhone, "UserPass1") }
        assertEquals("This account is not a platform admin", notAdmin.exceptionOrNull()?.message)
        // Wrong password
        assertTrue(runBlocking { repo.loginPlatformAdmin(adminPhone, "wrong-pass") }.isFailure)
        // The real admin gets in and can read the plans collection
        val admin = runBlocking { repo.loginPlatformAdmin(adminPhone, "AdminPass1").getOrThrow() }
        assertTrue(admin.isSuperAdmin)
        assertEquals(adminUid, cloud.currentUid())
        runBlocking { cloud.query(CloudMappers.TENANTS) } // admin may list every store (throws if denied)
        runBlocking { cloud.signOut() }
        db.close()
    }
}
