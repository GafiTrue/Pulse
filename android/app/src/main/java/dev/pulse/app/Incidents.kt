package dev.pulse.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import retrofit2.HttpException
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

import java.time.Instant
import java.util.UUID

@Serializable internal data class IncidentDto(
    val id:String, val fingerprint:String, @SerialName("alert_name") val alert:String,
    @SerialName("server_id") val server:String, val severity:String, val status:String,
    val summary:String, val description:String, @SerialName("starts_at") val start:String,
    @SerialName("ends_at") val end:String?, val acknowledged:Boolean,
    @SerialName("acknowledged_at") val ack:String?
)

@Entity internal data class IncidentRow(
    @PrimaryKey val id:String, val alert:String, val server:String, val severity:String,
    val status:String, val summary:String, val description:String, val start:Long,
    val end:Long?, val acknowledgedAt:Long?, val snapshotKey:Int=0
)
@Entity internal data class IncidentSync(@PrimaryKey val key:Int=0, @ColumnInfo(defaultValue="0") val updated:Long=0,
    @ColumnInfo(defaultValue="0") val complete:Boolean=false)
internal data class IncidentSnapshot(@Embedded val sync:IncidentSync,
    @Relation(parentColumn="key",entityColumn="snapshotKey") val rows:List<IncidentRow>)
internal data class IncidentCache(val synced:Boolean, val rows:List<IncidentRow>, val updated:Long=0, val complete:Boolean=false)

internal fun IncidentDto.row():IncidentRow {
    UUID.fromString(id)
    val startAt=Instant.parse(start).toEpochMilli()
    val endAt=end?.let { Instant.parse(it).toEpochMilli() }
    require(targetPattern.matches(server) && severity in setOf("info","warning","critical"))
    require(status in setOf("active","resolved") && (status=="resolved")== (endAt!=null))
    require(endAt==null || endAt>=startAt)
    require(acknowledged==(ack!=null))
    return IncidentRow(id,alert,server,severity,status,summary,description,startAt,endAt,ack?.let { Instant.parse(it).toEpochMilli() })
}

@Dao internal abstract class IncidentDao {
    @Transaction
    @Query("SELECT * FROM IncidentSync WHERE key=0")
    abstract fun snapshot():Flow<IncidentSnapshot?>
    @Insert(onConflict=OnConflictStrategy.REPLACE)
    abstract suspend fun save(rows:List<IncidentRow>)
    @Insert(onConflict=OnConflictStrategy.REPLACE)
    abstract suspend fun mark(sync:IncidentSync)
    @Query("DELETE FROM IncidentRow")
    abstract suspend fun clear()
    @Transaction open suspend fun replace(rows:List<IncidentRow>, updated:Long=System.currentTimeMillis(), complete:Boolean=false) {
        clear()
        save(rows)
        mark(IncidentSync(updated=updated,complete=complete))
    }
}
@Database(entities=[IncidentRow::class,IncidentSync::class],version=2,exportSchema=false)
internal abstract class IncidentDatabase:RoomDatabase() { abstract fun dao():IncidentDao }

internal val incidentMigration=object:Migration(1,2) {
    override fun migrate(db:SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE IncidentSync ADD COLUMN updated INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE IncidentSync ADD COLUMN complete INTEGER NOT NULL DEFAULT 0")
    }
}

internal interface IncidentRepository {
    val cache:Flow<IncidentCache>
    suspend fun refresh()
    suspend fun acknowledge(id:String, token:String?)
}

internal class LiveIncidents(private val api:PulseApi, private val dao:IncidentDao):IncidentRepository {
    private val lock=Mutex()
    override val cache=dao.snapshot().map { cached ->
        IncidentCache(cached!=null,cached?.rows.orEmpty().sortedWith(compareByDescending<IncidentRow> { it.start }.thenByDescending { it.id }),cached?.sync?.updated ?: 0,cached?.sync?.complete ?: false)
    }
    override suspend fun refresh()=withContext(Dispatchers.IO) {
        lock.withLock {
            val response=api.incidents(100)
            if(!response.isSuccessful) throw HttpException(response)
            val rows=requireNotNull(response.body()).map { it.row() }
            require(rows.size<=100 && rows.distinctBy { it.id }.size==rows.size)
            val complete=response.headers()["X-Incident-History-Complete"]=="true"
            dao.replace(rows,complete=complete)
        }
    }
    override suspend fun acknowledge(id:String,token:String?)=withContext(Dispatchers.IO) {
        lock.withLock {
            val row=api.acknowledge(id,token?.let { "Bearer "+it }).row()
            require(row.id==id && row.acknowledgedAt!=null)
            dao.save(listOf(row))
        }
    }
}

