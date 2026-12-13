package org.cloudea.wirelesslogistics.network.packet

import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import org.cloudea.wirelesslogistics.WirelessLogistics

/**
 * A message for the editor, e.g. why the server refused a change. [key] is a translation key, translated with
 * [args] on the client, so every player reads it in their own language.
 */
data class EditorMessagePacket(val key: String, val args: List<String>) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<EditorMessagePacket> = TYPE

    companion object {
        @JvmField
        val TYPE = CustomPacketPayload.Type<EditorMessagePacket>(WirelessLogistics.id("editor_message"))

        @JvmField
        val STREAM_CODEC: StreamCodec<FriendlyByteBuf, EditorMessagePacket> = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(256), EditorMessagePacket::key,
            ByteBufCodecs.stringUtf8(256).apply(ByteBufCodecs.list(8)), EditorMessagePacket::args,
            ::EditorMessagePacket
        )
    }
}
