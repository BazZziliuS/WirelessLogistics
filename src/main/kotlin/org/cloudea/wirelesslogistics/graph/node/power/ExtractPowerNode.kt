package org.cloudea.wirelesslogistics.graph.node.power

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.neoforged.neoforge.energy.IEnergyStorage
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.CapabilityPin
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.StorePin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.extractTo
import org.cloudea.wirelesslogistics.util.serialize

class ExtractPowerNode : Node("Extract Power") {
    val DoAction by input(EventPin("event in", ::onEvent))
    val EnergyPerTick by input(VarPin("rate in", Type.INT, 1))
    val PassEvent by output(EventPin("event out", TickEvent::class)) //"Infinite" item output buffer
    val Input by input(StorePin("block in", 0, 100_000)) //"Infinite" item output buffer
    val Output by output(StorePin("out", 0, 100_000)) //"Infinite" item output buffer

    private fun onEvent(actionEvent: TickEvent) {
        Input.links<CapabilityPin>().forEach {
            it.extractTo(Output as IEnergyStorage, EnergyPerTick(1000)!!)
        }
        var moved = 0
        Output.links<CapabilityPin>().forEach {
            moved += Output.extractTo(it as IEnergyStorage, EnergyPerTick(1000)!!)
        }
        graph.activity?.moved(id, moved)
        actionEvent.sender = PassEvent
        PassEvent.callEvent(actionEvent)
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("event", DoAction.serializeNBT(registries))
        put("pass", PassEvent.serializeNBT(registries))
        put("EPT", EnergyPerTick.serializeNBT(registries))
        put("input", Input.serializeNBT(registries))
        put("output", Output.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        DoAction.deserializeNBT(registries, getCompound("event"))
        PassEvent.deserializeNBT(registries, getCompound("pass"))
        EnergyPerTick.deserializeNBT(registries, getCompound("EPT"))
        Input.deserializeNBT(registries, getCompound("input"))
        Output.deserializeNBT(registries, getCompound("output"))
    }
}