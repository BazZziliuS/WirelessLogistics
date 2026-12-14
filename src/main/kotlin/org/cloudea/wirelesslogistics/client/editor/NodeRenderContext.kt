package org.cloudea.wirelesslogistics.client.editor

import imgui.ImGui
import imgui.ImVec2
import imgui.extension.imnodes.ImNodes
import imgui.extension.imnodes.flag.ImNodesColorStyle
import imgui.type.ImInt
import imgui.type.ImString
import org.cloudea.wirelesslogistics.client.imgui.Icons
import org.cloudea.wirelesslogistics.client.imgui.Theme
import org.cloudea.wirelesslogistics.client.imgui.dp
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.Pin

/** Shared state and helpers for drawing one node: title bar, pins and the node's frame **/
class NodeRenderContext {
    val selected = ImInt(0)
    val bufferText = ImString()
    val bufferVec = ImVec2()
    val types: Array<String> get() = Type.entries.map(EditorLang::type).toTypedArray()

    /** Nodes that are selected in the editor this frame, drawn with an accent outline **/
    internal var selectedNodes: Set<Int> = emptySet()

    /** Problems and activity of the graph, see [GraphStatusView] **/
    internal var status: GraphStatusView? = null

    /** Screen centre of every pin drawn this frame, packed x and y: the flow along the links starts there **/
    internal val pinCenters = it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap()

    private fun remember(pin: Pin, x: Float) {
        val y = (ImGui.getItemRectMinY() + ImGui.getItemRectMaxY()) / 2f
        pinCenters.put(pin.id, (x.toRawBits().toLong() shl 32) or (y.toRawBits().toLong() and 0xFFFFFFFFL))
    }

    private var pushedColors = 0
    private var disabledNode = false

    /** True while a node is drawn, widgets may make it wider then **/
    internal var insideNode = false
        private set

    fun begin(node: Node, minWidth: Int = 140) {
        // a switched off node is grey and faded
        val accent = if (node.disabled) Theme.TEXT_DIM else Theme.categoryColor(NodeStyle.category(node))
        disabledNode = node.disabled
        if (disabledNode) ImGui.pushStyleVar(imgui.flag.ImGuiStyleVar.Alpha, 0.5f)
        // the editor's own selection (Ctrl + click) is not known to imnodes: it looks selected all the same
        val selected = node.id in selectedNodes
        pushColor(ImNodesColorStyle.TitleBar, Theme.mix(accent, Theme.PANEL, if (selected) 0.45f else 0.62f))
        if (selected) pushColor(ImNodesColorStyle.NodeBackground, Theme.NODE_HOVER)
        pushColor(ImNodesColorStyle.TitleBarHovered, Theme.mix(accent, Theme.PANEL, 0.52f))
        pushColor(ImNodesColorStyle.TitleBarSelected, Theme.mix(accent, Theme.PANEL, 0.45f))
        val problems = status?.problems?.get(node.id)
        when {
            selected -> pushColor(ImNodesColorStyle.NodeOutline, Theme.ACCENT)
            problems != null -> pushColor(ImNodesColorStyle.NodeOutline, if (problems.any { it.error }) Theme.ERROR else Theme.WARNING)
        }

        ImNodes.beginNode(node.id)
        insideNode = true
        ImNodes.beginNodeTitleBar()
        contentLeft = ImGui.getCursorScreenPosX()
        ImGui.pushStyleColor(imgui.flag.ImGuiCol.Text, Theme.rgba(Theme.mix(accent, 0xFFFFFF, 0.35f)))
        ImGui.text(NodeStyle.icon(node))
        ImGui.popStyleColor()
        ImGui.sameLine()
        val title = if (node.disabled) "${EditorLang.node(node.name)}  ${Icons.BAN}" else EditorLang.node(node.name)
        ImGui.text(title)
        ImGui.calcTextSize(bufferVec, title)
        val used = bufferVec.x + ImGui.getFontSize() + ImGui.getStyle().itemSpacingX
        if (used < minWidth.dp) {
            ImGui.sameLine()
            ImGui.dummy(minWidth.dp - used, 0f)
        }
        ImNodes.endNodeTitleBar()
        // not the title bar's item rect: imnodes makes it as wide as the node was last frame
        contentRight = contentLeft + maxOf(used, minWidth.dp)
        // everything up to the outputs, measured so the outputs can be right aligned to it
        ImGui.beginGroup()
    }

    /** Left and right edge of the node's content this frame, without the outputs **/
    private var contentLeft = 0f
    private var contentRight = 0f

    /**
     * The label of a pin, outputs are right aligned to the content of this frame. Aligning them to the node's
     * size of the last frame instead would keep the node as wide as it ever was: it could grow (a zoom, an open
     * combo, a longer value) but never shrink back.
     */
    fun renderPin(pin: Pin) {
        val label = EditorLang.pin(pin.name)
        if (pin.connectorType == Pin.ConnectorType.Output) {
            ImGui.calcTextSize(bufferVec, label)
            val width = contentRight - contentLeft - bufferVec.x
            if (width > 0) {
                ImGui.dummy(width, 0f)
                ImGui.sameLine(0f, 0f)
            }
            ImGui.text(label)
        } else ImGui.text(label)
    }

