package dev.pulse.app

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class PulseViewModelTest {
    private class Repo:ServerRepository {
        val short=MutableStateFlow(Snapshot(listOf(Node("short",ServerStatus.UP)),1))
        val long=MutableStateFlow(Snapshot(listOf(Node("long",ServerStatus.UNKNOWN)),2))
        var readError=false
        var networkError=false
        var reject=false
        var refreshes=0
        val requested=mutableListOf<String>()
        override fun observe(window:String):Flow<Snapshot> = flow {
            if(readError) throw IllegalStateException("read failed")
            emitAll(if(window=="15m") short else long)
        }
        override suspend fun refresh(window:String):Long {
            refreshes++
            requested.add(window)
            delay(10)
            if(networkError) throw IOException()
            return if(window=="15m") 3 else 4
        }
        override suspend fun register(id:String) {
            delay(20)
            if(reject) throw HttpException(Response.error<Unit>(404,"{}".toResponseBody()))
        }
    }
    @Test fun delayedCommitAndWindowSwitch()=runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        lateinit var vm:PulseViewModel
        try {
            val repo=Repo()
            vm=PulseViewModel(repo,{true},errorDispatcher=StandardTestDispatcher(testScheduler))
            runCurrent();advanceTimeBy(11);runCurrent()
            assertEquals(Link.Loading,vm.state.value.link)
            assertEquals("short",vm.state.value.nodes.single().name)
            vm.window(true);runCurrent()
            repo.short.value=repo.short.value.copy(updated=3)
            advanceTimeBy(11);runCurrent()
            assertEquals(Link.Loading,vm.state.value.link)
            assertEquals("long",vm.state.value.nodes.single().name)
            repo.long.value=repo.long.value.copy(updated=4);runCurrent()
            assertEquals(Link.Online,vm.state.value.link)
            repo.networkError=true
            vm.retry();advanceTimeBy(11);runCurrent()
            assertEquals(Link.Backend,vm.state.value.link)
            assertEquals(4L,vm.state.value.snapshot.updated)
            repo.readError=true
            vm.retry();runCurrent()
            assertEquals(Link.Database,vm.state.value.link)
            assertEquals("long",vm.state.value.nodes.single().name)
            repo.readError=false;repo.networkError=false
            vm.retry();advanceTimeBy(11);runCurrent()
            assertEquals(Link.Online,vm.state.value.link)
        } finally { vm.viewModelScope.cancel(); runCurrent(); Dispatchers.resetMain() }
    }

    @Test fun offlineCacheSupportsSearchAndInvalidRegistration()=runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        lateinit var vm:PulseViewModel
        try {
            val repo=Repo().apply { networkError=true }
            vm=PulseViewModel(repo,{false})
            advanceTimeBy(11);runCurrent()
            assertEquals(Link.Offline,vm.state.value.link)
            vm.search(" SHORT ");vm.filter(ServerStatus.UP)
            assertEquals("short",vm.state.value.visibleNodes.single().name)
            vm.filter(ServerStatus.DOWN)
            assertTrue(vm.state.value.visibleNodes.isEmpty())
            vm.register("https://invalid")
            assertEquals(Registration.Error(R.string.invalid_target),vm.state.value.registration)
        } finally { vm.viewModelScope.cancel(); runCurrent(); Dispatchers.resetMain() }
    }
    @Test fun backgroundCancelsSlowAutomaticSecondaryAfterPrimaryCompletes()=runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val primary=MutableStateFlow(Snapshot())
        val secondary=MutableStateFlow(Snapshot())
        val starts=mutableListOf<String>()
        var slow=false
        var cancelled=0
        val repo=object:ServerRepository {
            override fun observe(window:String)=if(window=="15m") primary else secondary
            override suspend fun refresh(window:String):Long {
                starts+=window
                if(window=="1h" && slow) try { delay(5000) } finally {
                    if(!currentCoroutineContext().isActive) cancelled++
                } else delay(10)
                val now=System.currentTimeMillis()
                (if(window=="15m") primary else secondary).value=Snapshot(updated=now)
                return now
            }
            override suspend fun register(id:String) = Unit
        }
        val vm=PulseViewModel(repo,{true})
        try {
            vm.secondaryWindow(true)
            advanceTimeBy(20);runCurrent()
            slow=true
            vm.autoRefresh();advanceTimeBy(20);runCurrent()
            assertEquals(Link.Online,vm.state.value.link)
            vm.autoRefresh();runCurrent()
            assertEquals(2,starts.count { it=="1h" })
            vm.stopAutomaticRefresh();runCurrent()
            assertEquals(1,cancelled)
            slow=false
            vm.autoRefresh();advanceTimeBy(20);runCurrent()
            assertEquals(3,starts.count { it=="1h" })
            vm.endSession()
            assertNull(vm.state.value.secondary.updated)
        } finally { vm.viewModelScope.cancel();runCurrent();Dispatchers.resetMain() }
    }

    @Test fun automaticRefreshCoalescesAndStopsOnBackground()=runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        lateinit var vm:PulseViewModel
        try {
            val repo=Repo()
            var connected=true
            vm=PulseViewModel(repo,{connected})
            advanceTimeBy(20);runCurrent()
            repo.short.value=repo.short.value.copy(updated=3)
            runCurrent()
            assertEquals(Link.Online,vm.state.value.link)
            vm.autoRefresh();vm.autoRefresh()
            runCurrent()
            assertEquals(2,repo.refreshes)
            vm.stopAutomaticRefresh()
            advanceTimeBy(20);runCurrent()
            assertEquals(3L,vm.state.value.snapshot.updated)
            connected=false
            vm.autoRefresh();runCurrent()
            assertEquals(2,repo.refreshes)
        } finally { vm.viewModelScope.cancel();runCurrent();Dispatchers.resetMain() }
    }

    @Test fun chartUsesOtherWindowWithoutMutatingDashboardOrDuplicatingRequests()=runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        lateinit var vm:PulseViewModel
        try {
            val repo=Repo()
            vm=PulseViewModel(repo,{true})
            advanceTimeBy(15);runCurrent()
            repo.short.value=repo.short.value.copy(updated=3)
            vm.secondaryWindow(true)
            vm.secondaryWindow(true)
            vm.refreshPeriod(true)
            advanceTimeBy(15);runCurrent()
            repo.long.value=repo.long.value.copy(updated=4)
            runCurrent()
            assertEquals(listOf("15m","1h"),repo.requested)
            assertFalse(vm.state.value.hour)
            assertEquals(3L,vm.state.value.snapshotFor(false).updated)
            assertEquals(4L,vm.state.value.snapshotFor(true).updated)
            vm.secondaryWindow(false)
            assertEquals("short",vm.state.value.nodes.single().name)
            vm.defaultWindow(false)
            vm.window(true)
            vm.defaultWindow(false)
            assertTrue(vm.state.value.hour)
        } finally { vm.viewModelScope.cancel();runCurrent();Dispatchers.resetMain() }
    }

    @Test fun interruptedRegistrationCanRetryAndSuccessRequiresConfirmation()=runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        lateinit var vm:PulseViewModel
        try {
            val repo=Repo()
            vm=PulseViewModel(repo,{true},errorDispatcher=StandardTestDispatcher(testScheduler))
            vm.register("node")
            assertTrue(vm.state.value.registration is Registration.Pending)
            vm.dismissRegistration();advanceTimeBy(30);runCurrent()
            assertEquals(Registration.Idle,vm.state.value.registration)
            repo.reject=true
            vm.register("node");advanceTimeBy(21);runCurrent()
            assertEquals(R.string.rejected,(vm.state.value.registration as Registration.Error).reason)
            repo.reject=false
            vm.register("node")
            assertTrue(vm.state.value.registration is Registration.Pending)
            advanceTimeBy(21);runCurrent()
            assertEquals(Registration.Success("node"),vm.state.value.registration)
        } finally { vm.viewModelScope.cancel(); runCurrent(); Dispatchers.resetMain() }
    }
}
