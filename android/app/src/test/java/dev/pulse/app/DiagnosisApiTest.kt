package dev.pulse.app

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.util.concurrent.TimeUnit

class DiagnosisApiTest {
    @Test fun diagnosticTimeoutAndCredentialAreIndependent() = runBlocking {
        MockWebServer().use { server ->
            val endpoint = server.url("/").toString()
            val ordinary = api(endpoint, timeoutMs=800, credential={"operator"})
            val generation = api(endpoint, timeoutMs=DIAGNOSIS_TIMEOUT_MS, credential={"diagnosis"})
            server.enqueue(MockResponse().setHeadersDelay(1400, TimeUnit.MILLISECONDS).setBody("""{"status":"ok"}"""))
            try {
                ordinary.health()
                fail("Expected the normal API deadline")
            } catch (_: IOException) {}
            val diagnosis = """{"mode":"fixture","generated_at":"2026-12-01T10:00:00Z","summary":"test","hypotheses":[],"observations":{},"checks":[],"limitations":[]}"""
            server.enqueue(MockResponse().setHeadersDelay(13, TimeUnit.SECONDS).setBody(diagnosis))
            assertEquals("fixture",generation.analyze("id").mode)
            assertEquals("Bearer operator",server.takeRequest(2,TimeUnit.SECONDS)?.getHeader("Authorization"))
            val post=server.takeRequest(2,TimeUnit.SECONDS)
            assertEquals("/v1/incidents/id/diagnosis",post?.path)
            assertEquals("Bearer diagnosis",post?.getHeader("Authorization"))
            server.enqueue(MockResponse().setResponseCode(404))
            try { ordinary.previousDiagnosis("id") } catch (_:retrofit2.HttpException) {}
            assertEquals("Bearer operator",server.takeRequest(2,TimeUnit.SECONDS)?.getHeader("Authorization"))
        }
    }
}
