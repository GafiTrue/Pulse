package dev.pulse.app

import org.junit.Assert.*
import org.junit.Test

class MappingTest {
    @Test fun missingIsDistinctFromZero() {
        val dto=MetricsDto("node","15m",listOf(SeriesDto("cpu",listOf(
            PointDto("2026-01-01T00:00:00Z",null,"%"),PointDto("2026-01-01T00:00:30Z",0.0,"%")))))
        val rows=dto.copy(windowEnd="2026-01-01T00:00:30Z").entities("node","15m")
        assertNull(rows.first().cpu)
        assertEquals(0.0,rows.last().cpu!!,0.0)
        assertNull(rows.last().ram)
        assertThrows(IllegalArgumentException::class.java) { dto.entities("other","15m") }
    }
    @Test fun domainKeepsSixTimestampedMeasurements() {
        val row=CacheRow(99,"node","UP",123456789,1.234567890123,0.0,null,12.987654321,765.123456789,1.0)
        val sample=listOf(row).snapshot().nodes.single().history.single()
        assertEquals(Reading(123456789,1.234567890123,0.0,null,12.987654321,765.123456789,1.0),sample)
    }
}
