package org.cloudea.wirelesslogistics.graph.node.items

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.item.ItemStack
import net.neoforged.neoforge.items.ItemHandlerHelper
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.CapabilityPin
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.StorePin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.util.Transfers
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.serialize

/** Puts the items of its buffer into the linked blocks. With a limit it keeps the target at that many items (XNet's count). **/
class InsertNode : Node("Insert") {
    val DoAction by input(EventPin("event in", ::onEvent))
    val OutputBlock by input(StorePin("block in", 1))
    val ItemsPerTick by input(VarPin("rate in", Type.INT, 1))
    // the extract node fills this buffer: 16 stacks take a whole maxItemsPerOperation
    val Inventory by input(StorePin("in", ExtractNode.BUFFER_SLOTS))
    val Limit by input(VarPin("limit in", Type.INT, 0))
    val PassEvent by output(EventPin("event out", TickEvent::class)) //"Infinite" item output buffer

    init {
        // Extract fills the buffer only with what the targets accept now: nothing piles up in it
        Inventory.demand = ::accepted
    }

    /** How many items like [stack] the targets take now in all (up to one operation), within the limit **/
    private fun accepted(stack: ItemStack): Int {
        val most = org.cloudea.wirelesslogistics.config.ServerConfig.maxItemsPerOperation
        val limit = Limit(0)!!
        var total = 0
        for (target in OutputBlock.links<CapabilityPin>()) {
            val budget = minOf(most - total, if (limit > 0) limit - Transfers.countItems(target) else Int.MAX_VALUE)
            if (budget <= 0) continue
            val offer = stack.copyWithCount(budget)
            total += offer.count - ItemHandlerHelper.insertItem(target.insertTarget, offer, true).count
            if (total >= most) break
        }
        return total
    }

    private fun onEvent(actionEvent: TickEvent) {
        val rate = ItemsPerTick(1)!!
        val limit = Limit(0)!!
        var moved = 0
        OutputBlock.links<CapabilityPin>().forEach { target ->
            val budget = if (limit > 0) limit - Transfers.countItems(target) else Int.MAX_VALUE
            if (budget > 0) moved += Inventory.extractTo(target.insertTarget, rate, budget)
        }
        graph.activity?.moved(id, moved)
        actionEvent.sender = PassEvent
        PassEvent.callEvent(actionEvent)
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("doAction", DoAction.serializeNBT(registries))
        put("inputBlock", OutputBlock.serializeNBT(registries))
        put("IPT", ItemsPerTick.serializeNBT(registries))
        put("inv", Inventory.serializeNBT(registries))
        put("limit", Limit.serializeNBT(registries))
        put("pass", PassEvent.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        DoAction.deserializeNBT(registries, getCompound("doAction"))
        OutputBlock.deserializeNBT(registries, getCompound("inputBlock"))
        ItemsPerTick.deserializeNBT(registries, getCompound("IPT"))
        Inventory.deserializeNBT(registries, getCompound("inv"))
        if (contains("limit")) Limit.deserializeNBT(registries, getCompound("limit"))
        PassEvent.deserializeNBT(registries, getCompound("pass"))
    }
}
