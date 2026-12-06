package dev.pulse.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import java.util.UUID

internal enum class ServerOrder(val title:Int) {
    Name(R.string.ux_name), Status(R.string.ux_status), CPU(R.string.metric_cpu), RAM(R.string.metric_ram),
    Disk(R.string.disk), Incidents(R.string.ux_active_incidents), Favorite(R.string.ux_favorites)
}
private val groupColors=listOf(Color(0xFF8B5CF6),Color(0xFF0B84AC),Color(0xFF388049),Color(0xFFBB641F),Color(0xFFC14F8A))

internal fun filterServers(nodes:List<Node>,profile:UxProfile,incidentState:IncidentState,query:String,status:ServerStatus?,
    group:String?,favorites:Boolean,order:ServerOrder,stale:Boolean):List<Node> {
    val active=incidentState.rows.filter { it.status=="active" }.groupingBy { it.server }.eachCount()
    fun alias(node:Node)=profile.servers[node.name]?.alias.orEmpty()
    fun metric(node:Node,metric:Metric)=node.history.lastOrNull()?.let(metric.read)
        ?.takeIf { !stale && node.status==ServerStatus.UP }
    val name=compareBy(String.CASE_INSENSITIVE_ORDER) { node:Node -> alias(node).ifBlank { node.name } }.thenBy { it.name }
    val ordering=when(order) {
        ServerOrder.Name -> name
        ServerOrder.Status -> compareBy<Node> { it.status.ordinal }.then(name)
        ServerOrder.CPU,ServerOrder.RAM,ServerOrder.Disk -> {
            val selected=when(order) { ServerOrder.CPU->Metric.CPU;ServerOrder.RAM->Metric.RAM;else->Metric.DISK }
            compareByDescending<Node> { metric(it,selected) }.then(name)
        }
        ServerOrder.Incidents -> compareByDescending<Node> { active[it.name] ?: 0 }.then(name)
        ServerOrder.Favorite -> compareByDescending<Node> { profile.servers[it.name]?.favorite==true }.then(name)
    }
    return nodes.filter {
        val data=profile.servers[it.name]
        (query.isBlank() || it.name.contains(query.trim(),true) || alias(it).contains(query.trim(),true)) &&
            (group==null || data?.group==group) && (!favorites || data?.favorite==true) && (status==null || it.status==status)
    }.sortedWith(ordering)
}

