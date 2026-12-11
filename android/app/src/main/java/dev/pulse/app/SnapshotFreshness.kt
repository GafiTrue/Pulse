package dev.pulse.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import java.text.DateFormat
import java.util.Date

internal fun formatTimestamp(value:Long):String=DateFormat.getDateTimeInstance().format(Date(value))

@Composable internal fun SnapshotFreshness(updated:Long?,stale:Boolean,hour:Boolean?=null,compactTime:Boolean=false,showTime:Boolean=true) {
    val freshness=stringResource(when {
        updated==null -> R.string.ux_not_synced
        stale -> R.string.stale
        else -> R.string.ux_fresh
    })
    val label=hour?.let { stringResource(if(it) R.string.window60 else R.string.window15)+" · " }.orEmpty()
    Text(label+freshness,style=MaterialTheme.typography.labelSmall,color=if(stale) Muted else Accent)
    if (updated != null && showTime) {
        val time = if (compactTime && !stale &&
            java.time.Instant.ofEpochMilli(updated).atZone(java.time.ZoneId.systemDefault()).toLocalDate() == java.time.LocalDate.now()) {
            java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(updated))
        } else formatTimestamp(updated)
        Text(stringResource(R.string.updated, time), style = MaterialTheme.typography.labelSmall, color = Muted)
    }
}
