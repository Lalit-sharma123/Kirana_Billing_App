package com.example.data.cloud

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** A document as seen by the app: id + plain values (String, Long, Double, Boolean, List, Map, null). */
data class CloudDoc(
    val id: String,
    val data: Map<String, Any?>,
    /** True while the data only comes from the phone's offline cache. */
    val fromCache: Boolean = false
)

enum class CloudStatus(val label: String) {
    NOT_CONFIGURED("Local only"),
    OFFLINE("Offline – will sync"),
    ONLINE("Live")
}

class CloudAuthException(val kind: Kind, message: String) : Exception(message) {
    enum class Kind { INVALID_CREDENTIALS, ACCOUNT_EXISTS, NETWORK, OTHER }
}

/** Optional server-side filter for listeners and queries. */
data class CloudQuery(
    val whereEqual: Pair<String, Any>? = null,
    val orderByDesc: String? = null,
    val limit: Long? = null
)

/**
 * The only thing the app knows about the cloud. Firebase implements it in production;
 * tests use an in-memory fake so the sync rules can be verified without a network.
 */
interface CloudBackend {
    val isAvailable: Boolean
    val status: StateFlow<CloudStatus>

    // --- Authentication ---
    fun currentUid(): String?
    /** Signs in the current user. Returns the account id. */
    suspend fun signIn(phone: String, password: String): String
    /** Creates a new account and signs the current user in as it. */
    suspend fun signUp(phone: String, password: String): String
    /** Creates (or verifies) somebody else's account without changing who is signed in. Returns their account id. */
    suspend fun createOrVerifyOtherAccount(phone: String, password: String): String
    suspend fun changePassword(phone: String, currentPassword: String, newPassword: String)
    suspend fun signOut()

    // --- Data ---
    suspend fun get(path: String): CloudDoc?
    suspend fun query(collection: String, query: CloudQuery = CloudQuery(), collectionGroup: Boolean = false): List<CloudDoc>
    fun listen(collection: String, query: CloudQuery = CloudQuery()): Flow<List<CloudDoc>>
    fun listenDoc(path: String): Flow<CloudDoc?>

    /**
     * Merge-writes [data] and atomically adds [increments] to numeric fields.
     * Never blocks on the network: writes are queued on the phone and sent when online.
     */
    fun write(path: String, data: Map<String, Any?>, increments: Map<String, Long> = emptyMap())

    /** Same as [write] but waits for the server to accept it (used during sign-up and onboarding). */
    suspend fun writeAndWait(path: String, data: Map<String, Any?>)
}

/** Firebase accounts use email + password; the app signs in with mobile number + PIN, so we map them. */
object CloudAccounts {
    fun emailFor(phone: String): String = "$phone@users.kiranahub.app"

    /** Firebase needs 6+ characters; staff PINs can be 4. The prefix keeps the PIN itself unchanged for users. */
    fun passwordFor(raw: String): String = "kh#$raw"
}
