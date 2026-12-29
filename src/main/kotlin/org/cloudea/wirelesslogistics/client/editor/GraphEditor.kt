package org.cloudea.wirelesslogistics.client.editor

import imgui.ImGui
import imgui.extension.imnodes.ImNodes
import imgui.extension.imnodes.ImNodesContext
import imgui.extension.imnodes.flag.ImNodesColorStyle
import imgui.extension.imnodes.flag.ImNodesMiniMapLocation
import imgui.flag.ImGuiCol
import imgui.flag.ImGuiFocusedFlags
import imgui.flag.ImGuiInputTextFlags
import imgui.flag.ImGuiMouseButton
import imgui.flag.ImGuiStyleVar
import imgui.type.ImInt
import imgui.type.ImString
import org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity
import org.cloudea.wirelesslogistics.client.imgui.Gui
import org.cloudea.wirelesslogistics.client.imgui.Icons
import org.cloudea.wirelesslogistics.client.imgui.Theme
import org.cloudea.wirelesslogistics.client.imgui.dp
import org.cloudea.wirelesslogistics.client.imgui.textWidth
import org.cloudea.wirelesslogistics.config.ClientConfig
import org.cloudea.wirelesslogistics.config.ServerConfig
import org.cloudea.wirelesslogistics.graph.Graph
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.node.utilities.VarNode
import org.cloudea.wirelesslogistics.graph.pin.Pin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.registry.NodeType
import org.lwjgl.glfw.GLFW
import java.util.Queue
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import net.minecraft.client.Minecraft
import net.minecraft.nbt.CompoundTag

/**
 * The node canvas: draws the graph with imnodes and turns the player's input into graph changes.
 */
class GraphEditor(private val tile: ControllerBlockEntity, private val context: ImNodesContext) {
    private val graph: Graph get() = tile.graph
    private val linkStart = ImInt()
    private val linkEnd = ImInt()
    private val search = ImString(64)
    private val openedAt = System.currentTimeMillis()

    /** Screen rectangle of the canvas, from the last frame **/
    internal var canvasX = 0f
        private set
    internal var canvasY = 0f
        private set
    internal var canvasWidth = 0f
        private set
    internal var canvasHeight = 0f
        private set

    var showMiniMap = ClientConfig.showMiniMap

    /** Zoom of the canvas, 1 = the normal UI size **/
    var zoom = ClientConfig.zoom.coerceIn(ClientConfig.MIN_ZOOM, ClientConfig.MAX_ZOOM)
        private set

    /** A note for the status bar (refused changes, limits), until [messageUntil] **/
    var message: String? = null
        private set
    var messageIsError = false
        private set
    private var messageUntil = 0L

    /** Pin a link was dragged from and dropped on the empty canvas, new nodes get connected to it **/
    private var droppedFrom: Pin? = null

    /** The pins of the selected nodes that go along with [droppedFrom], see [groupOf] **/
    private var droppedGroup: List<Pin> = emptyList()

    /** While a link is dragged from a node of the selection: its pin and the same pins of the other selected nodes **/
    private var draggedPins: List<Pin> = emptyList()

    /** The pin under the mouse in the last frame: imnodes only tells it after the editor **/
    private var hoveredPin = -1

    /** Where the "add node" menu was opened, new nodes go there **/
    private var menuX = 0f
    private var menuY = 0f

    /** Last time the graph was sent to the server, for the status bar **/
    var lastSync = 0L
        private set

    /** Comment frames behind the nodes **/
    internal val frames = FrameLayer(this) { graph }
    internal val optimizer = OptimizerWindow(this) { graph }
    private var frameEdited = false

    /** Problems and activity, sent by the server once a second while the editor is open **/
    val status = GraphStatusView()

    /** Tasks that need the node editor context of this screen, run at the start of the next frame (used by tests) **/
    internal val frameTasks: Queue<() -> Unit> = ConcurrentLinkedQueue()

    /** The selection: what imnodes selected (a click, a box) and the nodes picked with Ctrl + click **/
    val selectedNodes: IntArray
        get() {
            val own = imnodesSelection()
            if (picked.isEmpty()) return own
            picked.retainAll { graph.findByNodeId(it) != null }
            return (own.toList() + picked).distinct().toIntArray()
        }

    private fun imnodesSelection(): IntArray {
        val count = ImNodes.numSelectedNodes()
        return if (count > 0) IntArray(count).also(ImNodes::getSelectedNodes) else IntArray(0)
    }

    /**
     * Nodes added to the selection with Ctrl + click. imgui-java's imnodes can neither select a node nor toggle one,
     * so the editor keeps these itself, outlines them and moves them along when one of the selection is dragged.
     */
    private val picked = LinkedHashSet<Int>()

    /** What imnodes had selected before this frame's clicks **/
    private var previousSelection = IntArray(0)

    /** Forgets the Ctrl + click selection, e.g. after a delete or an undo **/
    fun clearPicked() = picked.clear()

    private val selectedLinks: IntArray
        get() {
            val count = ImNodes.numSelectedLinks()
            return if (count > 0) IntArray(count).also(ImNodes::getSelectedLinks) else IntArray(0)
        }

