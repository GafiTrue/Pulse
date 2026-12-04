package dev.pulse.app

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.UUID

class PersonalizationStorageTest {
    @Test fun reopenedProfileAndOfflineReports()=runBlocking {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val name="ux-"+UUID.randomUUID()
        var db=Room.databaseBuilder(ctx,ProfileDatabase::class.java,name).build()
        try {
            val ram=Widget.create(WidgetType.RAM).copy(server="demo-node")
            val profile=UxProfile(widgets=listOf(ram),preset=Preset.Custom,appearance=Appearance.Dark,
                servers=mapOf("demo-node" to ServerMetadata(favorite=true)),refreshSeconds=30)
            db.dao().update(UxProfile()) {profile}
            db.close()
            db=Room.databaseBuilder(ctx,ProfileDatabase::class.java,name).build()
            assertEquals(profile,json.decodeFromString<UxProfile>(requireNotNull(db.dao().read()).body))
            val markdown=ByteArrayOutputStream()
            writeReport(markdown,"# Pulse\nДанные без сети",ReportFormat.Markdown)
            assertTrue(markdown.toString(Charsets.UTF_8.name()).contains("Данные без сети"))
            val pdf=ByteArrayOutputStream()
            writeReport(pdf,"# Pulse\n"+List(150) { "Данные без сети" }.joinToString("\n"),ReportFormat.Pdf)
            assertTrue(pdf.toByteArray().decodeToString().startsWith("%PDF-"))
            assertEquals(R.mipmap.pulse_icon,ctx.applicationInfo.icon)
        } finally {
            db.close();ctx.deleteDatabase(name)
        }
        Unit
    }
}
