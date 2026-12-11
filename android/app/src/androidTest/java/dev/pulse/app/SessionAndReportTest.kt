package dev.pulse.app

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.graphics.drawable.AdaptiveIconDrawable
import android.view.ContextThemeWrapper
import android.os.Build
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID
import androidx.room.Room
import kotlinx.coroutines.runBlocking

class SessionAndReportTest {
    @Test fun launcherAndSplashUsePulseResources() {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        if(Build.VERSION.SDK_INT>=33) {
            val icon=ctx.getDrawable(R.mipmap.pulse_icon) as AdaptiveIconDrawable
            assertNotNull(icon.monochrome)
        }
        if(Build.VERSION.SDK_INT>=31) {
            val attrs=ContextThemeWrapper(ctx,R.style.PulseLaunchTheme)
                .obtainStyledAttributes(intArrayOf(android.R.attr.windowSplashScreenAnimatedIcon))
            try { assertEquals(R.drawable.pulse_foreground,attrs.getResourceId(0,0)) }
            finally {attrs.recycle()}
        }
    }

    @Test fun signOutAndReplacementIsolateBothCredentialsAndTemporaryReports() {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val origin="https://test.invalid/"+UUID.randomUUID()
        val api=ApiCredentials(ctx,origin)
        val diagnosis=ApiCredentials(ctx,origin,slot="diagnosis")
        var purges=0
        val session=CredentialSession(ctx,origin,api,diagnosis) { purges++;ReportFiles.clear(ctx) }
        try {
            session.change(CredentialSlot.Api,"a".repeat(36))
            session.change(CredentialSlot.Diagnosis,"b".repeat(36))
            val scratch=ReportFiles.share(ctx,"private text",ReportFormat.Markdown){}
            val report=scratch.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
            assertNotNull(ctx.contentResolver.openInputStream(report)?.use {it.readBytes()})
            val replacement=session.change(CredentialSlot.Api,"c".repeat(36))
            assertTrue(replacement.api)
            assertFalse(replacement.diagnosis)
            assertTrue(runCatching { ctx.contentResolver.openInputStream(report)?.close() }.isFailure)
            session.change(CredentialSlot.Diagnosis,"d".repeat(36))
            session.change(CredentialSlot.SignOut,null)
            assertEquals(CredentialStatus(false,false,true),session.restore())
            assertEquals(null,api.read())
            assertEquals(null,diagnosis.read())
            assertEquals(5,purges)
        } finally { session.change(CredentialSlot.SignOut,null) }
    }

    @Test fun interruptedSignOutRestoresFailClosedAndKeepsPersonalization()=runBlocking {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val origin="https://test.invalid/"+UUID.randomUUID()
        val api=ApiCredentials(ctx,origin)
        val ai=ApiCredentials(ctx,origin,slot="diagnosis")
        val metrics=Room.inMemoryDatabaseBuilder(ctx,PulseDatabase::class.java).build()
        val profile=Room.inMemoryDatabaseBuilder(ctx,ProfileDatabase::class.java).build()
        val customized=UxProfile(widgets=listOf(Widget("test",WidgetType.RAM)),preset=Preset.Custom)
        val purge={metrics.clearAllTables();ReportFiles.clear(ctx)}
        val session=CredentialSession(ctx,origin,api,ai,purge)
        try {
            profile.dao().update(UxProfile()) { customized }
            session.change(CredentialSlot.Api,"a".repeat(36))
            session.change(CredentialSlot.Diagnosis,"b".repeat(36))
            session.change(CredentialSlot.Diagnosis,"c".repeat(36))
            assertEquals("a".repeat(36),api.read())
            assertEquals("c".repeat(36),ai.read())
            metrics.dao().mark(SyncEntity("15m",42))
            val temporary=ReportFiles.share(ctx,"transient",ReportFormat.Markdown){}
            val uri=temporary.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
            val interrupted=CredentialSession(ctx,origin,api,ai) { error("Interrupted before purge") }
            assertTrue(runCatching { interrupted.change(CredentialSlot.SignOut,null) }.isFailure)
            assertEquals(42L,metrics.dao().lastCommit("15m"))
            val reopened=CredentialSession(ctx,origin,api,ai,purge)
            assertEquals(CredentialStatus(false,false,true),reopened.restore())
            assertNull(metrics.dao().lastCommit("15m"))
            assertTrue(runCatching { ctx.contentResolver.openInputStream(uri)?.close() }.isFailure)
            assertEquals(customized,readProfile(requireNotNull(profile.dao().read()).body))
            assertEquals(CredentialStatus(true,false,false),reopened.change(CredentialSlot.Api,"d".repeat(36)))
        } finally {
            session.change(CredentialSlot.SignOut,null)
            profile.close()
            metrics.close()
        }
    }

    @Test fun savesAndOpensMarkdownAndMultipagePdfFromActualFiles() {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val longLine="Проверка русского текста и переносов. ".repeat(28)
        val content=(1..150).joinToString("\n") { "Строка $it. $longLine" }+"\nПоследняя строка"
        try {
            for(format in ReportFormat.entries) {
                val intent=ReportFiles.share(ctx,"temporary",format){}
                val file=intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
                ReportFiles.write(ctx,file,content,format){}
                if(format==ReportFormat.Markdown) {
                    val saved=ctx.contentResolver.openInputStream(file)!!.bufferedReader().use {it.readText()}
                    assertEquals(content,saved)
                } else {
                    val descriptor=ctx.contentResolver.openFileDescriptor(file,"r")!!
                    PdfRenderer(descriptor).use { pdf ->
                        assertTrue(pdf.pageCount>1)
                        val texts=mutableListOf<String>()
                        for(index in 0 until pdf.pageCount) pdf.openPage(index).use { page ->
                            val rendered=Bitmap.createBitmap(page.width,page.height,Bitmap.Config.ARGB_8888)
                            rendered.eraseColor(Color.WHITE)
                            page.render(rendered,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val pixels=IntArray(page.width*page.height)
                            rendered.getPixels(pixels,0,page.width,0,0,page.width,page.height)
                            assertTrue((68 until minOf(790,page.height)).any { y ->
                                (46 until minOf(550,page.width)).any { x -> pixels[y*page.width+x]!=Color.WHITE }
                            })
                            rendered.recycle()
                            // The text API is available on API 35. The app still compiles against API 34.
                            if(Build.VERSION.SDK_INT>=35) {
                                val parts=page.javaClass.getMethod("getTextContents").invoke(page) as List<*>
                                texts+=parts.filterNotNull().joinToString(" ") {
                                    it.javaClass.getMethod("getText").invoke(it) as String
                                }
                            }
                        }
                        if(Build.VERSION.SDK_INT>=35) {
                            assertTrue(texts.first().contains("Строка 1."))
                            assertFalse(texts.first().contains("Последняя строка"))
                            assertTrue(texts.last().contains("Последняя строка"))
                        }
                    }
                }
            }
        } finally { ReportFiles.clear(ctx) }
    }
}
