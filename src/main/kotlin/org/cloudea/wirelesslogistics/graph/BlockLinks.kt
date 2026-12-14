package org.cloudea.wirelesslogistics.graph

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity
import org.cloudea.wirelesslogistics.config.ServerConfig
import org.cloudea.wirelesslogistics.graph.node.world.BlockNode
import org.cloudea.wirelesslogistics.network.packet.PickedBlock
import org.cloudea.wirelesslogistics.registry.ModNodes

/** Block Links for blocks picked in the world (see AddBlockLinksPacket) **/
object BlockLinks {
    /**
     * Adds a Block Link to the graph of [entity] for each of [blocks] it does not link yet (same block and side),
     * never the controller itself, within the node limit. Returns how many were added and whether the limit
     * stopped it.
     */
    fun add(entity: ControllerBlockEntity, blocks: List<PickedBlock>): Pair<Int, Boolean> {
        val level = entity.level ?: return 0 to false
        val graph = entity.graph
        val linked = graph.nodes.filterIsInstance<BlockNode>()
            .mapTo(HashSet()) { (it.Position.value as? BlockPos) to (it.Face.value as? Direction) }
        var added = 0
        for (block in blocks.distinct()) {
            if (block.pos == entity.blockPos || (block.pos to block.face) in linked || !level.isLoaded(block.pos)) continue
            if (graph.nodes.size >= ServerConfig.maxNodes || !ServerConfig.isEnabled(ModNodes.BLOCK_LINK)) return added to true
            val node = BlockNode()
            graph.addNode(node)
            node.finishSelection(block.pos.immutable(), block.face)
            linked += block.pos to block.face
            added++
        }
        return added to false
    }
}
