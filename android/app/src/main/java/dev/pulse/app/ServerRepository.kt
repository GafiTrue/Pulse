package dev.pulse.app

import kotlin.math.sin

internal enum class ServerStatus(val label: Int) {
    UP(R.string.available), DOWN(R.string.down), UNKNOWN(R.string.unknown)
}

internal data class Node(val name: String, val status: ServerStatus, val cpu: Int? = null,
                         val ram: Int? = null, val disk: Int? = null)

internal interface ServerRepository {
    fun servers(): List<Node>
    fun history(node: Node, hour: Boolean): List<Float?>
    fun register(targetId: String): Boolean
}

// Local fixtures only. Registration lasts for the current ViewModel session.
internal class DemoRepository : ServerRepository {
    private val registered = mutableListOf(
        Node("edge-01", ServerStatus.UP, 37, 54, 61),
        Node("worker-02", ServerStatus.UP, 26, 46, 58),
        Node("worker-03", ServerStatus.DOWN), Node("probe-04", ServerStatus.UNKNOWN)
    )
    override fun servers() = registered.toList()

    override fun register(targetId: String): Boolean {
        if (targetId !in setOf("demo-cache", "demo-db")) return false
        if (registered.none { it.name == targetId }) registered.add(Node(targetId, ServerStatus.UNKNOWN))
        return true
    }

    override fun history(node: Node, hour: Boolean): List<Float?> {
        val end = node.cpu ?: return emptyList()
        val count = if (hour) 121 else 31
        return (0 until count).map { i ->
            val t = (i - count + 1).toDouble()
            if (hour && i in 39..42) null else (end + 8*sin(t*.24) + 3*sin(t*.91)).toFloat()
        }
    }
}
