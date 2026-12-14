package org.cloudea.wirelesslogistics.block.entity

import net.minecraft.core.BlockPos
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.state.BlockState
import org.cloudea.wirelesslogistics.config.ServerConfig
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.utilities.TickNode
import kotlin.math.abs

/** Fires the tick nodes of a logistics controller's graph, server side only **/
object ControllerTicker : BlockEntityTicker<ControllerBlockEntity> {
    private val tickEvent = TickEvent()

    override fun tick(level: Level, pos: BlockPos, state: BlockState, tile: ControllerBlockEntity) {
        if (level.isClientSide) return
        val graph = tile.graph
        val heads = graph.heads
        tile.ensureTop()
        tile.refreshSignal()
        // spread over the second, not every controller in the same tick
        if ((level.gameTime + pos.asLong()) % 20L == 0L) tile.sendStatus()
        // most controllers wait for their next event, keep that path free of work
        if (heads.isEmpty() || !tile.active || graph.paused) return

        graph.beginTick()
        val minRate = ServerConfig.minTickInterval
        var powered: Boolean? = null
        var fired = false
        for (node in heads) {
            if (node.disabled || node.Enabled(true) == false) continue
            val mode = node.Redstone.choice
            if (mode != TickNode.IGNORED) {
                val signal = powered ?: tile.powered.also { powered = it }
                if (mode == TickNode.PULSE) {
                    // one event per rising edge, whatever the rate
                    val rising = signal && !node.wasPowered
                    node.wasPowered = signal
                    if (rising) fired = fire(tile, node) or fired
                    continue
                }
                if (signal != (mode == TickNode.POWERED)) continue
            }
            if (++node.currentTick < maxOf(minRate, abs(node.Rate(20)!!))) continue
            node.currentTick = 0
            fired = fire(tile, node) or fired
        }
        // buffers changed: make sure the chunk is saved, without the neighbour updates of setChanged()
        if (fired) level.blockEntityChanged(pos)
    }

    /**
     * The editor's "step" of a paused graph: every Tick node that is on fires once, whatever its rate and the
     * redstone. Returns how many fired.
     */
    fun step(tile: ControllerBlockEntity): Int {
        val level = tile.level ?: return 0
        if (level.isClientSide) return 0
        val graph = tile.graph
        graph.beginTick()
        var fired = 0
        for (node in graph.heads.toList()) {
            if (node.disabled || node.Enabled(true) == false) continue
            node.currentTick = 0
            fire(tile, node)
            fired++
        }
        if (fired > 0) level.blockEntityChanged(tile.blockPos)
        return fired
    }

    private fun fire(tile: ControllerBlockEntity, node: TickNode): Boolean {
        tickEvent.owner = tile
        tickEvent.sender = node.OnTick
        node.OnTick.callEvent(tickEvent)
        return true
    }
}
