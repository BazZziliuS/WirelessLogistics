package org.cloudea.wirelesslogistics.client.selection

import net.minecraft.ChatFormatting
import net.minecraft.Util
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.neoforged.neoforge.client.event.RenderLevelStageEvent
import org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity
import org.cloudea.wirelesslogistics.config.ServerConfig
import org.cloudea.wirelesslogistics.graph.node.world.BlockNode
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * "Show in world": for a few seconds the blocks a controller is linked to light up (green in range, red too far),
 * with a line from the controller to each one, and the edge of the controller's range is drawn as circles.
 */
object LinkHighlight {
    private const val DURATION = 10_000L

    private class Target(val pos: BlockPos, val face: Direction, val inRange: Boolean)

    private var controller: BlockPos? = null
    private var dimension: Any? = null
    private var targets: List<Target> = emptyList()
    private var range = 0
    private var until = 0L
    private val overlay = WorldOverlay()

    /** Starts the highlight for the links of [tile], and tells the player what they see **/
    fun show(tile: ControllerBlockEntity) {
        val center = tile.blockPos
        range = ServerConfig.maxLinkDistance
        targets = tile.graph.nodes.filterIsInstance<BlockNode>().mapNotNull { node ->
            val pos = node.Position.value as? BlockPos ?: return@mapNotNull null
            val face = node.Face.value as? Direction ?: Direction.NORTH
            Target(pos, face, range <= 0 || center.distSqr(pos) <= range.toDouble() * range)
        }.distinctBy { it.pos to it.face }
        controller = center
        dimension = tile.level?.dimension()
        until = Util.getMillis() + DURATION

        val far = targets.count { !it.inRange }
        val message = if (range > 0) Component.translatable("highlight.wirelesslogistics.shown", targets.size, range)
        else Component.translatable("highlight.wirelesslogistics.shown_unlimited", targets.size)
        if (far > 0) message.append(Component.translatable("highlight.wirelesslogistics.far", far).withStyle(ChatFormatting.RED))
        Minecraft.getInstance().player?.displayClientMessage(message, true)
    }

    fun hide() {
        until = 0
    }

    internal fun render(event: RenderLevelStageEvent) {
        if (event.stage != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return
        val now = Util.getMillis()
        if (now > until) return
        val center = controller ?: return
        val level = Minecraft.getInstance().level ?: return
        if (level.dimension() != dimension) return
        // fades out over the last second
        val fade = ((until - now) / 1000f).coerceAtMost(1f)
        val pulse = 0.5f + 0.5f * sin(now / 250.0).toFloat()
        val cx = center.x + 0.5f
        val cy = center.y + 0.5f
        val cz = center.z + 0.5f

        overlay.draw(event) {
            for (target in targets) {
                val color = if (target.inRange) LINKED else SelectionRenderer.ERROR
                face(target.pos, target.face, color, (0.2f + 0.2f * pulse) * fade)
            }
            // the controller is a rack two blocks tall
            outline(center, CONTROLLER, fade, height = 2)
            for (target in targets) {
                val color = if (target.inRange) LINKED else SelectionRenderer.ERROR
                outline(target.pos, color, 0.95f * fade)
                faceFrame(target.pos, target.face, color, fade)
                line(cx, cy, cz, target.pos.x + 0.5f, target.pos.y + 0.5f, target.pos.z + 0.5f, color, 0.6f * fade)
            }
            if (range > 0) {
                // the range is a sphere: its equator, and where it meets the player's feet level
                circle(cx, cy, cz, range.toFloat(), RANGE, 0.8f * fade)
                val player = Minecraft.getInstance().player
                if (player != null) {
                    val dy = (player.y - cy).toFloat()
                    if (dy * dy < range * range && kotlin.math.abs(dy) > 2f) {
                        circle(cx, player.y.toFloat() + 0.05f, cz, sqrt(range * range - dy * dy), RANGE, 0.5f * fade)
                    }
                }
            }
        }
    }

    private const val LINKED = 0x5FD068
    private const val CONTROLLER = 0x4C8DFF
    private const val RANGE = 0x7FB2FF
}
