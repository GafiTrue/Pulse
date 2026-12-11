package dev.pulse.app

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class IncidentTest {
    private val source=IncidentDto("b7e17936-5678-4321-abcd-1234567890ab","1234567890abcdef","TargetDown",
        "demo-node","critical","active","Exporter down","", "2026-11-30T10:00:00Z",null,false,null)

    @Test fun validatesLifecycleAndAcknowledgement() {
        assertNull(source.row().acknowledgedAt)
        assertThrows(IllegalArgumentException::class.java) { source.copy(status="resolved").row() }
        assertThrows(IllegalArgumentException::class.java) { source.copy(acknowledged=true).row() }
        assertEquals(1796032800000L,source.row().start)
    }

    @Test fun filtersCombineStatusSeverityServerAndSearch() {
        val one=source.row()
        val rows=listOf(one,one.copy(id="other",server="another",severity="warning"),
            one.copy(id="resolved",status="resolved",end=one.start+3000))
        assertEquals(listOf(one),rows.filteredIncidents("active","critical","demo-node"," exporter "))
        assertEquals(3,rows.filteredIncidents("","","","").size)
        assertTrue(rows.filteredIncidents("resolved","critical","another","").isEmpty())
    }
    @Test fun pendingFailureAndConfirmedAcknowledgement()=runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val repo=object:IncidentRepository {
                override val cache=MutableStateFlow(IncidentCache(true,listOf(source.row())))
                var fail=true
                override suspend fun refresh() { if(fail) throw java.io.IOException() }
                override suspend fun acknowledge(id:String,token:String?) {
                    delay(30)
                    if(fail) throw java.io.IOException()
                    cache.value=IncidentCache(true,listOf(source.copy(acknowledged=true,
                        ack="2026-11-30T10:01:00Z").row()))
                }
            }
            val vm=IncidentViewModel(repo)
            try {
                runCurrent()
                assertTrue(vm.state.value.error)
                assertEquals(1,vm.state.value.rows.size)
                vm.acknowledge(source.id,"ignored")
                runCurrent()
                assertTrue(vm.state.value.ackPending)
                assertFalse(vm.state.value.ackSuccess)
                advanceUntilIdle()
                assertTrue(vm.state.value.ackError)
                repo.fail=false
                vm.acknowledge(source.id,"ignored")
                advanceUntilIdle()
                assertTrue(vm.state.value.ackSuccess)
                assertNotNull(vm.state.value.rows.single().acknowledgedAt)
            } finally { vm.viewModelScope.cancel();runCurrent() }
        } finally { Dispatchers.resetMain() }
    }
    @Test fun authenticatedSnapshotPreservesCompletenessAndHttpErrors()=runBlocking {
        okhttp3.mockwebserver.MockWebServer().use { server ->
            server.start()
            val token="test-credential-only-for-mock"
            val api=api(server.url("/").toString(),credential={token})
            server.enqueue(okhttp3.mockwebserver.MockResponse().setBody("[]")
                .setHeader("Content-Type","application/json")
                .setHeader("X-Incident-History-Complete","false"))
            val response=api.incidents(100)
            assertEquals("false",response.headers()["X-Incident-History-Complete"])
            assertEquals(emptyList<IncidentDto>(),response.body())
            val request=server.takeRequest()
            assertEquals("/v1/incidents?limit=100",request.path)
            assertEquals("Bearer "+token,request.getHeader("Authorization"))
            server.enqueue(okhttp3.mockwebserver.MockResponse().setResponseCode(503))
            assertEquals(503,api.incidents(100).code())
        }
        Unit
    }
}
