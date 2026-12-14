package org.cloudea.wirelesslogistics.client.network

import net.minecraft.client.Minecraft
import net.minecraft.client.resources.language.I18n
import net.minecraft.network.chat.Component
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.network.handling.IPayloadContext
import org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity
import org.cloudea.wirelesslogistics.client.screen.ControllerScreen
import org.cloudea.wirelesslogistics.network.packet.EditorMessagePacket
import org.cloudea.wirelesslogistics.network.packet.GraphUpdatePacket
import org.cloudea.wirelesslogistics.util.debug

/** Handles the packets the server sends. NeoForge calls these on the client thread. **/
object ClientPayloadHandler {
    fun handleGraphUpdate(packet: GraphUpdatePacket, context: IPayloadContext) {
        val level = Minecraft.getInstance().level ?: return
        if (level.dimension() != packet.dimension) return
        val entity = level.getBlockEntity(packet.pos) as? ControllerBlockEntity ?: return
        entity.graph.deserializeNBT(level.registryAccess(), packet.graph)
        (Minecraft.getInstance().screen as? ControllerScreen)?.takeIf { it.tile === entity }?.editor?.onGraphReceived()
        debug { "Graph update from the server: $packet" }
    }

    /** Problems and activity of the graph whose editor is open **/
    fun handleGraphStatus(packet: org.cloudea.wirelesslogistics.network.packet.GraphStatusPacket, context: IPayloadContext) {
        val screen = Minecraft.getInstance().screen as? ControllerScreen ?: return
        val level = Minecraft.getInstance().level ?: return
        if (level.dimension() != packet.dimension || screen.tile.blockPos != packet.pos) return
        screen.editor.status.receive(packet)
    }

    /** What an ME node's network holds, for the item search **/
    fun handleMeContents(packet: org.cloudea.wirelesslogistics.network.packet.MeContentsPacket, context: IPayloadContext) {
        org.cloudea.wirelesslogistics.client.editor.ItemPicker.receive(packet)
    }

    /** What the blocks linked to a node hold, for the item search **/
    fun handleBlockContents(packet: org.cloudea.wirelesslogistics.network.packet.BlockContentsPacket, context: IPayloadContext) {
        org.cloudea.wirelesslogistics.client.editor.ItemPicker.receive(packet)
    }

    /** A note from the server, shown in the open editor's status bar or else in the chat **/
    fun handleEditorMessage(packet: EditorMessagePacket, context: IPayloadContext) {
        val minecraft = Minecraft.getInstance()
        val text = I18n.get(packet.key, *packet.args.toTypedArray())
        val screen = minecraft.screen as? ControllerScreen
        if (screen != null) screen.editor.showMessage(text, error = true)
        else minecraft.player?.displayClientMessage(Component.literal(text), false)
    }
}
