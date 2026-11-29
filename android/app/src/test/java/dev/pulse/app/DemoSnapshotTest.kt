package dev.pulse.app

import org.junit.Assert.*
import org.junit.Test

class DemoSnapshotTest {
    private val repository = DemoRepository()
    @Test fun unavailableServerHasNoMeasurements() {
        val node = repository.servers().first { it.status == ServerStatus.DOWN }
        assertNull(node.cpu)
        assertTrue(repository.history(node, true).isEmpty())
    }
    @Test fun windowsEndAtCurrentSampleAndPreserveGaps() {
        val node = repository.servers().first()
        val short = repository.history(node, false)
        val long = repository.history(node, true)
        assertEquals(31, short.size)
        assertEquals(121, long.size)
        assertEquals(node.cpu?.toFloat(), short.last())
        assertTrue(long.contains(null))
    }
}
