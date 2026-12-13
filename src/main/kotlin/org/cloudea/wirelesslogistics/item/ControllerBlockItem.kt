package org.cloudea.wirelesslogistics.item

import net.minecraft.world.item.BlockItem
import net.minecraft.world.level.block.Block

/** The logistics controller as an item. Keeps the graph of a broken block (see the loot table) **/
class ControllerBlockItem(block: Block) : BlockItem(block, Properties().stacksTo(1).fireResistant())