    /** Draws the canvas into the current window, filling the available space **/
    fun render() {
        while (true) (frameTasks.poll() ?: break).invoke()
        previousSelection = imnodesSelection()
        canvasX = ImGui.getCursorScreenPosX()
        canvasY = ImGui.getCursorScreenPosY()
        canvasWidth = ImGui.getContentRegionAvailX()
        canvasHeight = ImGui.getContentRegionAvailY()

        NodeRenderer.context.selectedNodes = selectedNodes.toHashSet().also {
            if (System.currentTimeMillis() < flashUntil) it += flashNode
            it.addAll(highlighted)
        }
        NodeRenderer.context.status = status
        Theme.pushNodeColors()
        // Everything inside the editor follows the zoom: imnodes sizes, the font, widget sizes and paddings
        Gui.applyNodeStyle(zoom)
        Gui.pushCanvasFont(zoom)
        val style = ImGui.getStyle()
        ImGui.pushStyleVar(ImGuiStyleVar.FramePadding, style.framePaddingX * zoom, style.framePaddingY * zoom)
        ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing, style.itemSpacingX * zoom, style.itemSpacingY * zoom)
        ImGui.pushStyleVar(ImGuiStyleVar.ItemInnerSpacing, style.itemInnerSpacingX * zoom, style.itemInnerSpacingY * zoom)
        ImGui.pushStyleVar(ImGuiStyleVar.FrameRounding, style.frameRounding * zoom)
        Gui.contentZoom = zoom
        val framePaddingX = style.framePaddingX
        val framePaddingY = style.framePaddingY
        ImNodes.beginNodeEditor()
        // imnodes sets the frame padding to 1 px for its canvas: fields and combo boxes in nodes would have
        // their text against the border
        ImGui.pushStyleVar(ImGuiStyleVar.FramePadding, framePaddingX, framePaddingY)
        // drawn inside the editor, the editor's own background would cover it otherwise
        if (graph.nodes.isEmpty()) drawEmptyHint()
        graph.takeMeta { meta, savedScale ->
            val ini = editorIniFor(meta, graph.nodes.mapTo(HashSet()) { node -> node.id })
            ImNodes.loadEditorStateFromIniString(context, ini, ini.length)
            // positions were saved at another UI scale or zoom (another player, another monitor): spread them to ours
            val ratio = if (savedScale > 0f) Gui.scale * zoom / savedScale else 1f
            // only the nodes the layout has: imnodes stops the game with an assert when asked for a node it does not know
            val placed = nodesIn(ini)
            if (abs(ratio - 1f) > 0.01f) for (node in graph.nodes) if (node.id in placed) {
                ImNodes.setNodeGridSpacePos(node.id, ImNodes.getNodeGridSpacePosX(node.id) * ratio, ImNodes.getNodeGridSpacePosY(node.id) * ratio)
            }
            placeNew(placed)
        }
        snapDraggedNodes()
        NodeRenderer.context.pinCenters.clear()
        frames.render()
        linkThickness = ImNodes.getStyle().linkThickness
        graph.iterate(NodeRenderer::render)
        graph.iterateLinks { linkId, input, output ->
            // a link has the color of the value flowing through it
            val color = NodeStyle.pinColor(output)
            // a link that carried events in the last second pulses brighter and thicker
            val glow = status.glow(linkId, output.parent.id, input.parent.id)
            val idle = Theme.mix(color, Theme.CANVAS, 0.25f)
            ImNodes.pushColorStyle(ImNodesColorStyle.Link, Theme.rgba(if (glow > 0f) Theme.mix(color, 0xFFFFFF, 0.45f * glow) else idle))
            ImNodes.pushColorStyle(ImNodesColorStyle.LinkHovered, Theme.rgba(color))
            if (glow > 0f) ImNodes.pushStyleVar(imgui.extension.imnodes.flag.ImNodesStyleVar.LinkThickness, linkThickness * (1f + glow))
            ImNodes.link(linkId, input.id, output.id)
            if (glow > 0f) ImNodes.popStyleVar()
            ImNodes.popColorStyle()
            ImNodes.popColorStyle()
        }
        drawFlow()
        drawGroupPreview()
        if (showMiniMap && graph.nodes.isNotEmpty()) ImNodes.miniMap(0.18f, ImNodesMiniMapLocation.BottomRight)
        val editorHovered = ImNodes.isEditorHovered()
        ImGui.popStyleVar()
        ImNodes.endNodeEditor()
        // every node was drawn: imnodes knows it next frame, the frames take the panning from it
        frames.anchorNode = graph.nodes.firstOrNull()?.id ?: -1
        trackNodeDrag()
        toArrange?.let { nodes -> if (--arrangeAfter <= 0) { toArrange = null; arrange(nodes) } }
        Gui.contentZoom = 1f
        ImGui.popStyleVar(4)
        ImGui.popFont()
        Theme.popNodeColors()

