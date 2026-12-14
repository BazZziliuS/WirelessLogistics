package org.cloudea.wirelesslogistics.selection

import net.minecraft.server.level.ServerPlayer
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Server side of picking a block for a node: while a player is selecting, their left clicks must not break blocks.
 * The click that picks the block ends the selection on the client before the client reports the click itself: in
 * creative mode that report breaks the block at once, so the clicks of a short while after the end are kept too.
 */
object ServerSelections {
    /** Players selecting: the game time their selection ended, [SELECTING] while it goes on **/
    private val selecting = ConcurrentHashMap<UUID, Long>()

    private const val SELECTING = Long.MAX_VALUE

    /** Ticks after the end of a selection whose left clicks still do not break blocks **/
    private const val GRACE_TICKS = 10L

    fun setSelecting(player: ServerPlayer, active: Boolean) {
        if (active) selecting[player.uuid] = SELECTING
        else selecting.computeIfPresent(player.uuid) { _, _ -> player.serverLevel().gameTime }
    }

    fun onLeftClickBlock(event: LeftClickBlock) {
        if (event.level.isClientSide) return
        val uuid = event.entity.uuid
        val ended = selecting[uuid] ?: return
        if (ended == SELECTING || event.level.gameTime - ended <= GRACE_TICKS) event.isCanceled = true
        else selecting.remove(uuid, ended)
    }
}
