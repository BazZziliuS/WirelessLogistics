package org.cloudea.wirelesslogistics.client.selection

import net.minecraft.Util
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.neoforged.neoforge.client.event.RenderLevelStageEvent
import kotlin.math.sin

/**
 * Shows what a block selection would pick, visible through other blocks: the outline of the block, and the
 * chosen face filled and framed, gently pulsing so it stands out from the world.
 */
internal class SelectionRenderer {
    private val overlay = WorldOverlay()

    fun draw(event: RenderLevelStageEvent, pos: BlockPos, face: Direction, color: Int = FACE) {
        val pulse = 0.5f + 0.5f * sin(Util.getMillis() / 250.0).toFloat()
        overlay.draw(event) {
            face(pos, face, color, 0.22f + 0.18f * pulse)
            outline(pos, OUTLINE, 0.9f)
            faceFrame(pos, face, color, 1f)
        }
    }

    companion object {
        /** Selected face, the editor's accent blue **/
        const val FACE = 0x4C8DFF
        /** Outline of the block **/
        const val OUTLINE = 0xFFFFFF
        /** Something out of reach **/
        const val ERROR = 0xFF5555
        /** Blocks collected for new Block Links **/
        const val PICKED = 0x5FD068
        /** The first corner of an area **/
        const val CORNER = 0xF5B342
    }
}
