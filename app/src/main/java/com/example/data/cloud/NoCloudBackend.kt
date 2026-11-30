package com.example.data.cloud

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

/** Used when Firebase isn't configured: everything stays on the phone. */
object NoCloudBackend : CloudBackend {
    override val isAvailable = false
    override val status: StateFlow<CloudStatus> = MutableStateFlow(CloudStatus.NOT_CONFIGURED)
    private fun off(): Nothing = throw CloudAuthException(CloudAuthException.Kind.OTHER, "Cloud is not configured")
    override fun currentUid(): String? = null
    override suspend fun signIn(phone: String, password: String): String = off()
    override suspend fun signUp(phone: String, password: String): String = off()
    override suspend fun createOrVerifyOtherAccount(phone: String, password: String): String = off()
    override suspend fun changePassword(phone: String, currentPassword: String, newPassword: String) = off()
    override suspend fun signOut() = Unit
    override suspend fun get(path: String): CloudDoc? = null
    override suspend fun query(collection: String, query: CloudQuery, collectionGroup: Boolean): List<CloudDoc> = emptyList()
    override fun listen(collection: String, query: CloudQuery): Flow<List<CloudDoc>> = emptyFlow()
    override fun listenDoc(path: String): Flow<CloudDoc?> = emptyFlow()
    override fun write(path: String, data: Map<String, Any?>, increments: Map<String, Long>) = Unit
    override suspend fun writeAndWait(path: String, data: Map<String, Any?>) = Unit
}
