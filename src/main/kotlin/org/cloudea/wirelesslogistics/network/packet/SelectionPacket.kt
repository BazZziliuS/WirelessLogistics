package org.cloudea.wirelesslogistics.network.packet

import io.netty.buffer.ByteBuf
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import org.cloudea.wirelesslogistics.WirelessLogistics

/** Tells the server the sender started ([active]) or finished picking a block for a node **/
data class SelectionPacket(val active: Boolean) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<SelectionPacket> = TYPE

    companion object {
        @JvmField
        val TYPE = CustomPacketPayload.Type<SelectionPacket>(WirelessLogistics.id("selection"))

        @JvmField
        val STREAM_CODEC: StreamCodec<ByteBuf, SelectionPacket> =
            ByteBufCodecs.BOOL.map(::SelectionPacket, SelectionPacket::active)
    }
}
