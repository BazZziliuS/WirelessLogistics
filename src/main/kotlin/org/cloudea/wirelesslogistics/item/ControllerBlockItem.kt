package org.cloudea.wirelesslogistics.item

import net.minecraft.ChatFormatting
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.PlainTextContents
import net.minecraft.world.entity.Entity
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block

/**
 * The logistics controller as an item, 64 to a stack. Keeps the graph of a broken block (see the loot table): such
 * an item stacks only with the same graph, and its tooltip tells what the graph holds.
 */
class ControllerBlockItem(block: Block) : BlockItem(block, Properties().fireResistant()) {

    override fun appendHoverText(stack: ItemStack, context: TooltipContext, tooltip: MutableList<Component>, flag: TooltipFlag) {
        super.appendHoverText(stack, context, tooltip, flag)
        val data = stack.get(DataComponents.BLOCK_ENTITY_DATA) ?: return
        val graph = data.copyTag().getCompound("graph")
        if (graph.isEmpty) return
        val nodes = graph.getInt("nodes_list_size")
        val links = graph.getCompound("links").getIntArray("keys").size
        tooltip.add(Component.translatable("tooltip.wirelesslogistics.controller.graph", nodes, links).withStyle(ChatFormatting.GRAY))
    }

    /**
     * Up to 1.6.0 a broken controller got a name in English with what its graph held, "Logistics Controller
     * [nodes: 5, links: 4, functions: 0]": such a name is taken off, the item is named in the player's language again.
     */
    override fun inventoryTick(stack: ItemStack, level: Level, entity: Entity, slot: Int, selected: Boolean) {
        if (level.isClientSide) return
        val name = stack.get(DataComponents.CUSTOM_NAME) ?: return
        val text = (name.contents as? PlainTextContents)?.text() ?: return
        if (OLD_NAME.matches(text)) stack.remove(DataComponents.CUSTOM_NAME)
    }

    private companion object {
        val OLD_NAME = Regex(""".* \[nodes: \d+, links: \d+, functions: \d+]""")
    }
}
