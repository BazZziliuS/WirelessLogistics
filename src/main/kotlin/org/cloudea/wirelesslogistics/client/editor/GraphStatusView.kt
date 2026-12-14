package org.cloudea.wirelesslogistics.client.editor

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap
import org.cloudea.wirelesslogistics.graph.status.Problem
import org.cloudea.wirelesslogistics.network.packet.GraphStatusPacket
import org.cloudea.wirelesslogistics.util.getPrimitive

/**
 * The last status the server sent for the open editor (see GraphStatusPacket): problems of the nodes and what
 * the graph did in the last second. Old news is dropped: a status older than [STALE_MS] shows nothing.
 */
class GraphStatusView {
    var problems: Map<Int, List<Problem>> = emptyMap()
        private set
    var active = true
        private set
    var throttled = false
        private set
    private val links = Int2IntOpenHashMap()
    private val events = Int2IntOpenHashMap()
    private val moved = Int2LongOpenHashMap()
    private var receivedAt = 0L

    /** For tests: statuses received **/
    internal var received = 0

    /** What the value outputs held on the server at the last status, by pin id **/
    private val values = HashMap<Int, Any>()

    /** The last minute of every node, oldest first: what it moved each second, or its events when it moves nothing **/
    private val history = HashMap<Int, ArrayDeque<Long>>()

    val errors: Int get() = problems.values.count { list -> list.any { it.error } }
    val warnings: Int get() = problems.size - errors

    /** Node ids with problems, errors first, for "go to the next problem" **/
    val problemNodes: List<Int>
        get() = problems.entries.sortedWith(compareBy({ entry -> if (entry.value.any { it.error }) 0 else 1 }, { it.key })).map { it.key }

    fun receive(packet: GraphStatusPacket) {
        val found = HashMap<Int, MutableList<Problem>>()
        for (i in 0 until packet.problems.size / 2) {
            val problem = Problem.of(packet.problems[i * 2 + 1]) ?: continue
            found.getOrPut(packet.problems[i * 2], ::ArrayList) += problem
        }
        problems = found
        active = packet.active
        throttled = packet.throttled
        links.clear()
        events.clear()
        moved.clear()
        for (i in 0 until packet.links.size / 2) links.put(packet.links[i * 2], packet.links[i * 2 + 1])
        for (i in 0 until packet.events.size / 2) events.put(packet.events[i * 2], packet.events[i * 2 + 1])
        for (i in 0 until packet.moved.size / 2) moved.put(packet.moved[i * 2].toInt(), packet.moved[i * 2 + 1])
        values.clear()
        for (key in packet.values.allKeys) {
            if (!key.endsWith("_type")) continue
            val id = key.removeSuffix("_type")
            val value = packet.values.getPrimitive(id) ?: continue
            id.toIntOrNull()?.let { values[it] = value }
        }
        record()
        received++
        receivedAt = System.currentTimeMillis()
    }

    private fun record() {
        val ids = HashSet<Int>(history.keys)
        ids += moved.keys
        ids += events.keys
        // a graph has a few hundred nodes at most, a bigger map is leftovers of deleted nodes
        if (ids.size > MAX_HISTORY_NODES) {
            history.clear()
            ids.retainAll(moved.keys + events.keys)
        }
        for (id in ids) {
            val list = history.getOrPut(id, ::ArrayDeque)
            val amount = moved.get(id)
            list.addLast(if (amount > 0) amount else events.get(id).toLong())
            while (list.size > HISTORY_SECONDS) list.removeFirst()
        }
    }

    /** The value [pinId] (an output) held on the server a moment ago, null when unknown **/
    fun value(pinId: Int): Any? = if (System.currentTimeMillis() - receivedAt < STALE_MS * 2) values[pinId] else null

    /** The last minute of the node, a value a second, oldest first; empty when it never did anything **/
    fun history(nodeId: Int): List<Long> = history[nodeId]?.takeIf { list -> list.any { it > 0 } } ?: emptyList()

    private val fresh: Boolean get() = System.currentTimeMillis() - receivedAt < STALE_MS

    /**
     * How bright a link is drawn, 0 = idle: a link that carried events last second pulses once a second,
     * starting bright when the status arrives and fading.
     */
    fun glow(linkId: Int, fromNode: Int = -1, toNode: Int = -1): Float {
        if (flow(linkId, fromNode, toNode) == 0) return 0f
        val age = (System.currentTimeMillis() - receivedAt) / 1000f
        return (1f - age).coerceIn(0.25f, 1f)
    }

    /** Events that went through the link last second **/
    fun linkEvents(linkId: Int): Int = if (fresh) links.get(linkId) else 0

    /**
     * How busy a link was last second, 0 = idle: the events through an event link, for the other links (items,
     * fluids, energy, blocks) 2 when a node at either end moved something.
     */
    fun flow(linkId: Int, fromNode: Int, toNode: Int): Int {
        if (!fresh) return 0
        val events = links.get(linkId)
        if (events > 0) return events
        return if (moved.get(fromNode) > 0 || moved.get(toNode) > 0) 2 else 0
    }

    /** Events the node received last second **/
    fun events(nodeId: Int): Int = if (fresh) events.get(nodeId) else 0

    /** What the node moved last second, 0 when nothing **/
    fun moved(nodeId: Int): Long = if (fresh) moved.get(nodeId) else 0L

    private companion object {
        const val STALE_MS = 2500L
        const val HISTORY_SECONDS = 60
        const val MAX_HISTORY_NODES = 2048
    }
}
