package org.cloudea.wirelesslogistics.client.editor

import imgui.ImGui
import imgui.flag.ImGuiCol
import imgui.flag.ImGuiTreeNodeFlags
import imgui.type.ImString
import org.cloudea.wirelesslogistics.client.imgui.Icons
import org.cloudea.wirelesslogistics.client.imgui.Theme
import org.cloudea.wirelesslogistics.client.imgui.dp
import org.cloudea.wirelesslogistics.config.ServerConfig
import org.cloudea.wirelesslogistics.registry.ModNodes
import org.cloudea.wirelesslogistics.registry.NodeType

/** The tool window with every node type, like IDEA's project view: search on top, categories as a tree **/
internal object NodePalette {
    private val search = ImString(64)

    /** Keys of the node types last added from the palette, newest first (for this game session) **/
    private val recent = ArrayDeque<String>()
    private const val RECENT_MAX = 5

    /** The node type being dragged out of the palette, dropped onto the canvas by [finishDrag] **/
    internal var dragging: NodeType<*>? = null

    /** For tests: where each node type's row was drawn last, by key **/
    internal val rowPositions = HashMap<String, Pair<Float, Float>>()

    private fun create(editor: GraphEditor, type: NodeType<*>, at: Pair<Float, Float>? = null) {
        if (at != null) editor.createNode(type, at.first, at.second) else editor.createNode(type)
        recent.remove(type.key)
        recent.addFirst(type.key)
        while (recent.size > RECENT_MAX) recent.removeLast()
    }

    /** Node types the player may place: the server can disable some (see ServerConfig.disabledNodes) **/
    val types: List<NodeType<*>> get() = ModNodes.all.filter(ServerConfig::isEnabled)

    val byCategory: Map<String, List<NodeType<*>>> get() = types.groupBy { it.category }

    fun render(editor: GraphEditor) {
        val typed = search.get().isNotEmpty()
        // room for the clear button while there is something to clear
        ImGui.setNextItemWidth(if (typed) -(ImGui.getFrameHeight() + ImGui.getStyle().itemSpacingX) else -1f)
        ImGui.inputTextWithHint("##palette_search", "${Icons.SEARCH}  ${EditorLang.text("search")}", search)
        if (typed) {
            ImGui.sameLine()
            if (ImGui.button("${Icons.TIMES}##palette_clear", ImGui.getFrameHeight(), ImGui.getFrameHeight())) search.set("")
        }
        ImGui.spacing()
        val query = search.get().trim()
        if (query.isNotEmpty()) {
            val matches = types.filter { matches(it, query) }
            if (matches.isEmpty()) ImGui.textDisabled(EditorLang.text("nothing_found"))
            else ImGui.textDisabled(EditorLang.text("palette.found", matches.size))
            for (type in matches) if (item(type)) create(editor, type)
            return
        }
        val recentTypes = recent.mapNotNull { key -> types.firstOrNull { it.key == key } }
        if (recentTypes.isNotEmpty()) {
            val open = ImGui.treeNodeEx("${Icons.HISTORY}##palette_recent",
                ImGuiTreeNodeFlags.DefaultOpen or ImGuiTreeNodeFlags.SpanAvailWidth or ImGuiTreeNodeFlags.FramePadding)
            ImGui.sameLine()
            ImGui.text(EditorLang.text("palette.recent"))
            if (open) {
                for (type in recentTypes) if (item(type, "recent")) create(editor, type)
                ImGui.treePop()
            }
            ImGui.separator()
        }
        for ((category, types) in byCategory) {
            ImGui.pushStyleColor(ImGuiCol.Text, Theme.rgba(Theme.categoryColor(category)))
            val open = ImGui.treeNodeEx(
                "${Icons.category(category)}##palette_$category",
                ImGuiTreeNodeFlags.DefaultOpen or ImGuiTreeNodeFlags.SpanAvailWidth or ImGuiTreeNodeFlags.FramePadding
            )
            ImGui.popStyleColor()
            ImGui.sameLine()
            ImGui.text(EditorLang.category(category))
            ImGui.sameLine()
            ImGui.textDisabled("${types.size}")
            if (open) {
                for (type in types) if (item(type)) create(editor, type)
                ImGui.treePop()
            }
        }
    }

    /** One node type as a selectable row with its icon, the description as tooltip. True when clicked. **/
    fun item(type: NodeType<*>, idSuffix: String = ""): Boolean {
        val color = Theme.categoryColor(type.category)
        ImGui.pushStyleColor(ImGuiCol.Text, Theme.rgba(color))
        ImGui.text(NodeStyle.icon(type))
        ImGui.popStyleColor()
        ImGui.sameLine(0f, 6.dp)
        // the release of a drag is not a click: the drop decides where the node goes
        val clicked = ImGui.selectable("${EditorLang.node(type.name)}##${type.key}$idSuffix") && dragging == null
        if (ImGui.isItemActive() && ImGui.isMouseDragging(0, 4.dp)) dragging = type
        rowPositions[type.key] = ImGui.getItemRectMinX() + 20f to (ImGui.getItemRectMinY() + ImGui.getItemRectMaxY()) / 2
        if (ImGui.isItemHovered() && dragging == null) {
            ImGui.beginTooltip()
            ImGui.text(EditorLang.node(type.name))
            ImGui.textDisabled(EditorLang.category(type.category))
            ImGui.pushTextWrapPos(320.dp)
            ImGui.textWrapped(EditorLang.description(type.key))
            ImGui.popTextWrapPos()
            ImGui.spacing()
            ImGui.textDisabled(EditorLang.text("palette.click_to_add"))
            ImGui.endTooltip()
        }
        return clicked
    }

    /**
     * Follows a drag out of the palette, called once a frame after everything is drawn: a preview at the mouse,
     * and on release over the canvas (not over [overPanel], a panel floating on it) the node, its title under the
     * mouse. Released anywhere else, nothing is added.
     */
    fun finishDrag(editor: GraphEditor, overPanel: Boolean) {
        val type = dragging ?: return
        val x = ImGui.getMousePosX()
        val y = ImGui.getMousePosY()
        val overCanvas = !overPanel && x in editor.canvasX..editor.canvasX + editor.canvasWidth &&
            y in editor.canvasY..editor.canvasY + editor.canvasHeight
        if (!ImGui.isMouseDown(0)) {
            dragging = null
            if (overCanvas) create(editor, type, x - 24.dp to y - 12.dp)
            return
        }
        ImGui.beginTooltip()
        ImGui.pushStyleColor(ImGuiCol.Text, Theme.rgba(Theme.categoryColor(type.category)))
        ImGui.text(NodeStyle.icon(type))
        ImGui.popStyleColor()
        ImGui.sameLine()
        ImGui.text(EditorLang.node(type.name))
        ImGui.textDisabled(EditorLang.text(if (overCanvas) "palette.drop" else "palette.drag"))
        ImGui.endTooltip()
    }

    /** Search in the translated and the English name, the category and the description **/
    fun matches(type: NodeType<*>, query: String): Boolean {
        if (query.isEmpty()) return true
        val q = query.lowercase()
        return listOf(EditorLang.node(type.name), type.name, EditorLang.category(type.category), EditorLang.description(type.key))
            .any { it.lowercase().contains(q) }
    }
}
