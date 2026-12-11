package dev.pulse.app

import androidx.compose.foundation.background
import androidx.compose.ui.Alignment

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.text.DateFormat
import java.time.Instant
import java.util.Date

internal data class Evidence(val id:String,val fields:JsonObject) {
    fun value(name:String)= (fields[name] as? JsonPrimitive)?.content?.takeUnless { it=="null" }
    fun metric()=Metric.entries.firstOrNull { it.name.equals(value("metric"),true) }
}
internal data class AnalyzedIncident(val alert:String?,val server:String?,val status:String?,val start:String?,val end:String?)
internal fun DiagnosisDto.analyzedIncident():AnalyzedIncident {
    val record=observations["incident"]?.let { Evidence("incident",it) }
    return AnalyzedIncident(record?.value("alert"),incidentServer,record?.value("status"),
        record?.value("start"),record?.value("end"))
}
internal fun DiagnosisDto.evidence()=observations.map { (id,fields)->Evidence(id,fields) }
internal fun DiagnosisDto.providerName()=if(mode!="live") null else when(provider) {
    "gigachat-3-ultra" -> "GigaChat 3 Ultra"
    "openai-compatible" -> "OpenAI-compatible"
    else -> null
}

internal fun diagnosisTelemetryLabel(value:String)=when(value) {
    "complete" -> R.string.diagnosis_complete
    "partial" -> R.string.diagnosis_partial
    "no_history" -> R.string.diagnosis_no_history
    "unavailable" -> R.string.diagnosis_unavailable
    else -> R.string.diagnosis_unknown_coverage
}

@Composable internal fun DiagnosisScreen(state:DiagnosisState,incidents:List<IncidentRow>,select:(String)->Unit,
    analyze:()->Unit,previous:()->Unit={},saved:Map<String,DiagnosisDto> = emptyMap(),
    export:(ReportSource)->Unit={}) {
    val clipboard=LocalClipboardManager.current
    val current=incidents.firstOrNull { it.id==state.id }
    val clock=DateFormat.getDateTimeInstance()
    var confirm by remember { mutableStateOf(false) }
    Text(stringResource(R.string.diagnosis_title),style=DashboardHeading)

    val pick=stringResource(R.string.diagnosis_select)
    Choice(pick,state.id,listOf<String?>(null)+(incidents.take(100).map {it.id}+saved.keys).distinct(),{id->
        incidents.firstOrNull {it.id==id}?.let {it.alert+" · "+it.server} ?: id?.let(saved::get)?.let { archived ->
            val event=archived.analyzedIncident()
            listOfNotNull(event.alert,event.server,id).joinToString(" · ")
        } ?: pick
    }) {it?.let(select)}
    if(state.id==null) {
        Text(stringResource(R.string.diagnosis_pick),color=Muted)
        return
    }
    state.result?.let { result ->
        Panel(tint=Accent) {
            Text(stringResource(R.string.ux_ai_summary),style=MaterialTheme.typography.titleLarge)
            Text(result.summary,style=MaterialTheme.typography.bodyLarge)
            HorizontalDivider(color=Edge,modifier=Modifier.padding(vertical=4.dp))
            if(result.mode=="live") Text(result.providerName() ?: stringResource(R.string.ux_provider_unknown),
                color=Ink,style=MaterialTheme.typography.titleSmall)
            Text(stringResource(if(result.mode=="fixture") R.string.diagnosis_fixture else R.string.diagnosis_live),
                modifier=Modifier.background(Accent.copy(alpha=.12f),CardShape).padding(horizontal=8.dp,vertical=3.dp),
                style=MaterialTheme.typography.labelMedium,color=Accent)
            Text(clock.format(Date(Instant.parse(result.generated).toEpochMilli())),color=Muted,style=MaterialTheme.typography.bodySmall)
        }
    }
    current?.let { incident -> Section {
        Text(incident.alert,style=Title)
        Text(incident.server,color=Muted,style=TechnicalLabel)
        Text(stringResource(if(incident.status=="active") R.string.inc_active else R.string.inc_resolved),color=Muted)
        Text(clock.format(Date(incident.start)),color=Muted)
    } }
    Column {
        Button({if(state.result==null) analyze() else confirm=true},enabled=!state.busy,
            modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
            Text(stringResource(if(state.result==null) R.string.diagnosis_run else R.string.diagnosis_retry))
        }
        TextButton(previous,enabled=!state.busy) {Text(stringResource(R.string.ux_diagnosis_previous))}
    }
    if(confirm) AlertDialog(onDismissRequest={confirm=false},title={Text(stringResource(R.string.diagnosis_retry))},
        text={Text(stringResource(R.string.ux_quota_prompt))},confirmButton={TextButton({confirm=false;analyze()}) {
            Text(stringResource(R.string.diagnosis_retry))
        }},dismissButton={TextButton({confirm=false}) {Text(stringResource(R.string.cancel))}})
    state.result?.let { result ->
        TextButton({export(ReportSource(current,result,state.id))}) { Text(stringResource(R.string.ux_export)) }
    }
    if(state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if(state.error) {
        val explanation=when(state.status) {
            401 -> R.string.ux_ai_401;403 -> R.string.ux_ai_403;409 -> R.string.ux_ai_409
            429 -> R.string.ux_ai_429;503 -> R.string.ux_ai_503;504 -> R.string.ux_ai_504
            else -> R.string.diagnosis_error
        }
        if(state.result!=null) Text(stringResource(R.string.diagnosis_cached),color=Muted)
        Text(stringResource(explanation)+(if(state.issue.isEmpty()) "" else " · "+state.issue),color=Muted)
    }
    val result=state.result ?: return
    Text(stringResource(R.string.diagnosis_hypotheses),style=Title)
    result.hypotheses.forEachIndexed { index,hypothesis -> Section {
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.Top) {
            Text((index+1).toString(),style=TechnicalLabel,color=Accent)
            Text(hypothesis.summary,style=Title,modifier=Modifier.weight(1f))
        }
        val level=when(hypothesis.uncertainty) {
            "low" -> R.string.diagnosis_low;"medium" -> R.string.diagnosis_medium;else -> R.string.diagnosis_high
        }
        Text(stringResource(R.string.diagnosis_uncertainty,stringResource(level)),color=Muted)
        var evidenceIds by remember(hypothesis) { mutableStateOf(false) }
        TextButton({evidenceIds=!evidenceIds}) { Text(stringResource(R.string.ux_evidence)) }
        if(evidenceIds) Text(hypothesis.evidence.joinToString(),style=TechnicalLabel,color=Muted)
    } }
    Section {
        Text(stringResource(R.string.diagnosis_checks),style=Title)
        result.checks.forEachIndexed { index,check ->
            Row(horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                Text((index+1).toString(),style=TechnicalLabel,color=Accent)
                Text(check,style=MaterialTheme.typography.bodyMedium,modifier=Modifier.weight(1f))
            }
        }
    }
    var showEvidence by remember(result) { mutableStateOf(false) }
    OutlinedButton({showEvidence=!showEvidence},Modifier.heightIn(min=48.dp)) {
        Text(stringResource(R.string.ux_evidence)+" · "+result.observations.size)
    }
    if(showEvidence) result.evidence().forEach { EvidenceCard(it) }
    Panel {
        val qualityColor=when(result.telemetry) {
            "complete" -> Green
            "partial" -> Warning
            "unavailable" -> Red
            else -> Muted
        }
        Text(stringResource(R.string.ux_report_coverage),style=Title)
        Text(stringResource(diagnosisTelemetryLabel(result.telemetry)),style=MaterialTheme.typography.titleSmall,color=qualityColor)
        Metric.entries.forEach { metric ->
            result.coverage.entries.firstOrNull { it.key.equals(metric.name,true) }?.value?.let { sample ->
                Text(stringResource(metric.title)+" · "+stringResource(R.string.coverage,sample.received,sample.expected))
                if(sample.expected>0) {
                    val progress=(sample.received.toFloat()/sample.expected).coerceIn(0f,1f)
                    LinearProgressIndicator(progress={progress},modifier=Modifier.fillMaxWidth().padding(vertical=4.dp),color=qualityColor)
                }
            }
        }
    }
    var technical by remember(result) { mutableStateOf(false) }
    TextButton({technical=!technical}) { Text(stringResource(R.string.ux_technical)) }
    if(technical && result.commands.isNotEmpty()) Section {
        Text(stringResource(R.string.diagnosis_commands),style=Title)
        result.commands.forEach { command ->
            Text(command,style=TechnicalLabel)
            TextButton({clipboard.setText(AnnotatedString(command))}) {Text(stringResource(R.string.ux_copy_command))}
        }
        TextButton({clipboard.setText(AnnotatedString(result.commands.joinToString("\n")))}) {Text(stringResource(R.string.ux_copy_all))}
    }
    if(technical) Section {
        Text(stringResource(R.string.diagnosis_limits),style=Title)
        result.limitations.filterNot { it.endsWith("Missing metrics: none") }.forEach {Text(it,color=Muted)}
    }
}

