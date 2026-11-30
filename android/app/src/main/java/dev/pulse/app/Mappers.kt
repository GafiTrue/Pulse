package dev.pulse.app

import java.time.Instant
import java.util.Locale
import kotlin.math.roundToInt

internal val targetPattern=Regex("[a-z][a-z0-9_-]{0,63}")
internal fun ServerDto.entity(window:String):ServerEntity {
    require(targetPattern.matches(id))
    return ServerEntity(window,id,ServerStatus.valueOf(status.uppercase(Locale.ROOT)).name)
}
internal fun MetricsDto.entities(target:String,expected:String):List<MetricEntity> {
    require(id==target && window==expected && window in setOf("15m","1h"))
    val units=mapOf("cpu" to "%","ram" to "%","disk" to "%","network" to "bytes/s","uptime" to "seconds","availability" to "boolean")
    val limit=if(window=="1h") 121 else 31
    fun aligned(raw:String):Long {
        val time=Instant.parse(raw)
        require(time.nano==0 && time.epochSecond % 30L==0L)
        return time.toEpochMilli()
    }
    // Older servers return a complete 30-second grid without window_end.
    val anchor=windowEnd ?: requireNotNull(series.firstOrNull { it.points.size==limit }?.points?.last()?.timestamp)
    val end=aligned(anchor)
    val start=end-(limit-1)*30_000L
    val grid=(start..end step 30_000L).associateWith { mutableMapOf<String,Double?>() }
    require(series.distinctBy { it.metric }.size==series.size)
    for(s in series) {
        require(s.metric in units && s.points.size<=limit)
        var previous=Long.MIN_VALUE
        for(p in s.points) {
            val stamp=aligned(p.timestamp)
            require(stamp>previous && stamp in grid && p.unit==units[s.metric])
            previous=stamp
            val v=p.value
            require(v==null || (v.isFinite() && v>=0 && (p.unit!="%" || v<=100) && (p.unit!="boolean" || v==0.0 || v==1.0)))
            grid.getValue(stamp)[s.metric]=v
        }
    }
    require(grid.size<=limit)
    return grid.map { (t,v)->MetricEntity(window,id,t,v["cpu"],v["ram"],v["disk"],v["network"],v["uptime"],v["availability"]) }
}
internal fun List<CacheRow>.snapshot():Snapshot {
    val nodes=filter { it.id!=null }.groupBy { it.id!! }.map { (id,rows)->
        val last=rows.last()
        Node(id,ServerStatus.valueOf(last.status!!),last.cpu?.roundToInt(),last.ram?.roundToInt(),last.disk?.roundToInt(),
            last.network,last.uptime,rows.filter { it.stamp!=null }.map { Reading(it.stamp!!,it.cpu,it.ram,it.disk,it.network,it.uptime,it.availability) })
    }
    return Snapshot(nodes,firstOrNull()?.updated)
}
