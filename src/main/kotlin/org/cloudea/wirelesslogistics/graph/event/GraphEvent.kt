package org.cloudea.wirelesslogistics.graph.event

import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.entity.BlockEntity
import org.cloudea.wirelesslogistics.graph.pin.Pin

/** Something that flows through the event pins of a graph **/
abstract class GraphEvent

/** Fired by a tick node, [owner] is the logistics controller running the graph **/
class TickEvent(var sender: Pin? = null, var owner: BlockEntity? = null) : GraphEvent()

/** Asks a filter whether [itemStack] may pass **/
class FilterEvent(var itemStack: ItemStack? = null, var accepted: Boolean = false) : GraphEvent()