@Composable internal fun ServerList(state:PulseState, profile:UxProfile, incidents:IncidentState,
    save:((UxProfile)->UxProfile,(Boolean)->Unit)->Unit,startWithFavorites:Boolean=false,open:(String)->Unit) {
    var group by remember { mutableStateOf<String?>(null) }
    var favorites by remember(startWithFavorites) { mutableStateOf(startWithFavorites) }
    var order by remember { mutableStateOf(ServerOrder.Name) }
    var manage by remember { mutableStateOf(false) }
    var server by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    fun change(transform:(UxProfile)->UxProfile) { save(transform){failed=!it} }
    val all=stringResource(R.string.ux_all_groups)
    val labels=ServerOrder.entries.associateWith { stringResource(it.title) }
    Row(verticalAlignment=Alignment.CenterVertically) {
        FilterChip(favorites,{favorites=!favorites},{Text(stringResource(R.string.ux_favorites))})
        Spacer(Modifier.width(8.dp))
        TextButton({manage=true}) {Text(stringResource(R.string.ux_groups))}
        val display=stringResource(if(profile.detailedServers) R.string.ux_detailed else R.string.ux_compact)
        TextButton({change { it.copy(detailedServers=!it.detailedServers) }}) { Text(display) }
    }
    Choice(stringResource(R.string.ux_groups),group,listOf<String?>(null)+profile.groups.map { it.id },{id->
        profile.groups.firstOrNull { it.id==id }?.title ?: all
    }) {group=it}
    Choice(stringResource(R.string.ux_sort),order,ServerOrder.entries,labels::getValue) {order=it}
    if(failed) Text(stringResource(R.string.ux_error_save),color=Red)
    val list=filterServers(state.nodes,profile,incidents,state.query,state.filter,group,favorites,order,state.stale)
    if(list.isEmpty()) Text(stringResource(R.string.no_matches),color=Muted)
    list.forEach { node ->
        val data=profile.servers[node.name] ?: ServerMetadata()
        val nodeGroup=profile.groups.firstOrNull { it.id==data.group }
        Section {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable { open(node.name) }.heightIn(min=48.dp).padding(vertical=4.dp)) {
                    Text(data.alias.ifBlank { node.name },style=Title)
                    if(data.alias.isNotBlank()) Text(node.name,color=Muted)
                    Text(stringResource(node.status.label),color=when(node.status) {
                        ServerStatus.UP->Green;ServerStatus.DOWN->Red;ServerStatus.UNKNOWN->Muted
                    })
                    if(node.status==ServerStatus.DOWN) Text(stringResource(R.string.ux_exporter_down),style=MaterialTheme.typography.labelSmall,color=Muted)
                }
                val title=stringResource(if(data.favorite) R.string.ux_unfavorite else R.string.ux_favorite)
                IconToggleButton(data.favorite,{fav->change { p ->
                    val old=p.servers[node.name] ?: ServerMetadata()
                    p.copy(servers=p.servers+(node.name to old.copy(favorite=fav)))
                }}) { Icon(if(data.favorite) Icons.Filled.Star else Icons.Outlined.StarBorder,title,tint=if(data.favorite) Warning else Muted) }
            }
            nodeGroup?.let {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(8.dp).background(groupColors[it.colorIndex.coerceIn(groupColors.indices)],CircleShape))
                    Text(it.title,color=Muted)
                }
            }
            if(profile.detailedServers) {
                MiniHistory(node,Metric.CPU,state.hour)
                val locale=LocalConfiguration.current.locales[0]
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    for(metric in listOf(Metric.CPU,Metric.RAM,Metric.DISK,Metric.UPTIME)) {
                        val value=node.history.lastOrNull()?.let(metric.read)?.takeIf { !state.stale && node.status==ServerStatus.UP }
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(metric.title),style=MaterialTheme.typography.labelSmall,color=Muted)
                            Text(Units(metric,value ?: 0.0,locale).format(value),style=MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if(incidents.synced) Text(stringResource(R.string.ux_server_incident_count,
                    incidents.rows.count { it.server==node.name && it.status=="active" }),color=Muted)
                state.snapshot.updated?.let {
                    Text(stringResource(R.string.updated,DateFormat.getDateTimeInstance().format(Date(it))),color=Muted)
                }
                if(state.stale) Text(stringResource(R.string.stale),color=Muted)
            }
            if(!profile.detailedServers) SnapshotFreshness(state.snapshot.updated,state.stale,state.hour,compactTime=true)
            TextButton({server=node.name}) { Text(stringResource(R.string.ux_edit_server)) }
        }
    }
    if(manage) GroupsDialog(profile,{manage=false},::change) { deleted -> if(group==deleted) group=null }
    server?.let { id ->
        val data=profile.servers[id] ?: ServerMetadata()
        var alias by remember(id) { mutableStateOf(data.alias) }
        var selectedGroup by remember(id) { mutableStateOf(data.group) }
        val none=stringResource(R.string.ux_no_group)
        AlertDialog(onDismissRequest={server=null},title={Text(id)},text={Column {
            OutlinedTextField(alias,{alias=it.take(60)},label={Text(stringResource(R.string.ux_name))},singleLine=true)
            Choice(stringResource(R.string.ux_groups),selectedGroup,listOf<String?>(null)+profile.groups.map { it.id },{key->
                profile.groups.firstOrNull { it.id==key }?.title ?: none
            }) {selectedGroup=it}
        }},confirmButton={TextButton({
            change { latest ->
                val prior=latest.servers[id] ?: ServerMetadata()
                latest.copy(servers=latest.servers+(id to prior.copy(alias=alias.trim(),
                    group=selectedGroup?.takeIf { key->latest.groups.any { it.id==key } })))
            }
            server=null
        }) {Text(stringResource(R.string.ux_save))}},dismissButton={TextButton({server=null}) {Text(stringResource(R.string.cancel))}})
    }
}

@Composable internal fun GroupsDialog(profile:UxProfile,close:()->Unit,change:((UxProfile)->UxProfile)->Unit,onDelete:(String)->Unit={}) {
    var selected by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var color by remember { mutableIntStateOf(0) }
    val none=stringResource(R.string.ux_new_group)
    AlertDialog(onDismissRequest=close,title={Text(stringResource(R.string.ux_groups))},text={Column {
        Choice(stringResource(R.string.ux_groups),selected,listOf<String?>(null)+profile.groups.map { it.id },
            {id-> profile.groups.firstOrNull { it.id==id }?.title ?: none}) { id->
            val prior=profile.groups.firstOrNull { it.id==id }
            selected=id;name=prior?.title.orEmpty();color=prior?.colorIndex ?: 0
        }
        OutlinedTextField(name,{name=it.take(45)},label={Text(stringResource(R.string.ux_name))},singleLine=true)
        val labels=listOf(R.string.ux_purple,R.string.ux_blue,R.string.ux_green,R.string.ux_orange,R.string.ux_pink)
        val colors=labels.map { stringResource(it) }
        Choice(stringResource(R.string.ux_group_color),color,colors.indices.toList(),colors::get) {color=it}
        selected?.let { id -> TextButton({
            change { p -> p.copy(groups=p.groups.filterNot { it.id==id },
                servers=p.servers.mapValues { (_,s)-> if(s.group==id) s.copy(group=null) else s }) }
            onDelete(id);selected=null;name=""
        }) {Text(stringResource(R.string.ux_delete_group),color=Red)} }
    }},confirmButton={TextButton({
        val id=selected ?: UUID.randomUUID().toString()
        val group=ServerGroup(id,name.trim(),color)
        change { p -> p.copy(groups=if(p.groups.any { it.id==id }) p.groups.map { if(it.id==id) group else it } else p.groups+group) }
        selected=id
    },enabled=name.isNotBlank() && (selected!=null || profile.groups.size<30)) {Text(stringResource(R.string.ux_save))}},
        dismissButton={TextButton(close) {Text(stringResource(R.string.cancel))}})
}
