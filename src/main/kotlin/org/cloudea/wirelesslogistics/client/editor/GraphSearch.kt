package org.cloudea.wirelesslogistics.client.editor

import imgui.ImGui
import org.lwjgl.glfw.GLFW
import imgui.flag.ImGuiStyleVar
import imgui.flag.ImGuiCol
import imgui.flag.ImGuiInputTextFlags
import imgui.type.ImString
import org.cloudea.wirelesslogistics.client.imgui.Icons
import org.cloudea.wirelesslogistics.client.imgui.Theme
import org.cloudea.wirelesslogistics.client.imgui.dp
import org.cloudea.wirelesslogistics.graph.Graph
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.node.world.BlockNode
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.registry.ModNodes

/**
 * Ctrl+F: finds nodes by their name, the block they link, coordinates, a value they hold (`minecraft:coal` in a
 * filter) or their note, and goes to them. Every word of the query must match.
 */
class GraphSearch(private val editor: GraphEditor, private val graph: () -> Graph) {
    private val query = ImString(96)

    /** One node found, with what matched besides its name **/
    class Hit(val node: Node, val detail: String?)

    /** For tests: what [query] finds **/
    fun find(text: String): List<Hit> {
        val words = text.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val hits = ArrayList<Hit>()
        for (node in graph().nodes.sortedBy { it.id }) {
            val fields = fields(node)
            if (words.all { word -> fields.any { it.second.contains(word) } }) {
                // the first field that is no name says why it was found
                val detail = fields.firstOrNull { (kind, text) -> kind != NAME && words.any(text::contains) }?.let { it.first }
                hits += Hit(node, detail)
            }
        }
        return hits
    }

