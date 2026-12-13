package org.cloudea.wirelesslogistics.graph.node.utilities

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.level.Level
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.serialize

class RedstoneNode : Node("Redstone") {
    // the position whose signal is read; graphs saved before 1.1 call it "signal in"
    val SignalIn by input(VarPin("pos in", Type.BLOCK_POS, true))
    val PowerOut by output(VarPin("redstone out", Type.INT, true))
    val DoAction by input(EventPin("event in", ::onEvent))
    val PassEvent by output(EventPin("event out", TickEvent::class)) //"Infinite" item output buffer

    private fun onEvent(actionEvent: TickEvent) {
        if (SignalIn.isLinked()) {
            SignalIn.value = SignalIn.firstLink<VarPin>()?.value ?: return
        }
        val level = this.graph.tile.level ?: return
        val pos = SignalIn(BlockPos.ZERO) ?: return
        // never load a chunk for a signal
        val sig = if (level.isLoaded(pos)) level.getSignal(pos, Direction.UP) else 0
        PowerOut.value = sig
        actionEvent.sender = PassEvent
        PassEvent.callEvent(actionEvent)
    }

    private fun redstoneFor(blockPos: BlockPos, level: Level): Int = level.getDirectSignalTo(blockPos)

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("signal", SignalIn.serializeNBT(registries))
        put("action", DoAction.serializeNBT(registries))
        put("pass", PassEvent.serializeNBT(registries))
        put("power", PowerOut.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        SignalIn.deserializeNBT(registries, getCompound("signal"))
        SignalIn.name = "pos in"
        DoAction.deserializeNBT(registries, getCompound("action"))
        PassEvent.deserializeNBT(registries, getCompound("pass"))
        PowerOut.deserializeNBT(registries, getCompound("power"))
    }

}