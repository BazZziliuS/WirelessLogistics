package org.cloudea.wirelesslogistics.network

import net.minecraft.core.GlobalPos
import net.minecraft.server.level.ServerPlayer
import net.neoforged.neoforge.event.entity.player.PlayerEvent
import java.util.UUID

/**
 * Which player has the editor of which controller open. Graph changes only go to these players: everybody else
 * fetches the graph when they open the editor, so nobody downloads graphs they never look at.
 */
object EditorSessions {
    private val open = HashMap<UUID, GlobalPos>()

    // how many editors each controller has open: every controller asks once a second (see
    // ControllerBlockEntity.sendStatus), with thousands of controllers that has to be a single lookup
    private val watched = HashMap<GlobalPos, Int>()

    private fun recount() {
        watched.clear()
        for (pos in open.values) watched.merge(pos, 1, Int::plus)
    }

    fun opened(player: ServerPlayer, pos: GlobalPos) {
        open[player.uuid] = pos
        recount()
    }

    fun closed(player: ServerPlayer, pos: GlobalPos) {
        open.remove(player.uuid, pos)
        recount()
    }

    /** True when somebody has the editor of [pos] open **/
    fun isWatched(pos: GlobalPos): Boolean = watched.isNotEmpty() && pos in watched

    /** Players with the editor of [pos] open, without [except] **/
    fun viewers(player: ServerPlayer, pos: GlobalPos): List<ServerPlayer> {
        val server = player.server
        return open.entries.filter { it.value == pos && it.key != player.uuid }
            .mapNotNull { server.playerList.getPlayer(it.key) }
    }

    /** Everybody with the editor of the controller at [pos] open **/
    fun viewers(server: net.minecraft.server.MinecraftServer, pos: GlobalPos): List<ServerPlayer> =
        open.entries.filter { it.value == pos }.mapNotNull { server.playerList.getPlayer(it.key) }

    fun onLogout(event: PlayerEvent.PlayerLoggedOutEvent) {
        open.remove(event.entity.uuid)
        recount()
    }
}
