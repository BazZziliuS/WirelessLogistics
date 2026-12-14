package org.cloudea.wirelesslogistics.network

import net.minecraft.network.protocol.PacketFlow
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent
import org.cloudea.wirelesslogistics.client.network.ClientPayloadHandler
import org.cloudea.wirelesslogistics.network.packet.EditorClosedPacket
import org.cloudea.wirelesslogistics.network.packet.EditorMessagePacket
import org.cloudea.wirelesslogistics.network.packet.GraphRequestPacket
import org.cloudea.wirelesslogistics.network.packet.GraphUpdatePacket
import org.cloudea.wirelesslogistics.network.packet.SelectionPacket
import org.cloudea.wirelesslogistics.network.packet.MeContentsPacket
import org.cloudea.wirelesslogistics.network.packet.MeContentsRequestPacket

object ModNetwork {
    private const val PROTOCOL_VERSION = "6"

    fun register(event: RegisterPayloadHandlersEvent) {
        val registrar = event.registrar(PROTOCOL_VERSION)
        registrar.playBidirectional(GraphUpdatePacket.TYPE, GraphUpdatePacket.STREAM_CODEC) { packet, context ->
            // The client handler is only referenced, and therefore loaded, on the receiving client
            if (context.flow() == PacketFlow.CLIENTBOUND) ClientPayloadHandler.handleGraphUpdate(packet, context)
            else ServerPayloadHandler.handleGraphUpdate(packet, context)
        }
        registrar.playToServer(GraphRequestPacket.TYPE, GraphRequestPacket.STREAM_CODEC, ServerPayloadHandler::handleGraphRequest)
        registrar.playToServer(EditorClosedPacket.TYPE, EditorClosedPacket.STREAM_CODEC, ServerPayloadHandler::handleEditorClosed)
        registrar.playToServer(SelectionPacket.TYPE, SelectionPacket.STREAM_CODEC, ServerPayloadHandler::handleSelection)
        registrar.playToServer(org.cloudea.wirelesslogistics.network.packet.GraphStepPacket.TYPE,
            org.cloudea.wirelesslogistics.network.packet.GraphStepPacket.STREAM_CODEC, ServerPayloadHandler::handleStep)
        registrar.playToServer(org.cloudea.wirelesslogistics.network.packet.AddBlockLinksPacket.TYPE,
            org.cloudea.wirelesslogistics.network.packet.AddBlockLinksPacket.STREAM_CODEC, ServerPayloadHandler::handleAddBlockLinks)
        registrar.playToServer(MeContentsRequestPacket.TYPE, MeContentsRequestPacket.STREAM_CODEC, ServerPayloadHandler::handleMeContentsRequest)
        registrar.playToClient(MeContentsPacket.TYPE, MeContentsPacket.STREAM_CODEC) { packet, context ->
            ClientPayloadHandler.handleMeContents(packet, context)
        }
        registrar.playToClient(org.cloudea.wirelesslogistics.network.packet.GraphStatusPacket.TYPE, org.cloudea.wirelesslogistics.network.packet.GraphStatusPacket.STREAM_CODEC) { packet, context ->
            ClientPayloadHandler.handleGraphStatus(packet, context)
        }
        registrar.playToServer(org.cloudea.wirelesslogistics.network.packet.BlockContentsRequestPacket.TYPE,
            org.cloudea.wirelesslogistics.network.packet.BlockContentsRequestPacket.STREAM_CODEC, ServerPayloadHandler::handleBlockContentsRequest)
        registrar.playToClient(org.cloudea.wirelesslogistics.network.packet.BlockContentsPacket.TYPE, org.cloudea.wirelesslogistics.network.packet.BlockContentsPacket.STREAM_CODEC) { packet, context ->
            ClientPayloadHandler.handleBlockContents(packet, context)
        }
        registrar.playToClient(EditorMessagePacket.TYPE, EditorMessagePacket.STREAM_CODEC) { packet, context ->
            ClientPayloadHandler.handleEditorMessage(packet, context)
        }
    }
}
