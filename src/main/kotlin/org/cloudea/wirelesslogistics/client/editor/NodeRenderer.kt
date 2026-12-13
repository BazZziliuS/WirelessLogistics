package org.cloudea.wirelesslogistics.client.editor

import imgui.ImGui
import org.cloudea.wirelesslogistics.client.imgui.Icons
import org.cloudea.wirelesslogistics.client.imgui.Theme
import org.cloudea.wirelesslogistics.client.imgui.dp
import org.cloudea.wirelesslogistics.client.imgui.textWidth
import org.cloudea.wirelesslogistics.client.selection.BlockSelection
import org.cloudea.wirelesslogistics.config.ServerConfig
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.node.functions.CallNode
import org.cloudea.wirelesslogistics.graph.node.functions.FunctionNode
import org.cloudea.wirelesslogistics.graph.node.items.FilterNode
import org.cloudea.wirelesslogistics.graph.node.utilities.VarNode
import org.cloudea.wirelesslogistics.graph.node.world.BlockNode
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.util.info

/**
 * Draws the nodes. Most nodes are just their settings (the unlinked value inputs) and pins, a few have extra
 * controls. Nodes of optional integrations (Mekanism) are only ever drawn by [renderGeneric], so this class never
 * references their classes.
 */
object NodeRenderer {
    internal val context = NodeRenderContext()

    /** Draws [node] with the renderer of its type **/
    fun render(node: Node) {
        if (node.id == -1) return
        when (node) {
            is VarNode -> renderVariableNode(node)
            is BlockNode -> renderBlockNode(node)
            is FunctionNode -> renderFunctionNode(node)
            is CallNode -> renderCallNode(node)
            is FilterNode -> renderGeneric(node, 190)
            else -> renderGeneric(node)
        }
    }

    /** The node's unlinked value inputs as widgets, then its pins **/
    fun renderGeneric(node: Node, width: Int = 150) = with(context) {
        begin(node, width)
        ImGui.pushItemWidth(90.dp)
        for (pin in node.inputs) if (pin is VarPin && !pin.isLinked()) pin.drawValue()
        ImGui.popItemWidth()
        end(node)
    }

    fun renderVariableNode(node: VarNode) = with(context) {
        begin(node)
        selected.set(node.type.ordinal)
        ImGui.pushItemWidth(90.dp)
        if (comboBox("${EditorLang.pin("type")}##type_${node.id}", selected, types)) {
            node.type = Type.entries[selected.get()]
            node.output.type = node.type
            node.unattach() // links of the old type are invalid now
            PendingEdits.changed = true
            info { "Updated node type to ${node.type.typeName}" }
        }
        node.output.drawValue()
        ImGui.popItemWidth()
        end(node)
    }

    fun renderBlockNode(node: BlockNode) = with(context) {
        begin(node, 170)
        ImGui.pushItemWidth(90.dp)
        if (!node.Position.isLinked())
            node.Position.drawValue(drawSelectable = false)
        if (!node.Face.isLinked())
            node.Face.drawValue(drawSelectable = false)
        if (!node.Position.isLinked() && !node.Face.isLinked()) {
            if (ImGui.button("${Icons.CROSSHAIRS} ${EditorLang.text("select")}##${node.id}")) {
                BlockSelection.start(node)
            }
        }
        if (!node.Position.isLinked()) {
            // the block's picture next to its name
            val iconSize = ImGui.getTextLineHeight() * 1.6f
            val item = node.graph.tile.level?.getBlockState(node.Position(net.minecraft.core.BlockPos.ZERO)!!)?.block?.asItem()
            if (item != null && org.cloudea.wirelesslogistics.client.imgui.ItemIcons.draw(item, iconSize)) {
                ImGui.sameLine()
                ImGui.setCursorPosY(ImGui.getCursorPosY() + (iconSize - ImGui.getTextLineHeight()) / 2f)
            }
            ImGui.textDisabled(node.BlockName)
            // further than the server allows: the link does nothing, say so
            val range = ServerConfig.maxLinkDistance
            val pos = node.Position.value as? net.minecraft.core.BlockPos
            if (range > 0 && pos != null) {
                val distance = kotlin.math.sqrt(node.graph.tile.blockPos.distSqr(pos)).toInt()
                if (distance > range) {
                    ImGui.pushStyleColor(imgui.flag.ImGuiCol.Text, Theme.rgba(Theme.ERROR))
                    ImGui.text("${Icons.WARNING} ${EditorLang.text("too_far", distance, range)}")
                    ImGui.popStyleColor()
                }
            }
        }
        ImGui.popItemWidth()
        end(node)
    }

    fun renderCallNode(node: CallNode) = with(context) {
        begin(node)
        ImGui.pushItemWidth(90.dp)
        if (ImGui.button("${EditorLang.text("set")}##${node.id}")) {
            val function = node.graph.findFunction(node.NameIn("unnamed")!!)
            if (function != null) {
                node.clearParameters()
                function.parameters.forEach {
                    val pin = VarPin(it.name, it.type, it.value)
                    node.addParameter(pin)
                    node.graph.addPin(pin)
                }
                PendingEdits.changed = true
            }
        }
        ImGui.sameLine()
        node.NameIn.drawValue()
        ImGui.popItemWidth()
        end(node)
    }

    fun renderFunctionNode(node: FunctionNode) = with(context) {
        begin(node, 190)
        ImGui.pushItemWidth(90.dp)
        node.NameIn.drawValue()
        bufferText.set(node.varName)
        val addLabel = EditorLang.text("add_parameter")
        ImGui.setNextItemWidth(textWidth(addLabel) + ImGui.getFrameHeight() + ImGui.getStyle().framePaddingX * 2)
        if (ImGui.beginCombo("##combo_${node.id}", addLabel)) {
            ImGui.pushFont(org.cloudea.wirelesslogistics.client.imgui.Gui.uiFont)
            ImGui.pushItemWidth(90.dp)
            selected.set(node.varType.ordinal)
            if (comboBox("##type_${node.id}", selected, types)) {
                node.varType = Type.entries[selected.get()]
            }
            ImGui.sameLine()
            if (ImGui.inputText("##name_${node.id}", bufferText)) {
                node.varName = bufferText.get()
            }
            ImGui.sameLine()
            if (ImGui.button("${EditorLang.text("add")}##${node.id}")) {
                val pin = VarPin(node.varName, node.varType)
                node.addParameter(pin)
                node.graph.addPin(pin)
                node.varName = "param${node.parameters.size}"
                PendingEdits.changed = true
            }
            ImGui.popItemWidth()
            ImGui.popFont()
            ImGui.endCombo()
        }
        ImGui.popItemWidth()
        end(node)
    }
}
