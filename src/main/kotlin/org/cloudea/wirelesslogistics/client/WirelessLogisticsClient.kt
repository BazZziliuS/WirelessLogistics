package org.cloudea.wirelesslogistics.client

import net.minecraft.client.Minecraft
import net.neoforged.bus.api.IEventBus
import net.neoforged.fml.ModContainer
import net.neoforged.neoforge.client.event.ClientTickEvent
import net.neoforged.neoforge.client.event.EntityRenderersEvent
import net.neoforged.neoforge.client.event.RenderFrameEvent
import net.neoforged.neoforge.client.event.RenderLevelStageEvent
import net.neoforged.neoforge.client.gui.ConfigurationScreen
import net.neoforged.neoforge.client.gui.IConfigScreenFactory
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent
import org.cloudea.wirelesslogistics.client.renderer.ControllerBlockRenderer
import org.cloudea.wirelesslogistics.client.screen.ControllerScreen
import org.cloudea.wirelesslogistics.client.selection.BlockSelection
import org.cloudea.wirelesslogistics.integration.guideme.GuideCompat
import org.cloudea.wirelesslogistics.registry.ModBlockEntities

/**
 * Client side setup. Only called on the physical client.
 */
object WirelessLogisticsClient {
    fun init(container: ModContainer, modBus: IEventBus, gameBus: IEventBus) {
        modBus.addListener(::registerRenderers)
        // the config screen of the mod list (Mods -> Wireless Logistics -> Config)
        container.registerExtensionPoint(IConfigScreenFactory::class.java, IConfigScreenFactory { mod, parent -> ConfigurationScreen(mod, parent) })
        GuideCompat.register()
        // imgui is drawn on top of the finished frame, see ControllerScreen.renderImGui
        gameBus.addListener(RenderFrameEvent.Post::class.java) {
            (Minecraft.getInstance().screen as? ControllerScreen)?.renderImGui()
        }
        gameBus.addListener(ClientTickEvent.Post::class.java, BlockSelection::tick)
        gameBus.addListener(RenderLevelStageEvent::class.java, BlockSelection::render)
        gameBus.addListener(RenderLevelStageEvent::class.java, org.cloudea.wirelesslogistics.client.selection.LinkHighlight::render)
        gameBus.addListener(PlayerInteractEvent.LeftClickBlock::class.java, BlockSelection::clickBlock)
        gameBus.addListener(PlayerInteractEvent.LeftClickEmpty::class.java, BlockSelection::clickEmpty)
    }

    private fun registerRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        event.registerBlockEntityRenderer(ModBlockEntities.CONTROLLER.get(), ::ControllerBlockRenderer)
    }
}
