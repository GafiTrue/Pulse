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
}
