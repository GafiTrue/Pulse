package dev.pulse.app

import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class MetricAnalysisTest {
    private fun sample(t:Long,v:Double?)=Reading(t,v,v,v,v,v,v?.let { if(it>0) 1.0 else 0.0 })
    @Test fun knownOnlyStatisticsAndBounds() {
        val a=MetricAnalysis(Metric.CPU,listOf(sample(0,0.0),sample(30000,null),sample(60000,0.123456789),
            sample(90000,100.0),sample(120000,null)),false)
        assertEquals(0.0,a.minimum!!,0.0)
        assertEquals(100.0,a.maximum!!,0.0)
        assertEquals(100.123456789/3,a.mean!!,1e-12)
        assertEquals(90000L,a.latest!!.time)
        assertEquals(listOf(1,2),a.segments.map { it.size })
        assertEquals(100.0,a.ceiling,0.0)
    }
    @Test fun emptySingletonAndIrregularTime() {
        assertNull(MetricAnalysis(Metric.CPU,emptyList(),false).mean)
        val end=900000L
        val a=MetricAnalysis(Metric.RAM,listOf(sample(0,20.0),sample(end,25.0)),false)
        assertEquals(listOf(1,1),a.segments.map { it.size })
        assertNull(a.nearest(.5)!!.value)
        assertEquals(end,a.nearest(.99)!!.time)
        assertEquals(.0,a.fraction(0),0.0)
        assertEquals(1.0,a.fraction(end),0.0)
        assertEquals(25.0,MetricAnalysis(Metric.RAM,listOf(sample(end,25.0)),true).mean!!,0.0)
    }
    @Test fun persistedReadingsSupportEveryMetricAndBothWindows() {
        val history=listOf(Reading(30000,1.1,2.2,3.3,4.4,5.5,1.0),Reading(60000,null,null,null,null,null,null))
        assertEquals(listOf(1.1,2.2,3.3,4.4,5.5,1.0),Metric.entries.map { MetricAnalysis(it,history,false).latest!!.value })
        val a=MetricAnalysis(Metric.AVAILABILITY,history,true)
        assertEquals(1,a.count)
        assertEquals(121,a.expected)
        assertEquals(31,MetricAnalysis(Metric.AVAILABILITY,history,false).expected)
    }
    @Test fun consistentUnits() {
        assertEquals("1.25 KB/s",Units(Metric.NETWORK,2000.0,Locale.US).format(1250.0))
        assertEquals("0 KB/s",Units(Metric.NETWORK,2000.0,Locale.US).format(0.0))
        assertEquals("1 MB/s",Units(Metric.NETWORK,1e6,Locale.US).format(1e6))
        assertEquals("1 GB/s",Units(Metric.NETWORK,1e9,Locale.US).format(1e9))
        assertEquals("1d 2h 3m",Units(Metric.UPTIME,1e5,Locale.US).format(93780.0))
        assertEquals("UNKNOWN",Units(Metric.AVAILABILITY,1.0).format(null))
    }
    @Test fun accessibleNavigationTraversesMissingSlotsAndClampsAtBothEnds() {
        val a=MetricAnalysis(Metric.CPU,listOf(sample(0,10.0),sample(900000,20.0)),false)
        val first=a.adjacent(null,1)!!
        val last=a.adjacent(null,-1)!!
        assertEquals(first,a.adjacent(first,-1))
        assertEquals(last,a.adjacent(last,1))
        val gap=a.nearest(.5)!!
        assertNull(gap.value)
        assertEquals(480000L,a.adjacent(gap,1)!!.time)
        assertEquals(420000L,a.adjacent(gap,-1)!!.time)
        assertEquals(last,a.adjacent(a.nearest(29.0/30),1))
    }
    @Test fun durationsAndStatusesUseAppropriatePrecisionAndLocale() {
        val en=Units(Metric.UPTIME,100.0,Locale.US)
        assertEquals("0s",en.format(0.0))
        assertEquals("0.5s",en.format(0.5))
        assertEquals("59s",en.format(59.0))
        assertEquals("1m 1s",en.format(61.0))
        assertEquals("1h 1m",en.format(3660.0))
        val ru=Locale.forLanguageTag("ru")
        assertEquals("1 мин 1 с",Units(Metric.UPTIME,100.0,ru).format(61.0))
        assertEquals("1,25 кБ/с",Units(Metric.NETWORK,2000.0,ru).format(1250.0))
        assertEquals("НЕИЗВЕСТНО",Units(Metric.AVAILABILITY,1.0,ru).format(null))
    }
    @Test fun authoritativeBoundsKeepTrailingGapsAndCoverage() {
        for ((window,count) in listOf("15m" to 31,"1h" to 121)) {
            val end=java.time.Instant.parse("2026-01-01T01:00:00Z")
            val start=end.minusSeconds((count-1)*30L)
            fun dto(stamps:List<String>)=MetricsDto("node",window,listOf(SeriesDto("availability",
                stamps.mapIndexed { i,t -> PointDto(t,if(i==0) 0.0 else 1.0,"boolean") })),end.toString())
            val rows=dto(listOf(start.toString(),start.plusSeconds(30).toString())).entities("node",window)
            val history=rows.map { Reading(it.stamp,null,null,null,null,null,it.availability) }
            val a=MetricAnalysis(Metric.AVAILABILITY,history,window=="1h")
            assertEquals(start.toEpochMilli(),a.start)
            assertEquals(end.toEpochMilli(),a.end)
            assertNull(a.points.last().value)
            assertEquals(start.plusSeconds(30).toEpochMilli(),a.latest!!.time)
            assertEquals(2,a.count)
            assertEquals(count,a.expected)
            assertEquals(.5,a.mean!!,0.0)
            for(bad in listOf(start.minusSeconds(30),end.plusSeconds(30),start.plusSeconds(1),start.plusNanos(1))) {
                assertThrows(IllegalArgumentException::class.java) { dto(listOf(bad.toString())).entities("node",window) }
            }
            assertThrows(java.time.format.DateTimeParseException::class.java) { dto(listOf("bad")).entities("node",window) }
            assertThrows(IllegalArgumentException::class.java) { dto(listOf(start.toString(),start.toString())).entities("node",window) }
            assertThrows(IllegalArgumentException::class.java) { dto(listOf(start.toString())).copy(windowEnd=null).entities("node",window) }
        }
    }
}
