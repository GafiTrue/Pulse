package dev.pulse.app

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import java.util.Base64
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.time.Instant

private const val REPORT_LOGO_SVG="""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 72 42"><rect width="72" height="42" rx="10" fill="#3659E3"/><path d="M9 22H23L28 31L36 10L44 25H63" fill="none" stroke="#FFFFFF" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/></svg>"""

internal data class ReportSource(val incident:IncidentRow?,val diagnosis:DiagnosisDto,val incidentId:String?=incident?.id)

internal fun diagnosisReport(source:ReportSource,generated:Instant,labels:(Int)->String):String {
    val (event,result)=source
    fun clean(value:String)=value.replace("\r"," ").replace("\n"," ")
    return buildString {
        appendLine("![Pulse](data:image/svg+xml;base64,"+Base64.getEncoder().encodeToString(REPORT_LOGO_SVG.toByteArray())+")")
        appendLine("# Pulse · "+labels(R.string.diagnosis_title))
        appendLine(labels(R.string.ux_report_generated)+": "+generated)
        appendLine(labels(R.string.ux_last_analysis)+": "+result.generated)
        val analyzed=result.analyzedIncident()
        fun field(label:Int,value:String?) { if(value!=null) appendLine(labels(label)+": "+clean(value)) }
        fun status(value:String?)=when(value) {
            "active" -> labels(R.string.ux_report_active)
            "resolved" -> labels(R.string.ux_report_resolved)
            else -> labels(R.string.ux_not_recorded)
        }
        field(R.string.ux_incident_id,source.incidentId)
        field(R.string.ux_server,analyzed.server ?: event?.server ?: labels(R.string.ux_not_recorded))
        field(R.string.ux_incident_event,analyzed.alert ?: event?.alert ?: labels(R.string.ux_not_recorded))
        appendLine("## "+labels(R.string.ux_at_analysis))
        field(R.string.ux_status,status(analyzed.status))
        field(R.string.ux_alert_started,analyzed.start)
        field(R.string.ux_alert_resolved,analyzed.end)
        appendLine("## "+labels(R.string.ux_current_incident))
        if(event==null) appendLine(labels(R.string.ux_incident_unavailable))
        else {
            field(R.string.ux_status,status(event.status))
            field(R.string.ux_alert_started,Instant.ofEpochMilli(event.start).toString())
            event.end?.let {field(R.string.ux_alert_resolved,Instant.ofEpochMilli(it).toString())}
        }
        appendLine(result.providerName() ?: if(result.mode=="fixture") labels(R.string.diagnosis_fixture) else labels(R.string.ux_provider_unknown))
        if(result.mode=="live") appendLine(labels(R.string.diagnosis_live))
        appendLine()
        appendLine("## "+labels(R.string.ux_ai_summary))
        appendLine(clean(result.summary))
        appendLine()
        appendLine("## "+labels(R.string.diagnosis_hypotheses))
        result.hypotheses.forEach {
            val level=when(it.uncertainty) {
                "low" -> R.string.diagnosis_low
                "medium" -> R.string.diagnosis_medium
                else -> R.string.diagnosis_high
            }
            appendLine("- "+clean(it.summary)+" ("+labels(level)+") ["+it.evidence.joinToString()+"]")
        }
        appendLine()
        appendLine("## "+labels(R.string.ux_evidence))
        result.evidence().forEach { observation ->
            val fields=listOf("source","alert","severity","status","start","end","period","first","last","count","unit","min","max","peak_at")
            val title=observation.metric()?.let { labels(it.title) } ?: labels(R.string.ux_incident_event)
            appendLine("### "+title+" · "+observation.id)
            fields.forEach { key -> observation.value(key)?.let { appendLine("- "+key+": "+clean(it)) } }
        }
        appendLine()
        appendLine("## "+labels(R.string.ux_report_coverage))
        val telemetry=when(result.telemetry) {
            "complete"->R.string.diagnosis_complete;"partial"->R.string.diagnosis_partial
            "no_history"->R.string.diagnosis_no_history;"unavailable"->R.string.diagnosis_unavailable
            else->R.string.diagnosis_unknown_coverage
        }
        appendLine(labels(telemetry))
        Metric.entries.forEach { metric ->
            result.coverage.entries.firstOrNull {it.key.equals(metric.name,true)}?.value?.let {
                appendLine("- "+labels(metric.title)+": "+it.received+" / "+it.expected)
            }
        }
        appendLine()
        appendLine("## "+labels(R.string.diagnosis_checks))
        result.checks.forEach { appendLine("- "+clean(it)) }
        appendLine()
        appendLine("## "+labels(R.string.diagnosis_commands))
        if(result.commands.isNotEmpty()) {
            appendLine("```")
            result.commands.forEach { appendLine(clean(it)) }
            appendLine("```")
        }
        appendLine()
        appendLine("## "+labels(R.string.diagnosis_limits))
        result.limitations.filterNot { it.endsWith("Missing metrics: none") }.forEach {appendLine("- "+clean(it))}
    }
}

