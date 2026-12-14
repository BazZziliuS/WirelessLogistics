package org.cloudea.wirelesslogistics.client.editor

import imgui.ImGui
import imgui.extension.imnodes.ImNodes
import imgui.flag.ImGuiMouseButton
import imgui.flag.ImGuiMouseCursor
import imgui.type.ImString
import org.cloudea.wirelesslogistics.client.imgui.Gui
import org.cloudea.wirelesslogistics.client.imgui.Icons
import org.cloudea.wirelesslogistics.client.imgui.Theme
import org.cloudea.wirelesslogistics.client.imgui.dp
import org.cloudea.wirelesslogistics.graph.Graph
import org.cloudea.wirelesslogistics.graph.GraphFrame

/**
 * Comment frames on the canvas (see [GraphFrame]): drawn behind the nodes, moved by their title together with
 * the nodes inside, resized by their corner, renamed, recoloured and deleted from their menu.
 *
 * imnodes knows nothing about them: they are drawn into the editor's background and handled with invisible imgui
 * buttons, which imnodes leaves alone (it does not start a box selection over a hovered item).
 */
class FrameLayer(private val editor: GraphEditor, private val graph: () -> Graph) {
    /** Screen position of grid position 0,0 this frame, from a node imnodes already knows; null without nodes **/
    private var originX = 0f
    private var originY = 0f
    private var known = false

    /** A node drawn last frame: its screen and grid positions give the panning (imgui-java cannot read it) **/
    internal var anchorNode = -1

    /** Editor units to pixels: the UI scale and the zoom **/
    private val scale: Float get() = Gui.scale * editor.zoom

    /** The frame whose menu should open, the editor opens it outside the canvas (see GraphEditor) **/
    internal var menuFor: GraphFrame? = null
    internal var menuRequested = false

    /** True while the mouse is on a frame's title or corner: the canvas' own right-click menu stays closed **/
    var hovered = false
        private set

    private var dragging: GraphFrame? = null
    private var dragNodes: List<Int> = emptyList()
    private var resizing: GraphFrame? = null
    private var changed = false
    internal val renameBuffer = ImString(GraphFrame.MAX_TITLE + 1)

