package dev.pulse.app

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal enum class Screen(val label: Int) {
    Dashboard(R.string.dashboard), Servers(R.string.servers), Incidents(R.string.incidents), AI(R.string.ai);
    companion object { val initial = Dashboard }
}

internal enum class DemoState(val label: Int) {
    Ready(R.string.ready), Loading(R.string.loading), Error(R.string.error), Empty(R.string.empty),
    Offline(R.string.offline), Unknown(R.string.unknown)
}

internal data class PulseState(
    val dark: Boolean? = null, val hour: Boolean = false, val scenario: DemoState = DemoState.Loading,
    val nodes: List<Node> = emptyList(), val histories: Map<String, List<Float?>> = emptyMap(),
    val query: String = "", val filter: ServerStatus? = null
) {
    val visibleNodes get() = nodes.filter {
        it.name.contains(query.trim(), ignoreCase = true) && (filter == null || it.status == filter)
    }
}

internal class PulseViewModel(private val repository: ServerRepository, initialDark: Boolean? = null,
                              private val saveTheme: (Boolean) -> Unit = {}) : ViewModel() {
    private val mutable = MutableStateFlow(PulseState(dark = initialDark))
    val state = mutable.asStateFlow()
    init { retry() }

    fun theme(dark: Boolean) {
        saveTheme(dark)
        mutable.update { it.copy(dark = dark) }
    }

    fun retry() {
        scenario(DemoState.Loading)
        try {
            val nodes = repository.servers()
            mutable.update { current -> current.copy(
                nodes = nodes, scenario = if (nodes.isEmpty()) DemoState.Empty else DemoState.Ready,
                histories = nodes.associate { it.name to repository.history(it, current.hour) }
            ) }
        } catch (_: java.io.IOException) {
            scenario(DemoState.Offline)
        } catch (_: IllegalStateException) {
            scenario(DemoState.Error)
        }
    }

    fun window(hour: Boolean) = mutable.update { current -> current.copy(
        hour = hour, histories = current.nodes.associate { it.name to repository.history(it, hour) }
    ) }
    fun scenario(value: DemoState) {
        if (value == DemoState.Ready) retry()
        else mutable.update { it.copy(scenario = value, nodes = emptyList(), histories = emptyMap()) }
    }
    fun search(query: String) = mutable.update { it.copy(query = query) }
    fun filter(status: ServerStatus?) = mutable.update { it.copy(filter = status) }
    fun register(id: String): Boolean {
        if (!repository.register(id.trim())) return false
        mutable.update { it.copy(query = id.trim(), filter = null) }
        retry()
        return true
    }
}
