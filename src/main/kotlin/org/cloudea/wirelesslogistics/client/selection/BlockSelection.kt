package org.cloudea.wirelesslogistics.client.selection

import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.world.phys.BlockHitResult
import net.neoforged.neoforge.client.event.ClientTickEvent
import net.neoforged.neoforge.client.event.RenderLevelStageEvent
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickEmpty
import net.neoforged.neoforge.network.PacketDistributor
import org.cloudea.wirelesslogistics.client.editor.EditorLang
import org.cloudea.wirelesslogistics.client.screen.ControllerScreen
import org.cloudea.wirelesslogistics.config.ServerConfig
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.node.Selectable
import org.cloudea.wirelesslogistics.network.packet.SelectionPacket
import org.cloudea.wirelesslogistics.selection.ServerSelections
import org.cloudea.wirelesslogistics.util.warn

/**
 * This is used to help with selecting of blocks. Client only, see [ServerSelections] for the server half.
 */
object BlockSelection {
    internal val isReady: Boolean get() = context != null
    private var context: SelectionContext<*>? = null

    internal fun tick(event: ClientTickEvent.Post) = context?.update() ?: Unit

    internal fun render(event: RenderLevelStageEvent) {
        if (event.stage == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) context?.render(event)
    }

    internal fun clickEmpty(event: LeftClickEmpty) {
        if (isReady) {
            finish()
        }
    }

    internal fun clickBlock(event: LeftClickBlock) {
        if (event.level.isClientSide && isReady) {
            event.isCanceled = true
            if (event.action == LeftClickBlock.Action.START) finish()
        }
    }

    fun <T : Selectable> start(node: T) {
        if (isReady) {
            warn { "Attempted to start selection, while selection is in process!" }
            return
        }
        context = SelectionContext(node).start()
    }

    internal fun finish() {
        val current = context
        if (current == null) {
            warn { "Attempted to finish selection, but there is not selection context present" }
            return
        }
        context = null
        current.finish()
    }
}

/**
 * This is used to store the context needed to render/update the selection
 */
/** How far the player can reach when picking a block **/
private const val SELECTION_RANGE = 75.0

/**
 * The state of one block selection
 */
internal class SelectionContext<T>(node: T) where T : Selectable {
    // Keep the tile and node id, not the node: the graph may be rebuilt from the network while we select
    private val tile = (node as Node).graph.tile
    private val nodeId = (node as Node).id
    private var selectedPos = BlockPos.ZERO
    private var selectedFace = Direction.NORTH
    private val renderer = SelectionRenderer()

    fun start(): SelectionContext<T> {
        PacketDistributor.sendToServer(SelectionPacket(active = true))
        // This is called from inside the imgui frame, so close the editor once the frame is done
        RenderSystem.recordRenderCall { Minecraft.getInstance().setScreen(null) }
        return this
    }

    fun render(event: RenderLevelStageEvent) {
        renderer.draw(event, selectedPos, selectedFace)
    }

    private var hintTicks = 0

    fun update() {
        val player = Minecraft.getInstance().player ?: return
        val result = player.pick(SELECTION_RANGE, 0f, false) as? BlockHitResult ?: return
        val changed = result.blockPos != selectedPos || result.direction != selectedFace
        this.selectedPos = result.blockPos
        this.selectedFace = result.direction
        // what a click would pick, above the hotbar; repeated before it fades out
        if (changed || --hintTicks <= 0) {
            hintTicks = 40
            val block = player.level().getBlockState(selectedPos).block.name
            val range = ServerConfig.maxLinkDistance
            val distance = kotlin.math.sqrt(tile.blockPos.distSqr(selectedPos)).toInt()
            val message = if (range > 0 && distance > range)
                Component.translatable("selection.wirelesslogistics.too_far", block, distance, range).withStyle(ChatFormatting.RED)
            else Component.translatable("selection.wirelesslogistics.hint", block, EditorLang.face(selectedFace))
            player.displayClientMessage(message, true)
        }
    }

    fun finish() {
        val node = tile.graph.findByNodeId(nodeId) as? Selectable
        if (node == null) warn { "The node that started the selection is gone, ignoring the selection" }
        else node.finishSelection(selectedPos, selectedFace)
        tile.pushGraph()
        PacketDistributor.sendToServer(SelectionPacket(active = false))
        Minecraft.getInstance().setScreen(ControllerScreen(tile))
    }
}
