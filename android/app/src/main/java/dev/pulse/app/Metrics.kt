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
