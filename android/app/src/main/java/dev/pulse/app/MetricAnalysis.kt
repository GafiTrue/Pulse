package dev.pulse.app

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

internal enum class Metric(val title:Int, val read:(Reading)->Double?) {
    CPU(R.string.metric_cpu, Reading::cpu), RAM(R.string.metric_ram, Reading::ram),
    DISK(R.string.disk, Reading::disk), NETWORK(R.string.network, Reading::network),
    UPTIME(R.string.uptime, Reading::uptime), AVAILABILITY(R.string.availability, Reading::availability)
}

internal data class Measurement(val time:Long, val value:Double?)
internal class MetricAnalysis(val metric:Metric, history:List<Reading>, hour:Boolean) {
    val points=history.map { Measurement(it.time,metric.read(it)) }
    val end=points.lastOrNull()?.time ?: 0L
    val duration=if(hour) 3_600_000L else 900_000L
    val start=end-duration
    val expected=(duration/30_000).toInt()+1
    private val known=points.mapNotNull { it.value }
    val count=known.size
    val minimum=known.minOrNull()
    val maximum=known.maxOrNull()
    val mean=if(known.isEmpty()) null else known.average()
    val latest=points.lastOrNull { it.value!=null }
    val ceiling=when(metric) {
        Metric.NETWORK,Metric.UPTIME -> maximum?.takeIf { it>0 } ?: 1.0
        Metric.AVAILABILITY -> 1.0
        else -> 100.0
    }
    // Samples lie on the backend's 30-second grid; absent rows also break a line.
    val segments=buildList<List<Measurement>> {
        var run=mutableListOf<Measurement>()
        for(p in points) {
            if(p.value==null || (run.isNotEmpty() && p.time-run.last().time>30_000L)) {
                if(run.isNotEmpty()) add(run)
                run=mutableListOf()
            }
            if(p.value!=null) run.add(p)
        }
        if(run.isNotEmpty()) add(run)
    }
    fun fraction(time:Long)=(time-start).toDouble()/duration
    fun nearest(fraction:Double):Measurement? {
        if(points.isEmpty()) return null
        val time=start+(duration*fraction.coerceIn(0.0,1.0)).toLong()
        // Offer the missing grid slot rather than selecting a remote real sample.
        val near=points.minByOrNull { abs(it.time-time) }!!
        if(abs(near.time-time)<=15_000) return near
        val slot=start+Math.round((time-start)/30_000.0)*30_000
        return Measurement(slot,null)
    }
}

internal class Units(val metric:Metric,maximum:Double,private val locale:Locale=Locale.getDefault()) {
    private val power=listOf(1.0,1e3,1e6,1e9).indexOfLast { maximum>=it }.coerceAtLeast(0)
    private val number=NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits=2; isGroupingUsed=false }
    fun format(value:Double?):String {
        if(value==null) return if(metric==Metric.AVAILABILITY) "UNKNOWN" else "—"
        return when(metric) {
            Metric.NETWORK -> number.format(value/listOf(1.0,1e3,1e6,1e9)[power])+" "+listOf("B/s","KB/s","MB/s","GB/s")[power]
            Metric.UPTIME -> {
                val minutes=(value/60).toLong()
                val ru=locale.language=="ru"
                if(ru) "${minutes/1440} д ${minutes/60%24} ч ${minutes%60} мин"
                else "${minutes/1440}d ${minutes/60%24}h ${minutes%60}m"
            }
            Metric.AVAILABILITY -> if(value==1.0) "UP" else "DOWN"
            else -> number.format(value)+"%"
        }
    }
}