internal enum class ReportFormat(val filename:String,val mime:String) {
    Markdown("pulse-diagnosis.md","text/markdown"), Pdf("pulse-diagnosis.pdf","application/pdf")
}

internal fun writeReport(target:OutputStream,body:String,format:ReportFormat) {
    if(format==ReportFormat.Markdown) {
        target.write(body.toByteArray(Charsets.UTF_8))
        return
    }
    val paint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize=11f;color=Color.rgb(32,36,50) }
    val text=body.lines().filterNot {it=="```" || it.startsWith("![Pulse]")}.joinToString("\n") { it.trimStart('#').trimStart() }
    val layout=StaticLayout.Builder.obtain(text,0,text.length,paint,503)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(3f,1f).build()
    val pdf=PdfDocument()
    try {
        var row=0
        var pageNumber=1
        while(row<layout.lineCount) {
            val start=layout.getLineTop(row)
            val page=pdf.startPage(PdfDocument.PageInfo.Builder(595,842,pageNumber++).create())
            val canvas=page.canvas
            logo(canvas)
            var next=row+1
            while(next<layout.lineCount && layout.getLineBottom(next)-start<=729) next++
            for(line in row until next) {
                val left=layout.getLineStart(line)
                var right=layout.getLineEnd(line)
                if(right>left && text[right-1]=='\n') right--
                if(right>left) canvas.drawText(text,left,right,
                    46f+layout.getLineLeft(line),68f+layout.getLineBaseline(line)-start,paint)
            }
            pdf.finishPage(page)
            row=next
        }
        pdf.writeTo(target)
    } finally { pdf.close() }
}
private fun logo(canvas:Canvas) {
    val ink=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color=Color.rgb(54,89,227);strokeWidth=3f;style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND
    }
    val trace=Path().apply {
        moveTo(46f,38f);lineTo(58f,38f);lineTo(63f,45f);lineTo(71f,26f);lineTo(79f,40f);lineTo(92f,40f)
    }
    canvas.drawPath(trace,ink)
}

@Composable internal fun ReportDialog(source:ReportSource,close:()->Unit) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val report=remember(source,context) { diagnosisReport(source,Instant.now(),context::getString) }
    var format by remember {mutableStateOf(ReportFormat.Pdf)}
    var working by remember {mutableStateOf(false)}
    var failed by remember {mutableStateOf(false)}
    var saved by remember {mutableStateOf(false)}
    val pdf=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        uri?.let {
            scope.launch {
                working=true
                failed=!withContext(Dispatchers.IO) { runCatching {
                    ReportFiles.write(context,it,report,ReportFormat.Pdf) { ensureActive() }
                }.isSuccess }
                saved=!failed;working=false
            }
        }
    }
    val markdown=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        uri?.let {
            scope.launch {
                working=true
                failed=!withContext(Dispatchers.IO) { runCatching {
                    ReportFiles.write(context,it,report,ReportFormat.Markdown) { ensureActive() }
                }.isSuccess }
                saved=!failed;working=false
            }
        }
    }
    AlertDialog(onDismissRequest={if(!working) close()},title={Text(stringResource(R.string.ux_report_preview))},
        text={Column(Modifier.fillMaxWidth().heightIn(max=450.dp).verticalScroll(rememberScrollState()),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Choice(stringResource(R.string.ux_report_format),format,ReportFormat.entries,
                {if(it==ReportFormat.Pdf) "PDF" else "Markdown"}) {format=it}
            ReportPreview(source)
            Text(stringResource(R.string.ux_report_warning),style=MaterialTheme.typography.bodySmall,color=Muted)
            if(failed) Text(stringResource(R.string.ux_report_error),color=Red)
            if(saved) Text(stringResource(R.string.ux_report_saved),color=Green)
        }},confirmButton={TextButton({
            failed=false;saved=false
            if(format==ReportFormat.Pdf) pdf.launch(format.filename) else markdown.launch(format.filename)
        },enabled=!working) {Text(stringResource(R.string.ux_save))}},dismissButton={
            Row {
                TextButton(close,enabled=!working) {Text(stringResource(R.string.back))}
                TextButton({
                    val chosen=format
                    scope.launch {
                        working=true;saved=false
                        failed=!runCatching {
                            val intent=withContext(Dispatchers.IO) { ReportFiles.share(context,report,chosen) { ensureActive() } }
                            context.startActivity(Intent.createChooser(intent,null))
                        }.isSuccess
                        working=false
                    }
                },enabled=!working) {Text(stringResource(R.string.ux_report_share))}
            }
        })
}

