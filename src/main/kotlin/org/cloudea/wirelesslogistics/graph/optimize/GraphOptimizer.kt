package org.cloudea.wirelesslogistics.graph.optimize

import net.minecraft.core.BlockPos
import org.cloudea.wirelesslogistics.config.ServerConfig
import org.cloudea.wirelesslogistics.graph.Graph
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.node.fluids.ExtractFluidNode
import org.cloudea.wirelesslogistics.graph.node.fluids.InsertFluidNode
import org.cloudea.wirelesslogistics.graph.node.items.ExtractNode
import org.cloudea.wirelesslogistics.graph.node.items.FilterNode
import org.cloudea.wirelesslogistics.graph.node.items.InsertNode
import org.cloudea.wirelesslogistics.graph.node.power.ExtractPowerNode
import org.cloudea.wirelesslogistics.graph.node.power.InsertPowerNode
import org.cloudea.wirelesslogistics.graph.node.utilities.TickNode
import org.cloudea.wirelesslogistics.graph.node.world.BlockNode
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.Pin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import kotlin.math.abs

/**
 * Looks at a graph for what can be done with less work or fewer nodes, the "analyse" dialog of the editor. Every
 * [Suggestion] is applied by the player, never on its own; [Suggestion.changesTiming] marks those that move items at
 * other moments or in another order (the amount moved stays the same).
 */
object GraphOptimizer {
    enum class Kind(val key: String) {
        /** Fewer, bigger transfers: the same items a second, in stacks **/
        BATCH("batch"),
        /** Several chains from different blocks into the same target: one chain **/
        MERGE_CHAINS("merge_chains"),
        /** Several Block Links on the same block and side **/
        DUPLICATE_BLOCKS("duplicate_blocks"),
        /** Several Tick nodes with the same settings **/
        DUPLICATE_TICKS("duplicate_ticks"),
        /** Nodes that do nothing **/
        UNUSED("unused"),
        /** A Tick faster than the server allows: it runs at the server's minimum anyway **/
        BELOW_MINIMUM("below_minimum"),
        /** Logic asked many times a second **/
        POLLING("polling"),
    }

    /**
     * One improvement: [nodes] are what it is about (shown in the editor), [args] fill its text, [apply] makes the
     * change on a graph (the editor's, or a copy for the estimate) and does nothing where the graph changed since.
     */
    class Suggestion(
        val kind: Kind,
        val nodes: List<Int>,
        val args: List<String>,
        val changesTiming: Boolean,
        val apply: (Graph) -> Unit,
    )

    /** Work a second: events handled and block accesses (one per linked block of a transfer) **/
    data class Load(val events: Double, val accesses: Double)

    /** Most a batch waits: a second, so nothing looks stuck **/
    private const val MAX_BATCH_TICKS = 20

    /** A stack: what a batch of items aims at **/
    private const val STACK = 64

    /** Logic asked more often than this (in ticks) is polling **/
    private const val POLLING_TICKS = 10

    fun analyse(graph: Graph): List<Suggestion> {
        val found = ArrayList<Suggestion>()
        found += duplicateBlocks(graph)
        found += duplicateTicks(graph)
        found += unused(graph)
        found += belowMinimum(graph)
        found += mergeChains(graph)
        found += batches(graph)
        found += polling(graph)
        return found
    }

    // ---- what the rules share ----

    private fun Graph.targets(pin: Pin): List<Pin> = pin.links.values.mapNotNull(::findByPin)

    private fun Graph.eventTargets(node: Node): List<Node> =
        node.outputs.filterIsInstance<EventPin<*>>().flatMap { targets(it) }.map { it.parent }

    /** The pin is a fixed value: nothing is linked into it **/
    private fun VarPin.constant(): Boolean = !isLinked()

    private fun VarPin.int(): Int = (value as? Number)?.toInt() ?: 0

    /** How often a Tick fires, in ticks, as the server runs it **/
    private fun TickNode.interval(): Int = maxOf(ServerConfig.minTickInterval, abs(Rate.int()), 1)

    /** A Tick nothing can change: fixed rate, fixed enabled, no redstone pulse **/
    private fun TickNode.fixed(): Boolean =
        Rate.constant() && Enabled.constant() && Redstone.constant() && Redstone.choice != TickNode.PULSE

    private fun isTransfer(node: Node) = node is ExtractNode || node is InsertNode || node is ExtractFluidNode ||
        node is InsertFluidNode || node is ExtractPowerNode || node is InsertPowerNode

