package org.cloudea.wirelesslogistics.client.renderer

import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer
import org.cloudea.wirelesslogistics.item.ControllerBlockItem
import software.bernie.geckolib.animatable.client.GeoRenderProvider
import software.bernie.geckolib.model.DefaultedBlockGeoModel
import software.bernie.geckolib.renderer.GeoItemRenderer
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer

/** The controller as an item: the same model as the block, unfolded, with its glow **/
internal object ControllerItemRenderer : GeoRenderProvider {
    private val renderer by lazy {
        GeoItemRenderer<ControllerBlockItem>(DefaultedBlockGeoModel(CONTROLLER_MODEL)).also { it.addRenderLayer(AutoGlowingGeoLayer(it)) }
    }

    override fun getGeoItemRenderer(): BlockEntityWithoutLevelRenderer = renderer
}
