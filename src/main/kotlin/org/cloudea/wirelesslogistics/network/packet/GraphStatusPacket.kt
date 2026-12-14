package org.cloudea.wirelesslogistics.network.packet

import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceKey
import net.minecraft.world.level.Level
import org.cloudea.wirelesslogistics.WirelessLogistics

/**
 * Once a second to the players that have the editor of the controller at [pos] open: the problems of its nodes
 * ([problems]: node id, problem ordinal pairs) and what it did in that second ([links]: link id, events;
 * [events]: node id, events; [moved]: node id, amount). [throttled] when the graph hit the event limits.
 * [values]: what the value outputs hold now, keyed by pin id (see putPrimitive).
 */
class GraphStatusPacket(
    val dimension: ResourceKey<Level>,
    val pos: BlockPos,
    val active: Boolean,
    val throttled: Boolean,
    val problems: IntArray,
    val links: IntArray,
    val events: IntArray,
    val moved: LongArray,
    val values: net.minecraft.nbt.CompoundTag = net.minecraft.nbt.CompoundTag()
) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<GraphStatusPacket> = TYPE

    companion object {
        @JvmField
        val TYPE = CustomPacketPayload.Type<GraphStatusPacket>(WirelessLogistics.id("graph_status"))

        // a graph has at most a few thousand nodes and links (server config), more is a broken packet
        private const val MAX = 65536

        private fun FriendlyByteBuf.readInts(): IntArray {
            val size = readVarInt()
            require(size in 0..MAX) { "Too many entries: $size" }
            return IntArray(size) { readVarInt() }
        }

        private fun FriendlyByteBuf.writeInts(values: IntArray) {
            writeVarInt(values.size)
            values.forEach(::writeVarInt)
        }

        @JvmField
        val STREAM_CODEC: StreamCodec<FriendlyByteBuf, GraphStatusPacket> = StreamCodec.of(
            { buffer, packet ->
                buffer.writeResourceKey(packet.dimension)
                buffer.writeBlockPos(packet.pos)
                buffer.writeBoolean(packet.active)
                buffer.writeBoolean(packet.throttled)
                buffer.writeInts(packet.problems)
                buffer.writeInts(packet.links)
                buffer.writeInts(packet.events)
                buffer.writeVarInt(packet.moved.size)
                packet.moved.forEach(buffer::writeVarLong)
                buffer.writeNbt(packet.values)
            },
            { buffer ->
                val dimension = buffer.readResourceKey(Registries.DIMENSION)
                val pos = buffer.readBlockPos()
                val active = buffer.readBoolean()
                val throttled = buffer.readBoolean()
                val problems = buffer.readInts()
                val links = buffer.readInts()
                val events = buffer.readInts()
                val size = buffer.readVarInt()
                require(size in 0..MAX) { "Too many entries: $size" }
                val moved = LongArray(size) { buffer.readVarLong() }
                GraphStatusPacket(dimension, pos, active, throttled, problems, links, events, moved, buffer.readNbt() ?: net.minecraft.nbt.CompoundTag())
            }
        )
    }
}
