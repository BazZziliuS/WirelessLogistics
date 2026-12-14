package org.cloudea.wirelesslogistics.client.editor

import imgui.ImGui
import imgui.extension.imnodes.ImNodes
import imgui.flag.ImGuiCol
import imgui.flag.ImGuiTableColumnFlags
import imgui.flag.ImGuiTableFlags
import org.cloudea.wirelesslogistics.client.imgui.Icons
import org.cloudea.wirelesslogistics.client.imgui.Theme
import org.cloudea.wirelesslogistics.client.imgui.dp
import org.cloudea.wirelesslogistics.client.imgui.textWidth
import org.cloudea.wirelesslogistics.graph.Graph
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.node.utilities.VarNode
import org.cloudea.wirelesslogistics.graph.pin.Pin
import org.cloudea.wirelesslogistics.graph.pin.StorePin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.registry.ModNodes

/** The tool window on the right: the selected node's settings and connections, or an overview of the graph **/
class PropertiesPanel(private val graph: Graph, private val editor: GraphEditor) {

    fun render() {
        val selected = editor.selectedNodes.toList().mapNotNull(graph::findByNodeId)
        when {
            selected.isEmpty() -> overview()
            selected.size == 1 -> node(selected.single())
            else -> {
                ImGui.textDisabled(EditorLang.count("selected_count", selected.size))
                ImGui.separator()
                for (node in selected) {
                    if (ImGui.collapsingHeader("${NodeStyle.icon(node)}  ${EditorLang.node(node.name)}##sel_${node.id}")) {
                        node(node, header = false)
                    }
                }
            }
        }
    }

    private val redstoneChoice = imgui.type.ImInt()

    /** What a redstone signal into the block does, and whether the controller runs right now **/
    private fun redstoneMode() {
        ImGui.spacing()
        ImGui.textDisabled(EditorLang.text("redstone_mode"))
        val modes = org.cloudea.wirelesslogistics.graph.RedstoneMode.entries
        redstoneChoice.set(graph.redstoneMode.ordinal)
        ImGui.setNextItemWidth(-1f)
        if (comboBox("##redstone_mode", redstoneChoice, modes.map { EditorLang.text("redstone_mode.${it.key}") }.toTypedArray())) {
            graph.redstoneMode = org.cloudea.wirelesslogistics.graph.RedstoneMode.of(redstoneChoice.get())
            editor.pushUpdate()
        }
        if (ImGui.isItemHovered()) ImGui.setTooltip(EditorLang.text("redstone_mode.hint"))
        val running = graph.tile.blockState.getValue(org.cloudea.wirelesslogistics.block.ENABLED)
        ImGui.textColored(Theme.rgba(if (running) Theme.SUCCESS else Theme.ERROR),
            EditorLang.text(if (running) "redstone_mode.running" else "redstone_mode.stopped"))
    }

    private fun overview() {
        sectionTitle(EditorLang.text("graph"))
        ImGui.text(EditorLang.text("node_count", graph.nodes.size))
        ImGui.text(EditorLang.text("link_count", graph.links.size))
        val range = org.cloudea.wirelesslogistics.config.ServerConfig.maxLinkDistance
        ImGui.text(if (range > 0) EditorLang.text("range", range) else EditorLang.text("range_unlimited"))
        if (ImGui.button("${Icons.EYE} ${EditorLang.text("tool.show_in_world")}")) {
            net.minecraft.client.Minecraft.getInstance().tell {
                net.minecraft.client.Minecraft.getInstance().setScreen(null)
                org.cloudea.wirelesslogistics.client.selection.LinkHighlight.show(graph.tile)
            }
        }
        if (ImGui.isItemHovered()) ImGui.setTooltip(EditorLang.text("show_in_world.hint"))
        redstoneMode()
        ImGui.spacing()
        val counts = graph.nodes.groupingBy { ModNodes.typeOf(it)?.category ?: "other" }.eachCount()
        // in the palette's order
        val order = ModNodes.byCategory.keys.toList()
        for ((category, count) in counts.entries.sortedBy { order.indexOf(it.key).let { i -> if (i < 0) order.size else i } }) {
            ImGui.pushStyleColor(ImGuiCol.Text, Theme.rgba(Theme.categoryColor(category)))
            ImGui.text(Icons.category(category))
            ImGui.popStyleColor()
            ImGui.sameLine()
            ImGui.text("${EditorLang.category(category)}: $count")
        }
        ImGui.spacing()
        ImGui.separator()
        ImGui.spacing()
        ImGui.pushTextWrapPos(0f)
        ImGui.textDisabled(EditorLang.text("properties.empty"))
        ImGui.popTextWrapPos()
    }

