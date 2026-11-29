package dev.pulse.app

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class PulseViewModelTest {
    @Test fun retainsRoomSnapshotOnFailureAndCancelsOldWindow() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repo=object:ServerRepository {
            val cached=Snapshot(listOf(Node("edge",ServerStatus.UNKNOWN)),42L)
            var fail=true
            override fun observe(window:String)=flowOf(cached)
            override suspend fun refresh(window:String) {
                if(fail) throw IOException()
                delay(if(window=="15m") 500 else 1)
            }
            override suspend fun register(id:String) {}
        }
        try {
            val vm=PulseViewModel(repo,{false})
            runCurrent()
            assertEquals(Link.Offline,vm.state.value.link)
            assertEquals(42L,vm.state.value.snapshot.updated)
            repo.fail=false
            vm.retry();runCurrent()
            vm.window(true);runCurrent();advanceTimeBy(2);runCurrent()
            assertEquals(Link.Online,vm.state.value.link)
            assertTrue(vm.state.value.hour)
            vm.search(" EDGE ");vm.filter(ServerStatus.UNKNOWN)
            assertEquals("edge",vm.state.value.visibleNodes.single().name)
            vm.filter(ServerStatus.DOWN)
            assertTrue(vm.state.value.visibleNodes.isEmpty())
            assertFalse(vm.register("https://invalid"))
            advanceUntilIdle()
        } finally { Dispatchers.resetMain() }
    }
}