        handleLinks()
        handleZoom(editorHovered)
        handleShortcuts()
        handleContextMenus(editorHovered)
        drawPinTooltip()
        drawGroupTooltip()
        drawNoteTooltip()
        syncValueEdits()
    }

    // Shift + drag snaps the dragged nodes to the grid. imnodes moves nodes by the mouse delta of each frame, so
    // the snapped position is worked out from where the drag started, small moves are not lost to the rounding.
    private var pressedOnNode = false
    private var dragMouseX = 0f
    private var dragMouseY = 0f
    private var dragStart: Map<Int, Pair<Float, Float>>? = null

    /** After the editor (imnodes only answers selection and hover questions there): starts and ends a drag **/
    private fun trackNodeDrag() {
        if (ImGui.isMouseClicked(0)) pickWithCtrl()
        if (ImGui.isMouseClicked(0)) {
            pressedOnNode = ImNodes.getHoveredPin() == -1 && ImNodes.getHoveredNode() != -1 && !ImGui.isAnyItemHovered()
            dragStart = null
        }
        if (!ImGui.isMouseDown(0)) {
            // a finished drag is a change of its own, so it can be undone
            if (dragStart != null) {
                dragStart = null
                pushUpdate()
            }
            pressedOnNode = false
        }
        if (pressedOnNode && dragStart == null && ImGui.isMouseDragging(0, 1f)) {
            dragStart = selectedNodes.associateWith { ImNodes.getNodeGridSpacePosX(it) to ImNodes.getNodeGridSpacePosY(it) }
            dragMouseX = ImGui.getMousePosX()
            dragMouseY = ImGui.getMousePosY()
        }
    }

    /**
     * Nodes the layout does not know, added without the editor (blocks picked in the world): a column to the right
     * of the others, laid out once imnodes measured them.
     */
    private fun placeNew(known: Set<Int>) {
        val fresh = graph.nodes.filter { it.id !in known }.sortedBy { it.id }
        if (fresh.isEmpty() || known.isEmpty()) return
        val placed = graph.nodes.filter { it.id in known }
        val x = placed.maxOf { ImNodes.getNodeGridSpacePosX(it.id) } + 260.dp * zoom
        val y = placed.minOf { ImNodes.getNodeGridSpacePosY(it.id) }
        for ((i, node) in fresh.withIndex()) ImNodes.setNodeGridSpacePos(node.id, x, y + i * 40.dp * zoom)
        arrangeAfter = 2
        toArrange = fresh.map { it to 0 }
        // and the view goes to them
        revealAfterArrange = fresh.first().id
    }

    private var revealAfterArrange = -1

    /**
     * A left click on a node with Ctrl adds it to the selection, or takes it out. A click without Ctrl on a node
     * outside the selection, or on the empty canvas, starts a new selection.
     */
    private fun pickWithCtrl() {
        if (ImNodes.getHoveredPin() != -1 || ImGui.isAnyItemHovered() || frames.hovered) return
        val node = ImNodes.getHoveredNode()
        val overCanvas = ImGui.getMousePosX() in canvasX..canvasX + canvasWidth && ImGui.getMousePosY() in canvasY..canvasY + canvasHeight
        if (!overCanvas || ImGui.isPopupOpen("", imgui.flag.ImGuiPopupFlags.AnyPopupId)) return
        when {
            node != -1 && ImGui.getIO().keyCtrl -> {
                // imnodes just selected only this node: take over what was selected before
                picked.addAll(previousSelection.toList())
                if (!picked.add(node)) picked.remove(node)
                ImNodes.clearNodeSelection()
            }
            // a click on a picked node keeps the selection, a drag moves all of it
            node != -1 && node in picked -> picked.addAll(previousSelection.toList())
            else -> picked.clear()
        }
    }

    /**
     * Inside the editor, before the nodes are drawn: Shift snaps the dragged nodes to the grid; the nodes picked
     * with Ctrl + click (imnodes does not know them as selected) follow the mouse.
     */
    private fun snapDraggedNodes() {
        val start = dragStart ?: return
        val dx = ImGui.getMousePosX() - dragMouseX
        val dy = ImGui.getMousePosY() - dragMouseY
        if (ImGui.getIO().keyShift) {
            val grid = ImNodes.getStyle().gridSpacing
            for ((id, pos) in start) ImNodes.setNodeGridSpacePos(id, snap(pos.first + dx, grid), snap(pos.second + dy, grid))
            return
        }
        val moved = previousSelection.toHashSet()
        for ((id, pos) in start) if (id !in moved) ImNodes.setNodeGridSpacePos(id, pos.first + dx, pos.second + dy)
    }

    private fun snap(value: Float, grid: Float) = kotlin.math.round(value / grid) * grid

    /**
     * Sends the graph, with the node positions, to the server. The state before the change goes to the undo history,
     * unless [record] is false (a change that only finishes the previous one, like laying out pasted nodes).
     */
    fun pushUpdate(record: Boolean = true) {
        val state = snapshot() ?: return
        val before = current
        if (record && before != null && before != state) {
            undoStack.addLast(before)
            while (undoStack.size > HISTORY_SIZE) undoStack.removeFirst()
            redoStack.clear()
        }
        current = state
        tile.pushGraph(state)
        lastSync = System.currentTimeMillis()
    }

    // Undo history: whole graph states with the node positions, the newest last. [current] is the state the
    // editor shows, the one an undo returns from.
    private val undoStack = ArrayDeque<CompoundTag>()
    private val redoStack = ArrayDeque<CompoundTag>()
    private var current: CompoundTag? = null

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    private fun snapshot(): CompoundTag? {
        val registries = tile.level?.registryAccess() ?: return null
        graph.setMeta(ImNodes.saveEditorStateToIniString(context), Gui.scale * zoom)
        return graph.serializeNBT(registries)
    }

    /** The server sent the graph (the editor opened, or a computer changed a value): changes are undone to it **/
    fun onGraphReceived() {
        current = tile.level?.registryAccess()?.let(graph::serializeNBT)
    }

    fun undo() = step(undoStack, redoStack, "undo")

    fun redo() = step(redoStack, undoStack, "redo")

    private fun step(from: ArrayDeque<CompoundTag>, to: ArrayDeque<CompoundTag>, key: String) {
        val target = from.removeLastOrNull() ?: return
        val registries = tile.level?.registryAccess() ?: return
        snapshot()?.let(to::addLast)
        ImNodes.clearNodeSelection()
        ImNodes.clearLinkSelection()
        picked.clear()
        droppedFrom = null
        draggedPins = emptyList()
        toArrange = null
        dragStart = null
        pressedOnNode = false
        // the positions come with the state and are loaded by the next frame (see Graph.takeMeta). Pausing is no
        // edit of the graph: it stays as it is
        val paused = graph.paused
        graph.deserializeNBT(registries, target)
        graph.paused = paused
        current = target
        tile.pushGraph(target)
        lastSync = System.currentTimeMillis()
        showMessage(EditorLang.text(key))
    }

    /** Adds a node of [type] at the given screen position, or the middle of the canvas **/
    fun createNode(type: NodeType<*>, x: Float = canvasX + canvasWidth / 2f, y: Float = canvasY + canvasHeight / 3f): Node? {
        if (graph.nodes.size >= ServerConfig.maxNodes) {
            showMessage(EditorLang.text("limit.nodes", ServerConfig.maxNodes), error = true)
            return null
        }
        if (!ServerConfig.isEnabled(type)) return null
        val node = type.create()
        val from = droppedFrom
        if (from != null && node is VarNode && from is VarPin) {
            node.type = from.type
            node.output.type = from.type
        }
        graph.addNode(node)
        ImNodes.setNodeScreenSpacePos(node.id, x, y)
        if (from != null) {
            connectToNewNode(from, node)
            droppedGroup.forEach { connectToNewNode(it, node) }
            droppedFrom = null
        }
        pushUpdate()
        return node
    }

    /** Copies the selected nodes, or the whole graph when nothing is selected, to the system clipboard **/
    fun copySelection() {
        val selected = selectedNodes.toHashSet()
        val nodes = graph.nodes.filter { selected.isEmpty() || it.id in selected }.sortedBy { it.id }
        if (nodes.isEmpty()) return
        Minecraft.getInstance().keyboardHandler.clipboard = GraphClipboard.encode(graph, nodes) { node ->
            ImNodes.getNodeScreenSpacePosX(node.id) to ImNodes.getNodeScreenSpacePosY(node.id)
        }
        showMessage(EditorLang.count(if (selected.isEmpty()) "copy.all" else "copy.selection", nodes.size))
    }

    /** Copies of [nodes] next to them, with the links between them, checked like a paste **/
    fun duplicate(nodes: List<org.cloudea.wirelesslogistics.graph.node.Node>) {
        if (nodes.isEmpty()) return
        val position = { node: org.cloudea.wirelesslogistics.graph.node.Node ->
            ImNodes.getNodeScreenSpacePosX(node.id) to ImNodes.getNodeScreenSpacePosY(node.id)
        }
        val text = GraphClipboard.encode(graph, nodes.sortedBy { it.id }, position)
        val x = nodes.minOf { position(it).first } + 32.dp
        val y = nodes.minOf { position(it).second } + 32.dp
        val result = GraphClipboard.paste(graph, text) { node, dx, dy -> ImNodes.setNodeScreenSpacePos(node.id, x + dx, y + dy) }
        showMessage(result.message, error = !result.ok)
        if (result.ok) pushUpdate()
    }

    /** The whole graph in the clipboard format, for a saved preset **/
    fun encodeAll(): String? {
        val nodes = graph.nodes.sortedBy { it.id }
        if (nodes.isEmpty()) return null
        return GraphClipboard.encode(graph, nodes) { node ->
            ImNodes.getNodeScreenSpacePosX(node.id) to ImNodes.getNodeScreenSpacePosY(node.id)
        }
    }

    /** Pastes nodes from the clipboard at the mouse, after checking them (see [GraphClipboard]) **/
    fun paste(text: String? = Minecraft.getInstance().keyboardHandler.clipboard, replace: Boolean = false): GraphClipboard.Result {
        val mouseX = ImGui.getMousePosX()
        val mouseY = ImGui.getMousePosY()
        val overCanvas = !replace && mouseX in canvasX..canvasX + canvasWidth && mouseY in canvasY..canvasY + canvasHeight
        val x = if (overCanvas) mouseX else canvasX + canvasWidth / 8f
        val y = if (overCanvas) mouseY else canvasY + canvasHeight / 8f
        val result = GraphClipboard.paste(graph, text, replace) { node, dx, dy ->
            ImNodes.setNodeScreenSpacePos(node.id, x + dx, y + dy)
        }
        showMessage(result.message, error = !result.ok)
        if (result.ok) pushUpdate()
        return result
    }

    /**
     * Pastes an example graph, then lays its [columns] out again with the sizes imnodes measured: until a node has
     * been drawn its height is only a guess.
     */
    fun pasteExample(text: String, columns: List<Int>, replace: Boolean) {
        val pasted = paste(text, replace).nodes
        if (pasted.size != columns.size) return
        arrangeAfter = 2
        toArrange = pasted.zip(columns)
    }

    // frames to wait, the nodes have to be drawn once before imnodes knows their sizes
    private var arrangeAfter = 0
    private var toArrange: List<Pair<org.cloudea.wirelesslogistics.graph.node.Node, Int>>? = null

    private fun arrange(nodes: List<Pair<org.cloudea.wirelesslogistics.graph.node.Node, Int>>) {
        if (nodes.any { graph.findByNodeId(it.first.id) == null }) return
        val gap = 24.dp
        var x = nodes.minOf { ImNodes.getNodeScreenSpacePosX(it.first.id) }
        val top = nodes.minOf { ImNodes.getNodeScreenSpacePosY(it.first.id) }
        for ((_, column) in nodes.groupBy({ it.second }, { it.first }).toSortedMap()) {
            var y = top
            for (node in column) {
                ImNodes.setNodeScreenSpacePos(node.id, x, y)
                y += ImNodes.getNodeDimensionsY(node.id) + gap
            }
            x += column.maxOf { ImNodes.getNodeDimensionsX(it.id) } + gap * 1.5f
        }
        // before the update: the saved layout holds the view, it is loaded again with it
        if (revealAfterArrange != -1) {
            reveal(revealAfterArrange)
            revealAfterArrange = -1
        }
        pushUpdate(record = false)
    }

    /**
     * Lays the selected nodes, or the whole graph when nothing is selected, out by their links (see [GraphLayout]):
     * columns from left to right, each node level with the nodes it is linked to where there is room.
     */
    fun arrangeAll(record: Boolean = true) {
        // the analysis arranges the whole graph as part of its own change
        val selected = if (record) selectedNodes.toHashSet() else emptySet()
        val nodes = graph.nodes.map { it.id }.filter { selected.isEmpty() || it in selected }
        if (nodes.isEmpty()) return
        val edges = graph.links.values.mapNotNull { (input, output) ->
            val to = graph.findByInputId(input)?.parent?.id ?: return@mapNotNull null
            val from = graph.findByOutputId(output)?.parent?.id ?: return@mapNotNull null
            from to to
        }
        val posX = { id: Int -> ImNodes.getNodeScreenSpacePosX(id) }
        val posY = { id: Int -> ImNodes.getNodeScreenSpacePosY(id) }
        val width = { id: Int -> ImNodes.getNodeDimensionsX(id) }
        val height = { id: Int -> ImNodes.getNodeDimensionsY(id) }
        val left = nodes.minOf(posX)
        var top = nodes.minOf(posY)
        // the frames keep their nodes: they follow them to their new places
        val members = frames.members()
        val gap = 24.dp
        val prev = HashMap<Int, MutableList<Int>>()
        val next = HashMap<Int, MutableList<Int>>()
        for ((from, to) in edges) {
            next.getOrPut(from, ::ArrayList) += to
            prev.getOrPut(to, ::ArrayList) += from
        }
        val y = HashMap<Int, Float>()
        val center = { id: Int -> y.getValue(id) + height(id) / 2f }

        /** Puts [column] at the wanted heights, in its order, without overlaps **/
        fun place(column: List<Int>, wanted: (Int) -> Float?) {
            var bottom = top
            for (id in column) {
                val at = maxOf(bottom, wanted(id) ?: bottom)
                y[id] = at
                bottom = at + height(id) + gap
            }
        }

        for (component in GraphLayout.layout(nodes, edges, posY).map { it.columns }) {
            // from left to right level with what feeds a node, then the first column level with what it feeds
            for (column in component) place(column) { id ->
                prev[id]?.filter { it in y }?.takeIf { it.isNotEmpty() }?.let { from -> from.map(center).average().toFloat() - height(id) / 2f }
            }
            place(component.first()) { id ->
                next[id]?.filter { it in y }?.takeIf { it.isNotEmpty() }?.let { to -> to.map(center).average().toFloat() - height(id) / 2f }
            }
            var x = left
            for (column in component) {
                for (id in column) ImNodes.setNodeScreenSpacePos(id, x, y.getValue(id))
                x += column.maxOf(width) + gap * 2f
            }
            top = component.flatten().maxOf { y.getValue(it) + height(it) } + gap * 3f
        }
        frames.refit(members)
        if (!record) return
        showMessage(EditorLang.count("arranged", nodes.size))
        pushUpdate()
    }

    /** Pauses the graph or lets it run again, see [Graph.paused]; not an undoable change **/
    fun togglePause() {
        graph.paused = !graph.paused
        pushUpdate(record = false)
        showMessage(EditorLang.text(if (graph.paused) "pause.on" else "pause.off"))
    }

    /** Fires every Tick node of the paused graph once, on the server **/
    fun stepGraph() {
        val level = tile.level ?: return
        if (!graph.paused) return
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(
            org.cloudea.wirelesslogistics.network.packet.GraphStepPacket(level.dimension(), tile.blockPos))
        showMessage(EditorLang.text("step.done"))
    }

    /** Switches [nodes] off, or on again when all of them are off, see [Node.disabled] **/
    fun toggleDisabled(nodes: List<Node>) {
        if (nodes.isEmpty()) return
        val off = nodes.any { !it.disabled }
        nodes.forEach { it.disabled = off }
        showMessage(EditorLang.count(if (off) "disabled.on" else "disabled.off", nodes.size))
        pushUpdate()
    }

    /** Lines the selected nodes ([ids]) up, see [Align] **/
    fun align(mode: Align, ids: List<Int> = selectedNodes.toList()) {
        val nodes = ids.filter { graph.findByNodeId(it) != null }
        if (nodes.size < 2) return
        val members = frames.members()
        val x = { id: Int -> ImNodes.getNodeGridSpacePosX(id) }
        val y = { id: Int -> ImNodes.getNodeGridSpacePosY(id) }
        val w = { id: Int -> ImNodes.getNodeDimensionsX(id) }
        val h = { id: Int -> ImNodes.getNodeDimensionsY(id) }
        fun move(id: Int, newX: Float, newY: Float) = ImNodes.setNodeGridSpacePos(id, newX, newY)
        when (mode) {
            Align.LEFT -> nodes.minOf(x).let { left -> nodes.forEach { move(it, left, y(it)) } }
            Align.RIGHT -> nodes.maxOf { x(it) + w(it) }.let { right -> nodes.forEach { move(it, right - w(it), y(it)) } }
            Align.CENTER_X -> nodes.map { x(it) + w(it) / 2f }.average().toFloat().let { c -> nodes.forEach { move(it, c - w(it) / 2f, y(it)) } }
            Align.TOP -> nodes.minOf(y).let { top -> nodes.forEach { move(it, x(it), top) } }
            Align.BOTTOM -> nodes.maxOf { y(it) + h(it) }.let { bottom -> nodes.forEach { move(it, x(it), bottom - h(it)) } }
            Align.CENTER_Y -> nodes.map { y(it) + h(it) / 2f }.average().toFloat().let { c -> nodes.forEach { move(it, x(it), c - h(it) / 2f) } }
            Align.SPREAD_X -> {
                // the same gap between neighbours, the outer two stay
                val sorted = nodes.sortedBy(x)
                val gap = ((sorted.last().let { x(it) + w(it) } - x(sorted.first())) - sorted.sumOf { w(it).toDouble() }.toFloat()) / (sorted.size - 1)
                var at = x(sorted.first())
                for (id in sorted) { move(id, at, y(id)); at += w(id) + maxOf(gap, 8.dp) }
            }
            Align.SPREAD_Y -> {
                val sorted = nodes.sortedBy(y)
                val gap = ((sorted.last().let { y(it) + h(it) } - y(sorted.first())) - sorted.sumOf { h(it).toDouble() }.toFloat()) / (sorted.size - 1)
                var at = y(sorted.first())
                for (id in sorted) { move(id, x(id), at); at += h(id) + maxOf(gap, 8.dp) }
            }
        }
        frames.refit(members)
        pushUpdate()
    }

    /** The ways [align] lines nodes up **/
    enum class Align(val key: String) {
        LEFT("left"), CENTER_X("center_x"), RIGHT("right"), TOP("top"), CENTER_Y("center_y"), BOTTOM("bottom"),
        SPREAD_X("spread_x"), SPREAD_Y("spread_y")
    }

    /** The align entries of a menu, for the node menu and the properties panel **/
    internal fun alignMenuItems() {
        for ((index, mode) in Align.entries.withIndex()) {
            if (index == 3 || index == 6) ImGui.separator()
            if (ImGui.menuItem(EditorLang.text("align.${mode.key}"))) align(mode)
        }
    }

    /** Asks the editor window to open the search (Ctrl+F) or the "save as template" dialog **/
    internal var searchRequested = false
    internal var templateRequested: List<Int>? = null

    /** Moves the view to the node and outlines it for a moment **/
    fun reveal(nodeId: Int) {
        if (graph.findByNodeId(nodeId) == null) return
        centerOn(nodeId)
        flashNode = nodeId
        flashUntil = System.currentTimeMillis() + 1500
    }

    /** The selected nodes, for a template; the node under the menu when nothing is selected **/
    internal fun encodeNodes(ids: Collection<Int>): String? {
        val nodes = ids.mapNotNull(graph::findByNodeId).sortedBy { it.id }
        if (nodes.isEmpty()) return null
        return GraphClipboard.encode(graph, nodes) { node ->
            ImNodes.getNodeScreenSpacePosX(node.id) to ImNodes.getNodeScreenSpacePosY(node.id)
        }
    }

    fun deleteSelection() {
        val nodes = selectedNodes
        val links = selectedLinks
        if (nodes.isEmpty() && links.isEmpty()) return
        links.forEach(graph::unlink)
        nodes.forEach(graph::removeNode)
        ImNodes.clearNodeSelection()
        picked.clear()
        ImNodes.clearLinkSelection()
        pushUpdate()
    }

    /** A comment frame around the selected nodes, or in the middle of the canvas **/
    fun createFrame(): org.cloudea.wirelesslogistics.graph.GraphFrame? {
        val frame = frames.create(selectedNodes.toList(), EditorLang.text("frame.default"))
        if (frame == null) {
            showMessage(EditorLang.text("frame.limit", org.cloudea.wirelesslogistics.graph.GraphFrame.MAX_FRAMES), error = true)
            return null
        }
        pushUpdate()
        return frame
    }

    /**
     * Dots running along the links that carried events in the last second, from the output to the input: the
     * graph is seen working. imnodes draws a link as a bezier curve with its control points a quarter of the
     * link's length beside its ends, the dots follow the same curve.
     */
    private fun drawFlow() {
        val centers = NodeRenderer.context.pinCenters
        if (centers.isEmpty()) return
        val draw = ImGui.getWindowDrawList()
        val time = (System.currentTimeMillis() % 100_000L) / 1000f
        val radius = linkThickness * 1.3f + 1.5f
        // the dots are drawn over the canvas: where a link runs under a node they would cover the node, hide them there
        val nodes = graph.nodes
        val rects = FloatArray(nodes.size * 4)
        for ((i, node) in nodes.withIndex()) {
            val x = ImNodes.getNodeScreenSpacePosX(node.id)
            val y = ImNodes.getNodeScreenSpacePosY(node.id)
            rects[i * 4] = x - radius
            rects[i * 4 + 1] = y - radius
            rects[i * 4 + 2] = x + ImNodes.getNodeDimensionsX(node.id) + radius
            rects[i * 4 + 3] = y + ImNodes.getNodeDimensionsY(node.id) + radius
        }
        fun underNode(x: Float, y: Float): Boolean {
            var i = 0
            while (i < rects.size) {
                if (x > rects[i] && x < rects[i + 2] && y > rects[i + 1] && y < rects[i + 3]) return true
                i += 4
            }
            return false
        }
        graph.iterateLinks { linkId, input, output ->
            val events = status.flow(linkId, output.parent.id, input.parent.id)
            if (events <= 0) return@iterateLinks
            if (!centers.containsKey(output.id) || !centers.containsKey(input.id)) return@iterateLinks
            val from = centers.get(output.id)
            val to = centers.get(input.id)
            val x1 = Float.fromBits((from ushr 32).toInt())
            val y1 = Float.fromBits(from.toInt())
            val x4 = Float.fromBits((to ushr 32).toInt())
            val y4 = Float.fromBits(to.toInt())
            val offset = 0.25f * kotlin.math.hypot(x4 - x1, y4 - y1)
            val x2 = x1 + offset
            val x3 = x4 - offset
            val color = Theme.rgba(Theme.mix(NodeStyle.pinColor(output), 0xFFFFFF, 0.5f))
            // more events, more dots; at least one a link
            val dots = events.coerceIn(1, 4)
            for (k in 0 until dots) {
                val t = (time * FLOW_SPEED + k.toFloat() / dots) % 1f
                val u = 1f - t
                val x = u * u * u * x1 + 3 * u * u * t * x2 + 3 * u * t * t * x3 + t * t * t * x4
                val y = u * u * u * y1 + 3 * u * u * t * y1 + 3 * u * t * t * y4 + t * t * t * y4
                if (!underNode(x, y)) draw.addCircleFilled(x, y, radius, color)
            }
        }
    }

    private var linkThickness = 3f
    private var problemIndex = -1

    /** Selects the next node with a problem and moves the view to it **/
    fun focusNextProblem() {
        val nodes = status.problemNodes.filter { graph.findByNodeId(it) != null }
        if (nodes.isEmpty()) return
        problemIndex = (problemIndex + 1) % nodes.size
        val id = nodes[problemIndex]
        centerOn(id)
        // imgui-java's imnodes cannot select a node: it is outlined for a moment instead
        flashNode = id
        flashUntil = System.currentTimeMillis() + 1500
    }

    /** Nodes outlined like selected ones this frame, e.g. what a suggestion of the analysis is about **/
    internal var highlighted: Collection<Int> = emptyList()

    private var flashNode = -1
    private var flashUntil = 0L

    fun focusSelection() {
        val target = selectedNodes.firstOrNull() ?: graph.nodes.firstOrNull()?.id ?: return
        centerOn(target)
    }

    /** Moves the view so that the node is in the middle of the canvas **/
    fun centerOn(nodeId: Int) {
        if (graph.findByNodeId(nodeId) == null) return
        val x = ImNodes.getNodeGridSpacePosX(nodeId) + ImNodes.getNodeDimensionsX(nodeId) / 2f
        val y = ImNodes.getNodeGridSpacePosY(nodeId) + ImNodes.getNodeDimensionsY(nodeId) / 2f
        ImNodes.editorResetPanning(canvasWidth / 2f - x, canvasHeight / 2f - y)
    }

    fun resetView() {
        setZoom(1f)
        ImNodes.editorResetPanning(0f, 0f)
    }

    fun showMessage(text: String, error: Boolean = false) {
        message = text
        messageIsError = error
        messageUntil = System.currentTimeMillis() + 6000
    }

    /** Drops the status bar message once it is old **/
    fun expireMessage() {
        if (message != null && System.currentTimeMillis() > messageUntil) message = null
    }

    /**
     * Zooms to [value] around the screen point ([anchorX], [anchorY]), which stays where it is: the nodes move
     * towards or away from it, imnodes itself has no zoom.
     */
    fun setZoom(value: Float, anchorX: Float = canvasX + canvasWidth / 2f, anchorY: Float = canvasY + canvasHeight / 2f) {
        val target = ((value * 20f).roundToInt() / 20f).coerceIn(ClientConfig.MIN_ZOOM, ClientConfig.MAX_ZOOM)
        if (abs(target - zoom) < 0.001f) return
        val ratio = target / zoom
        for (node in graph.nodes) {
            val x = ImNodes.getNodeScreenSpacePosX(node.id)
            val y = ImNodes.getNodeScreenSpacePosY(node.id)
            ImNodes.setNodeScreenSpacePos(node.id, anchorX + (x - anchorX) * ratio, anchorY + (y - anchorY) * ratio)
        }
        frames.zoomed(anchorX, anchorY, ratio, Gui.scale * target)
        zoom = target
    }

    fun zoomIn() = setZoom(zoom * ZOOM_STEP)

    fun zoomOut() = setZoom(zoom / ZOOM_STEP)

    /** The mouse wheel zooms around the mouse, like in most node editors **/
    private fun handleZoom(editorHovered: Boolean) {
        val wheel = ImGui.getIO().mouseWheel
        if (wheel == 0f || !editorHovered || ImGui.isPopupOpen("", imgui.flag.ImGuiPopupFlags.AnyPopupId)) return
        setZoom(zoom * ZOOM_STEP.pow(wheel), ImGui.getMousePosX(), ImGui.getMousePosY())
    }

    private fun handleLinks() {
        hoveredPin = ImNodes.getHoveredPin()
        if (ImNodes.isLinkStarted(linkStart)) draggedPins = graph.findByPin(linkStart.get())?.let(::groupOf).orEmpty()
        if (ImNodes.isLinkCreated(linkStart, linkEnd)) {
            val output = graph.findByOutputId(linkStart.get())
            val input = graph.findByInputId(linkEnd.get())
            if (output != null && input != null) {
                if (output in draggedPins) connect(draggedPins, input)
                else if (input in draggedPins) connect(draggedPins, output)
                else connect(listOf(output), input)
            }
        }
        if (ImNodes.isLinkDropped(linkStart, false)) {
            val pin = graph.findByPin(linkStart.get())
            val target = graph.findByPin(hoveredPin)
            if (pin != null && target != null && draggedPins.size > 1 && draggedPins.any { canLink(it, target) }) {
                // the dragged pin has this link already, so imnodes makes no new one: the others may lack it
                connect(draggedPins, target)
            } else if (pin != null) {
                droppedFrom = pin
                droppedGroup = draggedPins - pin
                openAddMenu()
            }
        }
        if (!ImGui.isMouseDown(0)) draggedPins = emptyList()
    }

    /**
     * What a link dragged from [pin] connects: only [pin], or when its node is one of several selected ones, the same
     * pin of each of them. A node without such a pin is left out.
     */
    private fun groupOf(pin: Pin): List<Pin> {
        val selected = selectedNodes
        if (selected.size < 2 || pin.parent.id !in selected) return listOf(pin)
        val others = selected.filter { it != pin.parent.id }.mapNotNull(graph::findByNodeId).mapNotNull { node ->
            val pins = (if (pin.connectorType == Pin.ConnectorType.Output) node.outputs else node.inputs).filter { it.javaClass == pin.javaClass }
            pins.firstOrNull { it.name == pin.name } ?: pins.singleOrNull()
        }
        return listOf(pin) + others
    }

    /** Whether [pin] and [target] can get a link they do not have yet **/
    private fun canLink(pin: Pin, target: Pin): Boolean =
        pin.connectorType != target.connectorType && pin.parent !== target.parent && target.id !in pin.links.values &&
            pin.validate(target) && target.validate(pin)

    /** Links all of [pins] to [target] as one change **/
    private fun connect(pins: List<Pin>, target: Pin) {
        val single = pins.size == 1
        val missing = if (single) pins else pins.filter { canLink(it, target) }
        if (missing.isEmpty()) return
        if (graph.links.size + missing.size > ServerConfig.maxLinks) {
            showMessage(EditorLang.text("limit.links", ServerConfig.maxLinks), error = true)
            return
        }
        // a value input takes one link: once it has it, it refuses the rest
        val linked = missing.count { pin ->
            if (!single && !canLink(pin, target)) return@count false
            if (pin.connectorType == Pin.ConnectorType.Output) graph.link(target, pin) else graph.link(pin, target)
            true
        }
        pushUpdate()
        if (linked > 1) showMessage(EditorLang.count("group_link.done", linked))
    }

    /** The links the other selected nodes would get, while one is dragged. imnodes draws the dragged one itself **/
    private fun drawGroupPreview() {
        if (draggedPins.size < 2) return
        val centers = NodeRenderer.context.pinCenters
        val target = graph.findByPin(hoveredPin)?.takeIf { pin -> draggedPins.any { canLink(it, pin) } }
        val end = target?.let { if (centers.containsKey(it.id)) centers.get(it.id) else null }
        val endX = end?.let { Float.fromBits((it ushr 32).toInt()) } ?: ImGui.getMousePosX()
        val endY = end?.let { Float.fromBits(it.toInt()) } ?: ImGui.getMousePosY()
        val draw = ImGui.getWindowDrawList()
        for (pin in draggedPins.drop(1)) {
            if (!centers.containsKey(pin.id) || (target != null && !canLink(pin, target))) continue
            val center = centers.get(pin.id)
            val x = Float.fromBits((center ushr 32).toInt())
            val y = Float.fromBits(center.toInt())
            val offset = 0.25f * kotlin.math.hypot(endX - x, endY - y) * if (pin.connectorType == Pin.ConnectorType.Output) 1f else -1f
            draw.addBezierCubic(x, y, x + offset, y, endX - offset, endY, endX, endY, Theme.rgba(NodeStyle.pinColor(pin), 0.6f), linkThickness)
        }
    }

    /** Beside the mouse: how many links the drag makes **/
    private fun drawGroupTooltip() {
        if (draggedPins.size < 2) return
        val target = graph.findByPin(hoveredPin)
        val count = if (target == null) draggedPins.size else draggedPins.count { canLink(it, target) }
        if (count == 0) return
        ImGui.beginTooltip()
        ImGui.text(EditorLang.count("group_link", count))
        ImGui.endTooltip()
    }

    private fun handleShortcuts() {
        if (ImGui.isAnyItemActive() || !ImGui.isWindowFocused(ImGuiFocusedFlags.ChildWindows)) return
        if (ImGui.isKeyPressed(GLFW.GLFW_KEY_DELETE) || ImGui.isKeyPressed(GLFW.GLFW_KEY_BACKSPACE)) deleteSelection()
        if (!ImGui.getIO().keyCtrl && ImGui.isKeyPressed(GLFW.GLFW_KEY_F)) focusSelection()
        // IDEA's "reformat code"
        if (ImGui.getIO().keyCtrl && ImGui.getIO().keyAlt && ImGui.isKeyPressed(GLFW.GLFW_KEY_L, false)) arrangeAll()
        if (ImGui.isKeyPressed(GLFW.GLFW_KEY_HOME)) resetView()
        val ctrl = ImGui.getIO().keyCtrl
        if (ctrl && ImGui.isKeyPressed(GLFW.GLFW_KEY_C)) copySelection()
        if (ctrl && ImGui.isKeyPressed(GLFW.GLFW_KEY_V)) paste()
        if (ctrl && ImGui.isKeyPressed(GLFW.GLFW_KEY_G, false)) createFrame()
        if (ctrl && ImGui.isKeyPressed(GLFW.GLFW_KEY_F, false)) searchRequested = true
        // Blender's "mute"
        if (!ctrl && ImGui.isKeyPressed(GLFW.GLFW_KEY_M, false)) toggleDisabled(selectedNodes.toList().mapNotNull(graph::findByNodeId))
        val shift = ImGui.getIO().keyShift
        if (ctrl && !shift && ImGui.isKeyPressed(GLFW.GLFW_KEY_Z)) undo()
        if (ctrl && (ImGui.isKeyPressed(GLFW.GLFW_KEY_Y) || (shift && ImGui.isKeyPressed(GLFW.GLFW_KEY_Z)))) redo()
        if (ctrl && (ImGui.isKeyPressed(GLFW.GLFW_KEY_EQUAL) || ImGui.isKeyPressed(GLFW.GLFW_KEY_KP_ADD))) zoomIn()
        if (ctrl && (ImGui.isKeyPressed(GLFW.GLFW_KEY_MINUS) || ImGui.isKeyPressed(GLFW.GLFW_KEY_KP_SUBTRACT))) zoomOut()
        if (ctrl && (ImGui.isKeyPressed(GLFW.GLFW_KEY_0) || ImGui.isKeyPressed(GLFW.GLFW_KEY_KP_0))) setZoom(1f)
        if (ImGui.isKeyPressed(GLFW.GLFW_KEY_SPACE) || (ImGui.getIO().keyCtrl && ImGui.isKeyPressed(GLFW.GLFW_KEY_N))) {
            openAddMenu()
        }
    }

    private fun openAddMenu() {
        menuX = ImGui.getMousePosX()
        menuY = ImGui.getMousePosY()
        search.set("")
        ImGui.openPopup(ADD_MENU)
    }

    private fun handleContextMenus(editorHovered: Boolean) {
        // the click that opened the screen must not open a menu
        if (ImGui.isMouseClicked(ImGuiMouseButton.Right) && System.currentTimeMillis() - openedAt > 100) {
            val node = ImNodes.getHoveredNode()
            val link = ImNodes.getHoveredLink()
            when {
                node != -1 -> {
                    ImGui.getStateStorage().setInt(ImGui.getID(CONTEXT_TARGET), node)
                    ImGui.openPopup(NODE_MENU)
                }
                link != -1 -> {
                    ImGui.getStateStorage().setInt(ImGui.getID(CONTEXT_TARGET), link)
                    ImGui.openPopup(LINK_MENU)
                }
                frames.hovered -> Unit
                editorHovered -> {
                    droppedFrom = null
                    openAddMenu()
                }
            }
        }

        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 6.dp, 6.dp)
        ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing, 6.dp, 4.dp)
        if (ImGui.beginPopup(NODE_MENU)) {
            val node = graph.findByNodeId(ImGui.getStateStorage().getInt(ImGui.getID(CONTEXT_TARGET)))
            if (node == null) ImGui.closeCurrentPopup()
            else {
                ImGui.textDisabled(EditorLang.node(node.name))
                ImGui.separator()
                if (ImGui.menuItem("${Icons.CROSSHAIRS}  ${EditorLang.text("focus")}", "F")) centerOn(node.id)
                if (ImGui.menuItem("${Icons.UNLINK}  ${EditorLang.text("disconnect")}", "", false, node.isLinked())) {
                    disconnect(node)
                    pushUpdate()
                }
                // the whole selection when the node is part of it, else only this node
                val selection = selectedNodes.toList().takeIf { node.id in it } ?: listOf(node.id)
                val targets = selection.mapNotNull(graph::findByNodeId)
                val disableKey = if (targets.all { it.disabled }) "enable_node" else "disable_node"
                if (ImGui.menuItem("${Icons.BAN}  ${EditorLang.text(disableKey)}", "M")) toggleDisabled(targets)
                if (ImGui.menuItem("${Icons.BOOKMARK}  ${EditorLang.text("template.save")}")) templateRequested = selection
                if (selection.size >= 2 && ImGui.beginMenu("${Icons.ALIGN_LEFT}  ${EditorLang.text("align")}")) {
                    alignMenuItems()
                    ImGui.endMenu()
                }
                ImGui.separator()
                if (ImGui.menuItem("${Icons.TRASH}  ${EditorLang.text("delete_node")}", "Del")) {
                    graph.removeNode(node.id)
                    pushUpdate()
                }
            }
            ImGui.endPopup()
        }
        if (ImGui.beginPopup(LINK_MENU)) {
            if (ImGui.menuItem("${Icons.UNLINK}  ${EditorLang.text("delete_link")}", "Del")) {
                graph.unlink(ImGui.getStateStorage().getInt(ImGui.getID(CONTEXT_TARGET)))
                pushUpdate()
            }
            ImGui.endPopup()
        }
        if (frames.menuRequested) {
            frames.menuRequested = false
            ImGui.openPopup(FRAME_MENU)
        }
        if (ImGui.beginPopup(FRAME_MENU)) {
            if (frames.drawMenu()) frameEdited = true
            ImGui.endPopup()
        } else if (frameEdited) {
            // a title typed letter by letter is one change
            frameEdited = false
            pushUpdate()
        }
        if (ImGui.beginPopup(ADD_MENU)) {
            drawAddMenu()
            ImGui.endPopup()
        } else droppedFrom = null
        ImGui.popStyleVar(2)
    }

    /** The "add node" menu: a search field and the node types by category **/
    private fun drawAddMenu() {
        val from = droppedFrom
        ImGui.textDisabled(if (from == null) EditorLang.text("add_node") else EditorLang.text("add_connected", EditorLang.pin(from.name)))
        if (ImGui.isWindowAppearing()) ImGui.setKeyboardFocusHere()
        ImGui.setNextItemWidth(220.dp)
        val enter = ImGui.inputTextWithHint("##search", "${Icons.SEARCH}  ${EditorLang.text("search")}", search, ImGuiInputTextFlags.EnterReturnsTrue)
        ImGui.separator()

        val query = search.get().trim()
        val types = NodePalette.types.filter { from == null || compatiblePin(from, it.prototype) != null }
        if (query.isNotEmpty() || from != null) {
            val matches = types.filter { NodePalette.matches(it, query) }
            if (matches.isEmpty()) ImGui.textDisabled(EditorLang.text("nothing_found"))
            for ((index, type) in matches.withIndex()) {
                if (NodePalette.item(type) || (enter && index == 0)) {
                    createNode(type, menuX, menuY)
                    ImGui.closeCurrentPopup()
                    break
                }
            }
            return
        }
        for ((category, inCategory) in NodePalette.byCategory) {
            ImGui.pushStyleColor(ImGuiCol.Text, Theme.rgba(Theme.categoryColor(category)))
            ImGui.text(Icons.category(category))
            ImGui.popStyleColor()
            ImGui.sameLine()
            if (ImGui.beginMenu("${EditorLang.category(category)}##$category")) {
                for (type in inCategory) {
                    if (NodePalette.item(type)) {
                        createNode(type, menuX, menuY)
                        ImGui.closeCurrentPopup()
                    }
                }
                ImGui.endMenu()
            }
        }
    }

    private fun disconnect(node: Node) {
        val ids = HashSet<Int>()
        for (pin in node.inputs + node.outputs) ids += pin.links.keys
        ids.forEach(graph::unlink)
        node.unattach()
    }

    /** Links [from] to the first pin of the new node that accepts it **/
    private fun connectToNewNode(from: Pin, node: Node) {
        val pin = compatiblePin(from, node) ?: return
        if (from.connectorType == Pin.ConnectorType.Output) graph.link(pin, from) else graph.link(from, pin)
    }

    private fun compatiblePin(from: Pin, node: Node): Pin? =
        if (from.connectorType == Pin.ConnectorType.Output) node.inputs.firstOrNull { it.validate(from) && from.validate(it) }
        else node.outputs.firstOrNull { it.validate(from) && from.validate(it) }

    private fun drawPinTooltip() {
        val pinId = ImNodes.getHoveredPin()
        if (pinId == -1 || ImGui.isPopupOpen("", imgui.flag.ImGuiPopupFlags.AnyPopupId)) return
        val pin = graph.findByPin(pinId) ?: return
        ImGui.beginTooltip()
        ImGui.pushStyleColor(ImGuiCol.Text, Theme.rgba(NodeStyle.pinColor(pin)))
        ImGui.text(EditorLang.pin(pin.name))
        ImGui.popStyleColor()
        ImGui.textDisabled(NodeStyle.pinKind(pin))
        // outputs: what the server holds now; linked inputs: what their output holds
        val source = if (pin.connectorType == Pin.ConnectorType.Input) pin.links.values.firstOrNull() else pin.id
        val live = source?.let(status::value)
        if (live != null) ImGui.textColored(Theme.rgba(Theme.SUCCESS), EditorLang.text("value_now", formatValue(live)))
        else if (pin is VarPin && pin.value != null) ImGui.text(EditorLang.text("value_is", formatValue(pin.value)))
        val links = pin.links.size
        ImGui.textDisabled(if (links == 0) EditorLang.text("not_connected") else EditorLang.text("connections", links))
        ImGui.endTooltip()
    }

    /** The note of the node under the mouse, see [Node.note] **/
    private fun drawNoteTooltip() {
        val nodeId = ImNodes.getHoveredNode()
        if (nodeId == -1 || ImNodes.getHoveredPin() != -1 || ImGui.isAnyItemHovered() || ImGui.isMouseDown(0)) return
        if (ImGui.isPopupOpen("", imgui.flag.ImGuiPopupFlags.AnyPopupId)) return
        val node = graph.findByNodeId(nodeId) ?: return
        if (node.note.isEmpty() && !node.disabled) return
        ImGui.beginTooltip()
        if (node.disabled) ImGui.textColored(Theme.rgba(Theme.WARNING), "${Icons.BAN}  ${EditorLang.text("disabled.hint")}")
        if (node.note.isNotEmpty()) {
            ImGui.pushTextWrapPos(320.dp)
            ImGui.textWrapped(node.note)
            ImGui.popTextWrapPos()
        }
        ImGui.endTooltip()
    }

    private fun drawEmptyHint() {
        val lines = listOf(EditorLang.text("empty.title")) + wrap(EditorLang.text("empty.hint"), canvasWidth * 0.8f)
        val draw = ImGui.getWindowDrawList()
        var y = canvasY + canvasHeight / 2f - ImGui.getTextLineHeightWithSpacing()
        for ((index, line) in lines.withIndex()) {
            val width = textWidth(line)
            val color = if (index == 0) Theme.rgba(Theme.TEXT_DIM) else Theme.rgba(Theme.TEXT_DIM, 0.7f)
            draw.addText(canvasX + (canvasWidth - width) / 2f, y, color, line)
            y += ImGui.getTextLineHeightWithSpacing()
        }
    }

    /** Values typed into widgets are sent once the widget is released, not on every keystroke **/
    private fun syncValueEdits() {
        if (PendingEdits.changed && !ImGui.isAnyItemActive()) {
            PendingEdits.changed = false
            pushUpdate()
        }
    }

    private companion object {
        const val ZOOM_STEP = 1.1f

        /** Trips along a link per second of the flow dots **/
        const val FLOW_SPEED = 0.8f

        /** How many changes can be undone **/
        const val HISTORY_SIZE = 100

        /** imgui ids of the popups, the add menu id is also used by the client tests **/
        const val ADD_MENU = "node_editor_context"
        const val NODE_MENU = "node_context"
        const val LINK_MENU = "link_context"
        const val FRAME_MENU = "frame_context"
        const val CONTEXT_TARGET = "context_target"
    }
}

