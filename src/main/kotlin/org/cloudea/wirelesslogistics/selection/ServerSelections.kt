package org.cloudea.wirelesslogistics.selection

import net.minecraft.server.level.ServerPlayer
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock
import java.util.Collections
import java.util.UUID

/**
 * Server side of picking a block for a node: while a player is selecting, their left clicks must not break blocks.
 */
object ServerSelections {
    private val selecting: MutableSet<UUID> = Collections.synchronizedSet(HashSet())

    fun setSelecting(player: ServerPlayer, active: Boolean) {
        if (active) selecting.add(player.uuid) else selecting.remove(player.uuid)
    }

    fun onLeftClickBlock(event: LeftClickBlock) {
        if (!event.level.isClientSide && event.entity.uuid in selecting) event.isCanceled = true
    }
}
