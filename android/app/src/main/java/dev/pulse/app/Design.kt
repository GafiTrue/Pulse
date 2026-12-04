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
internal val CardShape = RoundedCornerShape(14.dp)
internal val CardPadding = 12.dp
internal val TouchTarget = 48.dp
internal val Ink @Composable get() = MaterialTheme.colorScheme.onSurface
internal val Muted @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
internal val Accent @Composable get() = MaterialTheme.colorScheme.primary
internal val Edge @Composable get() = MaterialTheme.colorScheme.outline
internal val Title @Composable get() = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)

@Composable internal fun PulseTheme(dark: Boolean, content: @Composable () -> Unit) {
    val colors = if (dark) darkColorScheme(primary=Lilac, secondary=Violet, surfaceVariant=Color(0xFF2A2E41), background=Color(0xFF10131D),
        surface=Color(0xFF202432), onSurface=Color(0xFFF5F4FC), onSurfaceVariant=Color(0xFFB8BBCD),
        outline=Color(0xFF373C4F)) else lightColorScheme(primary=Color(0xFF6841CF),
        background=Color(0xFFF5F5FC), surface=Color.White, surfaceVariant=Color(0xFFEEEEF8), onSurface=Color(0xFF171827),
        onSurfaceVariant=Color(0xFF53556A), outline=Color(0xFFDAD9E9))
    CompositionLocalProvider(LocalDark provides dark) {
        MaterialTheme(colorScheme=colors, content=content)
    }
}

@Composable internal fun Panel(modifier: Modifier = Modifier, tint: Color = Color.Transparent,
                              content: @Composable ColumnScope.() -> Unit) {
    val surface = MaterialTheme.colorScheme.surface
    Column(modifier.fillMaxWidth().clip(CardShape).background(Brush.linearGradient(listOf(
        tint.copy(alpha=if(tint == Color.Transparent) 0f else .12f).compositeOver(surface), surface)))
        .border(1.dp, if(tint == Color.Transparent) Edge else tint.copy(alpha=.42f), CardShape)
        .padding(CardPadding), content=content)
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
