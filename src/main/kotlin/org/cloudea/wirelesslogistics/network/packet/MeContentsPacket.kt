package org.cloudea.wirelesslogistics.network.packet

import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceKey
import net.minecraft.world.level.Level
import org.cloudea.wirelesslogistics.WirelessLogistics

/** Asks what the ME network of node [nodeId] of the controller at [pos] holds and can craft, for the item search **/
data class MeContentsRequestPacket(val dimension: ResourceKey<Level>, val pos: BlockPos, val nodeId: Int) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<MeContentsRequestPacket> = TYPE

    companion object {
        @JvmField
        val TYPE = CustomPacketPayload.Type<MeContentsRequestPacket>(WirelessLogistics.id("me_contents_request"))

        @JvmField
        val STREAM_CODEC: StreamCodec<FriendlyByteBuf, MeContentsRequestPacket> = StreamCodec.composite(
            ResourceKey.streamCodec(Registries.DIMENSION), MeContentsRequestPacket::dimension,
            BlockPos.STREAM_CODEC, MeContentsRequestPacket::pos,
            ByteBufCodecs.VAR_INT, MeContentsRequestPacket::nodeId,
            ::MeContentsRequestPacket
        )
    }
}

/** One item or fluid of a network: its id, how much is stored (items, or mB) and whether it can be crafted **/
data class MeContentsEntry(val id: String, val fluid: Boolean, val amount: Long, val craftable: Boolean) {
    companion object {
        @JvmField
        val STREAM_CODEC: StreamCodec<FriendlyByteBuf, MeContentsEntry> = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(256), MeContentsEntry::id,
            ByteBufCodecs.BOOL, MeContentsEntry::fluid,
            ByteBufCodecs.VAR_LONG, MeContentsEntry::amount,
            ByteBufCodecs.BOOL, MeContentsEntry::craftable,
            ::MeContentsEntry
        )
    }
}

/** The answer to a [MeContentsRequestPacket]; [online] is false when the node reaches no powered network **/
data class MeContentsPacket(val nodeId: Int, val online: Boolean, val entries: List<MeContentsEntry>) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<MeContentsPacket> = TYPE

    companion object {
        /** Most entries sent: a big network still answers in one small packet **/
        const val MAX_ENTRIES = 4096

        @JvmField
        val TYPE = CustomPacketPayload.Type<MeContentsPacket>(WirelessLogistics.id("me_contents"))

        @JvmField
        val STREAM_CODEC: StreamCodec<FriendlyByteBuf, MeContentsPacket> = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, MeContentsPacket::nodeId,
            ByteBufCodecs.BOOL, MeContentsPacket::online,
            MeContentsEntry.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_ENTRIES)), MeContentsPacket::entries,
            ::MeContentsPacket
        )
    }
}
