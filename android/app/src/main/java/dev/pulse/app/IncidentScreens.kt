package dev.pulse.app

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

@Composable private fun IncidentRow.severityLabel()=stringResource(when(severity) {
    "critical" -> R.string.inc_critical
    "warning" -> R.string.inc_warning
    else -> R.string.inc_info
})
@Composable private fun IncidentMarker(row:IncidentRow) {
    val color=when {
        row.status=="resolved" -> Green
        row.severity=="critical" -> Red
        row.severity=="warning" -> Warning
        else -> Accent
    }
    Row(
        Modifier.clip(RoundedCornerShape(6.dp)).background(color.copy(alpha=.12f))
            .padding(horizontal=8.dp,vertical=4.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.size(7.dp).background(color,CircleShape))
        Text(row.severityLabel()+" · "+row.statusLabel(),style=MaterialTheme.typography.labelMedium,color=color)
    }
}

@Composable private fun IncidentRow.statusLabel()=stringResource(if(status=="active") R.string.inc_active else R.string.inc_resolved)

@Composable internal fun IncidentStatus(state:IncidentState) {
    if(state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    if(state.error) Text(stringResource(when {
        state.unauthorized -> R.string.api_rejected
        state.synced -> R.string.inc_cached
        else -> R.string.inc_unavailable
    }),color=Muted)
    if(state.synced && state.stale) Text(stringResource(R.string.stale),color=Muted)
    if(state.updated>0) Text(stringResource(R.string.updated,DateFormat.getDateTimeInstance().format(Date(state.updated))),color=Muted)
    if(state.synced && !state.complete) Text(stringResource(R.string.inc_partial),color=Muted)
}

@Composable internal fun IncidentDashboard(state:IncidentState, open:()->Unit) {
    val active=state.rows.filter { it.status=="active" }
    val top=active.minByOrNull { listOf("critical","warning","info").indexOf(it.severity) }
    DashboardCard(Modifier.clickable(onClick = open)) {
        Text(stringResource(R.string.incidents),style=Title)
        IncidentStatus(state)
        if(state.synced) Text(stringResource(R.string.inc_active_count,active.size),color=Muted)
        if(top!=null) Text(top.summary.ifBlank { top.alert })
    }
}

@Composable internal fun IncidentFeed(state:IncidentState, refresh:()->Unit, open:(String)->Unit) {
    var status by rememberSaveable { mutableStateOf("active") }
    var query by rememberSaveable { mutableStateOf("") }
    var severity by rememberSaveable { mutableStateOf("") }
    var target by rememberSaveable { mutableStateOf("") }
    var serverMenu by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val activeRows=state.rows.filter { it.status=="active" }
    Row {
        Text(stringResource(R.string.incidents),Modifier.weight(1f),style=Title)
        TextButton(onClick=refresh) { Text(stringResource(R.string.refresh)) }
    }
    IncidentStatus(state)
    if(state.synced) Text(stringResource(R.string.inc_counts,activeRows.size,
        activeRows.count { it.severity=="critical" },state.rows.size-activeRows.size),color=Muted)
    val statuses=listOf("active","resolved","")
    val tabs=listOf(R.string.inc_active,R.string.inc_resolved,R.string.inc_all_statuses)
    TabRow(selectedTabIndex=statuses.indexOf(status)) {
        statuses.forEachIndexed { i,value ->
            Tab(status==value,{status=value},text={Text(stringResource(tabs[i]))})
        }
    }
    OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),singleLine=true,
        label={Text(stringResource(R.string.inc_search))})
    Row { Box {
        val labels=listOf(R.string.inc_all,R.string.inc_critical,R.string.inc_warning,R.string.inc_info)
        val values=listOf("","critical","warning","info")
        TextButton({menu=true}) { Text(stringResource(labels[values.indexOf(severity)])+" ▾") }
        DropdownMenu(menu,{menu=false}) {
            values.forEachIndexed { i,v ->
                DropdownMenuItem({Text(stringResource(labels[i]))},{severity=v;menu=false})
            }
        }
    }
    Box {
        val servers=listOf("")+state.rows.map { it.server }.distinct().sorted()
        TextButton({serverMenu=true}) { Text(target.ifBlank { stringResource(R.string.inc_all_servers) }+" ▾") }
        DropdownMenu(serverMenu,{serverMenu=false}) {
            servers.forEach { server ->
                DropdownMenuItem({Text(server.ifBlank { stringResource(R.string.inc_all_servers) })},
                    {target=server;serverMenu=false})
            }
        }
    } }
    val visible=state.rows.filteredIncidents(status,severity,target,query)
    if(state.synced && visible.isEmpty()) Text(stringResource(R.string.inc_empty),color=Muted)
    visible.forEach { row ->
        Section(Modifier.clickable { open(row.id) }.heightIn(min=48.dp)) {
            IncidentMarker(row)
            Text(row.summary.ifBlank { row.alert },style=Title)
            Text(row.server,color=Muted,style=TechnicalLabel)
            Text(DateFormat.getDateTimeInstance().format(Date(row.start))+" · "+duration(row),color=Muted)
            if(row.acknowledgedAt!=null) Text(stringResource(R.string.inc_acknowledged),color=Accent)
        }
    }
}

