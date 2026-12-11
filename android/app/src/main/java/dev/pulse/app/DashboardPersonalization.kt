package dev.pulse.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.util.Date

@Composable internal fun <T> Choice(label:String,current:T,options:List<T>,display:(T)->String,onSelect:(T)->Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton({expanded=true}) { Text("$label: ${display(current)} ▾") }
        DropdownMenu(expanded,{expanded=false}) {
            options.forEach { item ->
                DropdownMenuItem({Text(display(item))},{expanded=false;onSelect(item)})
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun DashboardEditor(profile:UxProfile,state:PulseState,incidents:IncidentState,dismiss:()->Unit,save:(List<Widget>,Preset,(Boolean)->Unit)->Unit) {
    var draft by remember { mutableStateOf(profile.widgets) }
    var preset by remember { mutableStateOf(profile.preset) }
    var editing by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    fun change(next:List<Widget>) {draft=next;preset=Preset.Custom}
    fun move(id:String,to:Int) { val next=draft.moveWidget(id,to);if(next!=draft) change(next) }
    val moveLatest by rememberUpdatedState<(String,Int)->Unit>(::move)
    val draftLatest by rememberUpdatedState(draft)
    var preview by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler { if (!saving) dismiss() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PulseMark()
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.ux_customize),style=MaterialTheme.typography.titleLarge)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!preview,{preview=false},{Text(stringResource(R.string.dashboard_layout))})
                    FilterChip(preview,{preview=true},{Text(stringResource(R.string.ux_preview))})
                }
                if (preview) {
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                        verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        PersonalizedDashboard(profile.copy(widgets=draft),state,incidents,null,{},{},{},{_,_,_->},{})
                    }
                } else {
                val labels=Preset.entries.associateWith { stringResource(it.title) }
                Choice(stringResource(R.string.ux_presets),preset,Preset.entries,{labels.getValue(it)}) {
                    preset=it;if(it!=Preset.Custom) draft=it.widgets()
                }
                val types=WidgetType.entries.associateWith { stringResource(it.title) }
                val add=stringResource(R.string.ux_add)
                Choice(add,null, listOf<WidgetType?>(null)+WidgetType.entries,{it?.let(types::getValue) ?: add}) {
                    if(it!=null && draft.size<32) change(draft+Widget.create(it))
                }
                if(draft.isEmpty()) Text(stringResource(R.string.ux_empty_layout),color=Muted)
                LazyColumn(Modifier.weight(1f,fill=false),verticalArrangement=Arrangement.spacedBy(Gap)) {
                    itemsIndexed(draft,key={_,widget->widget.id}) { index,widget ->
                        DashboardCard {
                            val handle=stringResource(R.string.ux_drag)
                            Row(verticalAlignment=Alignment.CenterVertically) {
                                Icon(Icons.Outlined.DragHandle,handle,Modifier.size(44.dp).pointerInput(widget.id) {
                                    awaitEachGesture {
                                        val down=awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Initial)
                                        down.consume()
                                        var distance=0f
                                        val threshold=52.dp.toPx()
                                        do {
                                            val event=awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id==down.id } ?: break
                                            if(event.pressed) {
                                                distance+=event.position.y-event.previousPosition.y
                                                event.consume()
                                            }
                                        } while(event.pressed)
                                        if (kotlin.math.abs(distance)>=threshold) {
                                            val from=draftLatest.indexOfFirst { it.id==widget.id }
                                            moveLatest(widget.id,from+if(distance>0) 1 else -1)
                                        }
                                    }
                                }.padding(9.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(types.getValue(widget.type),style=MaterialTheme.typography.titleSmall)
                                    Text(stringResource(if (widget.large) R.string.ux_large else R.string.ux_small),
                                        style=MaterialTheme.typography.bodySmall,color=Muted)
                                }
                                IconButton({editing=widget.id}) { Icon(Icons.Outlined.Edit,stringResource(R.string.ux_edit)) }
                                IconButton({change(draft.filterNot { it.id==widget.id })}) { Icon(Icons.Outlined.Delete,stringResource(R.string.ux_remove)) }
                            }
                            Row {
                                TextButton({move(widget.id,index-1)},enabled=index>0) { Text(stringResource(R.string.ux_move_up)) }
                                TextButton({move(widget.id,index+1)},enabled=index<draft.lastIndex) { Text(stringResource(R.string.ux_move_down)) }
                            }
                        }
                    }
                }
                }
                if(error) Text(stringResource(R.string.ux_error_save),color=Red)
                Row(horizontalArrangement=Arrangement.End,modifier=Modifier.fillMaxWidth()) {
                    TextButton(dismiss,enabled=!saving) { Text(stringResource(R.string.cancel)) }
                    Button({
                        saving=true
                        save(draft,preset) { ok -> saving=false;if(ok) dismiss() else error=true }
                    },enabled=!saving) { Text(stringResource(R.string.ux_save)) }
                }
            }
    }
    draft.firstOrNull { it.id==editing }?.let { widget ->
        WidgetSettings(widget,state.nodes,{editing=null}) { edited ->
            change(draft.map { if(it.id==edited.id) edited else it })
            editing=null
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun WidgetSettings(original:Widget,nodes:List<Node>,close:()->Unit,save:(Widget)->Unit) {
    var edit by remember(original) { mutableStateOf(original) }
    AlertDialog(onDismissRequest=close,title={Text(stringResource(original.type.title))},
        text={
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val small=stringResource(R.string.ux_small)
                val large=stringResource(R.string.ux_large)
                Choice(stringResource(R.string.ux_width),edit.large,listOf(false,true),{if(it) large else small}) {edit=edit.copy(large=it)}
                if(edit.type==WidgetType.Chart) {
                    val labels=Metric.entries.associateWith { stringResource(it.title) }
                    Choice(stringResource(R.string.ux_metric),edit.chart,Metric.entries,labels::getValue) {
                        edit=edit.copy(chart=it,style=WidgetStyle.Series)
                    }
                }
                if(edit.metric()!=null) {
                    val server=stringResource(R.string.ux_auto_server)
                    Choice(stringResource(R.string.ux_server),edit.server,(listOf(null,edit.server)+nodes.map { it.name }).distinct(),
                        {it ?: server}) {edit=edit.copy(server=it)}
                    val styles=WidgetStyle.options(edit.metric()).associateWith { stringResource(it.title) }
                    Text(stringResource(R.string.ux_visualization),style=MaterialTheme.typography.titleSmall)
                    WidgetFormatPreview(edit.style)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        styles.forEach { (style, label) ->
                            FilterChip(edit.style==style,{edit=edit.copy(style=style)},{Text(label)},leadingIcon={
                                Icon(when(style) {
                                    WidgetStyle.Gauge -> Icons.Outlined.LinearScale
                                    WidgetStyle.Sparkline, WidgetStyle.Series -> Icons.Outlined.ShowChart
                                    WidgetStyle.Timeline -> Icons.Outlined.Timeline
                                    else -> Icons.Outlined.Numbers
                                },null,Modifier.size(16.dp))
                            })
                        }
                    }
                    val periods=WidgetPeriod.entries.associateWith { stringResource(it.title) }
                    Choice(stringResource(R.string.ux_period),edit.period,WidgetPeriod.entries,periods::getValue) {edit=edit.copy(period=it)}
                }
            }
        },confirmButton={TextButton({save(edit)}) {Text(stringResource(R.string.ux_save))}},
        dismissButton={TextButton(close) {Text(stringResource(R.string.cancel))}})
}

