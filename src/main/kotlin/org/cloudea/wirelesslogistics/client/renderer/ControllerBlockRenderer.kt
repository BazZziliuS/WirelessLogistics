package org.cloudea.wirelesslogistics.client.renderer

import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider
import net.minecraft.world.phys.AABB
import org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity
import org.cloudea.wirelesslogistics.config.ClientConfig
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Wireless signal waves rising from the antenna of the logistics controller: rings that grow and fade, the
 * controller talking to the blocks it is linked to.
 */
class ControllerBlockRenderer(@Suppress("UNUSED_PARAMETER") context: BlockEntityRendererProvider.Context) :
    BlockEntityRenderer<ControllerBlockEntity> {

    override fun render(
        tile: ControllerBlockEntity,
        partialTicks: Float,
        stack: PoseStack,
        source: MultiBufferSource,
        packedLight: Int,
        packedOverlay: Int
    ) {
        // switched off by redstone: no signal
        if (!ClientConfig.renderSignal || !tile.blockState.getValue(org.cloudea.wirelesslogistics.block.ENABLED)) return
        val level = tile.level ?: return
        val time = level.gameTime + partialTicks
        val lines = source.getBuffer(RenderType.lines())
        val pose = stack.last()
        for (wave in 0 until WAVES) {
            // 0..1 through the life of a wave, the waves follow each other evenly
            val t = ((time / PERIOD + wave.toFloat() / WAVES) % 1f)
            val radius = 0.12f + t * 0.55f
            val y = 1.0f + t * 0.22f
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

    /** The waves reach above the block **/
    override fun getRenderBoundingBox(blockEntity: ControllerBlockEntity): AABB =
        AABB(blockEntity.blockPos).expandTowards(0.0, 0.5, 0.0)

    override fun getViewDistance(): Int = ClientConfig.signalRenderDistance

    private companion object {
        const val WAVES = 3
        const val PERIOD = 40f
        const val SEGMENTS = 24
        // the editor's accent blue
        const val R = 0x4C / 255f
        const val G = 0x8D / 255f
        const val B = 0xFF / 255f
    }
}