    /** The amount a transfer node moves per event, its rate pin **/
    private fun rateOf(node: Node): VarPin? = when (node) {
        is ExtractNode -> node.ItemsPerTick
        is InsertNode -> node.ItemsPerTick
        is ExtractFluidNode -> node.Rate
        is InsertFluidNode -> node.Rate
        is ExtractPowerNode -> node.EnergyPerTick
        is InsertPowerNode -> node.EnergyPerTick
        else -> null
    }

    /** The most a transfer node may move per event: the server limit, and what its buffer holds **/
    private fun maxRate(node: Node): Int = when (node) {
        is ExtractNode, is InsertNode -> ServerConfig.maxItemsPerOperation
        is ExtractFluidNode, is InsertFluidNode -> minOf(ServerConfig.maxFluidPerOperation, InsertFluidNode.TANK_CAPACITY)
        else -> minOf(ServerConfig.maxEnergyPerOperation, 100_000)
    }

    /** The pins of a transfer node that link it to blocks **/
    private fun blockPins(node: Node): List<Pin> = when (node) {
        is ExtractNode -> listOf(node.InputBlock)
        is InsertNode -> listOf(node.OutputBlock)
        is ExtractFluidNode -> listOf(node.InputBlock)
        is InsertFluidNode -> listOf(node.OutputBlock)
        is ExtractPowerNode -> listOf(node.Input)
        is InsertPowerNode -> listOf(node.OutputBlock)
        else -> emptyList()
    }

    /** Every link of the output [from] moves to the output [to] (same kind of pin) **/
    private fun Graph.moveLinks(from: Pin, to: Pin) {
        for ((linkId, other) in from.links.toList()) {
            val input = findByPin(other) ?: continue
            unlink(linkId)
            if (to.links.values.none { it == input.id }) link(input, to)
        }
    }

    /** The node with [id] when it is still a [T] **/
    private inline fun <reified T : Node> Graph.node(id: Int): T? = findByNodeId(id) as? T

    // ---- duplicates ----

    /** Block Links on the same block and side: one is enough, the others' links move to it **/
    private fun duplicateBlocks(graph: Graph): List<Suggestion> = graph.nodes.filterIsInstance<BlockNode>()
        .filter { it.Position.constant() && it.Face.constant() && it.Position.value is BlockPos }
        .groupBy { it.Position.value to it.Face.value }
        .values.filter { it.size > 1 }
        .map { same ->
            val ids = same.map { it.id }
            val pos = same.first().Position.value as BlockPos
            Suggestion(Kind.DUPLICATE_BLOCKS, ids, listOf("${same.size}", "${pos.x} ${pos.y} ${pos.z}"), false) { g ->
                val kept = g.node<BlockNode>(ids.first()) ?: return@Suggestion
                for (id in ids.drop(1)) {
                    val other = g.node<BlockNode>(id) ?: continue
                    g.moveLinks(other.Link, kept.Link)
                    g.removeNode(id)
                }
            }
        }

    /** Ticks with the same fixed settings: one fires everything the others fired **/
    private fun duplicateTicks(graph: Graph): List<Suggestion> = graph.nodes.filterIsInstance<TickNode>()
        .filter { it.fixed() && it.OnTick.isLinked() }
        .groupBy { Triple(it.interval(), it.Enabled.value, it.Redstone.choice) }
        .values.filter { it.size > 1 }
        .map { same ->
            val ids = same.map { it.id }
            Suggestion(Kind.DUPLICATE_TICKS, ids, listOf("${same.size}", "${same.first().interval()}"), false) { g ->
                val kept = g.node<TickNode>(ids.first()) ?: return@Suggestion
                for (id in ids.drop(1)) {
                    val other = g.node<TickNode>(id) ?: continue
                    g.moveLinks(other.OnTick, kept.OnTick)
                    g.removeNode(id)
                }
            }
        }

    // ---- nodes that do nothing ----

    /**
     * Nodes without effect: no link at all, a Tick that fires nothing, a Block Link that leads nowhere, a transfer
     * without its buffer (Extract without anything to fill, Insert without anything to empty).
     */
    private fun unused(graph: Graph): List<Suggestion> {
        val idle = graph.nodes.filter { node ->
            when {
                node.inputs.none { it.isLinked() } && node.outputs.none { it.isLinked() } -> true
                node is TickNode -> !node.OnTick.isLinked()
                node is BlockNode -> !node.Link.isLinked()
                node is ExtractNode -> !node.Inventory.isLinked()
                node is InsertNode -> !node.Inventory.isLinked()
                node is ExtractFluidNode -> !node.Output.isLinked()
                node is InsertFluidNode -> !node.Tank.isLinked()
                node is ExtractPowerNode -> !node.Output.isLinked()
                node is InsertPowerNode -> !node.Input.isLinked()
                else -> false
            }
        }.map { it.id }
        if (idle.isEmpty()) return emptyList()
        return listOf(Suggestion(Kind.UNUSED, idle, listOf("${idle.size}"), false) { g ->
            idle.filter { g.findByNodeId(it) != null }.forEach(g::removeNode)
        })
    }