@Composable private fun WidgetFormatPreview(style:WidgetStyle) {
    val color=Accent
    val grid=Edge
    Canvas(Modifier.fillMaxWidth().height(28.dp)) {
        val baseline=size.height*.72f
        when(style) {
            WidgetStyle.Gauge,WidgetStyle.Timeline -> {
                drawLine(grid,Offset(0f,baseline),Offset(size.width,baseline),5.dp.toPx())
                drawLine(color,Offset(0f,baseline),Offset(size.width*.62f,baseline),5.dp.toPx())
            }
            WidgetStyle.Series,WidgetStyle.Sparkline,WidgetStyle.Network -> {
                val path=Path().apply {
                    moveTo(0f,baseline)
                    lineTo(size.width*.25f,size.height*.45f)
                    lineTo(size.width*.5f,size.height*.6f)
                    lineTo(size.width*.75f,size.height*.22f)
                    lineTo(size.width,size.height*.32f)
                }
                drawPath(path,color,style=Stroke(2.dp.toPx()))
            }
            else -> {
                drawLine(color,Offset(0f,size.height*.35f),Offset(size.width*.36f,size.height*.35f),6.dp.toPx())
                drawLine(grid,Offset(0f,baseline),Offset(size.width*.24f,baseline),3.dp.toPx())
            }
        }
    }
}

