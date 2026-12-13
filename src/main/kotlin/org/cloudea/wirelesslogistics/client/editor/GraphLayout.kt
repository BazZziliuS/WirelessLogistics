package org.cloudea.wirelesslogistics.client.editor

/**
 * Lays a graph out by its flow: every link goes from left to right. Nodes are put in columns by the longest
 * path that leads to them, the order in each column is chosen so that few links cross, and nodes that only feed
 * others (Block Links, values) stand right before the first node they feed.
 *
 * Works on node ids only, sizes and positions are the editor's business (see GraphEditor.arrangeAll).
 */
object GraphLayout {
    /** One group of linked nodes: its columns from left to right, each from top to bottom **/
    data class Component(val columns: List<List<Int>>)

    /**
     * Groups of linked nodes, the group of the nodes without any link last.
     * [edges] are (from, to) pairs, [orderHint] gives the current vertical position used to break ties.
     */
    fun layout(nodes: Collection<Int>, edges: Collection<Pair<Int, Int>>, orderHint: (Int) -> Float): List<Component> {
        val ids = nodes.toSet()
        val next = HashMap<Int, MutableSet<Int>>()
        val prev = HashMap<Int, MutableSet<Int>>()
        for ((from, to) in edges) {
            if (from == to || from !in ids || to !in ids) continue
            next.getOrPut(from, ::LinkedHashSet) += to
            prev.getOrPut(to, ::LinkedHashSet) += from
        }
        val linked = ids.filter { next[it].orEmpty().isNotEmpty() || prev[it].orEmpty().isNotEmpty() }
        val lonely = ids.filter { it !in linked.toSet() }.sortedBy(orderHint)

        val result = components(linked, next, prev)
            .sortedBy { group -> group.minOf(orderHint) }
            .map { group -> layoutGroup(group, next, prev, orderHint) }
            .toMutableList()
        if (lonely.isNotEmpty()) result += Component(lonely.chunked(LONELY_PER_COLUMN))
        return result
    }

    private fun components(nodes: List<Int>, next: Map<Int, Set<Int>>, prev: Map<Int, Set<Int>>): List<List<Int>> {
        val seen = HashSet<Int>()
        val groups = ArrayList<List<Int>>()
        for (start in nodes) {
            if (!seen.add(start)) continue
            val group = ArrayList<Int>()
            val stack = ArrayDeque(listOf(start))
            while (stack.isNotEmpty()) {
                val node = stack.removeLast()
                group += node
                for (other in next[node].orEmpty() + prev[node].orEmpty()) if (seen.add(other)) stack += other
            }
            groups += group
        }
        return groups
    }

    private fun layoutGroup(group: List<Int>, allNext: Map<Int, Set<Int>>, allPrev: Map<Int, Set<Int>>, orderHint: (Int) -> Float): Component {
        // links that close a loop (an event going back to an earlier node) are left out of the columns
        val next = HashMap<Int, MutableSet<Int>>()
        val prev = HashMap<Int, MutableSet<Int>>()
        val state = HashMap<Int, Int>() // 1 = on the path, 2 = done
        fun visit(node: Int) {
            state[node] = 1
            for (to in allNext[node].orEmpty().sortedBy(orderHint)) {
                when (state[to]) {
                    1 -> continue
                    null -> visit(to)
                }
                next.getOrPut(node, ::LinkedHashSet) += to
                prev.getOrPut(to, ::LinkedHashSet) += node
            }
            state[node] = 2
        }
        val roots = group.filter { allPrev[it].orEmpty().isEmpty() }.sortedBy(orderHint)
        for (node in roots + group.sortedBy(orderHint)) if (state[node] == null) visit(node)

        // longest path from the start
        val layer = HashMap<Int, Int>()
        val waiting = group.associateWithTo(HashMap()) { prev[it].orEmpty().size }
        val ready = ArrayDeque(group.filter { waiting[it] == 0 }.sortedBy(orderHint))
        while (ready.isNotEmpty()) {
            val node = ready.removeFirst()
            val at = prev[node].orEmpty().maxOfOrNull { layer.getValue(it) + 1 } ?: 0
            layer[node] = at
            for (to in next[node].orEmpty()) {
                waiting[to] = waiting.getValue(to) - 1
                if (waiting[to] == 0) ready += to
            }
        }
        // a node that only feeds others stands right before the first node it feeds
        for (node in group) {
            if (prev[node].orEmpty().isNotEmpty()) continue
            val first = next[node].orEmpty().minOfOrNull { layer.getValue(it) } ?: continue
            layer[node] = maxOf(0, first - 1)
        }
        val shift = layer.values.min()
        val columns = MutableList(layer.values.max() - shift + 1) { ArrayList<Int>() }
        for (node in group.sortedBy(orderHint)) columns[layer.getValue(node) - shift] += node

        // fewer crossings: sort every column by the mean place of its neighbours, sweeping both ways
        val place = HashMap<Int, Int>()
        fun remember() = columns.forEach { column -> column.forEachIndexed { index, node -> place[node] = index } }
        remember()
        repeat(SWEEPS) {
            for (c in 1 until columns.size) reorder(columns[c], place) { prev[it].orEmpty() + allPrev[it].orEmpty() }.also { remember() }
            for (c in columns.size - 2 downTo 0) reorder(columns[c], place) { next[it].orEmpty() + allNext[it].orEmpty() }.also { remember() }
        }
        return Component(columns)
    }

    private fun reorder(column: MutableList<Int>, place: Map<Int, Int>, neighbours: (Int) -> Set<Int>) {
        val key = column.withIndex().associate { (index, node) ->
            val around = neighbours(node).mapNotNull { place[it] }
            node to if (around.isEmpty()) index.toDouble() else around.average()
        }
        // stable: nodes without neighbours keep their order among equal keys
        column.sortWith(compareBy<Int> { key.getValue(it) }.thenBy { place.getValue(it) })
    }

    private const val SWEEPS = 4
    private const val LONELY_PER_COLUMN = 6
}
