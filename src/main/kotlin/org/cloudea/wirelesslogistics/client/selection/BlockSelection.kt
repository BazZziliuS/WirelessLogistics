package org.cloudea.wirelesslogistics.client.selection

import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.world.phys.BlockHitResult
import net.neoforged.neoforge.client.event.ClientTickEvent
import net.neoforged.neoforge.client.event.RenderLevelStageEvent
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickEmpty
import net.neoforged.neoforge.network.PacketDistributor
import org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity
import org.cloudea.wirelesslogistics.client.editor.EditorLang
import org.cloudea.wirelesslogistics.client.screen.ControllerScreen
import org.cloudea.wirelesslogistics.config.ServerConfig
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.node.Selectable
import org.cloudea.wirelesslogistics.network.packet.AddBlockLinksPacket
import org.cloudea.wirelesslogistics.network.packet.PickedBlock
import org.cloudea.wirelesslogistics.network.packet.SelectionPacket
import org.cloudea.wirelesslogistics.selection.ServerSelections
import org.cloudea.wirelesslogistics.util.warn

/**
 * Picking blocks in the world. Client only, see [ServerSelections] for the server half.
 *
 * For a node (the Select button of a Block Link) a left click picks the block. Shift + left click collects more
 * blocks, Ctrl + left click on two corners collects the blocks with contents between them: each extra block gets
 * its own Block Link. Without a node (Ctrl + right click on the controller, or the editor's button) every click
 * collects; a click into the air or on the controller ends it.
 */
object BlockSelection {
    internal val isReady: Boolean get() = context != null
    private var context: SelectionContext? = null

    /** For tests: the modifier keys of the next clicks, null = the real keyboard **/
    internal var testShift: Boolean? = null
    internal var testCtrl: Boolean? = null

    internal val shift: Boolean get() = testShift ?: Screen.hasShiftDown()
    internal val ctrl: Boolean get() = testCtrl ?: Screen.hasControlDown()

    /** For tests: the blocks collected so far **/
    internal val picked: Set<BlockPos> get() = context?.picked?.keys ?: emptySet()

    internal fun tick(event: ClientTickEvent.Post) = context?.update() ?: Unit

    internal fun render(event: RenderLevelStageEvent) {
        if (event.stage == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) context?.render(event)
    }

    internal fun clickEmpty(event: LeftClickEmpty) {
        if (isReady) finish(onBlock = false)
    }

    internal fun clickBlock(event: LeftClickBlock) {
        if (event.level.isClientSide && isReady) {
            event.isCanceled = true
            if (event.action == LeftClickBlock.Action.START) context?.click(event.pos, event.face ?: Direction.UP)
        }
    }

    /** Picks a block for [node], a graph node **/
    fun <T : Selectable> start(node: T) {
        val graphNode = node as Node
        begin(SelectionContext(graphNode.graph.tile, graphNode.id, reopen = true))
    }

    /** Collects blocks for new Block Links of [tile], then reopens the editor when [reopen] **/
    fun startLinking(tile: ControllerBlockEntity, reopen: Boolean) = begin(SelectionContext(tile, null, reopen))

    private fun begin(selection: SelectionContext) {
        if (isReady) {
            warn { "Attempted to start selection, while selection is in process!" }
            return
        }
        context = selection.start()
    }

    internal fun finish(onBlock: Boolean = true) {
        val current = context
        if (current == null) {
            warn { "Attempted to finish selection, but there is not selection context present" }
            return
        }
        context = null
        current.finish(onBlock)
    }
}

/** How far the player can reach when picking a block **/
private const val SELECTION_RANGE = 75.0

/** The most blocks one selection collects **/
private const val MAX_PICKED = AddBlockLinksPacket.MAX_BLOCKS

/**
 * The state of one block selection: for the node [nodeId] of [tile], or (null) only new Block Links.
 * The tile and node id are kept, not the node: the graph may be rebuilt from the network while we select.
 */
internal class SelectionContext(private val tile: ControllerBlockEntity, private val nodeId: Int?, private val reopen: Boolean) {
    private var selectedPos = BlockPos.ZERO
    private var selectedFace = Direction.NORTH
    private val renderer = SelectionRenderer()

