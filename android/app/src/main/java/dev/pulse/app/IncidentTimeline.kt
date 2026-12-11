package dev.pulse.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.time.Instant
import java.util.Date

internal data class TimelineEvent(val stamp:Long,val title:Int,val source:String)
internal fun incidentEvents(incident:IncidentRow,diagnosis:DiagnosisDto?):List<TimelineEvent> = buildList {
    add(TimelineEvent(incident.start,R.string.ux_alert_started,"Alertmanager"))
    incident.acknowledgedAt?.let { add(TimelineEvent(it,R.string.ux_ack_event,"Pulse")) }
    diagnosis?.let { data ->
        runCatching { Instant.parse(data.generated).toEpochMilli() }.getOrNull()?.let {
            add(TimelineEvent(it,R.string.ux_last_analysis,"Pulse"))
        }
    }
    incident.end?.let { add(TimelineEvent(it,R.string.ux_alert_resolved,"Alertmanager")) }
}.sortedBy { it.stamp }

@Composable internal fun IncidentTimeline(row:IncidentRow,diagnosis:DiagnosisDto?,export:()->Unit) {
    val clock=DateFormat.getDateTimeInstance()
    val locale=androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    Section {
        Text(stringResource(R.string.ux_timeline),style=Title)
        val events=incidentEvents(row,diagnosis)
        events.forEachIndexed { index,event ->
            Row(Modifier.height(IntrinsicSize.Min),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Box(Modifier.width(16.dp).fillMaxHeight()) {
                    if(index>0) Box(Modifier.align(Alignment.TopCenter).width(1.dp).fillMaxHeight(.24f).background(Edge))
                    if(index<events.lastIndex) Box(Modifier.align(Alignment.BottomCenter).width(1.dp).fillMaxHeight(.76f).background(Edge))
                    Box(Modifier.align(Alignment.TopCenter).padding(top=9.dp).size(10.dp)
                        .background(if(event.title==R.string.ux_alert_resolved) Green else Accent,CircleShape))
                }
                Column(Modifier.padding(vertical=6.dp)) {
                    Text(stringResource(event.title),style=MaterialTheme.typography.titleSmall)
                    Text(clock.format(Date(event.stamp)),style=TechnicalLabel,color=Muted)
                    Text(event.source,style=MaterialTheme.typography.labelSmall,color=Muted)
                }
            }
        }
        val units=Units(Metric.UPTIME,0.0,locale)
        listOf(R.string.ux_ack_elapsed to row.acknowledgedAt,R.string.ux_resolve_elapsed to row.end).forEach { (key,time) ->
            if(time!=null && time>=row.start) {
                Text(stringResource(key)+": "+units.format((time-row.start)/1000.0),color=Muted)
            }
        }
        if(diagnosis!=null) TextButton(export) {Text(stringResource(R.string.ux_export))}
    }
}