    private fun node(node: Node, header: Boolean = true) {
        val type = ModNodes.typeOf(node)
        val accent = Theme.categoryColor(type?.category)
        if (header) {
            headerCard(node, type, accent)
            if (actions(node)) return
        }

        // what can be set (inputs, a variable's value) and what the node reads (outputs) are two sections
        val pins = (node.inputs + node.outputs).filterIsInstance<VarPin>()
        val settings = pins.filter { (it.isInput && !it.isLinked()) || (node is VarNode && !it.isInput) }
        val readings = pins.filter { !it.isInput && node !is VarNode }
        if (settings.isNotEmpty()) {
            sectionTitle(EditorLang.text("settings"))
            valueTable("settings_${node.id}", settings) { pin ->
                ImGui.setNextItemWidth(-1f)
                pin.drawValue(showLabel = false)
            }
        }
        if (readings.isNotEmpty()) {
            sectionTitle(EditorLang.text("section.readings"))
            valueTable("readings_${node.id}", readings) { pin ->
                ImGui.alignTextToFramePadding()
                ImGui.text(formatValue(pin.value))
            }
        }
        val linkedInputs = pins.filter { it.isInput && it.isLinked() }
        if (linkedInputs.isNotEmpty()) {
            ImGui.pushTextWrapPos(0f)
            ImGui.textDisabled("${Icons.LINK} " + EditorLang.text("properties.linked_values", linkedInputs.joinToString { it.label }))
            ImGui.popTextWrapPos()
        }

        // only buffers that can hold something, "block in" pins are just link points
        for (store in (node.inputs + node.outputs).filterIsInstance<StorePin>()) {
            if (store.slots == 0 && store.maxEnergyStored == 0 && store.tanks == 0) continue
            if (store.name.startsWith("block") || store.name.startsWith("network")) continue
            sectionTitle("${EditorLang.text("contents")}: ${EditorLang.pin(store.name)}")
            contents(store)
        }

        val all = node.inputs + node.outputs
        val linked = all.filter { it.isLinked() }
        sectionTitle("${EditorLang.text("section.connections")}  ${linked.size}/${all.size}")
        if (linked.isEmpty()) {
            ImGui.pushTextWrapPos(0f)
            ImGui.textDisabled(EditorLang.text("properties.no_links"))
            ImGui.popTextWrapPos()
        } else for (pin in linked) connectionRow(pin)
    }

    /** Icon, name, category and description on a tinted card with the category's color on the left **/
    private fun headerCard(node: Node, type: org.cloudea.wirelesslogistics.registry.NodeType<*>?, accent: Int) {
        val drawList = ImGui.getWindowDrawList()
        val pad = 8.dp
        val x = ImGui.getCursorScreenPosX()
        val y = ImGui.getCursorScreenPosY()
        val width = ImGui.getContentRegionAvailX()
        drawList.channelsSplit(2)
        drawList.channelsSetCurrent(1)
        ImGui.setCursorScreenPos(x + pad + 3.dp, y + pad)
        ImGui.beginGroup()
        ImGui.pushStyleColor(ImGuiCol.Text, Theme.rgba(accent))
        ImGui.text(NodeStyle.icon(node))
        ImGui.popStyleColor()
        ImGui.sameLine()
        ImGui.text(EditorLang.node(node.name))
        ImGui.sameLine()
        ImGui.textDisabled("#${node.id}")
        if (type != null) {
            ImGui.textColored(Theme.rgba(accent, 0.85f), "${Icons.category(type.category)}  ${EditorLang.category(type.category)}")
            // the wrap position is in window coordinates
            ImGui.pushTextWrapPos(x - ImGui.getWindowPosX() + width - pad)
            ImGui.textDisabled(EditorLang.description(type.key))
            ImGui.popTextWrapPos()
        }
        ImGui.endGroup()
        val bottom = ImGui.getItemRectMaxY() + pad
        drawList.channelsSetCurrent(0)
        drawList.addRectFilled(x, y, x + width, bottom, Theme.rgba(accent, 0.12f), 4.dp)
        drawList.addRectFilled(x, y, x + 3.dp, bottom, Theme.rgba(accent), 4.dp)
        drawList.channelsMerge()
        ImGui.setCursorScreenPos(x, bottom)
        ImGui.dummy(0f, 4.dp)
    }

