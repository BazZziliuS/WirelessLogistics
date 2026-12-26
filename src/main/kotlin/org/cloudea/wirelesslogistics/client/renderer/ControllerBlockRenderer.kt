package org.cloudea.wirelesslogistics.client.renderer

import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.phys.AABB
import org.cloudea.wirelesslogistics.WirelessLogistics
import org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity
import org.cloudea.wirelesslogistics.config.ClientConfig
import software.bernie.geckolib.animation.AnimationState
import software.bernie.geckolib.model.DefaultedBlockGeoModel
import software.bernie.geckolib.renderer.GeoBlockRenderer
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** The model of the logistics controller (GeckoLib, see tools/controller_model): geometry, texture and animations **/
internal val CONTROLLER_MODEL: ResourceLocation = WirelessLogistics.id("logistics_controller")

/**
 * Draws the logistics controller: its animated model, the parts of its texture that glow in the dark (the
 * `_glowmask` texture) and the wireless signal waves rising from its antenna while the graph runs.
 */
class ControllerBlockRenderer(@Suppress("UNUSED_PARAMETER") context: BlockEntityRendererProvider.Context) :
    GeoBlockRenderer<ControllerBlockEntity>(ControllerGeoModel) {

    init {
        addRenderLayer(AutoGlowingGeoLayer(this))
    }

    override fun render(
        tile: ControllerBlockEntity,
        partialTick: Float,
        stack: PoseStack,
        source: MultiBufferSource,
        packedLight: Int,
        packedOverlay: Int
    ) {
        super.render(tile, partialTick, stack, source, packedLight, packedOverlay)
        SignalWaves.render(tile, partialTick, stack, source)
    }

    /** The rack is two blocks tall, the waves reach above it **/
    override fun getRenderBoundingBox(blockEntity: ControllerBlockEntity): AABB =
        AABB(blockEntity.blockPos).expandTowards(0.0, 1.5, 0.0)
}

/** The model; without its top half (a controller from before it was two blocks tall, no room above) it is only the cabinet **/
private object ControllerGeoModel : DefaultedBlockGeoModel<ControllerBlockEntity>(CONTROLLER_MODEL) {
    override fun setCustomAnimations(animatable: ControllerBlockEntity, instanceId: Long, state: AnimationState<ControllerBlockEntity>) {
        super.setCustomAnimations(animatable, instanceId, state)
        getBone("upper").ifPresent { it.isHidden = !animatable.hasTop }
    }
}

/** Rings that rise from the antenna, grow and fade: the controller talking to the blocks it is linked to **/
private object SignalWaves {
    fun render(tile: ControllerBlockEntity, partialTicks: Float, stack: PoseStack, source: MultiBufferSource) {
        // switched off by redstone or paused: no signal
        if (!ClientConfig.renderSignal || !tile.blockState.getValue(org.cloudea.wirelesslogistics.block.ENABLED)) return
        val level = tile.level ?: return
        // a copy drawn by another mod (the preview of Building Gadgets 2) is not in the world: its buffer takes the
        // texture out of every render type, lines have none and the game crashed
        if (level.getBlockEntity(tile.blockPos) !== tile) return
        val distance = ClientConfig.signalRenderDistance.toDouble()
        if (Minecraft.getInstance().gameRenderer.mainCamera.position.distanceToSqr(tile.blockPos.center) > distance * distance) return
        val time = level.gameTime + partialTicks
        // from the emitter on the top, or from the cabinet when there is no top
        val top = if (tile.hasTop) 2.0f else 1.0f
        val lines = source.getBuffer(RenderType.lines())
        val pose = stack.last()
        for (wave in 0 until WAVES) {
            // 0..1 through the life of a wave, the waves follow each other evenly
            val t = ((time / PERIOD + wave.toFloat() / WAVES) % 1f)
            val radius = 0.12f + t * 0.55f
            val y = top + t * 0.22f
            val alpha = (1f - t) * (1f - t) * 0.9f
            for (i in 0 until SEGMENTS) {
                val a = (i * 2 * Math.PI / SEGMENTS)
                val b = ((i + 1) * 2 * Math.PI / SEGMENTS)
                val x1 = 0.5f + radius * cos(a).toFloat()
                val z1 = 0.5f + radius * sin(a).toFloat()
                val x2 = 0.5f + radius * cos(b).toFloat()
                val z2 = 0.5f + radius * sin(b).toFloat()
                var nx = x2 - x1
                var nz = z2 - z1
                val length = sqrt(nx * nx + nz * nz)
                nx /= length
                nz /= length
                lines.addVertex(pose, x1, y, z1).setColor(R, G, B, alpha).setNormal(pose, nx, 0f, nz)
                lines.addVertex(pose, x2, y, z2).setColor(R, G, B, alpha).setNormal(pose, nx, 0f, nz)
            }
        }
    }

    const val WAVES = 3
    const val PERIOD = 40f
    const val SEGMENTS = 24
    // the editor's accent blue
    const val R = 0x4C / 255f
    const val G = 0x8D / 255f
    const val B = 0xFF / 255f
}
