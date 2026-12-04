package dev.pulse.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal val DashboardShape = RoundedCornerShape(12.dp)

@Composable internal fun DashboardCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = DashboardShape,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surface)
            .border(1.dp, Edge, shape).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
        content = content,
    )
}

@Composable internal fun DashboardTop(
    refresh: () -> Unit,
    customize: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            stringResource(R.string.dashboard),
            Modifier.semantics { heading() },
            style = DashboardHeading,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(customize, modifier = Modifier.weight(1f, fill = false), contentPadding = PaddingValues(horizontal = 4.dp)) {
                Icon(Icons.Outlined.Tune, null, Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.ux_customize))
            }
            Spacer(Modifier.weight(1f))
            TextButton({
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                refresh()
            }, contentPadding = PaddingValues(horizontal = 4.dp)) {
                Icon(Icons.Outlined.Refresh, null, Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.refresh))
            }
        }
    }
}

@Composable internal fun DashboardCritical(incidents: IncidentState, open: () -> Unit) {
    val count = incidents.rows.count { it.status == "active" && it.severity == "critical" }
    if (!incidents.synced || count == 0) return
    DashboardCard(Modifier.clickable(onClick = open)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Icon(
                Icons.Outlined.ReportProblem, null,
                Modifier.size(30.dp).background(Red.copy(alpha = .10f), CircleShape).padding(6.dp), tint = Red,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.ux_critical_incidents), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(if (incidents.complete) R.string.ux_complete_history else R.string.ux_partial_history),
                    style = MaterialTheme.typography.bodySmall, color = Muted,
                )
                SnapshotFreshness(incidents.updated.takeIf { it > 0 }, incidents.stale)
            }
            Text(count.toString(), style = MetricNumber, color = Red)
            Icon(Icons.Outlined.ChevronRight, null, Modifier.size(18.dp), tint = Muted)
        }
    }
}
