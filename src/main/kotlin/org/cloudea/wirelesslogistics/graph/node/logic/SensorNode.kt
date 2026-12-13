package org.cloudea.wirelesslogistics.graph.node.logic

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.CapabilityPin
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.LinkedPin
import org.cloudea.wirelesslogistics.graph.pin.StorePin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.util.Transfers
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.serialize

/** Measures the linked block on every event, like XNet's logic sensor: items, fluid (mB), energy or redstone signal **/
class SensorNode : Node("Sensor") {
    val DoAction by input(EventPin("event in", ::onEvent))
    val Block by input(StorePin("block in", 0))
    val Mode by input(VarPin("mode in", Type.INT, 0, MODES))
    val PassEvent by output(EventPin("event out", TickEvent::class))
    val Value by output(VarPin("value out", Type.INT, 0))

    private fun onEvent(event: TickEvent) {
        Value.value = measure()
        event.sender = PassEvent
        PassEvent.callEvent(event)
    }

    private fun measure(): Int {
        val target = Block.firstLink<CapabilityPin>() ?: return 0
        return when (Mode.choice) {
            FLUID -> Transfers.countFluid(target)
            ENERGY -> target.energyStored
            REDSTONE -> {
                val link = target as? LinkedPin ?: return 0
                val level = link.level ?: return 0
                val pos = link.target ?: return 0
                if (link.reachable(level, pos)) level.getBestNeighborSignal(pos) else 0
            }
            else -> Transfers.countItems(target)
        }
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("doAction", DoAction.serializeNBT(registries))
        put("block", Block.serializeNBT(registries))
        put("mode", Mode.serializeNBT(registries))
        put("pass", PassEvent.serializeNBT(registries))
        put("value", Value.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        DoAction.deserializeNBT(registries, getCompound("doAction"))
        Block.deserializeNBT(registries, getCompound("block"))
        Mode.deserializeNBT(registries, getCompound("mode"))
        PassEvent.deserializeNBT(registries, getCompound("pass"))
        Value.deserializeNBT(registries, getCompound("value"))
    }

    companion object {
        const val ITEMS = "items"
        const val FLUID = "fluid"
        const val ENERGY = "energy"
        const val REDSTONE = "redstone"
        val MODES = listOf(ITEMS, FLUID, ENERGY, REDSTONE)
    }
}
