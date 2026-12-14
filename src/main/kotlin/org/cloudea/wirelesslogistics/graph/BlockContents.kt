package org.cloudea.wirelesslogistics.graph

import net.minecraft.world.item.ItemStack
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.node.world.BlockNode
import org.cloudea.wirelesslogistics.network.packet.BlockContentsEntry
import org.cloudea.wirelesslogistics.network.packet.BlockContentsPacket

/**
 * What the blocks around a node hold, for the item search of the editor: every Block Link joined to [Node] by
 * links (through any number of nodes, both ways) and the items of its block. Same reach as the nodes themselves:
 * loaded, in range, allowed for the owner.
 */
object BlockContents {
    /** Slots read at most: a few big chests, not a whole drawer wall **/
    private const val MAX_SLOTS = 1024

    fun of(start: Node): List<BlockContentsEntry> {
        val graph = start.graph
        val seen = HashSet<Int>()
        val queue = ArrayDeque<Node>()
        queue += start
        seen += start.id
        val blocks = ArrayList<BlockNode>()
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (node is BlockNode) blocks += node
            for (pin in node.inputs + node.outputs) for (other in pin.links.values) {
                val next = graph.findByPin(other)?.parent ?: continue
                if (seen.add(next.id)) queue += next
            }
        }
        val found = ArrayList<BlockContentsEntry>()
        val positions = HashSet<Any>()
        var slots = 0
        for (block in blocks) {
            val target = block.Link.target ?: continue
            if (!positions.add(target to block.Link.face)) continue
            val handler = block.Link.itemHandler ?: continue
            for (slot in 0 until handler.slots) {
                if (++slots > MAX_SLOTS) return found
                val stack = handler.getStackInSlot(slot)
                if (stack.isEmpty) continue
                val index = found.indexOfFirst { ItemStack.isSameItemSameComponents(it.stack, stack) }
                if (index >= 0) found[index] = found[index].copy(count = found[index].count + stack.count)
                else if (found.size < BlockContentsPacket.MAX_ENTRIES) found += BlockContentsEntry(stack.copyWithCount(1), stack.count)
            }
        }
        return found.sortedByDescending { it.count }
    }
}
