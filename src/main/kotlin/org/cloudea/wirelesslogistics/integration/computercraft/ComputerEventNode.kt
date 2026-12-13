package org.cloudea.wirelesslogistics.integration.computercraft

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.VarPin

/**
 * Sends an event to the computers attached to the controller:
 * `local _, controller, name, value = os.pullEvent("wireless_logistics")`.
 * Has no CC: Tweaked classes, it only appears in the editor when that mod is installed.
 */
class ComputerEventNode : Node("Computer Event") {
    val DoAction by input(EventPin("event in", ::onEvent))
    val Name by input(VarPin("name in", Type.STRING, "event"))
    val Value by input(VarPin("value in", Type.INT, 0))
    val PassEvent by output(EventPin("event out", TickEvent::class))

    private fun onEvent(event: TickEvent) {
        graph.tile.queueComputerEvent(Name("event"), Value(0))
        event.sender = PassEvent
        PassEvent.callEvent(event)
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("doAction", DoAction.serializeNBT(registries))
        put("name", Name.serializeNBT(registries))
        put("value", Value.serializeNBT(registries))
        put("pass", PassEvent.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        DoAction.deserializeNBT(registries, getCompound("doAction"))
        Name.deserializeNBT(registries, getCompound("name"))
        Value.deserializeNBT(registries, getCompound("value"))
        PassEvent.deserializeNBT(registries, getCompound("pass"))
    }

    companion object {
        const val EVENT = "wireless_logistics"
    }
}
