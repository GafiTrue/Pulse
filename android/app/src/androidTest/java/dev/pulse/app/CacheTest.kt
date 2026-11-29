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
            override suspend fun health()=HealthDto("ok")
            override suspend fun servers()=listOf(ServerDto("node",if(fail) "down" else "up"))
            override suspend fun register(target:TargetDto)=servers().single()
            override suspend fun metrics(id:String,window:String):MetricsDto {
                if(fail) throw IOException("offline")
                return MetricsDto(id,window,listOf(SeriesDto("cpu",listOf(PointDto("2026-01-01T00:00:00Z",0.0,"%")))))
            }
        }
        val db=open()
        val repo=LiveRepository(api,db.dao())
        repo.refresh("15m")
        val good=repo.observe("15m").first()
        assertEquals(0,good.nodes.single().cpu)
        api.fail=true
        try { repo.refresh("15m");fail("expected failure") } catch (_:IOException) {}
        assertEquals(good,repo.observe("15m").first())
        assertNull(repo.observe("1h").first().updated)
        db.close()
        val reopened=open()
        try { assertEquals(good,reopened.dao().observe("15m").first().snapshot()) }
        finally { reopened.close();ctx.deleteDatabase(name) }
        Unit
    }
}
