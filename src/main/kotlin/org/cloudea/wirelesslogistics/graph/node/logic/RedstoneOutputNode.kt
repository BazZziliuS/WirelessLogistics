package org.cloudea.wirelesslogistics.graph.node.logic

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.serialize

/** Makes the controller block emit a redstone signal (0-15) to all sides, like XNet's logic output **/
class RedstoneOutputNode : Node("Redstone Output") {
    val DoAction by input(EventPin("event in", ::onEvent))
    val Signal by input(VarPin("signal in", Type.INT, 15))
    val PassEvent by output(EventPin("event out", TickEvent::class))

    private fun onEvent(event: TickEvent) {
        graph.tile.redstoneOutput = Signal(0)!!.coerceIn(0, 15)
        event.sender = PassEvent
        PassEvent.callEvent(event)
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("doAction", DoAction.serializeNBT(registries))
        put("signal", Signal.serializeNBT(registries))
        put("pass", PassEvent.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        DoAction.deserializeNBT(registries, getCompound("doAction"))
        Signal.deserializeNBT(registries, getCompound("signal"))
        PassEvent.deserializeNBT(registries, getCompound("pass"))
    }
}
