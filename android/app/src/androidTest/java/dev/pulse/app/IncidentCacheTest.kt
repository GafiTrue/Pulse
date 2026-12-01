package dev.pulse.app

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class IncidentCacheTest {
    @Test fun committedFeedSurvivesReopen()=runBlocking {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val name="incident-test-"+java.util.UUID.randomUUID()
        fun open()=Room.databaseBuilder(ctx,IncidentDatabase::class.java,name).build()
        val first=open()
        val row=IncidentRow("1","TargetDown","demo-node","critical","active","Test","",1,null,null)
        try {
            assertNull(first.dao().snapshot().first())
            first.dao().replace(listOf(row),updated=1234,complete=false)
        } finally { first.close() }
        val second=open()
        try {
            val cached=second.dao().snapshot().first()!!
            assertEquals(listOf(row),cached.rows)
            assertEquals(1234L,cached.sync.updated)
            assertFalse(cached.sync.complete)
            second.dao().replace(emptyList())
            assertTrue(second.dao().snapshot().first()!!.rows.isEmpty())
        } finally { second.close();ctx.deleteDatabase(name) }
        Unit
    }
}
