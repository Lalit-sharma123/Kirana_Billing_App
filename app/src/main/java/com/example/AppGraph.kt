package com.example

import android.content.Context
import com.example.data.cloud.CloudBackend
import com.example.data.cloud.FirebaseCloudBackend
import com.example.data.cloud.SyncEngine
import com.example.data.local.KiranaDatabase
import com.example.data.repository.KiranaRepository
import com.example.data.session.SessionPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.security.SecureRandom

/** App-wide singletons (one database, one cloud connection, one sync engine per process). */
class AppGraph private constructor(context: Context) {
    private val appContext = context.applicationContext
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val database: KiranaDatabase = KiranaDatabase.getInstance(appContext)
    val cloud: CloudBackend = FirebaseCloudBackend.create(appContext)
    val deviceCode: String = loadOrCreateDeviceCode()
    val repository = KiranaRepository(database.kiranaDao(), cloud, deviceCode)
    val sessionPreferences = SessionPreferences(appContext)
    val syncEngine = SyncEngine(database.kiranaDao(), cloud, scope)

    /** 3-character code (e.g. "K7Q") that keeps bill numbers unique when several phones bill for one store. */
    private fun loadOrCreateDeviceCode(): String {
        val prefs = appContext.getSharedPreferences("kiranahub_device", Context.MODE_PRIVATE)
        prefs.getString("device_code", null)?.let { return it }
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789" // no 0/O/1/I confusion on printed bills
        val rnd = SecureRandom()
        val code = (1..3).map { alphabet[rnd.nextInt(alphabet.length)] }.joinToString("")
        prefs.edit().putString("device_code", code).apply()
        return code
    }

    companion object {
        @Volatile private var instance: AppGraph? = null
        fun get(context: Context): AppGraph =
            instance ?: synchronized(this) { instance ?: AppGraph(context).also { instance = it } }
    }
}