@Composable internal fun PersonalizedDashboard(profile:UxProfile,state:PulseState,incidents:IncidentState,diagnosis:Map.Entry<String,DiagnosisDto>?,
    openServers:()->Unit,openIncidents:()->Unit,openAi:(String?)->Unit,openMetric:(String,Metric,Boolean)->Unit,window:(Boolean)->Unit) {
    if(profile.widgets.isEmpty()) Text(stringResource(R.string.ux_empty_layout),color=Muted)
    val rows=remember(profile.widgets) {
        buildList {
            var pending:Widget?=null
            for(widget in profile.widgets) {
                if(widget.large) {
                    pending?.let { add(listOf(it)) };pending=null;add(listOf(widget))
                } else if(pending==null) pending=widget
                else { add(listOf(requireNotNull(pending),widget));pending=null }
            }
            pending?.let { add(listOf(it)) }
        }
    }
    BoxWithConstraints {
        val split=maxWidth>=330.dp && androidx.compose.ui.platform.LocalDensity.current.fontScale<=1.3f
        Column(verticalArrangement=Arrangement.spacedBy(Gap)) {
            rows.forEach { row ->
                if(split) Row(horizontalArrangement=Arrangement.spacedBy(Gap)) {
                    row.forEach { widget -> key(widget.id) {
                        Column(Modifier.weight(1f)) {
                            DashboardWidget(widget,state,profile,incidents,diagnosis,openServers,openIncidents,openAi,openMetric,window)
                        }
                    } }
                    if(row.size==1 && !row.first().large) Spacer(Modifier.weight(1f))
                } else row.forEach { widget -> key(widget.id) {
                    DashboardWidget(widget,state,profile,incidents,diagnosis,openServers,openIncidents,openAi,openMetric,window)
                } }
            }
        }
    }
}

@Composable private fun DashboardWidget(widget:Widget,state:PulseState,profile:UxProfile,incidents:IncidentState,diagnosis:Map.Entry<String,DiagnosisDto>?,
    openServers:()->Unit,openIncidents:()->Unit,openAi:(String?)->Unit,openMetric:(String,Metric,Boolean)->Unit,window:(Boolean)->Unit) {
    val metric=widget.metric()
    if(metric!=null) {
        val hour=widget.period.hour(state.hour)
        val snapshot=state.snapshotFor(hour)
        val node=if(widget.server==null) snapshot.nodes.firstOrNull() else snapshot.nodes.firstOrNull { it.name==widget.server }
        MetricWidget(widget,metric,node,hour,snapshot.updated,state.staleFor(hour),
            window,{ node?.let { openMetric(it.name,metric,hour) } })
        return
    }
    when(widget.type) {
        WidgetType.Overview,WidgetType.Servers -> PulseHealthSummary(state,incidents,widget.type.title,openServers)
        WidgetType.Recent -> DashboardInfoRow(R.string.incidents,openIncidents) {
            IncidentStatus(incidents)
            if (incidents.synced) Text(stringResource(R.string.inc_active_count,incidents.rows.count { it.status=="active" }),
                color=Muted,style=MaterialTheme.typography.bodySmall)
        }
        WidgetType.Active,WidgetType.Critical -> DashboardCard(Modifier.clickable(onClick=openIncidents)) {
            Text(stringResource(widget.type.title),style=Title)
            val count=incidents.rows.count { it.status=="active" && (widget.type!=WidgetType.Critical || it.severity=="critical") }
            if(incidents.synced) {
                Text(count.toString(),style=MetricNumber,color=if(widget.type==WidgetType.Critical && count>0) Red else Ink)
                Text(stringResource(R.string.ux_known_incidents),color=Muted)
                Text(stringResource(if(incidents.complete) R.string.ux_complete_history else R.string.ux_partial_history),color=Muted)
                SnapshotFreshness(incidents.updated.takeIf {it>0},incidents.stale)
            } else Text(stringResource(R.string.ux_no_samples),color=Muted)
        }
        WidgetType.Favorites -> DashboardCard(Modifier.clickable(onClick=openServers)) {
            Text(stringResource(R.string.ux_favorites),style=Title)
            val names=state.nodes.filter { profile.servers[it.name]?.favorite==true }
                .map { profile.servers[it.name]?.alias?.takeIf(String::isNotBlank) ?: it.name }
            Text(names.joinToString().ifEmpty { "—" },color=Muted)
        }
        WidgetType.Diagnosis -> DashboardInfoRow(R.string.dashboard_ai_insights,{ openAi(diagnosis?.key) }) {
            if(diagnosis==null) Text(stringResource(R.string.diagnosis_pick),color=Muted)
            else {
                val result=diagnosis.value
                val incident=incidents.rows.firstOrNull { it.id==diagnosis.key }
                Text(incident?.alert ?: result.analyzedIncident().alert ?: diagnosis.key,color=Muted)
                Text(incident?.server ?: result.analyzedIncident().server.orEmpty(),color=Muted)
                Text(stringResource(if(result.mode=="fixture") R.string.diagnosis_fixture else R.string.diagnosis_live),color=Muted)
                Text(formatTimestamp(java.time.Instant.parse(result.generated).toEpochMilli()),color=Muted)
                Text(result.summary)
            }
        }
        else -> Unit
    }
}

