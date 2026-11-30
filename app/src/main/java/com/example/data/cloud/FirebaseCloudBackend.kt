package com.example.data.cloud

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.tasks.await

/**
 * Firebase Auth + Cloud Firestore. Active when either:
 *  - app/google-services.json from your Firebase project is present (production), or
 *  - BuildConfig.FIREBASE_EMULATOR_HOST is set (local Firebase Emulator Suite, for testing).
 * Otherwise [isAvailable] is false and the app keeps working fully offline on the phone.
 */
class FirebaseCloudBackend private constructor(
    private val app: FirebaseApp?,
    private val context: Context
) : CloudBackend {

    private val emulatorHost = BuildConfig.FIREBASE_EMULATOR_HOST

    private val db: FirebaseFirestore? = app?.let { FirebaseFirestore.getInstance(it) }?.also { fs ->
        if (emulatorHost.isNotBlank()) runCatching { fs.useEmulator(emulatorHost, 8080) }
    }
    private val auth: FirebaseAuth? = app?.let { FirebaseAuth.getInstance(it) }?.also { a ->
        if (emulatorHost.isNotBlank()) runCatching { a.useEmulator(emulatorHost, 9099) }
    }

    override val isAvailable: Boolean = app != null

    private val _status = MutableStateFlow(if (app == null) CloudStatus.NOT_CONFIGURED else CloudStatus.OFFLINE)
    override val status: StateFlow<CloudStatus> = _status.asStateFlow()

    private fun markFromCache(fromCache: Boolean) {
        _status.value = if (fromCache) CloudStatus.OFFLINE else CloudStatus.ONLINE
    }

    // --- Auth ---

    override fun currentUid(): String? = auth?.currentUser?.uid

    override suspend fun signIn(phone: String, password: String): String = authCall {
        auth!!.signInWithEmailAndPassword(CloudAccounts.emailFor(phone), CloudAccounts.passwordFor(password)).await().user!!.uid
    }

    override suspend fun signUp(phone: String, password: String): String = authCall {
        auth!!.createUserWithEmailAndPassword(CloudAccounts.emailFor(phone), CloudAccounts.passwordFor(password)).await().user!!.uid
    }

    override suspend fun createOrVerifyOtherAccount(phone: String, password: String): String = authCall {
        val secondary = secondaryAuth()
        try {
            val uid = try {
                secondary.createUserWithEmailAndPassword(CloudAccounts.emailFor(phone), CloudAccounts.passwordFor(password)).await().user!!.uid
            } catch (e: FirebaseAuthUserCollisionException) {
                // Account exists (e.g. staff at another store): the PIN must match theirs
                secondary.signInWithEmailAndPassword(CloudAccounts.emailFor(phone), CloudAccounts.passwordFor(password)).await().user!!.uid
            }
            uid
        } finally {
            secondary.signOut()
        }
    }

    override suspend fun changePassword(phone: String, currentPassword: String, newPassword: String) {
        authCall {
            val user = auth!!.currentUser ?: throw CloudAuthException(CloudAuthException.Kind.OTHER, "Please sign in again")
            user.reauthenticate(EmailAuthProvider.getCredential(CloudAccounts.emailFor(phone), CloudAccounts.passwordFor(currentPassword))).await()
            user.updatePassword(CloudAccounts.passwordFor(newPassword)).await()
        }
    }

    override suspend fun signOut() {
        auth?.signOut()
    }

    private fun secondaryAuth(): FirebaseAuth {
        val name = "kiranahub-secondary"
        val secondaryApp = FirebaseApp.getApps(context).firstOrNull { it.name == name }
            ?: FirebaseApp.initializeApp(context, app!!.options, name)
        return FirebaseAuth.getInstance(secondaryApp).also {
            if (emulatorHost.isNotBlank()) runCatching { it.useEmulator(emulatorHost, 9099) }
        }
    }

    private inline fun <T> authCall(block: () -> T): T {
        if (auth == null) throw CloudAuthException(CloudAuthException.Kind.OTHER, "Cloud is not configured")
        return try {
            block()
        } catch (e: CloudAuthException) {
            throw e
        } catch (e: FirebaseAuthUserCollisionException) {
            throw CloudAuthException(CloudAuthException.Kind.ACCOUNT_EXISTS, "This mobile number is already registered")
        } catch (e: FirebaseAuthInvalidCredentialsException) {
            throw CloudAuthException(CloudAuthException.Kind.INVALID_CREDENTIALS, "Incorrect mobile number or password")
        } catch (e: FirebaseAuthInvalidUserException) {
            throw CloudAuthException(CloudAuthException.Kind.INVALID_CREDENTIALS, "Incorrect mobile number or password")
        } catch (e: FirebaseNetworkException) {
            throw CloudAuthException(CloudAuthException.Kind.NETWORK, "No internet connection")
        } catch (e: Exception) {
            throw CloudAuthException(CloudAuthException.Kind.OTHER, e.message ?: "Cloud sign-in failed")
        }
    }

    // --- Data ---

    private fun DocumentSnapshot.toCloudDoc(): CloudDoc? =
        if (!exists()) null else CloudDoc(id, data.orEmpty(), metadata.isFromCache)

    private fun buildQuery(base: Query, q: CloudQuery): Query {
        var query = base
        q.whereEqual?.let { (field, value) -> query = query.whereEqualTo(field, value) }
        q.orderByDesc?.let { query = query.orderBy(it, Query.Direction.DESCENDING) }
        q.limit?.let { query = query.limit(it) }
        return query
    }

    override suspend fun get(path: String): CloudDoc? =
        db!!.document(path).get().await().toCloudDoc()

    override suspend fun query(collection: String, query: CloudQuery, collectionGroup: Boolean): List<CloudDoc> {
        val base: Query = if (collectionGroup) db!!.collectionGroup(collection) else db!!.collection(collection)
        return buildQuery(base, query).get().await().documents.mapNotNull { it.toCloudDoc() }
    }

    override fun listen(collection: String, query: CloudQuery): Flow<List<CloudDoc>> {
        val fs = db ?: return emptyFlow()
        return callbackFlow {
            val reg = buildQuery(fs.collection(collection), query).addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(TAG, "Listener $collection stopped: ${err.message}")
                    close()
                    return@addSnapshotListener
                }
                if (snap != null) {
                    markFromCache(snap.metadata.isFromCache)
                    trySend(snap.documents.mapNotNull { it.toCloudDoc() })
                }
            }
            awaitClose { reg.remove() }
        }
    }

    override fun listenDoc(path: String): Flow<CloudDoc?> {
        val fs = db ?: return emptyFlow()
        return callbackFlow {
            val reg = fs.document(path).addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(TAG, "Listener $path stopped: ${err.message}")
                    close()
                    return@addSnapshotListener
                }
                if (snap != null) {
                    markFromCache(snap.metadata.isFromCache)
                    trySend(snap.toCloudDoc())
                }
            }
            awaitClose { reg.remove() }
        }
    }

    override fun write(path: String, data: Map<String, Any?>, increments: Map<String, Long>) {
        val fs = db ?: return
        val payload = HashMap<String, Any?>(data)
        increments.forEach { (k, v) -> if (v != 0L) payload[k] = FieldValue.increment(v) }
        if (payload.isEmpty()) return
        fs.document(path).set(payload, SetOptions.merge())
            .addOnFailureListener { Log.w(TAG, "Write $path failed: ${it.message}") }
    }

    override suspend fun writeAndWait(path: String, data: Map<String, Any?>) {
        db!!.document(path).set(data, SetOptions.merge()).await()
    }

    companion object {
        private const val TAG = "KiranaCloud"

        fun create(context: Context): FirebaseCloudBackend {
            val ctx = context.applicationContext
            val app: FirebaseApp? = runCatching {
                FirebaseApp.getApps(ctx).firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }
                    ?: if (BuildConfig.FIREBASE_EMULATOR_HOST.isNotBlank()) {
                        // Demo project ids ("demo-...") only ever talk to the local emulator
                        FirebaseApp.initializeApp(
                            ctx,
                            FirebaseOptions.Builder()
                                .setProjectId("demo-kiranahub")
                                .setApplicationId("1:000000000000:android:0000000000000000")
                                .setApiKey("demo-key-not-used-by-emulator")
                                .build()
                        )
                    } else {
                        FirebaseApp.initializeApp(ctx) // null when google-services.json is missing
                    }
            }.getOrNull()
            return FirebaseCloudBackend(app, ctx)
        }
    }
}
