package dev.pulse.app

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudTlsProbe {
    @Test
    fun cloudGetEndpoints() = runBlocking {
        val remote = api(BuildConfig.BACKEND_URL)
        assertEquals("ok", remote.health().status)
        assertTrue(remote.servers().any { it.id == "demo-node" })
        assertTrue(remote.metrics("demo-node", "15m").series.isNotEmpty())
    }
}
