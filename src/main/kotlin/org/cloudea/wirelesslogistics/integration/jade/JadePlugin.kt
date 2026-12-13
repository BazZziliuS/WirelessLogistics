package org.cloudea.wirelesslogistics.integration.jade

import net.minecraft.ChatFormatting
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import org.cloudea.wirelesslogistics.WirelessLogistics
import org.cloudea.wirelesslogistics.block.ControllerBlock
import org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity
import org.cloudea.wirelesslogistics.config.ServerConfig
import snownee.jade.api.BlockAccessor
import snownee.jade.api.IBlockComponentProvider
import snownee.jade.api.IServerDataProvider
import snownee.jade.api.ITooltip
import snownee.jade.api.IWailaClientRegistration
import snownee.jade.api.IWailaCommonRegistration
import snownee.jade.api.IWailaPlugin
import snownee.jade.api.WailaPlugin
import snownee.jade.api.config.IPluginConfig

/** Jade finds this class by its annotation, only when Jade is installed **/
@WailaPlugin
class JadePlugin : IWailaPlugin {
    override fun register(registration: IWailaCommonRegistration) {
        registration.registerBlockDataProvider(ControllerInfo, ControllerBlockEntity::class.java)
    }

    override fun registerClient(registration: IWailaClientRegistration) {
        registration.registerBlockComponent(ControllerInfo, ControllerBlock::class.java)
    }
}

/** What a controller is doing: its graph's size, whether it runs, its redstone output and attached computers **/
object ControllerInfo : IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
    // not WirelessLogistics.id(): Jade may load this before our mod is constructed
    private val UID = ResourceLocation.fromNamespaceAndPath(WirelessLogistics.MOD_ID, "controller")

    override fun getUid() = UID

    override fun appendServerData(data: CompoundTag, accessor: BlockAccessor) {
        val tile = accessor.blockEntity as? ControllerBlockEntity ?: return
        write(tile, data)
    }

    /** What the server sends to the client for the tooltip **/
    fun write(tile: ControllerBlockEntity, data: CompoundTag) {
        val graph = tile.graph
        data.putInt("nodes", graph.nodes.size)
        data.putInt("links", graph.links.size)
        data.putInt("maxNodes", ServerConfig.maxNodes)
        data.putInt("ticks", graph.heads.size)
        data.putInt("redstone", tile.redstoneOutput)
        data.putBoolean("throttled", graph.throttled)
        data.putInt("computers", tile.computers.size)
        data.putBoolean("stopped", !tile.blockState.getValue(org.cloudea.wirelesslogistics.block.ENABLED))
        data.putString("redstoneMode", tile.graph.redstoneMode.key)
    }

    override fun appendTooltip(tooltip: ITooltip, accessor: BlockAccessor, config: IPluginConfig) {
        val data = accessor.serverData
        if (!data.contains("nodes")) return
        val nodes = data.getInt("nodes")
        tooltip.add(Component.translatable("jade.wirelesslogistics.graph", nodes, data.getInt("maxNodes"), data.getInt("links")))
        when {
            nodes == 0 -> tooltip.add(Component.translatable("jade.wirelesslogistics.empty").withStyle(ChatFormatting.GRAY))
            data.getInt("ticks") == 0 -> tooltip.add(Component.translatable("jade.wirelesslogistics.idle").withStyle(ChatFormatting.GRAY))
        }
        if (data.getBoolean("stopped"))
            tooltip.add(Component.translatable("jade.wirelesslogistics.stopped." + data.getString("redstoneMode")).withStyle(ChatFormatting.RED))
        if (data.getBoolean("throttled"))
            tooltip.add(Component.translatable("jade.wirelesslogistics.throttled").withStyle(ChatFormatting.RED))
        val redstone = data.getInt("redstone")
        if (redstone > 0) tooltip.add(Component.translatable("jade.wirelesslogistics.redstone", redstone).withStyle(ChatFormatting.RED))
        val computers = data.getInt("computers")
        if (computers > 0) tooltip.add(Component.translatable("jade.wirelesslogistics.computers", computers))
    }
}