    private val textSize = imgui.ImVec2()

    /** Puts the next button beside the last one when it fits in the panel, else on the next line **/
    private fun sameLineIfFits(label: String) {
        val spacing = ImGui.getStyle().itemSpacingX
        ImGui.calcTextSize(textSize, label)
        val width = textSize.x + ImGui.getStyle().framePaddingX * 2f
        val right = ImGui.getWindowPosX() + ImGui.getWindowContentRegionMaxX()
        if (ImGui.getItemRectMaxX() + spacing + width <= right) ImGui.sameLine()
    }

    /** Focus, duplicate, delete; true when the node was deleted. A narrow panel puts them on several lines **/
    private fun actions(node: Node): Boolean {
        if (ImGui.button("${Icons.CROSSHAIRS} ${EditorLang.text("focus")}")) editor.centerOn(node.id)
        val duplicate = "${Icons.CLONE} ${EditorLang.text("duplicate")}"
        sameLineIfFits(duplicate)
        if (ImGui.button(duplicate)) editor.duplicate(listOf(node))
        if (ImGui.isItemHovered()) ImGui.setTooltip(EditorLang.text("duplicate.hint"))
        val deleteLabel = "${Icons.TRASH} ${EditorLang.text("delete_node")}"
        sameLineIfFits(deleteLabel)
        ImGui.pushStyleColor(ImGuiCol.Text, Theme.rgba(Theme.ERROR))
        val delete = ImGui.button(deleteLabel)
        ImGui.popStyleColor()
        if (delete) {
            graph.removeNode(node.id)
            editor.pushUpdate()
        }
        return delete
    }

    private fun valueTable(id: String, pins: List<VarPin>, value: (VarPin) -> Unit) {
        if (!ImGui.beginTable(id, 2, ImGuiTableFlags.SizingStretchProp)) return
        // the name column also holds the pin's colored dot
        ImGui.tableSetupColumn("name", ImGuiTableColumnFlags.WidthFixed,
            nameColumn(pins.map { it.label }) + textWidth(Icons.CIRCLE) + ImGui.getStyle().itemSpacingX)
        ImGui.tableSetupColumn("value", ImGuiTableColumnFlags.WidthStretch)
        for (pin in pins) {
            ImGui.tableNextRow()
            ImGui.tableNextColumn()
            ImGui.alignTextToFramePadding()
            ImGui.pushStyleColor(ImGuiCol.Text, Theme.rgba(NodeStyle.pinColor(pin)))
            ImGui.text(Icons.CIRCLE)
            ImGui.popStyleColor()
            ImGui.sameLine()
            ImGui.text(pin.label)
            ImGui.tableNextColumn()
            value(pin)
        }
        ImGui.endTable()
    }

