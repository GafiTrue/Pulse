package dev.pulse.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*

@Composable internal fun Gauges(node: Node) {
    Panel { Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        listOf("CPU" to node.cpu,"RAM" to node.ram,stringResource(R.string.disk) to node.disk).forEach { (label,value) ->
            Column(Modifier.weight(1f)) {
                Text(label, style=MaterialTheme.typography.labelMedium, color=Muted)
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(value?.let { "$it%" } ?: "—", style=Title)
                    Spacer(Modifier.width(4.dp))
                    val fraction by animateFloatAsState((value ?: 0)/100f,label="gauge")
                    val track = Edge
                    Canvas(Modifier.weight(1f).height(26.dp)) {
                        val w = minOf(size.width-6.dp.toPx(),size.height*1.6f).coerceAtLeast(1f)
                        val pos = Offset((size.width-w)/2,size.height*.85f-w/2)
                        val arc = Size(w,w)
                        val stroke = Stroke(4.dp.toPx(),cap=StrokeCap.Round)
                        drawArc(track,180f,180f,false,pos,arc,style=stroke)
                        if(value!=null) drawArc(Violet,180f,180f*fraction,false,pos,arc,style=stroke)
                    }
                }
            }
        }
    } }
}

@Composable internal fun Chart(history: List<Reading>, hour: Boolean, onWindow: (Boolean)->Unit) {
    val samples=history.map { it.cpu?.toFloat() }
    val clock=java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)
    val grid = Edge
    var menu by remember { mutableStateOf(false) }
    Panel {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("▧",color=Accent)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.cpu),Modifier.weight(1f),style=Title)
            Box {
                TextButton(onClick={menu=true}) { Text(stringResource(if(hour) R.string.window60 else R.string.window15)+" ▾") }
                DropdownMenu(menu,{menu=false}) {
                    listOf(false,true).forEach { h -> DropdownMenuItem(text={Text(stringResource(if(h) R.string.window60 else R.string.window15))},onClick={onWindow(h);menu=false}) }
                }
            }
        }
        if(samples.none { it!=null }) Text(stringResource(R.string.no_data),color=Muted)
        else {
            val description = stringResource(R.string.history)+" · "+(samples.filterNotNull().minOrNull()?.toInt())+"–"+(samples.filterNotNull().maxOrNull()?.toInt())+"%"
            Row {
                Column(Modifier.height(94.dp),verticalArrangement=Arrangement.SpaceBetween) {
                    listOf("100%","50%","0%").forEach { Text(it,style=MaterialTheme.typography.labelSmall,color=Muted) }
                }
                Spacer(Modifier.width(6.dp))
                Canvas(Modifier.weight(1f).height(94.dp).semantics { contentDescription=description }) {
                    for(i in 0..4) drawLine(grid,Offset(0f,size.height*i/4),Offset(size.width,size.height*i/4))
                    var segment = mutableListOf<Offset>()
                    fun paint() {
                        if(segment.isEmpty()) return
                        val line=Path().apply { moveTo(segment.first().x,segment.first().y);segment.drop(1).forEach { lineTo(it.x,it.y) } }
                        val fill=Path().apply { addPath(line);lineTo(segment.last().x,size.height);lineTo(segment.first().x,size.height);close() }
                        drawPath(fill,Brush.verticalGradient(listOf(Violet.copy(alpha=.38f),Violet.copy(alpha=.04f))))
                        drawPath(line,Violet,style=Stroke(2.dp.toPx(),join=StrokeJoin.Round))
                        segment.clear()
                    }
                    samples.forEachIndexed { i,v -> if(v==null) paint() else segment.add(Offset(size.width*i/(samples.size-1).coerceAtLeast(1),size.height*(1-v/100))) }
                    paint()
                }
            }
            Row(Modifier.fillMaxWidth().padding(start=32.dp,top=3.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                Text(clock.format(java.util.Date(history.first().time)),style=MaterialTheme.typography.labelSmall,color=Muted)
                Text(clock.format(java.util.Date(history.last().time)),style=MaterialTheme.typography.labelSmall,color=Muted)
            }
        }
    }
}
