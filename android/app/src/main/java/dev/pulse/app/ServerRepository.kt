package dev.pulse.app

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal enum class ServerStatus(val label:Int) { UP(R.string.available),DOWN(R.string.down),UNKNOWN(R.string.unknown) }
internal data class Reading(val time:Long,val value:Float?)
internal data class Node(val name:String,val status:ServerStatus,val cpu:Int?=null,val ram:Int?=null,val disk:Int?=null,
    val network:Double?=null,val uptime:Double?=null,val history:List<Reading> = emptyList())
internal data class Snapshot(val nodes:List<Node> = emptyList(),val updated:Long?=null)
internal interface ServerRepository {
    fun observe(window:String):Flow<Snapshot>
    suspend fun refresh(window:String)
    suspend fun register(id:String)
}
internal class LiveRepository(private val remote:PulseApi,private val dao:PulseDao):ServerRepository {
    private val lock=Mutex()
    override fun observe(window:String)=dao.observe(window).map { it.snapshot() }.flowOn(Dispatchers.Default)
    override suspend fun register(id:String) {
        require(targetPattern.matches(id))
        require(remote.register(TargetDto(id)).id==id)
    }
    override suspend fun refresh(window:String)=withContext(Dispatchers.IO) {
        lock.withLock {
            require(remote.health().status=="ok")
            val nodes=remote.servers().map { it.entity(window) }
            require(nodes.distinctBy { it.id }.size==nodes.size)
            val metrics=nodes.flatMap { remote.metrics(it.id,window).entities(it.id,window) }
            dao.replace(SyncEntity(window,System.currentTimeMillis()),nodes,metrics)
        }
    }
}
