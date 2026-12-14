package org.cloudea.wirelesslogistics.graph.node.fluids

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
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

/** Fills the linked blocks from its tank. With a limit it keeps the target at that many mB. **/
class InsertFluidNode : Node("Insert Fluid") {
    val DoAction by input(EventPin("event in", ::onEvent))
    val OutputBlock by input(StorePin("block in", 0))
    val Rate by input(VarPin("rate in", Type.INT, 1000))
    val Limit by input(VarPin("limit in", Type.INT, 0))
    val Tank by input(StorePin("in", 0, fluidCapacity = TANK_CAPACITY))
    val PassEvent by output(EventPin("event out", TickEvent::class))

    private fun onEvent(event: TickEvent) {
        val rate = Rate(1000)!!
        val limit = Limit(0)!!
        var moved = 0
        OutputBlock.links<CapabilityPin>().forEach { target ->
            val amount = if (limit > 0) minOf(rate, limit - Transfers.countFluid(target)) else rate
            if (amount > 0) moved += Tank.extractFluidTo(target, amount)
        }
        graph.activity?.moved(id, moved)
        event.sender = PassEvent
        PassEvent.callEvent(event)
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("doAction", DoAction.serializeNBT(registries))
        put("outputBlock", OutputBlock.serializeNBT(registries))
        put("rate", Rate.serializeNBT(registries))
        put("limit", Limit.serializeNBT(registries))
        put("tank", Tank.serializeNBT(registries))
        put("pass", PassEvent.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        DoAction.deserializeNBT(registries, getCompound("doAction"))
        OutputBlock.deserializeNBT(registries, getCompound("outputBlock"))
        Rate.deserializeNBT(registries, getCompound("rate"))
        Limit.deserializeNBT(registries, getCompound("limit"))
        Tank.deserializeNBT(registries, getCompound("tank"))
        PassEvent.deserializeNBT(registries, getCompound("pass"))
    }

    companion object {
        const val TANK_CAPACITY = 16_000
    }
}
