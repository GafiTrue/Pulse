package dev.pulse.app

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal enum class ServerStatus(val label:Int) { UP(R.string.available),DOWN(R.string.down),UNKNOWN(R.string.unknown) }
internal data class Reading(val time:Long, val cpu:Double?, val ram:Double?, val disk:Double?,
    val network:Double?, val uptime:Double?, val availability:Double?)
internal data class Node(val name:String,val status:ServerStatus,val cpu:Int?=null,val ram:Int?=null,val disk:Int?=null,
    val network:Double?=null,val uptime:Double?=null,val history:List<Reading> = emptyList())
internal data class Snapshot(val nodes:List<Node> = emptyList(),val updated:Long?=null)
internal interface ServerRepository {
    fun observe(window:String):Flow<Snapshot>
    suspend fun refresh(window:String):Long
    suspend fun register(id:String)
}
internal class LiveRepository(private val remote:PulseApi,private val dao:PulseDao, private val deadlineMs:Long=20_000):ServerRepository {
    private val lock=Mutex()
    override fun observe(window:String)=dao.observe(window).map { it.snapshot() }.flowOn(Dispatchers.Default)
    override suspend fun register(id:String) {
        require(targetPattern.matches(id))
        require(remote.register(TargetDto(id)).id==id)
    }
    override suspend fun refresh(window:String)=withContext(Dispatchers.IO) {
        withTimeoutOrNull(deadlineMs) { lock.withLock {
            require(remote.health().status=="ok")
            val nodes=remote.servers().map { it.entity(window) }
            require(nodes.distinctBy { it.id }.size==nodes.size)
            val permits=kotlinx.coroutines.sync.Semaphore(3)
            val metrics=coroutineScope {
                nodes.map { node -> async {
                    permits.withPermit { remote.metrics(node.id,window).entities(node.id,window) }
                } }.awaitAll().flatten()
            }
            dao.replace(SyncEntity(window,System.currentTimeMillis()),nodes,metrics)
        } } ?: throw java.net.SocketTimeoutException("Refresh deadline exceeded")
    }
}
