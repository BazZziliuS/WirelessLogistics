package org.cloudea.wirelesslogistics.network.packet

import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceKey
import net.minecraft.world.level.Level
import org.cloudea.wirelesslogistics.WirelessLogistics

/** Asks the server for the graph of the logistics controller at [pos], answered with a [GraphUpdatePacket] **/
data class GraphRequestPacket(val dimension: ResourceKey<Level>, val pos: BlockPos) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<GraphRequestPacket> = TYPE

    companion object {
        @JvmField
        val TYPE = CustomPacketPayload.Type<GraphRequestPacket>(WirelessLogistics.id("graph_request"))

        @JvmField
        val STREAM_CODEC: StreamCodec<FriendlyByteBuf, GraphRequestPacket> = StreamCodec.composite(
            ResourceKey.streamCodec(Registries.DIMENSION), GraphRequestPacket::dimension,
            BlockPos.STREAM_CODEC, GraphRequestPacket::pos,
            ::GraphRequestPacket
        )
    }
}
