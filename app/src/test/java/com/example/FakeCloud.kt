package com.example

import com.example.data.cloud.CloudAuthException
import com.example.data.cloud.CloudBackend
import com.example.data.cloud.CloudDoc
import com.example.data.cloud.CloudQuery
import com.example.data.cloud.CloudStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** In-memory stand-in for Firestore + Auth shared by several simulated phones. */
class FakeCloudServer {
    val docs = LinkedHashMap<String, MutableMap<String, Any?>>()
    val accounts = HashMap<String, Pair<String, String>>() // phone -> (uid, password)
    val version = MutableStateFlow(0)
    private var nextUid = 1

    @Synchronized fun newUid() = "uid${nextUid++}"

    @Synchronized fun write(path: String, data: Map<String, Any?>, increments: Map<String, Long>) {
        val doc = docs.getOrPut(path) { LinkedHashMap() }
        doc.putAll(data)
        increments.forEach { (k, v) -> doc[k] = ((doc[k] as? Number)?.toLong() ?: 0L) + v }
        version.value++
    }

    @Synchronized fun snapshot(collection: String, q: CloudQuery, group: Boolean = false): List<CloudDoc> {
        val depth = collection.count { it == '/' } + 1
        return docs.filter { (path, _) ->
            if (group) path.split("/").let { it.size >= 2 && it[it.size - 2] == collection }
            else path.startsWith("$collection/") && path.count { it == '/' } == depth
        }.map { (path, data) -> CloudDoc(path.substringAfterLast('/'), HashMap(data)) }
            .filter { d -> q.whereEqual?.let { (f, v) -> d.data[f] == v } ?: true }
            .let { list -> q.orderByDesc?.let { f -> list.sortedByDescending { (it.data[f] as? Number)?.toLong() ?: 0L } } ?: list }
            .let { list -> q.limit?.let { list.take(it.toInt()) } ?: list }
    }
}

/** One phone's connection: its own signed-in account, shared server data. */
class FakeCloudClient(private val server: FakeCloudServer) : CloudBackend {
    private var uid: String? = null
    override val isAvailable = true
    override val status: StateFlow<CloudStatus> = MutableStateFlow(CloudStatus.ONLINE)
    override fun currentUid() = uid

    override suspend fun signIn(phone: String, password: String): String {
        val acc = server.accounts[phone]
        if (acc == null || acc.second != password) throw CloudAuthException(CloudAuthException.Kind.INVALID_CREDENTIALS, "bad")
        uid = acc.first
        return acc.first
    }

    override suspend fun signUp(phone: String, password: String): String {
        if (server.accounts.containsKey(phone)) throw CloudAuthException(CloudAuthException.Kind.ACCOUNT_EXISTS, "exists")
        val id = server.newUid()
        server.accounts[phone] = id to password
        uid = id
        return id
    }

    override suspend fun createOrVerifyOtherAccount(phone: String, password: String): String {
        server.accounts[phone]?.let { (id, pw) ->
            if (pw != password) throw CloudAuthException(CloudAuthException.Kind.INVALID_CREDENTIALS, "bad")
            return id
        }
        val id = server.newUid()
        server.accounts[phone] = id to password
        return id
    }

    override suspend fun changePassword(phone: String, currentPassword: String, newPassword: String) {
        server.accounts[phone] = server.accounts[phone]!!.first to newPassword
    }

    override suspend fun signOut() { uid = null }
    override suspend fun get(path: String): CloudDoc? = synchronized(server) { server.docs[path]?.let { CloudDoc(path.substringAfterLast('/'), HashMap(it)) } }
    override suspend fun query(collection: String, query: CloudQuery, collectionGroup: Boolean) = server.snapshot(collection, query, collectionGroup)
    override fun listen(collection: String, query: CloudQuery): Flow<List<CloudDoc>> =
        server.version.map { server.snapshot(collection, query) }.distinctUntilChanged()
    override fun listenDoc(path: String): Flow<CloudDoc?> =
        server.version.map { synchronized(server) { server.docs[path]?.let { CloudDoc(path.substringAfterLast('/'), HashMap(it)) } } }.distinctUntilChanged()
    override fun write(path: String, data: Map<String, Any?>, increments: Map<String, Long>) = server.write(path, data, increments)
    override suspend fun writeAndWait(path: String, data: Map<String, Any?>) = server.write(path, data, emptyMap())
}
