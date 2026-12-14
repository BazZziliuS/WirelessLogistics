package org.cloudea.wirelesslogistics.graph.node.logic

import net.minecraft.ChatFormatting
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.serialize

/**
 * Tells the controller's owner something, also with the editor closed: a chat message, a line above the hotbar or
 * a title. By default only when the condition becomes true (the chest is full, the reactor is damaged), at most
 * once a second either way. `{value}` in the text is replaced by the value input.
 */
class NotifyNode : Node("Notify") {
    val DoAction by input(EventPin("event in", ::onEvent))
    val Condition by input(VarPin("condition in", Type.BOOLEAN, true))
    val Text by input(VarPin("text in", Type.STRING, "Alarm!"))
    val Value by input(VarPin("value in", Type.FLOAT, 0f))
    val Where by input(VarPin("where in", Type.INT, 0, PLACES))
    val When by input(VarPin("when in", Type.INT, 0, MOMENTS))
    val PassEvent by output(EventPin("event out", TickEvent::class))

    /** The condition at the last event, a notification goes out when it turns true **/
    private var wasTrue = false
    private var lastSent = Long.MIN_VALUE / 2

    /** For tests: notifications sent, whether somebody was online or not **/
    internal var sent = 0

    private fun onEvent(event: TickEvent) {
        val condition = Condition(true)!!
        val rising = condition && !wasTrue
        wasTrue = condition
        val send = if (When.choice == EVERY_EVENT) condition else rising
        val level = graph.tile.level as? ServerLevel
        if (send && level != null && level.gameTime - lastSent >= MIN_INTERVAL) {
            lastSent = level.gameTime
            sent++
            notify(level, message())
        }
        event.sender = PassEvent
        PassEvent.callEvent(event)
    }

    /** The text with `{value}` filled in, a whole number without decimals **/
    internal fun message(): String {
        val value = Value(0f)!!
        val shown = if (value == kotlin.math.floor(value) && kotlin.math.abs(value) < 1e9f) value.toLong().toString()
        else "%.2f".format(java.util.Locale.ROOT, value)
        return Text("")!!.replace("{value}", shown).take(MAX_TEXT)
    }

    private fun notify(level: ServerLevel, text: String) {
        val tile = graph.tile
        val owner = tile.owner
        // a controller without owner (placed by a machine) tells the players close to it
        val players: List<ServerPlayer> = if (owner != null) listOfNotNull(level.server.playerList.getPlayer(owner.id))
        else level.getPlayers { it.blockPosition().closerThan(tile.blockPos, NEARBY.toDouble()) }
        if (players.isEmpty()) return
        val body = Component.literal(text)
        for (player in players) when (Where.choice) {
            ACTION_BAR -> player.displayClientMessage(body, true)
            TITLE -> player.connection.send(ClientboundSetTitleTextPacket(body))
            else -> {
                val pos = tile.blockPos
                val prefix = Component.literal("[${tile.blockState.block.name.string} ${pos.x} ${pos.y} ${pos.z}] ").withStyle(ChatFormatting.GRAY)
                player.sendSystemMessage(prefix.append(body.copy().withStyle(ChatFormatting.WHITE)))
            }
        }
    }

    override fun takeServerState(old: Node, registries: HolderLookup.Provider) {
        super.takeServerState(old, registries)
        if (old is NotifyNode) {
            wasTrue = old.wasTrue
            lastSent = old.lastSent
        }
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("doAction", DoAction.serializeNBT(registries))
        put("condition", Condition.serializeNBT(registries))
        put("text", Text.serializeNBT(registries))
        put("value", Value.serializeNBT(registries))
        put("where", Where.serializeNBT(registries))
        put("when", When.serializeNBT(registries))
        put("pass", PassEvent.serializeNBT(registries))
        putBoolean("wasTrue", wasTrue)
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        DoAction.deserializeNBT(registries, getCompound("doAction"))
        Condition.deserializeNBT(registries, getCompound("condition"))
        Text.deserializeNBT(registries, getCompound("text"))
        Value.deserializeNBT(registries, getCompound("value"))
        Where.deserializeNBT(registries, getCompound("where"))
        When.deserializeNBT(registries, getCompound("when"))
        PassEvent.deserializeNBT(registries, getCompound("pass"))
        wasTrue = getBoolean("wasTrue")
    }

    companion object {
        const val CHAT = "chat"
        const val ACTION_BAR = "action_bar"
        const val TITLE = "title"
        val PLACES = listOf(CHAT, ACTION_BAR, TITLE)

        const val BECOMES_TRUE = "becomes_true"
        const val EVERY_EVENT = "every_event"
        val MOMENTS = listOf(BECOMES_TRUE, EVERY_EVENT)

        /** Ticks between two notifications of one node at least **/
        const val MIN_INTERVAL = 20L
        const val MAX_TEXT = 256
        /** Blocks around a controller without owner whose players are told **/
        const val NEARBY = 32
    }
}
