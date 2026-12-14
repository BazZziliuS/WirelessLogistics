package org.cloudea.wirelesslogistics.graph.status

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerLevel
import org.cloudea.wirelesslogistics.access.OwnerPermissions
import org.cloudea.wirelesslogistics.config.ServerConfig
import org.cloudea.wirelesslogistics.graph.Graph
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.node.world.BlockNode
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.Pin
import org.cloudea.wirelesslogistics.graph.pin.StorePin

/** Why a node does nothing. [error]s stop it for sure, the others are likely mistakes **/
enum class Problem(val key: String, val error: Boolean) {
    NEVER_RUNS("never_runs", false),
    NO_BLOCK("no_block", true),
    BLOCK_GONE("block_gone", true),
    NOT_LOADED("not_loaded", true),
    TOO_FAR("too_far", true),
    NOT_ALLOWED("not_allowed", true),
    DISABLED("disabled", true);

    companion object {
        fun of(ordinal: Int): Problem? = entries.getOrNull(ordinal)
    }
}

/** Finds what keeps the nodes of a graph from working, on the server (it knows chunks and permissions) **/
object GraphProblems {
    fun of(graph: Graph): Map<Int, List<Problem>> {
        val result = HashMap<Int, List<Problem>>()
        for (node in graph.nodes) {
            val problems = of(graph, node)
            if (problems.isNotEmpty()) result[node.id] = problems
        }
        return result
    }

    fun of(graph: Graph, node: Node): List<Problem> {
        val problems = ArrayList<Problem>(1)
        if (!ServerConfig.isEnabled(node)) problems += Problem.DISABLED
        // a node with an event input runs only when an event comes in
        val events = node.inputs.filterIsInstance<EventPin<*>>()
        if (events.isNotEmpty() && events.none(Pin::isLinked)) problems += Problem.NEVER_RUNS
        if (node.inputs.any { it is StorePin && it.name == "block in" && !it.isLinked() }) problems += Problem.NO_BLOCK
        if (node is BlockNode && !node.Position.isLinked()) blockProblem(graph, node)?.let(problems::add)
        return problems
    }

    private fun blockProblem(graph: Graph, node: BlockNode): Problem? {
        val pos = node.Position.value as? BlockPos ?: return null
        val tile = graph.tile
        val level = tile.level ?: return null
        val range = ServerConfig.maxLinkDistance
        if (range > 0 && tile.blockPos.distSqr(pos) > range.toDouble() * range) return Problem.TOO_FAR
        if (!level.isLoaded(pos)) return Problem.NOT_LOADED
        val face = node.Face.value as? Direction
        if (level is ServerLevel && !OwnerPermissions.allowed(level, tile.owner, pos, face)) return Problem.NOT_ALLOWED
        if (level.getBlockState(pos).isAir) return Problem.BLOCK_GONE
        return null
    }
}
