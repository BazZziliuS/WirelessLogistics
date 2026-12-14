package org.cloudea.wirelesslogistics.client.selection

import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.BufferBuilder
import com.mojang.blaze3d.vertex.BufferUploader
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.Tesselator
import com.mojang.blaze3d.vertex.VertexFormat
import net.minecraft.client.renderer.GameRenderer
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.neoforged.neoforge.client.event.RenderLevelStageEvent
import org.joml.Matrix4f
import kotlin.math.cos
import kotlin.math.sin

/**
 * Translucent shapes drawn over the world and through blocks: block outlines, filled faces, lines and circles.
 * Collect them in [draw], they are sent to the GPU in two batches (fills, then lines).
 */
internal class WorldOverlay {
    private val matrix = Matrix4f()
    private var fills: BufferBuilder? = null
    private var lines: BufferBuilder? = null

    fun draw(event: RenderLevelStageEvent, lineWidth: Float = 2.5f, shapes: WorldOverlay.() -> Unit) {
        val camera = event.camera.position
        matrix.translation(-camera.x.toFloat(), -camera.y.toFloat(), -camera.z.toFloat())
        val modelView = RenderSystem.getModelViewStack()
        modelView.pushMatrix()
        modelView.set(event.modelViewMatrix)
        RenderSystem.applyModelViewMatrix()
        RenderSystem.setShader(GameRenderer::getPositionColorShader)
        RenderSystem.enableBlend()
        RenderSystem.defaultBlendFunc()
        RenderSystem.disableDepthTest()
        RenderSystem.disableCull()
        RenderSystem.depthMask(false)

        fills = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR)
        shapes()
        fills?.build()?.let(BufferUploader::drawWithShader)
        fills = null
        lines?.let { builder ->
            RenderSystem.lineWidth(lineWidth)
            builder.build()?.let(BufferUploader::drawWithShader)
            RenderSystem.lineWidth(1f)
        }
        lines = null

        RenderSystem.depthMask(true)
        RenderSystem.enableCull()
        RenderSystem.enableDepthTest()
        RenderSystem.disableBlend()
        modelView.popMatrix()
        RenderSystem.applyModelViewMatrix()
    }

    // two Tesselator buffers can't be open at once: lines go to their own builder, fills are flushed first
    private fun lineBuilder(): BufferBuilder {
        lines?.let { return it }
        fills?.build()?.let(BufferUploader::drawWithShader)
        fills = null
        return Tesselator.getInstance().begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR).also { lines = it }
    }

    fun line(x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float, rgb: Int, alpha: Float) {
        val builder = lineBuilder()
        builder.vertex(x1, y1, z1, rgb, alpha)
        builder.vertex(x2, y2, z2, rgb, alpha)
    }

    /** The 12 edges of a block **/
    fun outline(pos: BlockPos, rgb: Int, alpha: Float, grow: Float = 0.002f, height: Int = 1) {
        val x0 = pos.x - grow
        val y0 = pos.y - grow
        val z0 = pos.z - grow
        val x1 = pos.x + 1 + grow
        val y1 = pos.y + height + grow
        val z1 = pos.z + 1 + grow
        for (y in floatArrayOf(y0, y1)) for (z in floatArrayOf(z0, z1)) line(x0, y, z, x1, y, z, rgb, alpha)
        for (x in floatArrayOf(x0, x1)) for (z in floatArrayOf(z0, z1)) line(x, y0, z, x, y1, z, rgb, alpha)
        for (x in floatArrayOf(x0, x1)) for (y in floatArrayOf(y0, y1)) line(x, y, z0, x, y, z1, rgb, alpha)
    }

    /** [face] of a block filled, [shrink] towards its center **/
    fun face(pos: BlockPos, face: Direction, rgb: Int, alpha: Float, shrink: Float = 0f) {
        // after lines were started the fills need a new batch
        val builder = fills ?: Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR).also {
            lines?.build()?.let { mesh -> RenderSystem.lineWidth(2.5f); BufferUploader.drawWithShader(mesh); RenderSystem.lineWidth(1f) }
            lines = null
            fills = it
        }
        corners(pos, face, shrink) { x, y, z -> builder.vertex(x, y, z, rgb, alpha) }
    }

    /** [face] of a block framed, a little inside its edges **/
    fun faceFrame(pos: BlockPos, face: Direction, rgb: Int, alpha: Float, shrink: Float = 0.08f) {
        val points = ArrayList<FloatArray>(4)
        corners(pos, face, shrink) { x, y, z -> points += floatArrayOf(x, y, z) }
        for (i in points.indices) {
            val a = points[i]
            val b = points[(i + 1) % points.size]
            line(a[0], a[1], a[2], b[0], b[1], b[2], rgb, alpha)
        }
    }

    /** A horizontal circle **/
    fun circle(x: Float, y: Float, z: Float, radius: Float, rgb: Int, alpha: Float, segments: Int = 96) {
        for (i in 0 until segments) {
            val a = (i * 2 * Math.PI / segments)
            val b = ((i + 1) * 2 * Math.PI / segments)
            line(
                x + radius * cos(a).toFloat(), y, z + radius * sin(a).toFloat(),
                x + radius * cos(b).toFloat(), y, z + radius * sin(b).toFloat(), rgb, alpha
            )
        }
    }

    private fun corners(pos: BlockPos, face: Direction, shrink: Float, vertex: (Float, Float, Float) -> Unit) {
        val x0 = pos.x.toFloat()
        val y0 = pos.y.toFloat()
        val z0 = pos.z.toFloat()
        val out = 0.003f
        val lo = shrink
        val hi = 1f - shrink
        for ((u, v) in listOf(lo to lo, hi to lo, hi to hi, lo to hi)) {
            when (face) {
                Direction.NORTH -> vertex(x0 + u, y0 + v, z0 - out)
                Direction.SOUTH -> vertex(x0 + u, y0 + v, z0 + 1 + out)
                Direction.WEST -> vertex(x0 - out, y0 + v, z0 + u)
                Direction.EAST -> vertex(x0 + 1 + out, y0 + v, z0 + u)
                Direction.DOWN -> vertex(x0 + u, y0 - out, z0 + v)
                Direction.UP -> vertex(x0 + u, y0 + 1 + out, z0 + v)
            }
        }
    }

    private fun BufferBuilder.vertex(x: Float, y: Float, z: Float, rgb: Int, alpha: Float) {
        addVertex(matrix, x, y, z).setColor((rgb shr 16 and 0xFF) / 255f, (rgb shr 8 and 0xFF) / 255f, (rgb and 0xFF) / 255f, alpha)
    }
}
