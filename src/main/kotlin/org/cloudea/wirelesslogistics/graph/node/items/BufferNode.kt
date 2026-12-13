package org.cloudea.wirelesslogistics.graph.node.items

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.neoforged.neoforge.energy.IEnergyStorage
import net.neoforged.neoforge.items.IItemHandler
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.StorePin
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.extractTo
import org.cloudea.wirelesslogistics.util.serialize

class BufferNode : Node("Buffer") {
    val DoAction by input(EventPin("event in", ::onEvent))
    val InventoryIn by input(StorePin("in", 1, 10_000_000))
    val PassEvent by output(EventPin("event out", TickEvent::class)) //"Infinite" item output buffer
    val InventoryOut by output(StorePin("out", 4600, 999_999_999))

    private fun onEvent(actionEvent: TickEvent) {
        InventoryIn.extractTo(InventoryOut as IItemHandler, 64)
        InventoryIn.extractTo(InventoryOut as IEnergyStorage, InventoryIn.energyStored)
        if (InventoryOut.isLinked()) {
            InventoryOut.links<StorePin>().forEach {
                InventoryOut.extractTo(it as IItemHandler, 64)
                InventoryOut.extractTo(it as IEnergyStorage, 1_000_000)
            }
        }
        actionEvent.sender = PassEvent
        PassEvent.callEvent(actionEvent)
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("doAction", DoAction.serializeNBT(registries))
        put("invIn", InventoryIn.serializeNBT(registries))
        put("invOut", InventoryOut.serializeNBT(registries))
        put("pass", PassEvent.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        DoAction.deserializeNBT(registries, getCompound("doAction"))
        InventoryIn.deserializeNBT(registries, getCompound("invIn"))
        InventoryOut.deserializeNBT(registries, getCompound("invOut"))
        PassEvent.deserializeNBT(registries, getCompound("pass"))
    }
}