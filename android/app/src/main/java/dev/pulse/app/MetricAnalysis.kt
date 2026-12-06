package dev.pulse.app

import java.text.NumberFormat
import java.util.Locale

@kotlinx.serialization.Serializable internal enum class Metric(val title:Int, val read:(Reading)->Double?) {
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
    private val byTime=points.associateBy { it.time }
    private fun slot(index:Long):Measurement {
        val time=start+index.coerceIn(0L,expected.toLong()-1)*30_000L
        return byTime[time] ?: Measurement(time,null)
    }
    fun nearest(fraction:Double):Measurement? = if(points.isEmpty()) null else
        slot(Math.round(fraction.coerceIn(0.0,1.0)*(expected-1)))
    fun adjacent(selected:Measurement?, direction:Int):Measurement? {
        if(points.isEmpty()) return null
        if(selected==null) return slot(if(direction<0) expected.toLong()-1 else 0)
        return slot((selected.time-start)/30_000L+direction)
    }
}
internal class Units(val metric:Metric,maximum:Double,private val locale:Locale=Locale.getDefault(),fractionDigits:Int=2) {
    private val power=listOf(1.0,1e3,1e6,1e9).indexOfLast { maximum>=it }.coerceAtLeast(0)
    private val number=NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits=fractionDigits; isGroupingUsed=false }
    fun format(value:Double?):String {
        val ru=locale.language=="ru"
        if(value==null) return if(metric==Metric.AVAILABILITY) (if(ru) "НЕИЗВЕСТНО" else "UNKNOWN") else "—"
        return when(metric) {
            Metric.NETWORK -> {
                val labels=if(ru) listOf("Б/с","кБ/с","МБ/с","ГБ/с") else listOf("B/s","KB/s","MB/s","GB/s")
                number.format(value/listOf(1.0,1e3,1e6,1e9)[power])+" "+labels[power]
            }
            Metric.UPTIME -> {
                val suffix=if(ru) listOf(" д"," ч"," мин"," с") else listOf("d","h","m","s")
                val seconds=value.toLong()
                when {
                    seconds>=86400 -> "${seconds/86400}${suffix[0]} ${seconds/3600%24}${suffix[1]} ${seconds/60%60}${suffix[2]}"
                    seconds>=3600 -> "${seconds/3600}${suffix[1]} ${seconds/60%60}${suffix[2]}"
                    seconds>=60 -> "${seconds/60}${suffix[2]} ${seconds%60}${suffix[3]}"
                    else -> number.format(value)+suffix[3]
                }
            }
            Metric.AVAILABILITY -> if(value==1.0) (if(ru) "ДОСТУПЕН" else "UP") else (if(ru) "НЕДОСТУПЕН" else "DOWN")
            else -> number.format(value)+"%"
        }
    }
}
