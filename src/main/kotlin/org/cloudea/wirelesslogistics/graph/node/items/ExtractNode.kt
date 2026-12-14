package org.cloudea.wirelesslogistics.graph.node.items

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.FilterEvent
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.CapabilityPin
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.StorePin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.extractTo
import org.cloudea.wirelesslogistics.util.serialize

class ExtractNode : Node("Extract") {
    companion object {
        const val BUFFER_SLOTS = 16
    }

    val DoAction by input(EventPin("event in", ::onEvent))
    val InputBlock by input(StorePin("block in", 1))
    val ItemsPerTick by input(VarPin("rate in", Type.INT, 1))
    val PassEvent by output(EventPin("event out", TickEvent::class)) //"Infinite" item output buffer
    val Filter by output(EventPin("filter out", FilterEvent::class))
    // 16 stacks: a whole maxItemsPerOperation (1024 by default) fits in one event
    val Inventory by output(StorePin("out", BUFFER_SLOTS))

    private fun onEvent(actionEvent: TickEvent) {
        // only into an empty buffer: what the insert node could not deliver (the target is full or refuses the
        // item, like a furnace's fuel slot) stays in the source instead of piling up in the buffer
        val buffers = Inventory.links<StorePin>().filter { it.holdsNoItems() }
        var moved = 0
        if (!Filter.isLinked())
            buffers.forEach { inv ->
                InputBlock.links<CapabilityPin>().forEach {
                    moved += it.extractTo(inv.intake(), ItemsPerTick(1)!!)
                }
            }
        else {
            buffers.forEach { inv ->
                InputBlock.links<CapabilityPin>().forEach {
                    moved += it.extractToFiltered(Filter, inv.intake(), ItemsPerTick(1)!!)
                }
            }
        }
        graph.activity?.moved(id, moved)
        actionEvent.sender = PassEvent
        PassEvent.callEvent(actionEvent)
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("doAction", DoAction.serializeNBT(registries))
        put("filter", Filter.serializeNBT(registries))
        put("inputBlock", InputBlock.serializeNBT(registries))
        put("IPT", ItemsPerTick.serializeNBT(registries))
        put("inv", Inventory.serializeNBT(registries))
        put("pass", PassEvent.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        DoAction.deserializeNBT(registries, getCompound("doAction"))
        Filter.deserializeNBT(registries, getCompound("filter"))
        InputBlock.deserializeNBT(registries, getCompound("inputBlock"))
        ItemsPerTick.deserializeNBT(registries, getCompound("IPT"))
        Inventory.deserializeNBT(registries, getCompound("inv"))
        PassEvent.deserializeNBT(registries, getCompound("pass"))
    }
}