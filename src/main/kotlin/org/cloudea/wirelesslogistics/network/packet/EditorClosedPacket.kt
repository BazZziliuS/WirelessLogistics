package org.cloudea.wirelesslogistics.network.packet

import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceKey
import net.minecraft.world.level.Level
import org.cloudea.wirelesslogistics.WirelessLogistics

/** The player closed the editor of the controller at [pos], the server stops sending them its changes **/
data class EditorClosedPacket(val dimension: ResourceKey<Level>, val pos: BlockPos) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<EditorClosedPacket> = TYPE

    companion object {
        @JvmField
        val TYPE = CustomPacketPayload.Type<EditorClosedPacket>(WirelessLogistics.id("editor_closed"))

        @JvmField
        val STREAM_CODEC: StreamCodec<FriendlyByteBuf, EditorClosedPacket> = StreamCodec.composite(
            ResourceKey.streamCodec(Registries.DIMENSION), EditorClosedPacket::dimension,
            BlockPos.STREAM_CODEC, EditorClosedPacket::pos,
            ::EditorClosedPacket
        )
    }
}
