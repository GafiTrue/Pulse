package dev.pulse.app

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class ApiCredentialsTest {
    @Test fun ciphertextCanBeReopenedAndRemoved() {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val origin="https://example.invalid/"+UUID.randomUUID()
        val value=UUID.randomUUID().toString()
        val original=ApiCredentials(ctx,origin)
        try {
            original.save(value)
            val key=UUID.nameUUIDFromBytes(origin.toByteArray()).toString()
            val ciphertext=ctx.getSharedPreferences("api-credentials",Context.MODE_PRIVATE).getString(key,null)
            assertNotNull(ciphertext)
            assertFalse(ciphertext!!.contains(value))
            val reopened=ApiCredentials(ctx,origin)
            assertEquals(value,reopened.read())
            assertNull(ApiCredentials(ctx,"https://other.invalid").read())
            reopened.save(null)
            assertNull(original.read())
        } finally { original.save(null) }
    }
}