    /** A Tick faster than the server's minimum: the server runs it at the minimum, the graph should say so **/
    private fun belowMinimum(graph: Graph): List<Suggestion> {
        val min = ServerConfig.minTickInterval
        val fast = graph.nodes.filterIsInstance<TickNode>().filter { it.Rate.constant() && abs(it.Rate.int()) < min }
        if (fast.isEmpty()) return emptyList()
        val ids = fast.map { it.id }
        return listOf(Suggestion(Kind.BELOW_MINIMUM, ids, listOf("${fast.size}", "$min"), false) { g ->
            ids.mapNotNull { g.node<TickNode>(it) }.forEach { it.Rate.value = min }
        })
    }

    // ---- fewer, bigger transfers ----

    /**
     * Everything a Tick sets off, when that is nothing but transfers (and the Filters they ask): null when it also
     * reaches other nodes, or when one of them gets events from elsewhere too.
     */
    private fun transfersOf(graph: Graph, tick: TickNode): List<Node>? {
        val seen = LinkedHashSet<Node>()
        val queue = ArrayDeque(graph.eventTargets(tick))
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (!seen.add(node)) continue
            if (!isTransfer(node) && node !is FilterNode) return null
            queue += graph.eventTargets(node)
        }
        val inside = seen + tick
        // no events from outside into the chain, its rates are its own
        for (node in seen) for (pin in node.inputs.filterIsInstance<EventPin<*>>()) {
            if (graph.targets(pin).any { it.parent !in inside }) return null
        }
        return seen.toList()
    }

    /**
     * A Tick that fires often moving little each time: the same amount moves in fewer, bigger transfers when it
     * fires k times less often and every rate is k times higher. Items aim at a stack an operation, and nothing
     * waits longer than a second.
     */
    private fun batches(graph: Graph): List<Suggestion> = graph.nodes.filterIsInstance<TickNode>().mapNotNull { tick ->
        if (!tick.fixed() || !tick.OnTick.isLinked()) return@mapNotNull null
        val chain = transfersOf(graph, tick) ?: return@mapNotNull null
        val transfers = chain.filter(::isTransfer)
        if (transfers.isEmpty() || transfers.any { rateOf(it)?.constant() != true }) return@mapNotNull null
        val interval = tick.interval()
        var k = MAX_BATCH_TICKS / interval
        val itemRate = transfers.filterIsInstance<ExtractNode>().maxOfOrNull { abs(rateOf(it)!!.int()) }
        if (itemRate != null) k = minOf(k, STACK / maxOf(itemRate, 1))
        for (node in transfers) k = minOf(k, maxRate(node) / maxOf(abs(rateOf(node)!!.int()), 1))
        if (k < 2) return@mapNotNull null
        val ids = listOf(tick.id) + transfers.map { it.id }
        val before = 20.0 / interval
        Suggestion(Kind.BATCH, ids, listOf("$interval", "${interval * k}", "%.1f".format(before), "%.1f".format(before / k), "$k"), true) { g ->
            val t = g.node<TickNode>(ids.first()) ?: return@Suggestion
            t.Rate.value = interval * k
            for (id in ids.drop(1)) {
                val pin = g.findByNodeId(id)?.let(::rateOf) ?: continue
                pin.value = pin.int() * k
            }
        }
    }

    // ---- several chains into one ----

    /**
     * Item chains event → Extract → Insert that only differ by the block they take from: one Extract takes from all
     * these blocks, one Insert (with the rates added up) delivers. Same work for the blocks, far fewer events.
     */
    private fun mergeChains(graph: Graph): List<Suggestion> {
        class Chain(val source: Pin, val extract: ExtractNode, val insert: InsertNode)

        fun simple(extract: ExtractNode): Chain? {
            val sources = graph.targets(extract.DoAction)
            if (sources.size != 1 || extract.Filter.isLinked() || !extract.ItemsPerTick.constant()) return null
            val buffers = graph.targets(extract.Inventory)
            val passes = graph.targets(extract.PassEvent)
            val insert = buffers.singleOrNull()?.parent as? InsertNode ?: return null
            if (passes.size != 1 || passes.single() != insert.DoAction) return null
            if (graph.targets(insert.DoAction).size != 1 || graph.targets(insert.Inventory).size != 1) return null
            if (insert.PassEvent.isLinked() || !insert.ItemsPerTick.constant() || !insert.Limit.constant()) return null
            if (!insert.OutputBlock.isLinked() || !extract.InputBlock.isLinked()) return null
            return Chain(sources.single(), extract, insert)
        }

        fun sourceKey(pin: Pin): Any {
            val tick = pin.parent as? TickNode
            return if (tick != null && tick.fixed() && pin === tick.OnTick) Triple(tick.interval(), tick.Enabled.value, tick.Redstone.choice) else pin.id
        }

        fun targetKey(insert: InsertNode): Set<Any> = graph.targets(insert.OutputBlock).map { pin ->
            val block = pin.parent as? BlockNode
            if (block != null && block.Position.constant() && block.Face.constant()) block.Position.value to block.Face.value else pin.id
        }.toSet()

        return graph.nodes.filterIsInstance<ExtractNode>().mapNotNull(::simple)
            .groupBy { listOf(sourceKey(it.source), it.extract.ItemsPerTick.int(), it.insert.Limit.int(), targetKey(it.insert)) }
            .values.filter { it.size > 1 }
            .map { chains ->
                val ids = chains.flatMap { listOf(it.extract.id, it.insert.id) }
                val sources = chains.map { it.source.parent.id }.distinct()
                Suggestion(Kind.MERGE_CHAINS, ids + sources, listOf("${chains.size}"), true) { g ->
                    val extract = g.node<ExtractNode>(ids[0]) ?: return@Suggestion
                    val insert = g.node<InsertNode>(ids[1]) ?: return@Suggestion
                    var rate = insert.ItemsPerTick.int()
                    for (i in 1 until ids.size / 2) {
                        val e = g.node<ExtractNode>(ids[i * 2]) ?: continue
                        val n = g.node<InsertNode>(ids[i * 2 + 1]) ?: continue
                        rate += n.ItemsPerTick.int()
                        // the other chain's blocks go to the kept Extract
                        for (block in g.targets(e.InputBlock)) {
                            if (extract.InputBlock.links.values.none { it == block.id }) g.link(extract.InputBlock, block)
                        }
                        g.removeNode(e.id)
                        g.removeNode(n.id)
                    }
                    insert.ItemsPerTick.value = minOf(rate, ServerConfig.maxItemsPerOperation)
                    // a source that fires nothing any more goes too
                    for (id in sources) {
                        val tick = g.node<TickNode>(id) ?: continue
                        if (!tick.OnTick.isLinked()) g.removeNode(id)
                    }
                }
            }
    }

    // ---- logic asked too often ----

    /** A Tick that runs logic only (no transfers) many times a second: twice a second is usually enough **/
    private fun polling(graph: Graph): List<Suggestion> = graph.nodes.filterIsInstance<TickNode>().mapNotNull { tick ->
        if (!tick.fixed() || !tick.OnTick.isLinked() || tick.interval() >= POLLING_TICKS) return@mapNotNull null
        val seen = HashSet<Node>()
        val queue = ArrayDeque(graph.eventTargets(tick))
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (!seen.add(node)) continue
            if (isTransfer(node)) return@mapNotNull null
            queue += graph.eventTargets(node)
        }
        val id = tick.id
        Suggestion(Kind.POLLING, listOf(id), listOf("${tick.interval()}", "$POLLING_TICKS"), true) { g ->
            g.node<TickNode>(id)?.Rate?.value = POLLING_TICKS
        }
    }

    // ---- the estimate ----

    /**
     * Events and block accesses a second if every Tick fires as set (a Compare that stops a chain is counted as if
     * it passed: an upper bound, the same for before and after).
     */
    fun load(graph: Graph): Load {
        var events = 0.0
        var accesses = 0.0
        for (tick in graph.nodes.filterIsInstance<TickNode>()) {
            if (tick.Redstone.choice == TickNode.PULSE && tick.Redstone.constant()) continue
            val perSecond = 20.0 / tick.interval()
            val seen = HashSet<Int>()
            fun visit(node: Node, depth: Int) {
                if (depth > ServerConfig.maxEventDepth) return
                for (target in graph.eventTargets(node)) {
                    events += perSecond
                    accesses += perSecond * blockPins(target).sumOf { it.links.size }
                    // a node reached twice in the same chain is counted, a loop is not followed again
                    if (seen.add(target.id)) visit(target, depth + 1)
                }
            }
            visit(tick, 0)
        }
        return Load(events, accesses)
    }
}
