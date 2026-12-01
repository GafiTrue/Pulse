package dev.pulse.app

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

class DiagnosisCacheTest {
    @Test
    fun cachedDiagnosisSurvivesFailureAndDatabaseReopen()=runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val name="diagnosis-test-"+java.util.UUID.randomUUID()
        val result=DiagnosisDto("fixture","2026-12-01T10:00:00Z","Observed incident",
            listOf(HypothesisDto("Check reachability",listOf("availability_after"),"high")),
            mapOf("availability_after" to JsonObject(mapOf("min" to JsonPrimitive(0)))),emptyList(),emptyList())
        val api=object:PulseApi by api("https://example.invalid/") {
            override suspend fun analyze(id:String)=result
            override suspend fun previousDiagnosis(id:String):DiagnosisDto=throw java.io.IOException("offline")
        }
        val first=Room.databaseBuilder(context,DiagnosisDatabase::class.java,name).build()
        try { DiagnosisRepository(api,first.dao()).request("id1",true) } finally { first.close() }
        val reopened=Room.databaseBuilder(context,DiagnosisDatabase::class.java,name).build()
        try {
            val repo=DiagnosisRepository(api,reopened.dao())
            try {
                repo.request("id1",false)
                fail("Expected offline error")
            } catch (_:java.io.IOException) {}
            assertEquals(result,repo.observe("id1").first())
            assertNull(repo.observe("id2").first())
        } finally {
            reopened.close()
            context.deleteDatabase(name)
        }
        Unit
    }
}
