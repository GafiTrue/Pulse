package dev.pulse.app

import org.junit.Assert.*
import org.junit.Test

class DemoSnapshotTest {
    @Test fun unavailableServerHasNoMeasurements() {
        val node = DemoSnapshot.nodes.first { !it.online }
        assertNull(node.cpu)
        assertTrue(DemoSnapshot.history(node, true).isEmpty())
    }
    @Test fun windowsEndAtCurrentSampleAndPreserveGaps() {
        val node = DemoSnapshot.nodes.first()
        val short = DemoSnapshot.history(node, false)
        val long = DemoSnapshot.history(node, true)
        assertEquals(31, short.size)
        assertEquals(121, long.size)
        assertEquals(node.cpu?.toFloat(), short.last())
        assertTrue(long.contains(null))
    }
}