    /** Before the nodes, inside the node editor **/
    fun render() {
        val graph = graph()
        hovered = false
        known = anchorNode != -1 && graph.findByNodeId(anchorNode) != null
        if (known) {
            originX = ImNodes.getNodeScreenSpacePosX(anchorNode) - ImNodes.getNodeGridSpacePosX(anchorNode)
            originY = ImNodes.getNodeScreenSpacePosY(anchorNode) - ImNodes.getNodeGridSpacePosY(anchorNode)
        }
        if (!known || graph.frames.isEmpty()) return
        val draw = ImGui.getWindowDrawList()
        val titleHeight = ImGui.getFontSize() + 8.dp * editor.zoom
        val rounding = 6.dp * editor.zoom
        for (frame in graph.frames.toList()) {
            val x = screenX(frame.x)
            val y = screenY(frame.y)
            val w = frame.width * scale
            val h = frame.height * scale
            draw.addRectFilled(x, y, x + w, y + h, Theme.rgba(frame.color, 0.10f), rounding)
            draw.addRectFilled(x, y, x + w, y + titleHeight, Theme.rgba(frame.color, 0.35f), rounding)
            draw.addRect(x, y, x + w, y + h, Theme.rgba(frame.color, 0.55f), rounding, 0, 1.5f)
            draw.pushClipRect(x, y, x + w - 4f, y + titleHeight, true)
            draw.addText(x + 8.dp * editor.zoom, y + (titleHeight - ImGui.getFontSize()) / 2f, Theme.rgba(Theme.TEXT), frame.title)
            draw.popClipRect()

            // the title moves the frame
            ImGui.setCursorScreenPos(x, y)
            ImGui.invisibleButton("##frame_title_${frame.id}", maxOf(w, 1f), titleHeight)
            if (ImGui.isItemHovered()) {
                hovered = true
                ImGui.setMouseCursor(ImGuiMouseCursor.ResizeAll)
            }
            if (ImGui.isItemActivated()) {
                dragging = frame
                dragNodes = nodesInside(frame)
            }
            if (ImGui.isItemClicked(ImGuiMouseButton.Right) || ImGui.isMouseDoubleClicked(ImGuiMouseButton.Left) && ImGui.isItemHovered()) {
                menuFor = frame
                menuRequested = true
                renameBuffer.set(frame.title)
            }
            if (dragging === frame && ImGui.isItemActive()) {
                val dx = ImGui.getIO().mouseDeltaX
                val dy = ImGui.getIO().mouseDeltaY
                if (dx != 0f || dy != 0f) {
                    frame.x += dx / scale
                    frame.y += dy / scale
                    for (id in dragNodes) {
                        ImNodes.setNodeScreenSpacePos(id, ImNodes.getNodeScreenSpacePosX(id) + dx, ImNodes.getNodeScreenSpacePosY(id) + dy)
                    }
                    changed = true
                }
            }

            // the bottom right corner resizes it
            val grip = 14.dp * editor.zoom
            ImGui.setCursorScreenPos(x + w - grip, y + h - grip)
            ImGui.invisibleButton("##frame_size_${frame.id}", grip, grip)
            val gripHovered = ImGui.isItemHovered()
            if (gripHovered) {
                hovered = true
                ImGui.setMouseCursor(ImGuiMouseCursor.ResizeNWSE)
            }
            if (ImGui.isItemActivated()) resizing = frame
            if (resizing === frame && ImGui.isItemActive()) {
                frame.width = maxOf(GraphFrame.MIN_SIZE, frame.width + ImGui.getIO().mouseDeltaX / scale)
                frame.height = maxOf(GraphFrame.MIN_SIZE, frame.height + ImGui.getIO().mouseDeltaY / scale)
                changed = true
            }
            val gripColor = Theme.rgba(frame.color, if (gripHovered || resizing === frame) 0.9f else 0.5f)
            draw.addTriangleFilled(x + w - 3f, y + h - grip, x + w - 3f, y + h - 3f, x + w - grip, y + h - 3f, gripColor)
        }
        if (!ImGui.isMouseDown(ImGuiMouseButton.Left)) {
            dragging = null
            resizing = null
            if (changed) {
                changed = false
                editor.pushUpdate()
            }
        }
    }

    /** A point on the title of [frame], for the tests **/
    internal fun titlePoint(frame: GraphFrame): Pair<Float, Float> = screenX(frame.x) + 20f to screenY(frame.y) + 6f

    private fun screenX(x: Float) = originX + x * scale
    private fun screenY(y: Float) = originY + y * scale
    private fun unitX(screen: Float) = (screen - originX) / scale
    private fun unitY(screen: Float) = (screen - originY) / scale

    /** Nodes whose middle is inside [frame], they move with it **/
    internal fun nodesInside(frame: GraphFrame): List<Int> = graph().nodes.map { it.id }.filter { id ->
        val cx = unitX(ImNodes.getNodeScreenSpacePosX(id) + ImNodes.getNodeDimensionsX(id) / 2f)
        val cy = unitY(ImNodes.getNodeScreenSpacePosY(id) + ImNodes.getNodeDimensionsY(id) / 2f)
        cx in frame.x..frame.x + frame.width && cy in frame.y..frame.y + frame.height
    }

    /**
     * A new frame around [nodes], or in the middle of the canvas when there are none. Returns null when the
     * graph has as many frames as allowed or the position is unknown (no nodes yet).
     */
    fun create(nodes: Collection<Int>, title: String): GraphFrame? {
        val graph = graph()
        if (graph.frames.size >= GraphFrame.MAX_FRAMES || !known) return null
        val frame = GraphFrame(0, unitX(editor.canvasX + editor.canvasWidth / 2f) - 160f, unitY(editor.canvasY + editor.canvasHeight / 2f) - 100f, 320f, 200f, title, GraphFrame.COLORS[0])
        if (nodes.isNotEmpty()) fit(frame, nodes)
        frame.id = (graph.frames.maxOfOrNull { it.id } ?: 0) + 1
        graph.frames += frame
        return frame
    }

