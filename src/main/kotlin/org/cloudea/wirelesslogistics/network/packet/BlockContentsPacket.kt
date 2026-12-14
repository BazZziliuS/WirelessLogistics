package org.cloudea.wirelesslogistics.network.packet

import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceKey
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import org.cloudea.wirelesslogistics.WirelessLogistics

/** Asks what the blocks linked to node [nodeId] of the controller at [pos] hold, for the item search **/
data class BlockContentsRequestPacket(val dimension: ResourceKey<Level>, val pos: BlockPos, val nodeId: Int) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<BlockContentsRequestPacket> = TYPE

    companion object {
        @JvmField
        val TYPE = CustomPacketPayload.Type<BlockContentsRequestPacket>(WirelessLogistics.id("block_contents_request"))

        @JvmField
        val STREAM_CODEC: StreamCodec<FriendlyByteBuf, BlockContentsRequestPacket> = StreamCodec.composite(
            ResourceKey.streamCodec(Registries.DIMENSION), BlockContentsRequestPacket::dimension,
            BlockPos.STREAM_CODEC, BlockContentsRequestPacket::pos,
            ByteBufCodecs.VAR_INT, BlockContentsRequestPacket::nodeId,
            ::BlockContentsRequestPacket
        )
    }
}

/** One kind of item in the linked blocks: the item with its data (count 1) and how many there are **/
data class BlockContentsEntry(val stack: ItemStack, val count: Int) {
    companion object {
        @JvmField
        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, BlockContentsEntry> = StreamCodec.composite(
            ItemStack.STREAM_CODEC, BlockContentsEntry::stack,
            ByteBufCodecs.VAR_INT, BlockContentsEntry::count,
            ::BlockContentsEntry
        )
    }
}

/** The answer to a [BlockContentsRequestPacket] **/
data class BlockContentsPacket(val nodeId: Int, val entries: List<BlockContentsEntry>) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<BlockContentsPacket> = TYPE

    companion object {
        /** Most kinds of items sent: a few big chests, not a whole storage system **/
        const val MAX_ENTRIES = 512

        @JvmField
        val TYPE = CustomPacketPayload.Type<BlockContentsPacket>(WirelessLogistics.id("block_contents"))

        @JvmField
        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, BlockContentsPacket> = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BlockContentsPacket::nodeId,
            BlockContentsEntry.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_ENTRIES)), BlockContentsPacket::entries,
            ::BlockContentsPacket
        )
    }
}
