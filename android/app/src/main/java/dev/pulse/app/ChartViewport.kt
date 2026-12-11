package dev.pulse.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import java.text.DateFormat
import java.util.Date

internal data class ChartViewport(val start:Double=0.0,val span:Double=1.0) {
    fun at(x:Float)=start+x*span
    fun position(fraction:Double)=(fraction-start)/span
    fun transform(anchor:Float,pan:Float,zoom:Float):ChartViewport {
        val next=(span/zoom.coerceAtLeast(.01f)).coerceIn(.1,1.0)
        return ChartViewport((at(anchor)-anchor*next-pan*next).coerceIn(0.0,1.0-next),next)
    }
    fun show(fraction:Double):ChartViewport {
        if(fraction in start..(start+span)) return this
        return copy(start=(fraction-span/2).coerceIn(0.0,1.0-span))
    }
}

@Composable internal fun MetricSummary(analysis:MetricAnalysis,stale:Boolean) {
    val locale=LocalConfiguration.current.locales[0]
    val units=Units(analysis.metric,analysis.maximum ?: 0.0,locale)
    val avg=if(analysis.metric==Metric.AVAILABILITY) analysis.mean?.let {
        java.text.NumberFormat.getPercentInstance(locale).format(it)
    } ?: "—" else units.format(analysis.mean)
    Panel {
        val values=listOf(
            R.string.ux_current to units.format(analysis.points.lastOrNull()?.value?.takeUnless { stale }),
            R.string.minimum to units.format(analysis.minimum),
            R.string.average to avg,
            R.string.maximum to units.format(analysis.maximum),
            R.string.last_known to units.format(analysis.latest?.value)
        )
        values.forEach { (label,value) -> Row { Text(stringResource(label),Modifier.weight(1f));Text(value) } }
        Text(stringResource(R.string.coverage,analysis.count,analysis.expected),color=Muted)
        analysis.latest?.let { Text(stringResource(R.string.sample_time,
            DateFormat.getDateTimeInstance().format(Date(it.time))),color=Muted) }
    }
}
