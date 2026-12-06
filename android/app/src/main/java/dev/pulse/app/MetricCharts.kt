package dev.pulse.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

@Composable internal fun MiniHistory(node:Node,metric:Metric,hour:Boolean) {
    val analysis=remember(node.history,metric,hour) { MetricAnalysis(metric,node.history,hour) }
    if(analysis.count<2) return
    val color=MetricAccent(metric)
    Canvas(Modifier.fillMaxWidth().height(25.dp)) {
        for(segment in analysis.segments) {
            val path=Path()
            segment.forEachIndexed { index, point ->
                val x=(analysis.fraction(point.time)*size.width).toFloat()
                val y=(size.height*(1-point.value!!/analysis.ceiling)).toFloat()
                if(index==0) path.moveTo(x,y) else path.lineTo(x,y)
                if(segment.size==1) drawCircle(color,2.dp.toPx(),Offset(x,y))
            }
            drawPath(path,color,style=Stroke(1.5.dp.toPx()))
        }
    }
}

@Composable internal fun MetricDetails(node:Node,hour:Boolean,window:(Boolean)->Unit,active:Metric,fullscreen:(()->Unit)?=null,select:(Metric)->Unit) {

    val analysis=remember(node.history,active,hour){MetricAnalysis(active,node.history,hour)}
    val locale=androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    Text(stringResource(node.status.label),color=Accent)
    node.history.lastOrNull()?.let { row ->
        Text(stringResource(R.string.sample_slot,DateFormat.getDateTimeInstance().format(Date(row.time))),style=MaterialTheme.typography.labelSmall,color=Muted)
    }
    Column(Modifier.selectableGroup(),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Metric.entries.chunked(3).forEach { row ->
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                row.forEach { metric ->
                    val value=node.history.lastOrNull()?.let(metric.read)
                    val tint by animateFloatAsState(if(active==metric) 1f else 0f,label="metric")
                    Panel(Modifier.weight(1f).selectable(active==metric,role=Role.Tab,onClick={select(metric)}),
                        if(active==metric) Accent else Color.Transparent) {
                        Text(stringResource(metric.title),style=MaterialTheme.typography.labelMedium,color=androidx.compose.ui.graphics.lerp(Muted,Accent,tint))
                        Text(Units(metric,value ?: 0.0,locale).format(value),style=MaterialTheme.typography.bodySmall,color=Muted)
                    }
                }
            }
        }
    }
    MetricPlot(analysis,hour,window,true,fullscreen=fullscreen)
    val units=Units(active,analysis.maximum ?: 0.0,locale)
    val clock=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.MEDIUM)
    Panel {
        if(active==Metric.AVAILABILITY) {
            val share=analysis.mean?.let { "%.2f%%".format(it*100) } ?: "—"
            Text(stringResource(R.string.availability_share,share),style=Title)
            Text(stringResource(R.string.coverage,analysis.count,analysis.expected),color=Muted)
        }
        val average=if(active==Metric.AVAILABILITY) analysis.mean?.let { "%.2f%%".format(it*100) } ?: "—" else units.format(analysis.mean)
        listOf(R.string.minimum to units.format(analysis.minimum),R.string.average to average,
            R.string.maximum to units.format(analysis.maximum),R.string.last_known to units.format(analysis.latest?.value)).forEach { (label,value) ->
            Row { Text(stringResource(label),Modifier.weight(1f),color=Muted);Text(value) }
        }
        analysis.latest?.let { Text(stringResource(R.string.sample_time,clock.format(Date(it.time))),style=MaterialTheme.typography.labelSmall,color=Muted) }
    }
}