    fun end(node: Node) {
        for (pin in node.inputs) {
            ImNodes.pushColorStyle(ImNodesColorStyle.Pin, Theme.rgba(NodeStyle.pinColor(pin)))
            ImNodes.beginInputAttribute(pin.id, NodeStyle.pinShape(pin))
            renderPin(pin)
            ImNodes.endInputAttribute()
            remember(pin, ImNodes.getNodeScreenSpacePosX(node.id))
            ImNodes.popColorStyle()
        }
        ImGui.endGroup()
        contentRight = maxOf(contentRight, ImGui.getItemRectMaxX())
        for (pin in node.outputs) {
            ImNodes.pushColorStyle(ImNodesColorStyle.Pin, Theme.rgba(NodeStyle.pinColor(pin)))
            ImNodes.beginOutputAttribute(pin.id, NodeStyle.pinShape(pin))
            renderPin(pin)
            ImNodes.endOutputAttribute()
            remember(pin, ImNodes.getNodeScreenSpacePosX(node.id) + ImNodes.getNodeDimensionsX(node.id))
            ImNodes.popColorStyle()
        }
        drawBadges(node)
        ImNodes.endNode()
        if (disabledNode) ImGui.popStyleVar()
        disabledNode = false
        insideNode = false
        repeat(pushedColors) { ImNodes.popColorStyle() }
        pushedColors = 0
    }

    /**
     * Drawn over the node, outside its layout so nothing moves when they come and go: a warning sign on the top
     * right corner for problems, what the node moved last second above it.
     */
    private fun drawBadges(node: Node) {
        val draw = ImGui.getWindowDrawList()
        val left = ImNodes.getNodeScreenSpacePosX(node.id)
        val top = ImNodes.getNodeScreenSpacePosY(node.id)
        val right = left + ImNodes.getNodeDimensionsX(node.id)
        if (node.note.isNotEmpty()) {
            // a note: a little sheet on the top left corner, the note shows when the mouse is over the node
            val size = ImGui.getFontSize() * 1.1f
            val x = left - size * 0.35f
            val y = top - size * 0.35f
            draw.addRectFilled(x, y, x + size, y + size, Theme.rgba(Theme.WARNING), size * 0.2f)
            ImGui.calcTextSize(bufferVec, Icons.STICKY_NOTE)
            draw.addText(x + (size - bufferVec.x) / 2f, y + (size - bufferVec.y) / 2f, Theme.rgba(0x1E1F22), Icons.STICKY_NOTE)
        }
        val status = status ?: return
        val problems = status.problems[node.id]
        val moved = status.moved(node.id)
        if (problems == null && moved == 0L) return
        if (problems != null) {
            val error = problems.any { it.error }
            val radius = ImGui.getFontSize() * 0.62f
            val cx = right - radius * 0.4f
            val cy = top - radius * 0.4f
            draw.addCircleFilled(cx, cy, radius, Theme.rgba(if (error) Theme.ERROR else Theme.WARNING))
            ImGui.calcTextSize(bufferVec, "!")
            draw.addText(cx - bufferVec.x / 2f, cy - bufferVec.y / 2f, Theme.rgba(0x1E1F22), "!")
            if (ImGui.isMouseHoveringRect(cx - radius, cy - radius, cx + radius, cy + radius)) {
                ImGui.setTooltip(problems.joinToString("\n") { "${if (it.error) Icons.WARNING else Icons.INFO}  ${EditorLang.text("problem.${it.key}")}" })
            }
        }
        if (moved > 0L) {
            val unit = when {
                node.name.contains("Fluid") -> " mB"
                node.name.contains("Power") -> " FE"
                else -> ""
            }
            val text = "${Icons.EXCHANGE} ${compact(moved)}$unit/s"
            ImGui.calcTextSize(bufferVec, text)
            val pad = ImGui.getFontSize() * 0.3f
            val y = top - bufferVec.y - pad * 2.5f
            draw.addRectFilled(left, y, left + bufferVec.x + pad * 2, y + bufferVec.y + pad, Theme.rgba(Theme.mix(Theme.SUCCESS, Theme.CANVAS, 0.55f)), pad)
            draw.addText(left + pad, y + pad / 2f, Theme.rgba(Theme.TEXT), text)
        }
    }

    private fun compact(value: Long): String = when {
        value >= 1_000_000 -> "%.1fM".format(java.util.Locale.ROOT, value / 1_000_000.0)
        value >= 10_000 -> "%.1fk".format(java.util.Locale.ROOT, value / 1000.0)
        else -> value.toString()
    }

    private fun pushColor(index: Int, rgb: Int) {
        ImNodes.pushColorStyle(index, Theme.rgba(rgb))
        pushedColors++
    }
}
