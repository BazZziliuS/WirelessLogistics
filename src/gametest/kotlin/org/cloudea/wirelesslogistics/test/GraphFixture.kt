package org.cloudea.wirelesslogistics.test

import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.ChestBlockEntity
import org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity
import org.cloudea.wirelesslogistics.graph.Graph
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.node.world.BlockNode
import org.cloudea.wirelesslogistics.graph.pin.Pin
import org.cloudea.wirelesslogistics.registry.ModBlocks

/**
 * Small DSL to build node graphs the same way a player does in the editor.
 */
class GraphFixture(val helper: GameTestHelper, val tile: ControllerBlockEntity) {
    val graph: Graph get() = tile.graph

    fun <T : Node> node(node: T): T {
        graph.addNode(node)
        return node
    }

    /** Drags a link from an output pin to an input pin, exactly like the editor does. */
    fun link(output: Pin, input: Pin) {
        graph.link(input, output)
        helper.assertTrue(
            input.links.values.contains(output.id),
            "Could not link ${output.parent.name}.${output.name} -> ${input.parent.name}.${input.name}"
        )
    }

    /** A "Block Link" node pointing at a block of the test structure. */
    fun block(relative: BlockPos): BlockNode = node(BlockNode()).apply {
        Position.value = helper.absolutePos(relative)
    }

    companion object {
        val CONTROLLER: BlockPos = BlockPos(2, 1, 2)
        val SOURCE: BlockPos = BlockPos(1, 1, 1)
        val TARGET: BlockPos = BlockPos(3, 1, 1)

        fun create(helper: GameTestHelper, pos: BlockPos = CONTROLLER): GraphFixture {
            helper.setBlock(pos, ModBlocks.CONTROLLER.get())
            val tile = helper.getBlockEntity<ControllerBlockEntity>(pos)
            return GraphFixture(helper, tile)
        }
    }
}

fun GameTestHelper.chest(pos: BlockPos, vararg stacks: ItemStack): ChestBlockEntity {
    setBlock(pos, Blocks.CHEST)
    val chest = getBlockEntity<ChestBlockEntity>(pos)
    stacks.forEachIndexed { slot, stack -> chest.setItem(slot, stack) }
    return chest
}

fun GameTestHelper.count(pos: BlockPos, item: Item? = null): Int {
    val chest = getBlockEntity<ChestBlockEntity>(pos)
    var total = 0
    for (slot in 0 until chest.containerSize) {
        val stack = chest.getItem(slot)
        if (!stack.isEmpty && (item == null || stack.`is`(item))) total += stack.count
    }
    return total
}