internal data class IncidentState(val rows:List<IncidentRow> = emptyList(),val synced:Boolean=false,
    val loading:Boolean=true,val error:Boolean=false,val ackId:String?=null,val ackPending:Boolean=false,
    val ackError:Boolean=false,val ackSuccess:Boolean=false,val updated:Long=0,val complete:Boolean=false,val stale:Boolean=true,val unauthorized:Boolean=false)

internal class IncidentViewModel(private val repository:IncidentRepository,startImmediately:Boolean=true):ViewModel() {
    private val mutable=MutableStateFlow(IncidentState())
    val state=mutable.asStateFlow()
    private var load:Job?=null
    private var automaticLoad:Job?=null
    private var freshness:Job?=null
    private var sessionActive=false
    init { if(startImmediately) startSession() }
    fun startSession() {
        if(sessionActive) return
        sessionActive=true
        viewModelScope.launch {
            repository.cache.catch { mutable.update { it.copy(error=true) } }.collect { data ->
                mutable.update { it.copy(rows=data.rows,synced=data.synced,updated=data.updated,complete=data.complete,
                    stale=System.currentTimeMillis()-data.updated>=60_000) }
                freshness?.cancel()
                if(data.updated>0) freshness=viewModelScope.launch {
                    delay((data.updated+60_000-System.currentTimeMillis()).coerceAtLeast(0))
                    mutable.update { it.copy(stale=true) }
                }
            }
        }
        refresh()
    }
    suspend fun endSession() {
        sessionActive=false
        val jobs=viewModelScope.coroutineContext[Job]?.children?.toList().orEmpty()
        jobs.forEach { it.cancel() }
        jobs.joinAll()
        load=null
        automaticLoad=null
        mutable.value=IncidentState()
    }
    fun retryAfterSignIn() {
        load?.cancel()
        load=null
        refresh()
    }
    fun autoRefresh() {
        if(load?.isActive==true) return
        refresh()
        automaticLoad=load
    }
    fun stopAutomaticRefresh() {
        val current=automaticLoad
        automaticLoad=null
        if(current==null || current!=load || !current.isActive) return
        current.cancel()
        load=null
        mutable.update { it.copy(loading=false,stale=true) }
    }
    fun refresh() {
        if(!sessionActive || load?.isActive==true) return
        load=viewModelScope.launch {
            mutable.update { it.copy(loading=true,error=false,unauthorized=false) }
            try {
                withTimeoutOrNull(20_000) { repository.refresh();true } ?: error("Sync timed out")
                mutable.update { it.copy(loading=false) }
            } catch(e:CancellationException) { throw e }
            catch(e:Exception) { mutable.update { it.copy(loading=false,error=true,stale=true,
                unauthorized=e is HttpException && e.code()==401) } }
        }
    }
    fun acknowledge(id:String,token:String?) {
        if(!sessionActive || state.value.ackPending) return
        viewModelScope.launch {
            mutable.update { it.copy(ackId=id,ackPending=true,ackError=false,ackSuccess=false) }
            try {
                repository.acknowledge(id,token)
                mutable.update { it.copy(ackPending=false,ackSuccess=true) }
            } catch(e:CancellationException) { throw e }
            catch(_:Exception) { mutable.update { it.copy(ackPending=false,ackError=true) } }
        }
    }
}


internal fun List<IncidentRow>.filteredIncidents(status:String,severity:String,target:String,query:String):List<IncidentRow> =
    filter { row ->
        (status.isEmpty() || row.status==status) && (severity.isEmpty() || row.severity==severity) &&
            (target.isEmpty() || row.server==target) &&
            listOf(row.server,row.alert,row.summary).any { it.contains(query.trim(),ignoreCase=true) }
    }