@Composable private fun MetricWidget(widget:Widget,metric:Metric,node:Node?,hour:Boolean,updated:Long?,stale:Boolean,window:(Boolean)->Unit,open:()->Unit) {
    val analysis=remember(node?.history,hour,metric) { MetricAnalysis(metric,node?.history.orEmpty(),hour) }
    val current=analysis.points.lastOrNull()?.value?.takeUnless { stale || node?.status!=ServerStatus.UP && metric!=Metric.AVAILABILITY }
    val configuration=androidx.compose.ui.platform.LocalConfiguration.current
    val unit=Units(metric,analysis.maximum ?: 1.0,configuration.locales[0],fractionDigits=1)
    val color=when(metric) {
        Metric.DISK -> if (current!=null && current>=90) Red else if (current!=null && current>=75) Warning else MetricAccent(metric)
        else -> MetricAccent(metric)
    }
    val source=node?.name ?: widget.server
    if(widget.style==WidgetStyle.Series) {
        MetricPlot(analysis,hour,if(widget.period==WidgetPeriod.Dashboard) window else { _ -> },false,
            showWindow=widget.period==WidgetPeriod.Dashboard,fullscreen=open,plotColor=color,leadValue=unit.format(current))
        MetricContext(source,updated,stale,hour)
        return
    }
    val body: @Composable ColumnScope.() -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(when(metric) {
                Metric.CPU -> Icons.Outlined.Memory
                Metric.RAM -> Icons.Outlined.DeveloperBoard
                Metric.DISK -> Icons.Outlined.Storage
                Metric.NETWORK -> Icons.Outlined.SwapVert
                Metric.UPTIME -> Icons.Outlined.Schedule
                Metric.AVAILABILITY -> Icons.Outlined.Timeline
            },null,Modifier.size(17.dp),tint=color)
            Spacer(Modifier.width(5.dp))
            Text(stringResource(metric.title), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            if (node != null) Icon(Icons.Outlined.ChevronRight, null, Modifier.size(15.dp), tint = Muted)
        }
        Text(unit.format(current), style = if(widget.large) MetricNumber else MetricNumber.copy(fontSize=28.sp,lineHeight=34.sp))
        when(widget.style) {
            WidgetStyle.Gauge -> {
                val track=Edge
                Canvas(Modifier.fillMaxWidth().height(if(metric==Metric.DISK) 13.dp else 7.dp)) {
                    val y = size.height / 2
                    val inset = 2.dp.toPx()
                    val length = (size.width - 2 * inset).coerceAtLeast(0f)
                    val start = Offset(inset, y)
                    val width = (if(metric==Metric.DISK) 8 else 3).dp.toPx()
                    drawLine(track, start, Offset(inset + length, y), width, StrokeCap.Butt)
                    if (current != null && current > 0) drawLine(
                        color, start, Offset(inset + length * (current / 100).toFloat().coerceIn(0f, 1f), y),
                        width, StrokeCap.Butt,
                    )
                }
            }
            WidgetStyle.Stat -> if(current!=null && metric!=Metric.AVAILABILITY && metric!=Metric.UPTIME) {
                val previous=analysis.points.dropLast(1).lastOrNull { it.value!=null }
                previous?.value?.let { value ->
                    val delta=current-value
                    val whenMeasured=DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(previous.time))
                    Text(stringResource(R.string.ux_previous_delta,whenMeasured,(if(delta>0) "+" else "")+unit.format(delta)),color=Muted)
                }
            }
            WidgetStyle.Timeline -> {
                val up=Green;val down=Red;val unknown=Edge
                val coverage=stringResource(R.string.coverage,analysis.count,analysis.expected)
                Canvas(Modifier.fillMaxWidth().height(18.dp).semantics {contentDescription=coverage}) {
                    val step=size.width/analysis.expected
                    repeat(analysis.expected) { i ->
                        val value=analysis.nearest(i.toDouble()/(analysis.expected-1))?.value
                        drawRect(when(value) { 1.0->up;0.0->down;else->unknown },
                            Offset(step*i,0f),Size((step-0.6f).coerceAtLeast(0.5f),size.height))
                    }
                }
                Text(coverage,color=Muted)
            }
            WidgetStyle.Sparkline, WidgetStyle.Network -> {
                val line=color
                Canvas(Modifier.fillMaxWidth().height(32.dp)) {
                    fun point(p:Measurement)=Offset((analysis.fraction(p.time)*size.width).toFloat(),
                        (size.height*(1-p.value!!/analysis.ceiling)).toFloat())
                    for(segment in analysis.segments) {
                        val path=Path()
                        segment.forEachIndexed { index,p -> val pos=point(p);if(index==0) path.moveTo(pos.x,pos.y) else path.lineTo(pos.x,pos.y) }
                        drawPath(path,line,style=Stroke(2.dp.toPx()))
                    }
                    analysis.latest?.let { drawCircle(line,2.5.dp.toPx(),point(it)) }
                }
            }
            else -> Unit
        }
        MetricContext(source,updated,stale,hour)
    }
    val action=Modifier.fillMaxWidth().clickable(enabled=node!=null,onClick=open)
    if(widget.large) DashboardCard(action,content=body)
    else Column(action.padding(vertical=5.dp,horizontal=3.dp),verticalArrangement=Arrangement.spacedBy(3.dp)) {
        HorizontalDivider(color=Edge)
        body()
    }
}

