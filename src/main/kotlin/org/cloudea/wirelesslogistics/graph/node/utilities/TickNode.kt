package org.cloudea.wirelesslogistics.graph.node.utilities

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.serialize

/**
 * Starts the graph: fires an event every [Rate] ticks. Like XNet's redstone modes, it can be bound to the redstone
 * signal the controller receives: always, only while powered, only while unpowered, or once per pulse.
 */
class TickNode : Node("Tick") {
    val Rate by input(VarPin("rate in", Type.INT, 20))
    val Enabled by input(VarPin("enabled in", Type.BOOLEAN, true))
    val Redstone by input(VarPin("redstone in", Type.INT, 0, REDSTONE_MODES))
    val OnTick by output(EventPin("event out", TickEvent::class))
    internal var currentTick = 0
    internal var wasPowered = false

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("enabled", Enabled.serializeNBT(registries))
        put("rate", Rate.serializeNBT(registries))
        put("redstone", Redstone.serializeNBT(registries))
        put("onTick", OnTick.serializeNBT(registries))
        putInt("currentTick", currentTick)
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        Enabled.deserializeNBT(registries, getCompound("enabled"))
        Rate.deserializeNBT(registries, getCompound("rate"))
        // added in 1.1, older graphs keep the default
        if (contains("redstone")) Redstone.deserializeNBT(registries, getCompound("redstone"))
        OnTick.deserializeNBT(registries, getCompound("onTick"))
        currentTick = getInt("currentTick")
    }

    override fun takeServerState(old: Node, registries: HolderLookup.Provider) {
        super.takeServerState(old, registries)
        if (old is TickNode) {
            currentTick = old.currentTick
            wasPowered = old.wasPowered
        }
    }

    companion object {
        const val IGNORED = "ignored"
        const val POWERED = "powered"
        const val UNPOWERED = "unpowered"
        const val PULSE = "pulse"
        val REDSTONE_MODES = listOf(IGNORED, POWERED, UNPOWERED, PULSE)
    }
}