@Composable private fun ReportPreview(source:ReportSource) {
    val (incident,result)=source
    val analyzed=result.analyzedIncident()
    val locale=LocalConfiguration.current.locales[0]
    val unavailable=stringResource(R.string.ux_not_recorded)
    val status: @Composable (String?) -> String = { value ->
        stringResource(when(value) {
            "active" -> R.string.ux_report_active
            "resolved" -> R.string.ux_report_resolved
            else -> R.string.ux_not_recorded
        })
    }
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)) {
            PulseMark()
            Text("Pulse",style=MaterialTheme.typography.titleLarge)
        }
        Text(stringResource(R.string.polish_report_title),style=Title)
        Text(analyzed.alert ?: incident?.alert ?: unavailable,style=MaterialTheme.typography.titleSmall)
        Text(analyzed.server ?: incident?.server ?: unavailable,color=Muted,style=TechnicalLabel)
        ReportSection(R.string.ux_incident_event) {
            val timestamp=runCatching { Instant.parse(analyzed.start).toEpochMilli() }.getOrNull()
            timestamp?.let { Text(stringResource(R.string.inc_started,formatTimestamp(it))) }
            Text(stringResource(R.string.ux_at_analysis)+" · "+status(analyzed.status))
            Text(stringResource(R.string.ux_current_incident)+" · "+(incident?.let { status(it.status) }
                ?: stringResource(R.string.ux_incident_unavailable)),color=Muted)
        }
        ReportSection(R.string.ux_ai_summary) {
            Text(result.summary,style=MaterialTheme.typography.bodyLarge)
            Text(result.providerName() ?: stringResource(if(result.mode=="fixture") R.string.diagnosis_fixture
                else R.string.ux_provider_unknown),style=MaterialTheme.typography.labelMedium,color=Accent)
            Text(stringResource(diagnosisTelemetryLabel(result.telemetry)),color=Muted)
        }
        ReportSection(R.string.diagnosis_hypotheses) {
            result.hypotheses.forEachIndexed { index,hypothesis ->
                Text("${index+1}. ${hypothesis.summary}")
            }
        }
        ReportSection(R.string.ux_evidence) {
            for (evidence in result.evidence()) {
                val metric=evidence.metric()
                val maximum=evidence.value("max")?.toDoubleOrNull()
                val minimum=evidence.value("min")?.toDoubleOrNull()
                val units=metric?.let { Units(it,maximum ?: 0.0,locale) }
                Text(metric?.let { stringResource(it.title) } ?: stringResource(R.string.ux_incident_event),
                    style=MaterialTheme.typography.titleSmall)
                evidence.value("count")?.let { Text(stringResource(R.string.ux_evidence_samples,it),color=Muted) }
                if(units!=null && (minimum!=null || maximum!=null)) Text(
                    listOfNotNull(minimum?.let { units.format(it) },maximum?.let { units.format(it) }).joinToString(" – "),
                    color=Muted)
                if(metric==null) evidence.value("alert")?.let { Text(it,color=Muted) }
            }
        }
        ReportSection(R.string.diagnosis_checks) {
            result.checks.forEachIndexed { index,check -> Text("${index+1}. $check") }
        }
        ReportSection(R.string.diagnosis_limits) {
            result.limitations.forEach { Text(it,color=Muted) }
        }
    }
}

@Composable private fun ReportSection(title:Int,content:@Composable ColumnScope.()->Unit) {
    Section {
        Text(stringResource(title),style=MaterialTheme.typography.titleSmall)
        content()
    }
}

internal object ReportFiles {
    @Synchronized fun write(context:Context,uri:android.net.Uri,report:String,format:ReportFormat,active:()->Unit) {
        active()
        requireNotNull(context.contentResolver.openOutputStream(uri)).use { writeReport(it,report,format) }
    }

    @Synchronized fun share(context:Context,report:String,format:ReportFormat,active:()->Unit):Intent {
        active()
        val directory=File(context.cacheDir,"reports").apply {mkdirs()}
        directory.listFiles()?.filter {System.currentTimeMillis()-it.lastModified()>86_400_000}
            ?.forEach { remove(context,it) }
        val file=File.createTempFile("pulse-",if(format==ReportFormat.Pdf) ".pdf" else ".md",directory)
        file.outputStream().use { writeReport(it,report,format) }
        return Intent(Intent.ACTION_SEND).setType(format.mime).putExtra(Intent.EXTRA_STREAM,uri(context,file))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    @Synchronized fun clear(context:Context) {
        File(context.cacheDir,"reports").listFiles()?.forEach { remove(context,it) }
    }

    private fun uri(context:Context,file:File)=FileProvider.getUriForFile(context,context.packageName+".reports",file)

    private fun remove(context:Context,file:File) {
        context.revokeUriPermission(uri(context,file),Intent.FLAG_GRANT_READ_URI_PERMISSION)
        check(file.delete() || !file.exists())
    }
}
