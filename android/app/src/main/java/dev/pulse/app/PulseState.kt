package dev.pulse.app

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.sin

internal enum class Screen(val label: Int) {
    Dashboard(R.string.dashboard), Servers(R.string.servers), Incidents(R.string.incidents), AI(R.string.ai);
    companion object { val initial = Dashboard }
}

internal enum class DemoState(val label: Int) {
    Ready(R.string.ready), Loading(R.string.loading), Error(R.string.error), Empty(R.string.empty),
    Offline(R.string.offline), Unknown(R.string.unknown)
}

internal data class Node(val name: String, val online: Boolean, val cpu: Int?, val ram: Int?, val disk: Int?)

// Isolated presentation fixtures. There is no production telemetry source in P04.
internal object DemoSnapshot {
    val nodes = listOf(Node("edge-01", true, 37, 54, 61), Node("worker-02", true, 26, 46, 58),
        Node("worker-03", false, null, null, null))
    fun history(node: Node, hour: Boolean): List<Float?> {
        val end = node.cpu ?: return emptyList()
        val count = if (hour) 121 else 31
        return (0 until count).map { i ->
            val t = (i - count + 1).toDouble()
            if (hour && i in 39..42) null else (end + 8*sin(t*.24) + 3*sin(t*.91)).toFloat()
        }
    }
}

internal data class PulseState(val dark: Boolean? = null, val hour: Boolean = false,
                               val scenario: DemoState = DemoState.Ready)

internal class PulseViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("appearance", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(PulseState(dark = if (prefs.contains("dark")) prefs.getBoolean("dark", false) else null))
    val state = mutable.asStateFlow()
    fun theme(dark: Boolean) {
        prefs.edit().putBoolean("dark", dark).apply()
        mutable.update { it.copy(dark = dark) }
    }
    fun window(hour: Boolean) = mutable.update { it.copy(hour = hour) }
    fun scenario(value: DemoState) = mutable.update { it.copy(scenario = value) }
}