/**
 * Drops the `[node.<id>]` sections of an imnodes editor state whose node is not in the graph any more.
 * imnodes aborts the whole game (native assert) when it knows a node that is not submitted in a frame,
 * which is exactly what loading the position of a deleted node does.
 */
internal fun editorIniFor(ini: String, nodeIds: Set<Int>): String {
    val out = StringBuilder()
    var keep = true
    for (line in ini.lineSequence()) {
        val trimmed = line.trim()
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            val section = trimmed.substring(1, trimmed.length - 1)
            keep = !section.startsWith("node.") || section.removePrefix("node.").toIntOrNull() in nodeIds
        }
        if (keep) out.append(line).append('\n')
    }
    return out.toString()
}


/** Ids of the nodes an imnodes editor state has a position for **/
internal fun nodesIn(ini: String): Set<Int> = ini.lineSequence().mapNotNull { line ->
    val trimmed = line.trim()
    if (trimmed.startsWith("[node.") && trimmed.endsWith("]")) trimmed.substring(6, trimmed.length - 1).toIntOrNull() else null
}.toSet()

/** Splits [text] into lines no wider than [width], at spaces **/
private fun wrap(text: String, width: Float): List<String> {
    val lines = ArrayList<String>()
    var line = ""
    for (word in text.split(' ')) {
        val candidate = if (line.isEmpty()) word else "$line $word"
        if (line.isNotEmpty() && textWidth(candidate) > width) {
            lines += line
            line = word
        } else line = candidate
    }
    if (line.isNotEmpty()) lines += line
    return lines
}
