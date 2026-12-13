package org.cloudea.wirelesslogistics

import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.CreativeModeTabs
import net.neoforged.api.distmarker.Dist
import net.neoforged.fml.ModLoadingContext
import net.neoforged.fml.common.Mod
import net.neoforged.fml.config.ModConfig
import net.neoforged.fml.loading.FMLEnvironment
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent
import org.cloudea.wirelesslogistics.client.WirelessLogisticsClient
import org.cloudea.wirelesslogistics.config.ClientConfig
import org.cloudea.wirelesslogistics.config.ServerConfig
import org.cloudea.wirelesslogistics.network.EditorSessions
import org.cloudea.wirelesslogistics.network.ModNetwork
import org.cloudea.wirelesslogistics.registry.ModBlockEntities
import org.cloudea.wirelesslogistics.registry.ModBlocks
import org.cloudea.wirelesslogistics.registry.ModItems
import org.cloudea.wirelesslogistics.selection.ServerSelections
import thedarkcolour.kotlinforforge.neoforge.forge.MOD_BUS

/**
 * Mod entry point: wires the registries, the network and the event listeners.
 */
@Mod(WirelessLogistics.MOD_ID)
object WirelessLogistics {
    const val MOD_ID = "wirelesslogistics"

    fun id(path: String): ResourceLocation = ResourceLocation.fromNamespaceAndPath(MOD_ID, path)

    init {
        ModBlocks.REGISTER.register(MOD_BUS)
        ModItems.REGISTER.register(MOD_BUS)
        ModBlockEntities.REGISTER.register(MOD_BUS)
        val container = ModLoadingContext.get().activeContainer
        container.registerConfig(ModConfig.Type.SERVER, ServerConfig.SPEC)
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC)
        MOD_BUS.addListener(ServerConfig::onConfigChanged)
        MOD_BUS.addListener(ModNetwork::register)
        MOD_BUS.addListener(::addToCreativeTabs)
        // the controller is a CC: Tweaked peripheral when that mod is installed
        MOD_BUS.addListener(org.cloudea.wirelesslogistics.integration.computercraft.ComputerCraftCompat::registerCapabilities)
        NeoForge.EVENT_BUS.addListener(ServerSelections::onLeftClickBlock)
        NeoForge.EVENT_BUS.addListener(EditorSessions::onLogout)

        if (FMLEnvironment.dist == Dist.CLIENT) WirelessLogisticsClient.init(container, MOD_BUS, NeoForge.EVENT_BUS)
    }

    private fun addToCreativeTabs(event: BuildCreativeModeTabContentsEvent) {
        if (event.tabKey == CreativeModeTabs.FUNCTIONAL_BLOCKS) event.accept(ModItems.CONTROLLER.get())
    }
}
