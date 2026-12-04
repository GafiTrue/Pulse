package dev.pulse.app

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class CacheTest {
    @Test fun refreshFailurePreservesCommittedRowsAcrossReopen() = runBlocking {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val name="cache-test-"+java.util.UUID.randomUUID()
        fun open()=Room.databaseBuilder(ctx,PulseDatabase::class.java,name).build()
        val api=object:PulseApi {
            var fail=false
            val active=java.util.concurrent.atomic.AtomicInteger()
            val peak=java.util.concurrent.atomic.AtomicInteger()
            override suspend fun previousDiagnosis(id:String):DiagnosisDto=error("Unused")
            override suspend fun analyze(id:String):DiagnosisDto=error("Unused")
            override suspend fun incidents(limit:Int)=retrofit2.Response.success(emptyList<IncidentDto>())
            override suspend fun acknowledge(id:String,bearer:String?):IncidentDto=error("Unused")
            override suspend fun health()=HealthDto("ok")
            override suspend fun servers()=(1..6).map { ServerDto("node-$it",if(fail) "down" else "up") }
            override suspend fun register(target:TargetDto)=servers().first()
            override suspend fun metrics(id:String,window:String):MetricsDto {
                val count=active.incrementAndGet()
                peak.updateAndGet { maxOf(it,count) }
                try {
                    kotlinx.coroutines.delay(60)
                    if(fail && id=="node-5") throw IOException("one unavailable target")
                } finally { active.decrementAndGet() }
                return MetricsDto(id,window,listOf(SeriesDto("cpu",listOf(PointDto("2026-01-01T00:00:00Z",0.0,"%")))),windowEnd="2026-01-01T00:00:00Z")
            }
        }
        val db=open()
        val repo=LiveRepository(api,db.dao())
        repo.refresh("15m")
        val good=repo.observe("15m").first()
        assertEquals(3,api.peak.get())
        assertEquals(6,good.nodes.size)
        assertEquals(0,good.nodes.first().cpu)
        api.fail=true
        try { repo.refresh("15m");fail("expected failure") } catch (_:IOException) {}
        assertEquals(good,repo.observe("15m").first())
        assertNull(repo.observe("1h").first().updated)
        api.fail=false
        try {
            LiveRepository(api,db.dao(),10).refresh("15m")
            fail("expected refresh deadline")
        } catch (_:java.net.SocketTimeoutException) {}
        assertEquals(good,repo.observe("15m").first())
        db.close()
        val reopened=open()
        try { assertEquals(good,reopened.dao().observe("15m").first().snapshot()) }
        finally { reopened.close();ctx.deleteDatabase(name) }
        Unit
    }
}