@Composable private fun MetricContext(source:String?, updated:Long?, stale:Boolean, hour:Boolean) {
    var expanded by remember { mutableStateOf(false) }
    val context=stringResource(R.string.dashboard_widget_details)
    Row(verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(source ?: "—",color=Muted,style=TechnicalLabel)
            SnapshotFreshness(updated,stale,hour,compactTime=true,showTime=expanded || stale)
        }
        IconButton(onClick={expanded=!expanded}) {
            Icon(if(expanded) Icons.Outlined.ExpandLess else Icons.Outlined.Info,context,Modifier.size(16.dp),tint=Muted)
        }
    }
}

@Composable private fun DashboardInfoRow(title:Int,open:()->Unit,content:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick=open).padding(vertical=6.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
        HorizontalDivider(color=Edge)
        Row(verticalAlignment=Alignment.CenterVertically) {
            if (title==R.string.dashboard_ai_insights) {
                Icon(Icons.Outlined.AutoAwesome,null,Modifier.size(19.dp),tint=Accent)
                Spacer(Modifier.width(8.dp))
            }
            Text(stringResource(title),Modifier.weight(1f),style=Title)
            Icon(Icons.Outlined.ChevronRight,null,Modifier.size(16.dp),tint=Muted)
        }
        content()
    }
}
