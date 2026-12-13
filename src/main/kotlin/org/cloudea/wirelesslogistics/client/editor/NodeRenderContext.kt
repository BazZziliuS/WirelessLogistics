package org.cloudea.wirelesslogistics.client.editor

import imgui.ImGui
import imgui.ImVec2
import imgui.extension.imnodes.ImNodes
import imgui.extension.imnodes.flag.ImNodesColorStyle
import imgui.type.ImInt
import imgui.type.ImString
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

    private var pushedColors = 0

    /** True while a node is drawn, widgets may make it wider then **/
    internal var insideNode = false
        private set

    fun begin(node: Node, minWidth: Int = 140) {
        val accent = Theme.categoryColor(NodeStyle.category(node))
        pushColor(ImNodesColorStyle.TitleBar, Theme.mix(accent, Theme.PANEL, 0.62f))
        pushColor(ImNodesColorStyle.TitleBarHovered, Theme.mix(accent, Theme.PANEL, 0.52f))
        pushColor(ImNodesColorStyle.TitleBarSelected, Theme.mix(accent, Theme.PANEL, 0.45f))
        if (node.id in selectedNodes) pushColor(ImNodesColorStyle.NodeOutline, Theme.ACCENT)

        ImNodes.beginNode(node.id)
        insideNode = true
        ImNodes.beginNodeTitleBar()
        contentLeft = ImGui.getCursorScreenPosX()
        ImGui.pushStyleColor(imgui.flag.ImGuiCol.Text, Theme.rgba(Theme.mix(accent, 0xFFFFFF, 0.35f)))
        ImGui.text(NodeStyle.icon(node))
        ImGui.popStyleColor()
        ImGui.sameLine()
        val title = EditorLang.node(node.name)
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
            ImNodes.popColorStyle()
        }
        ImGui.endGroup()
        contentRight = maxOf(contentRight, ImGui.getItemRectMaxX())
        for (pin in node.outputs) {
            ImNodes.pushColorStyle(ImNodesColorStyle.Pin, Theme.rgba(NodeStyle.pinColor(pin)))
            ImNodes.beginOutputAttribute(pin.id, NodeStyle.pinShape(pin))
            renderPin(pin)
            ImNodes.endOutputAttribute()
            ImNodes.popColorStyle()
        }
        ImNodes.endNode()
        insideNode = false
        repeat(pushedColors) { ImNodes.popColorStyle() }
        pushedColors = 0
    }

    private fun pushColor(index: Int, rgb: Int) {
        ImNodes.pushColorStyle(index, Theme.rgba(rgb))
        pushedColors++
    }
}