    /** Puts [frame] around [nodes], with room for its title **/
    private fun fit(frame: GraphFrame, nodes: Collection<Int>) {
        val pad = 20f
        val titleSpace = (ImGui.getFontSize() + 8.dp * editor.zoom) / scale
        val left = nodes.minOf { unitX(ImNodes.getNodeScreenSpacePosX(it)) }
        val top = nodes.minOf { unitY(ImNodes.getNodeScreenSpacePosY(it)) }
        val right = nodes.maxOf { unitX(ImNodes.getNodeScreenSpacePosX(it) + ImNodes.getNodeDimensionsX(it)) }
        val bottom = nodes.maxOf { unitY(ImNodes.getNodeScreenSpacePosY(it) + ImNodes.getNodeDimensionsY(it)) }
        frame.x = left - pad
        frame.y = top - pad - titleSpace
        frame.width = right - left + pad * 2
        frame.height = bottom - top + pad * 2 + titleSpace
    }

    /** Which nodes each frame holds now, to keep them together when the nodes are moved by [refit] **/
    fun members(): Map<GraphFrame, List<Int>> =
        if (!known) emptyMap() else graph().frames.associateWith(::nodesInside).filterValues { it.isNotEmpty() }

    /** After the nodes were arranged: every frame of [members] goes around its nodes again **/
    fun refit(members: Map<GraphFrame, List<Int>>) {
        val frames = graph().frames
        for ((frame, nodes) in members) {
            val alive = nodes.filter { graph().findByNodeId(it) != null }
            if (frame in frames && alive.isNotEmpty()) fit(frame, alive)
        }
    }

    /** The frame menu: title, colour, delete. Drawn by the editor outside the canvas **/
    fun drawMenu(): Boolean {
        val frame = menuFor ?: return false
        val graph = graph()
        if (frame !in graph.frames) {
            ImGui.closeCurrentPopup()
            return false
        }
        var edited = false
        ImGui.textDisabled(EditorLang.text("frame"))
        ImGui.setNextItemWidth(200.dp)
        if (ImGui.isWindowAppearing()) ImGui.setKeyboardFocusHere()
        if (ImGui.inputText("##frame_title", renameBuffer)) {
            frame.title = renameBuffer.get().take(GraphFrame.MAX_TITLE)
            edited = true
        }
        for ((index, color) in GraphFrame.COLORS.withIndex()) {
            if (index > 0) ImGui.sameLine()
            ImGui.pushStyleColor(imgui.flag.ImGuiCol.Button, Theme.rgba(color))
            ImGui.pushStyleColor(imgui.flag.ImGuiCol.ButtonHovered, Theme.rgba(Theme.mix(color, 0xFFFFFF, 0.2f)))
            val label = if (color == frame.color) Icons.CHECK else ""
            if (ImGui.button("$label##frame_color_$index", ImGui.getFrameHeight(), ImGui.getFrameHeight())) {
                frame.color = color
                edited = true
            }
            ImGui.popStyleColor(2)
        }
        ImGui.separator()
        if (ImGui.menuItem("${Icons.TRASH}  ${EditorLang.text("frame.delete")}")) {
            graph.frames.remove(frame)
            menuFor = null
            edited = true
        }
        return edited
    }

    /** The zoom changed around a screen point: frames follow the nodes **/
    fun zoomed(anchorX: Float, anchorY: Float, ratio: Float, newScale: Float) {
        if (!known) return
        for (frame in graph().frames) {
            val x = anchorX + (screenX(frame.x) - anchorX) * ratio
            val y = anchorY + (screenY(frame.y) - anchorY) * ratio
            frame.x = (x - originX) / newScale
            frame.y = (y - originY) / newScale
        }
    }
}