    /** Blocks collected for new Block Links, in the order they were picked **/
    val picked = LinkedHashMap<BlockPos, Direction>()

    /** First corner of an area (Ctrl + click), null when none **/
    private var corner: BlockPos? = null

    fun start(): SelectionContext {
        PacketDistributor.sendToServer(SelectionPacket(active = true))
        // This may be called from inside the imgui frame, so close the editor once the frame is done
        RenderSystem.recordRenderCall { if (Minecraft.getInstance().screen is ControllerScreen) Minecraft.getInstance().setScreen(null) }
        return this
    }

    fun render(event: RenderLevelStageEvent) {
        for ((pos, face) in picked) renderer.draw(event, pos, face, SelectionRenderer.PICKED)
        corner?.let { renderer.draw(event, it, selectedFace, SelectionRenderer.CORNER) }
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
            val message = when {
                range > 0 && distance > range ->
                    Component.translatable("selection.wirelesslogistics.too_far", block, distance, range).withStyle(ChatFormatting.RED)
                corner != null -> Component.translatable("selection.wirelesslogistics.corner", block)
                nodeId == null -> Component.translatable("selection.wirelesslogistics.link", block, EditorLang.face(selectedFace), picked.size)
                picked.isNotEmpty() ->
                    Component.translatable("selection.wirelesslogistics.multi", block, EditorLang.face(selectedFace), picked.size)
                else -> Component.translatable("selection.wirelesslogistics.hint", block, EditorLang.face(selectedFace))
            }
            player.displayClientMessage(message, true)
        }
    }

    /** A left click on [pos] **/
    fun click(pos: BlockPos, face: Direction) {
        selectedPos = pos.immutable()
        selectedFace = face
        hintTicks = 0
        when {
            BlockSelection.ctrl -> area(selectedPos, face)
            nodeId == null -> if (selectedPos == tile.blockPos) BlockSelection.finish(onBlock = false) else toggle(selectedPos, face)
            BlockSelection.shift -> toggle(selectedPos, face)
            else -> BlockSelection.finish(onBlock = true)
        }
    }

    private fun toggle(pos: BlockPos, face: Direction) {
        if (picked.remove(pos) == null && picked.size < MAX_PICKED && pos != tile.blockPos) picked[pos] = face
    }

    /** The first corner, then every block with contents (a block entity) in the box up to the second one **/
    private fun area(pos: BlockPos, face: Direction) {
        val first = corner
        if (first == null) {
            corner = pos
            return
        }
        corner = null
        val level = tile.level ?: return
        var looked = 0
        for (block in BlockPos.betweenClosed(first, pos)) {
            // a huge box is not searched to the end
            if (picked.size >= MAX_PICKED || ++looked > MAX_AREA) break
            if (block == tile.blockPos || level.getBlockEntity(block) == null) continue
            picked.putIfAbsent(block.immutable(), face)
        }
    }

    /** Ends the selection: [onBlock] when the click that ended it was on a block, the node takes that one **/
    fun finish(onBlock: Boolean) {
        val blocks = picked.entries.map { PickedBlock(it.key, it.value) }.toMutableList()
        if (nodeId != null) {
            val node = tile.graph.findByNodeId(nodeId) as? Selectable
            // the node gets the block the last click was on, or else the first one collected
            val own = if (onBlock) PickedBlock(selectedPos, selectedFace) else blocks.firstOrNull()
            if (node == null) warn { "The node that started the selection is gone, ignoring the selection" }
            else if (own != null) {
                node.finishSelection(own.pos, own.face)
                blocks.removeIf { it.pos == own.pos }
            }
            tile.pushGraph()
        }
        PacketDistributor.sendToServer(SelectionPacket(active = false))
        val level = tile.level
        if (blocks.isNotEmpty() && level != null) PacketDistributor.sendToServer(AddBlockLinksPacket(level.dimension(), tile.blockPos, blocks))
        if (reopen) Minecraft.getInstance().setScreen(ControllerScreen(tile))
    }

    private companion object {
        /** Blocks of an area looked at, at most **/
        const val MAX_AREA = 32 * 32 * 32
    }
}