@Composable internal fun MetricPlot(a:MetricAnalysis,hour:Boolean,window:(Boolean)->Unit,details:Boolean,
    showWindow:Boolean=true,fullscreen:(()->Unit)?=null,expanded:Boolean=false,plotColor:Color=MetricAccent(a.metric),leadValue:String?=null) {
    val locale=androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val units=remember(a,locale){Units(a.metric,a.maximum ?: 0.0,locale)}
    val clock=DateFormat.getTimeInstance(DateFormat.MEDIUM)
    val grid=Edge
    var picked by remember(a) { mutableStateOf<Measurement?>(null) }
    var viewport by remember(a.metric,hour) { mutableStateOf(ChartViewport()) }
    val configuration=androidx.compose.ui.platform.LocalConfiguration.current
    val compact=expanded && configuration.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val height=when {
        compact -> (configuration.screenHeightDp-145).coerceIn(110,290).dp
        expanded -> (configuration.screenHeightDp-270).coerceIn(245,560).dp
        details -> 126.dp
        else -> 94.dp
    }
    var menu by remember { mutableStateOf(false) }
    val title=stringResource(if(!details && a.metric==Metric.CPU) R.string.cpu else a.metric.title)
    val previous=stringResource(R.string.previous_point)
    val next=stringResource(R.string.next_point)
    Panel {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text(title,Modifier.weight(1f),style=Title)
            if(showWindow) Box {
                TextButton({menu=true}) { Text(stringResource(if(hour) R.string.window60 else R.string.window15)+" ▾") }
                DropdownMenu(menu,{menu=false}) {
                    listOf(false,true).forEach { h -> DropdownMenuItem(text={Text(stringResource(if(h) R.string.window60 else R.string.window15))},onClick={menu=false;window(h)}) }
                }
            }
            if(compact) TextButton({viewport=ChartViewport();picked=null}) { Text(stringResource(R.string.ux_reset_zoom)) }
            if(fullscreen!=null) IconButton(fullscreen) {
                Icon(Icons.Outlined.OpenInFull,stringResource(R.string.ux_metric_chart))
            }
        }
        if(leadValue!=null) Text(leadValue,style=MetricNumber)
        if(expanded && !compact) TextButton({viewport=ChartViewport();picked=null}) { Text(stringResource(R.string.ux_reset_zoom)) }
        if(a.count==0) Text(stringResource(R.string.no_data),color=Muted)
        else {
            Row {
                Column(Modifier.height(height),verticalArrangement=Arrangement.SpaceBetween) {
                    Text(units.format(a.ceiling),style=MaterialTheme.typography.labelSmall,color=Muted)
                    if(a.metric!=Metric.AVAILABILITY) {
                        val mid=units.format(a.ceiling/2)
                        if(mid!=units.format(0.0) && mid!=units.format(a.ceiling)) Text(mid,style=MaterialTheme.typography.labelSmall,color=Muted)
                    }
                    Text(units.format(0.0),style=MaterialTheme.typography.labelSmall,color=Muted)
                }
                Spacer(Modifier.width(6.dp))
                val gesture=if(expanded) Modifier.pointerInput(a) {
                    detectTapGestures { tap ->
                        picked=a.nearest(viewport.at(tap.x/size.width.coerceAtLeast(1)))
                    }
                }.pointerInput(a) {
                    detectTransformGestures { centroid,pan,zoom,_ ->
                        val width=size.width.coerceAtLeast(1)
                        viewport=viewport.transform(centroid.x/width,pan.x/width,zoom)
                    }
                } else if(!details) Modifier else Modifier.pointerInput(a) {
                    awaitEachGesture {
                        val down=awaitFirstDown()
                        fun choose(x:Float) { picked=a.nearest(x.toDouble()/size.width.coerceAtLeast(1)) }
                        var horizontal=false
                        do {
                            val point=awaitPointerEvent().changes.first()
                            val dx=kotlin.math.abs(point.position.x-down.position.x)
                            val dy=kotlin.math.abs(point.position.y-down.position.y)
                            if(!horizontal && (point.isConsumed || (dy>viewConfiguration.touchSlop && dy>=dx))) break
                            if(dx>viewConfiguration.touchSlop) horizontal=true
                            if(horizontal || !point.pressed) {
                                choose(point.position.x)
                                point.consume()
                            }
                        } while(point.pressed)
                    }
                }
                Canvas(Modifier.weight(1f).height(height).then(gesture).semantics {
                    contentDescription=title
                    stateDescription=picked?.let { clock.format(Date(it.time))+" "+units.format(it.value) } ?: units.format(a.latest?.value)
                    if(details) customActions=listOf(-1 to previous,1 to next).map { (step,name) ->
                        CustomAccessibilityAction(name) {
                            val candidate=a.adjacent(picked,step)
                            val changed=candidate!=picked
                            picked=candidate
                            if(expanded && candidate!=null) viewport=viewport.show(a.fraction(candidate.time))
                            changed
                        }
                    }
                }) {
                    for(i in 0..4) drawLine(grid,Offset(0f,size.height*i/4),Offset(size.width,size.height*i/4))
                    fun x(p:Measurement)=(viewport.position(a.fraction(p.time))*size.width).toFloat()
                    fun y(p:Measurement)=((1-p.value!!/a.ceiling)*size.height).toFloat().coerceIn(1f,size.height-1f)
                    clipRect { a.segments.forEach { run ->
                        val first=run.first()
                        if(run.size==1) drawCircle(plotColor,3.dp.toPx(),Offset(x(first),y(first)))
                        else {
                            val line=Path().apply {
                                moveTo(x(first),y(first))
                                run.zipWithNext().forEach { (prev,p) ->
                                    if(a.metric==Metric.AVAILABILITY) lineTo(x(p),y(prev))
                                    lineTo(x(p),y(p))
                                }
                            }
                            if(a.metric!=Metric.AVAILABILITY) {
                                val fill=Path().apply { addPath(line);lineTo(x(run.last()),size.height);lineTo(x(first),size.height);close() }
                                drawPath(fill,Brush.verticalGradient(listOf(plotColor.copy(alpha=if(plotColor==Violet) .36f else .15f),plotColor.copy(alpha=.02f))))
                            }
                            drawPath(line,plotColor,style=Stroke((if(plotColor==Violet) 2f else 1.5f).dp.toPx(),join=StrokeJoin.Round))
                        }
                    }
                    picked?.let { drawLine(if(plotColor==Violet) Lilac else plotColor,Offset(x(it),0f),Offset(x(it),size.height),2.dp.toPx()) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Text(clock.format(Date(a.start+(viewport.at(0f)*a.duration).toLong())),style=MaterialTheme.typography.labelSmall,color=Muted)
                Text(clock.format(Date(a.start+(viewport.at(1f)*a.duration).toLong())),style=MaterialTheme.typography.labelSmall,color=Muted)
            }
            picked?.let { Text(stringResource(R.string.selected_point,clock.format(Date(it.time)),units.format(it.value)),color=Accent) }
        }
    }
}
