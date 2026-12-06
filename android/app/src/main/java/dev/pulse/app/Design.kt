package dev.pulse.app

import androidx.compose.foundation.*
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

internal val Violet = Color(0xFF8B5CF6)
internal val Lilac = Color(0xFFA78BFA)
private val LocalDark = compositionLocalOf { true }
internal val Green @Composable get() = if(LocalDark.current) Color(0xFF22C55E) else Color(0xFF15803D)
internal val Red @Composable get() = if(LocalDark.current) Color(0xFFFF525D) else Color(0xFFDC2626)
internal val Warning @Composable get() = if(LocalDark.current) Color(0xFFFBBF24) else Color(0xFFB45309)
internal val Gap = 10.dp
internal val CardShape = RoundedCornerShape(10.dp)
internal val CardPadding = 12.dp
internal val TouchTarget = 48.dp
internal val Ink @Composable get() = MaterialTheme.colorScheme.onSurface
internal val Muted @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
internal val Accent @Composable get() = MaterialTheme.colorScheme.primary
internal val Edge @Composable get() = MaterialTheme.colorScheme.outline
internal val Title @Composable get() = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)

@Composable internal fun PulseTheme(dark: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDark provides dark) {
        PrecisionTheme(dark,content)
    }
}

@Composable internal fun Panel(
    modifier: Modifier = Modifier,
    tint: Color = Color.Transparent,
    content: @Composable ColumnScope.() -> Unit,
) {
    val surface = MaterialTheme.colorScheme.surface
    val subtle = if (tint == Color.Transparent) surface else tint.copy(alpha=.06f).compositeOver(surface)
    Column(modifier.fillMaxWidth().clip(CardShape).background(subtle)
        .border(1.dp, Edge, CardShape).padding(CardPadding),
        verticalArrangement=Arrangement.spacedBy(5.dp),content=content)
}

@Composable internal fun Section(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth().padding(vertical=8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        HorizontalDivider(color=Edge)
        content()
    }
}

@Composable internal fun LoadingPanel() {
    val transition=androidx.compose.animation.core.rememberInfiniteTransition(label="loading")
    val alpha by transition.animateFloat(
        initialValue=.35f,targetValue=.75f,
        animationSpec=androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(750),androidx.compose.animation.core.RepeatMode.Reverse),
        label="skeleton")
    Panel {
        Text(androidx.compose.ui.res.stringResource(R.string.loading),color=Muted)
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf(.55f,.85f).forEach { fraction ->
                Box(Modifier.fillMaxWidth(fraction).height(10.dp).background(Edge.copy(alpha=alpha),CardShape))
            }
        }
    }
}

@Composable internal fun Wave() {
    Canvas(Modifier.size(38.dp)) {
        val path = Path()
        val points = listOf(.02f to .6f,.16f to .48f,.29f to .77f,.48f to .17f,.65f to .64f,.79f to .39f,.95f to .55f)
        points.forEachIndexed { i,(x,y) -> if(i==0) path.moveTo(x*size.width,y*size.height) else path.lineTo(x*size.width,y*size.height) }
        drawPath(path, Brush.linearGradient(listOf(Lilac,Violet)), style=Stroke(3.8.dp.toPx(),cap=StrokeCap.Round,join=StrokeJoin.Round))
    }
}
