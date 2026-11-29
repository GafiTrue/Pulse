package dev.pulse.app

import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class PulseViewModelTest {
    @Test fun retryReadsAgainAndRecoversFromFailures() {
        val demo = DemoRepository()
        var attempt = 0
        val repository = object : ServerRepository by demo {
            override fun servers(): List<Node> = when (++attempt) {
                1 -> throw IOException()
                2 -> throw IllegalStateException()
                3 -> emptyList()
                else -> demo.servers()
            }
        }
        val model = PulseViewModel(repository)
        assertEquals(DemoState.Offline, model.state.value.scenario)
        model.retry()
        assertEquals(DemoState.Error, model.state.value.scenario)
        model.retry()
        assertEquals(DemoState.Empty, model.state.value.scenario)
        model.scenario(DemoState.Loading)
        assertTrue(model.state.value.nodes.isEmpty())
        assertEquals(DemoState.Loading, model.state.value.scenario)
        model.retry()
        assertEquals(DemoState.Ready, model.state.value.scenario)
        assertEquals(4, attempt)
    }

    @Test fun searchAndStatusIntersect() {
        val model = PulseViewModel(DemoRepository())
        model.search(" WORKER ")
        assertEquals(2, model.state.value.visibleNodes.size)
        model.filter(ServerStatus.DOWN)
        assertEquals("worker-03", model.state.value.visibleNodes.single().name)
        model.filter(ServerStatus.UNKNOWN)
        assertTrue(model.state.value.visibleNodes.isEmpty())
        model.search("")
        assertEquals("probe-04", model.state.value.visibleNodes.single().name)
    }

    @Test fun registrationIsAllowlistedAndIdempotent() {
        val model = PulseViewModel(DemoRepository())
        assertFalse(model.register("https://example.org"))
        repeat(2) { assertTrue(model.register("demo-cache")) }
        assertEquals(ServerStatus.UNKNOWN, model.state.value.visibleNodes.single().status)
        assertEquals(5, model.state.value.nodes.size)
    }

    @Test fun switchingWindowRefreshesHistoryWithoutFillingGaps() {
        val model = PulseViewModel(DemoRepository())
        fun points() = model.state.value.histories.getValue("edge-01")
        assertEquals(31, points().size)
        model.window(true)
        assertEquals(121, points().size)
        assertTrue(points().contains(null))
        model.window(false)
        assertEquals(31, points().size)
    }
}
