package dev.pulse.app

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(primaryKeys=["window","id"])
internal data class ServerEntity(val window:String,val id:String,val status:String)
@Entity(primaryKeys=["window","id","stamp"])
internal data class MetricEntity(val window:String,val id:String,val stamp:Long,val cpu:Double?,
    val ram:Double?,val disk:Double?,val network:Double?,val uptime:Double?,val availability:Double?)
@Entity internal data class SyncEntity(@PrimaryKey val window:String,val updated:Long)
internal data class CacheRow(val updated:Long,val id:String?,val status:String?,val stamp:Long?,
    val cpu:Double?,val ram:Double?,val disk:Double?,val network:Double?,val uptime:Double?,val availability:Double?)

@Dao internal abstract class PulseDao {
    @Query("""SELECT s.updated,n.id,n.status,m.stamp,m.cpu,m.ram,m.disk,m.network,m.uptime,m.availability
        FROM SyncEntity s LEFT JOIN ServerEntity n ON s.window=n.window
        LEFT JOIN MetricEntity m ON m.window=n.window AND m.id=n.id
        WHERE s.window=:window ORDER BY n.id,m.stamp""")
    abstract fun observe(window:String):Flow<List<CacheRow>>
    @Query("DELETE FROM ServerEntity WHERE window=:window") abstract suspend fun clearServers(window:String)
    @Query("DELETE FROM MetricEntity WHERE window=:window") abstract suspend fun clearMetrics(window:String)
    @Insert abstract suspend fun insertServers(rows:List<ServerEntity>)
    @Insert abstract suspend fun insertMetrics(rows:List<MetricEntity>)
    @Insert(onConflict=OnConflictStrategy.REPLACE) abstract suspend fun mark(sync:SyncEntity)
    @Query("SELECT updated FROM SyncEntity WHERE window=:window") abstract suspend fun lastCommit(window:String):Long?
    @Transaction open suspend fun replace(sync:SyncEntity,servers:List<ServerEntity>,metrics:List<MetricEntity>):Long {
        val version=maxOf(sync.updated,(lastCommit(sync.window) ?: 0L)+1)
        clearMetrics(sync.window)
        clearServers(sync.window)
        insertServers(servers)
        insertMetrics(metrics)
        mark(sync.copy(updated=version))
        return version
    }
}
@Database(entities=[ServerEntity::class,MetricEntity::class,SyncEntity::class],version=1,exportSchema=false)
internal abstract class PulseDatabase:RoomDatabase() { abstract fun dao():PulseDao }