@Composable private fun EvidenceCard(evidence:Evidence) {
    val metric=evidence.metric()
    val locale=LocalConfiguration.current.locales[0]
    val max=evidence.value("max")?.toDoubleOrNull()
    val format=metric?.let { Units(it,max ?: 0.0,locale) }
    var technical by remember(evidence.id) { mutableStateOf(false) }
    Panel {
        Text(metric?.let {stringResource(it.title)} ?: stringResource(R.string.ux_incident_event),style=Title)
        Text(if(evidence.value("source")=="prometheus") "Prometheus" else stringResource(R.string.ux_incident_event),color=Muted)
        evidence.value("period")?.let { Text(stringResource(if(it=="before") R.string.ux_before_alert else R.string.ux_after_alert)) }
        evidence.value("count")?.let { Text(stringResource(R.string.ux_evidence_samples,it)) }
        listOf("min" to R.string.minimum,"max" to R.string.maximum).forEach { (key,id) ->
            evidence.value(key)?.let { raw ->
                Text(stringResource(id)+": "+(format?.format(raw.toDoubleOrNull()) ?: raw))
            }
        }
        evidence.value("first")?.let { first ->
            val clock=DateFormat.getDateTimeInstance()
            fun display(raw:String)=runCatching { clock.format(Date.from(Instant.parse(raw))) }.getOrDefault(raw)
            Text(display(first)+" – "+display(evidence.value("last") ?: first),color=Muted)
        }
        TextButton({technical=!technical}) {Text(stringResource(R.string.ux_technical))}
        if(technical) {
            Text(evidence.id,style=TechnicalLabel)
            evidence.fields.keys.sorted().forEach { field ->
                Text(field+": "+(evidence.value(field) ?: "—"),fontFamily=FontFamily.Monospace)
            }
        }
    }
}
