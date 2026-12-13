package org.cloudea.wirelesslogistics.network.packet

import io.netty.handler.codec.DecoderException
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtAccounter
import net.minecraft.nbt.NbtIo
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceKey
import net.minecraft.world.level.Level
import org.cloudea.wirelesslogistics.WirelessLogistics
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * The full graph of the logistics controller at [pos]. Sent by the editor when the player changes something,
 * and by the server to the players that have the editor of that controller open.
 *
 * The graph travels gzip compressed: its NBT repeats the same keys and class names for every pin, so it shrinks
 * to a fraction, and big graphs stay below the packet limits instead of disconnecting the player.
 */
data class GraphUpdatePacket(
    val dimension: ResourceKey<Level>,
    val pos: BlockPos,
    val graph: CompoundTag
) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<GraphUpdatePacket> = TYPE

    override fun toString(): String = "GraphUpdatePacket(pos=$pos, dimension=${dimension.location()})"

    companion object {
        /** Largest compressed graph we read from the network **/
        private const val MAX_COMPRESSED = 4 * 1024 * 1024

        /** Largest graph (uncompressed NBT) we unpack, protects against zip bombs **/
        private const val MAX_NBT = 32L * 1024 * 1024

        @JvmField
        val TYPE = CustomPacketPayload.Type<GraphUpdatePacket>(WirelessLogistics.id("graph_update"))

        private val COMPRESSED_TAG: StreamCodec<FriendlyByteBuf, CompoundTag> = StreamCodec.of(
            { buffer, tag ->
                val bytes = ByteArrayOutputStream()
                NbtIo.writeCompressed(tag, bytes)
                buffer.writeByteArray(bytes.toByteArray())
            },
            { buffer ->
                val bytes = buffer.readByteArray(MAX_COMPRESSED)
                try {
                    NbtIo.readCompressed(ByteArrayInputStream(bytes), NbtAccounter.create(MAX_NBT))
                } catch (e: IOException) {
                    throw DecoderException("Broken graph", e)
                }
            }
        )

        @JvmField
        val STREAM_CODEC: StreamCodec<FriendlyByteBuf, GraphUpdatePacket> = StreamCodec.composite(
            ResourceKey.streamCodec(Registries.DIMENSION), GraphUpdatePacket::dimension,
            BlockPos.STREAM_CODEC, GraphUpdatePacket::pos,
            COMPRESSED_TAG, GraphUpdatePacket::graph,
            ::GraphUpdatePacket
        )
    }
}
