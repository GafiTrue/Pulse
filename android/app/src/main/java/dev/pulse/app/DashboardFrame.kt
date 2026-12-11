package dev.pulse.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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

@Composable internal fun DashboardActions(refresh: () -> Unit, customize: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    IconButton(customize) {
        Icon(Icons.Outlined.Tune, stringResource(R.string.ux_customize), Modifier.size(21.dp), tint = Ink)
    }
    IconButton({
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        refresh()
    }) {
        Icon(Icons.Outlined.Refresh, stringResource(R.string.refresh), Modifier.size(21.dp), tint = Accent)
    }
}

internal enum class InfrastructureHealth(val label: Int) {
    Healthy(R.string.dashboard_health_ok), Degraded(R.string.dashboard_health_degraded),
    Unavailable(R.string.dashboard_unavailable), Unknown(R.string.dashboard_health_unknown),
    Stale(R.string.stale);
}

internal fun infrastructureHealth(up: Int, down: Int, unknown: Int, active: Int?, complete: Boolean, stale: Boolean) = when {
    stale -> InfrastructureHealth.Stale
    down > 0 && up == 0 && unknown == 0 -> InfrastructureHealth.Unavailable
    down > 0 || (active ?: 0) > 0 -> InfrastructureHealth.Degraded
    up == 0 || unknown > 0 || active == null || !complete -> InfrastructureHealth.Unknown
    else -> InfrastructureHealth.Healthy
}

@Composable internal fun PulseHealthSummary(state: PulseState, incidents: IncidentState, title: Int, open: () -> Unit) {
    val nodes = state.nodes
    val up = nodes.count { it.status == ServerStatus.UP }
    val down = nodes.count { it.status == ServerStatus.DOWN }
    val active = incidents.rows.count { it.status == "active" }.takeIf { incidents.synced }
    val known = state.snapshot.updated != null
    val health = infrastructureHealth(up, down, nodes.size - up - down, active,
        incidents.complete && !incidents.stale, known && state.stale)
    val color = when (health) {
        InfrastructureHealth.Healthy -> Green
        InfrastructureHealth.Degraded, InfrastructureHealth.Stale -> Warning
        InfrastructureHealth.Unavailable -> Red
        InfrastructureHealth.Unknown -> Muted
    }
    DashboardCard {
        Row(Modifier.fillMaxWidth().clickable(onClick = open), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(title), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            Icon(Icons.Outlined.ChevronRight, null, Modifier.size(18.dp), tint = Muted)
        }
        Text(stringResource(health.label), color = color, style = MaterialTheme.typography.titleMedium)
        if (health==InfrastructureHealth.Stale)
            Text(stringResource(R.string.identity_last_known),style=MaterialTheme.typography.bodySmall,color=Muted)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (known) "$up / ${nodes.size}" else "—", style = MetricNumber.copy(fontSize = 42.sp, lineHeight = 50.sp))
            Text(stringResource(R.string.dashboard_available_servers), color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        CanvasStatus(nodes, known)
        Text(active?.let { stringResource(R.string.inc_active_count, it) } ?: stringResource(R.string.inc_unavailable),
            style = MaterialTheme.typography.bodySmall, color = Muted)
        if (incidents.synced && (!incidents.complete || incidents.stale)) {
            Text(stringResource(if (incidents.stale) R.string.dashboard_incidents_stale else R.string.ux_partial_history),
                style = MaterialTheme.typography.bodySmall, color = Warning)
        }
        HorizontalDivider(color = Edge)
        SyncStatus(state, compact = true)
    }
}

@Composable private fun CanvasStatus(nodes: List<Node>, known: Boolean) {
    val colors = if (known) listOf(
        nodes.count { it.status == ServerStatus.UP } to Green,
        nodes.count { it.status == ServerStatus.DOWN } to Red,
        nodes.count { it.status == ServerStatus.UNKNOWN } to Muted,
    ) else emptyList()
    Row(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(Edge),
        horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        colors.forEach { (count, color) ->
            if (count > 0) Box(Modifier.weight(count.toFloat()).fillMaxHeight().background(color))
        }
    }
}

@Composable internal fun DashboardCritical(incidents: IncidentState, open: () -> Unit) {
    val count = incidents.rows.count { it.status == "active" && it.severity == "critical" }
    if (!incidents.synced || count == 0) return
    val alert = Red
    Row(
        Modifier.fillMaxWidth().clip(DashboardShape).background(alert.copy(alpha = .08f))
            .border(1.dp, alert.copy(alpha = .40f), DashboardShape).clickable(onClick = open).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Icon(Icons.Outlined.ReportProblem, null, Modifier.size(22.dp), tint = alert)
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.ux_critical_incidents), style = MaterialTheme.typography.titleSmall, color = alert)
            Text(stringResource(if (incidents.complete) R.string.ux_complete_history else R.string.ux_partial_history),
                style = MaterialTheme.typography.bodySmall, color = Muted)
            if (incidents.stale) Text(stringResource(R.string.stale), style = MaterialTheme.typography.bodySmall, color = alert)
        }
        Text(count.toString(), style = MaterialTheme.typography.titleLarge, color = alert)
        Icon(Icons.Outlined.ChevronRight, null, Modifier.size(16.dp), tint = alert)
    }
}