    /** A buffer: its items as icons with their counts, energy and fluid as bars **/
    private fun contents(store: StorePin) {
        val stacks = (0 until store.slots).map(store::getStackInSlot).filter { !it.isEmpty }
        if (store.slots > 0) {
            if (stacks.isEmpty()) ImGui.textDisabled(EditorLang.text("empty"))
            val size = ImGui.getFrameHeight() * 1.4f
            val perRow = maxOf(1, ((ImGui.getContentRegionAvailX() + ImGui.getStyle().itemSpacingX) / (size + ImGui.getStyle().itemSpacingX)).toInt())
            for ((index, stack) in stacks.withIndex()) {
                if (index % perRow != 0) ImGui.sameLine()
                val x = ImGui.getCursorScreenPosX()
                val y = ImGui.getCursorScreenPosY()
                if (!org.cloudea.wirelesslogistics.client.imgui.ItemIcons.draw(stack.item, size)) ImGui.dummy(size, size)
                if (ImGui.isItemHovered()) ImGui.setTooltip("${stack.count} × ${stack.hoverName.string}")
                if (stack.count > 1) {
                    val text = stack.count.toString()
                    ImGui.getWindowDrawList().addText(x + size - textWidth(text), y + size - ImGui.getTextLineHeight(), Theme.rgba(Theme.TEXT), text)
                }
            }
        }
        if (store.maxEnergyStored > 0) {
            ImGui.progressBar(store.energyStored.toFloat() / store.maxEnergyStored, -1f, 0f,
                EditorLang.text("energy", store.energyStored))
        }
        for (tank in 0 until store.tanks) {
            val fluid = store.getFluidInTank(tank)
            val capacity = store.getTankCapacity(tank)
            val name = if (fluid.isEmpty) EditorLang.text("empty") else fluid.hoverName.string
            ImGui.progressBar(if (capacity > 0) fluid.amount.toFloat() / capacity else 0f, -1f, 0f,
                EditorLang.text("fluid", name, fluid.amount, capacity))
        }
    }

    /** A linked pin: its name, then every node it is linked to (a click goes there) **/
    private fun connectionRow(pin: Pin) {
        ImGui.pushStyleColor(ImGuiCol.Text, Theme.rgba(NodeStyle.pinColor(pin)))
        ImGui.text(if (pin.isInput) Icons.SIGN_IN else Icons.SIGN_OUT)
        ImGui.popStyleColor()
        ImGui.sameLine()
        ImGui.text(EditorLang.pin(pin.name))
        ImGui.indent(ImGui.getFontSize() + ImGui.getStyle().itemSpacingX)
        for (other in pin.links.values.mapNotNull(graph::findByPin)) {
            val target = other.parent
            val category = ModNodes.typeOf(target)?.category
            ImGui.pushStyleColor(ImGuiCol.Text, Theme.rgba(Theme.categoryColor(category)))
            ImGui.text(Icons.ANGLE_RIGHT)
            ImGui.popStyleColor()
            ImGui.sameLine()
            if (ImGui.selectable("${NodeStyle.icon(target)} ${EditorLang.node(target.name)} · ${EditorLang.pin(other.name)}##${pin.id}_${other.id}")) {
                editor.centerOn(target.id)
            }
            if (ImGui.isItemHovered()) ImGui.setTooltip(EditorLang.text("properties.go_to"))
        }
        ImGui.unindent(ImGui.getFontSize() + ImGui.getStyle().itemSpacingX)
    }

    /** A name column as wide as its longest name, within reason **/
    private fun nameColumn(names: List<String>): Float {
        val longest = names.maxOfOrNull { textWidth(it) } ?: 0f
        return longest.coerceIn(60.dp, ImGui.getContentRegionAvailX() * 0.5f) + 4.dp
    }

    private fun formatValue(value: Any?): String = when (value) {
        is Boolean -> EditorLang.bool(value)
        is Int -> "%,d".format(value)
        is Float -> if (kotlin.math.abs(value) >= 1000f) "%,.0f".format(value) else "%,.2f".format(value)
        is net.minecraft.core.BlockPos -> "${value.x}, ${value.y}, ${value.z}"
        is net.minecraft.core.Direction -> EditorLang.face(value)
        null -> "—"
        else -> value.toString()
    }

    private fun sectionTitle(title: String) {
        ImGui.dummy(0f, 6.dp)
        ImGui.textDisabled(title.uppercase())
        ImGui.separator()
        ImGui.dummy(0f, 2.dp)
    }

    private val Pin.isInput: Boolean get() = connectorType == Pin.ConnectorType.Input
}
