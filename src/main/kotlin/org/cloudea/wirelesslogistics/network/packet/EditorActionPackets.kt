package org.cloudea.wirelesslogistics.network.packet

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.Registries
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceKey
import net.minecraft.world.level.Level
import org.cloudea.wirelesslogistics.WirelessLogistics

/** The editor's "step" of a paused graph: every Tick node of the controller at [pos] fires once **/
data class GraphStepPacket(val dimension: ResourceKey<Level>, val pos: BlockPos) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<GraphStepPacket> = TYPE

    companion object {
        @JvmField
        val TYPE = CustomPacketPayload.Type<GraphStepPacket>(WirelessLogistics.id("graph_step"))

        @JvmField
        val STREAM_CODEC: StreamCodec<FriendlyByteBuf, GraphStepPacket> = StreamCodec.composite(
            ResourceKey.streamCodec(Registries.DIMENSION), GraphStepPacket::dimension,
            BlockPos.STREAM_CODEC, GraphStepPacket::pos,
            ::GraphStepPacket
        )
    }
}

/** One block picked in the world: where and which side **/
data class PickedBlock(val pos: BlockPos, val face: Direction)

/**
 * Blocks picked in the world for the controller at [pos]: the server adds a Block Link for each one the graph does
 * not link yet. The editor places the new nodes when it opens.
 */
data class AddBlockLinksPacket(val dimension: ResourceKey<Level>, val pos: BlockPos, val blocks: List<PickedBlock>) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<AddBlockLinksPacket> = TYPE

    companion object {
        /** More than a graph should get in one go **/
        const val MAX_BLOCKS = 64

        @JvmField
        val TYPE = CustomPacketPayload.Type<AddBlockLinksPacket>(WirelessLogistics.id("add_block_links"))

        @JvmField
        val STREAM_CODEC: StreamCodec<FriendlyByteBuf, AddBlockLinksPacket> = StreamCodec.of(
            { buffer, packet ->
                buffer.writeResourceKey(packet.dimension)
                buffer.writeBlockPos(packet.pos)
                buffer.writeVarInt(packet.blocks.size)
                for (block in packet.blocks) {
                    buffer.writeBlockPos(block.pos)
                    buffer.writeEnum(block.face)
                }
            },
            { buffer ->
                val dimension = buffer.readResourceKey(Registries.DIMENSION)
                val pos = buffer.readBlockPos()
                val size = buffer.readVarInt()
                require(size in 0..MAX_BLOCKS) { "Too many blocks: $size" }
                AddBlockLinksPacket(dimension, pos, List(size) { PickedBlock(buffer.readBlockPos(), buffer.readEnum(Direction::class.java)) })
            }
        )
    }
}
