package dev.pulse.app

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.*
import org.junit.Assert.*
import org.junit.Test
import retrofit2.HttpException
import java.io.IOException

class ApiTest {
    @Test fun httpErrorKeepsRequestIdAndRegistrationBody() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(503).setHeader("X-Request-ID","abc"))
            server.start()
            val error=assertThrows(HttpException::class.java) { runBlocking { api(server.url("/").toString()).register(TargetDto("node")) } }
            assertEquals("abc",error.response()?.headers()?.get("X-Request-ID"))
            assertEquals(503,error.code())
            assertEquals("""{"target_id":"node"}""",server.takeRequest().body.readUtf8())
        }
    }
    @Test fun timeoutAndInvalidJson() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse().setBody("""{"status":"ok"}""").setBodyDelay(1,java.util.concurrent.TimeUnit.SECONDS))
            assertThrows(IOException::class.java) { runBlocking { api(server.url("/").toString(),150).health() } }
            server.enqueue(MockResponse().setBody("{}"))
            assertThrows(kotlinx.serialization.SerializationException::class.java) { runBlocking { api(server.url("/").toString()).health() } }
        }
    }
}