    /** What can be searched for in a node: (what it is shown as, lower case text) **/
    private fun fields(node: Node): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        out += NAME to "${EditorLang.node(node.name)} ${node.name} #${node.id}".lowercase()
        ModNodes.typeOf(node)?.let { out += NAME to EditorLang.category(it.category).lowercase() }
        if (node is BlockNode) {
            val pos = node.Position.value as? net.minecraft.core.BlockPos
            if (pos != null) {
                val coordinates = "${pos.x}, ${pos.y}, ${pos.z}"
                out += "${node.BlockName} · $coordinates" to "${node.BlockName} ${pos.x} ${pos.y} ${pos.z} $coordinates".lowercase()
            }
        }
        for (pin in node.inputs + node.outputs) {
            if (pin !is VarPin || pin.isLinked()) continue
            val value = pin.choice?.let { EditorLang.text("choice.$it") } ?: pin.value?.let(::formatValue) ?: continue
            if (value.isBlank()) continue
            out += "${EditorLang.pin(pin.name)}: $value" to value.lowercase()
        }
        if (node.note.isNotEmpty()) out += "${Icons.STICKY_NOTE} ${node.note.lineSequence().first().take(40)}" to node.note.lowercase()
        return out
    }

    /** The popup's content; true when it should close **/
    /** For tests: types into the field **/
    internal fun type(text: String) {
        query.set(text)
        keepQuery = true
    }

    private var keepQuery = false

    /** The highlighted row of the list: the arrows move it, Enter goes there **/
    internal var current = 0
        private set
    private var lastQuery = ""

    fun draw(): Boolean {
        if (ImGui.isWindowAppearing()) {
            if (!keepQuery) query.set("")
            keepQuery = false
            current = 0
            ImGui.setKeyboardFocusHere()
        }
        // the field and the list under it are one width
        val width = 380.dp
        ImGui.setNextItemWidth(width)
        val enter = ImGui.inputTextWithHint("##graph_search", "${Icons.SEARCH}  ${EditorLang.text("find.hint")}", query,
            ImGuiInputTextFlags.EnterReturnsTrue)
        // the field keeps the keyboard: typing goes on while the arrows walk the list
        if (ImGui.isItemDeactivated() && !enter) ImGui.setKeyboardFocusHere(-1)
        // Escape closes the search at once, not only the field
        if (ImGui.isKeyPressed(GLFW.GLFW_KEY_ESCAPE)) return true
        val text = query.get()
        if (text != lastQuery) {
            lastQuery = text
            current = 0
        }
        if (text.isBlank()) {
            ImGui.pushTextWrapPos(ImGui.getCursorPosX() + width)
            ImGui.textDisabled(EditorLang.text("find.what"))
            ImGui.popTextWrapPos()
            return false
        }
        val hits = find(text)
        if (hits.isEmpty()) {
            ImGui.textDisabled(EditorLang.text("nothing_found"))
            return false
        }
        if (ImGui.isKeyPressed(GLFW.GLFW_KEY_DOWN)) current = (current + 1) % hits.size
        if (ImGui.isKeyPressed(GLFW.GLFW_KEY_UP)) current = (current - 1 + hits.size) % hits.size
        current = current.coerceIn(0, hits.size - 1)

        // the drop-down: a framed list right under the field
        val row = ImGui.getTextLineHeight() + 6.dp
        val visible = minOf(hits.size, 10)
        ImGui.pushStyleColor(ImGuiCol.ChildBg, Theme.rgba(Theme.mix(Theme.PANEL, 0x000000, 0.25f)))
        ImGui.pushStyleVar(ImGuiStyleVar.ChildRounding, 4.dp)
        ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing, 0f, 0f)
        ImGui.beginChild("##graph_search_hits", width, visible * row + ImGui.getStyle().windowPaddingY * 2 + 2.dp, true,
            if (hits.size <= visible) imgui.flag.ImGuiWindowFlags.NoScrollbar or imgui.flag.ImGuiWindowFlags.NoScrollWithMouse else 0)
        var close = false
        for ((index, hit) in hits.withIndex()) {
            val node = hit.node
            val selected = index == current
            val y = ImGui.getCursorPosY()
            if (ImGui.selectable("##hit_${node.id}", selected, 0, 0f, row)) {
                current = index
                close = true
            }
            // the mouse moves the highlight as well, only when it moves: a still mouse leaves the arrows alone
            if (ImGui.isItemHovered() && (ImGui.getIO().mouseDeltaX != 0f || ImGui.getIO().mouseDeltaY != 0f)) current = index
            if (selected && (ImGui.isKeyPressed(GLFW.GLFW_KEY_DOWN) || ImGui.isKeyPressed(GLFW.GLFW_KEY_UP))) ImGui.setScrollHereY()
            ImGui.sameLine(6.dp)
            ImGui.setCursorPosY(y + 3.dp)
            ImGui.pushStyleColor(ImGuiCol.Text, Theme.rgba(Theme.categoryColor(NodeStyle.category(node))))
            ImGui.text(NodeStyle.icon(node))
            ImGui.popStyleColor()
            ImGui.sameLine(28.dp)
            ImGui.text(EditorLang.node(node.name))
            ImGui.sameLine(0f, 6.dp)
            ImGui.textDisabled("#${node.id}")
            hit.detail?.let { detail ->
                ImGui.sameLine(0f, 10.dp)
                ImGui.textDisabled(detail)
            }
            ImGui.setCursorPosY(y + row)
        }
        ImGui.endChild()
        ImGui.popStyleVar(2)
        ImGui.popStyleColor()
        // a little in from the edge of the list and below it
        ImGui.dummy(0f, 2.dp)
        ImGui.setCursorPosX(ImGui.getCursorPosX() + 8.dp)
        ImGui.textDisabled(EditorLang.count("find.found", hits.size) + "  ·  ${Icons.ARROW_UP}${Icons.ARROW_DOWN}  Enter")
        if (enter) close = true
        if (close) editor.reveal(hits[current].node.id)
        return close
    }

    private companion object {
        const val NAME = ""
    }
}