@Composable private fun duration(row:IncidentRow):String {
    val seconds=((row.end ?: System.currentTimeMillis())-row.start).coerceAtLeast(0)/1000
    return stringResource(R.string.inc_duration,seconds/3600,seconds/60%60,seconds%60)
}

@Composable internal fun IncidentDetails(row:IncidentRow,state:IncidentState,server:()->Unit,savedCredential:Boolean,diagnose:()->Unit,metrics:()->Unit={},ack:(String?)->Unit) {
    var dialog by remember { mutableStateOf(false) }
    var token by remember { mutableStateOf("") }
    val clock=DateFormat.getDateTimeInstance()
    val pending=state.ackId==row.id && state.ackPending
    IncidentStatus(state)
    Section {
        IncidentMarker(row)
        Text(row.alert,style=DashboardHeading)
        Text(row.server,style=TechnicalLabel,color=Muted)
        if(row.summary!=row.alert) Text(row.summary)
        if(row.description.isNotBlank()) {
            var expanded by remember(row.id) { mutableStateOf(false) }
            TextButton({expanded=!expanded}) { Text(stringResource(R.string.ux_technical)) }
            if(expanded) Text(row.description,color=Muted)
        }
        Text(stringResource(R.string.inc_started,clock.format(Date(row.start))))
        row.end?.let { Text(stringResource(R.string.inc_ended,clock.format(Date(it)))) }
        Text(duration(row),color=Muted)
        row.acknowledgedAt?.let { Text(stringResource(R.string.inc_ack_time,clock.format(Date(it)))) }
        if(state.ackId==row.id && state.ackError) Text(stringResource(R.string.inc_ack_error),color=MaterialTheme.colorScheme.error)
        if(state.ackId==row.id && state.ackSuccess) Text(stringResource(R.string.inc_acknowledged),color=Accent)
        Row {
            TextButton(onClick=server) { Text(stringResource(R.string.ux_view_server)) }
            TextButton(onClick=metrics) { Text(stringResource(R.string.ux_view_metrics)) }
        }
        if(row.acknowledgedAt==null && !(state.ackId==row.id && state.ackSuccess)) {
            OutlinedButton(onClick={if(savedCredential) ack(null) else dialog=true},enabled=!pending && !state.error,
                modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
                Text(stringResource(if(pending) R.string.inc_pending else R.string.inc_ack))
            }
        }
        Button(onClick=diagnose,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
            Text(stringResource(R.string.diagnosis_run))
        }
    }
    if(dialog) AlertDialog(
        onDismissRequest={dialog=false;token=""},
        title={Text(stringResource(R.string.inc_ack))},
        text={OutlinedTextField(token,{token=it},label={Text(stringResource(R.string.inc_token))},singleLine=true,
            visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))},
        confirmButton={TextButton({ack(token.trim());token="";dialog=false},enabled=token.trim().length>=32) {
            Text(stringResource(R.string.inc_ack))
        }},
        dismissButton={TextButton({dialog=false;token=""}) {Text(stringResource(R.string.cancel))}}
    )
}
