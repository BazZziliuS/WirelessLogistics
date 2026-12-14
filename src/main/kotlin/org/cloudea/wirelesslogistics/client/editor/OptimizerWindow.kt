package org.cloudea.wirelesslogistics.client.editor

import imgui.ImGui
import imgui.flag.ImGuiCol
import imgui.type.ImBoolean
import net.minecraft.core.BlockPos
import org.cloudea.wirelesslogistics.client.imgui.Icons
import org.cloudea.wirelesslogistics.client.imgui.Theme
import org.cloudea.wirelesslogistics.client.imgui.dp
import org.cloudea.wirelesslogistics.graph.Graph
import org.cloudea.wirelesslogistics.graph.node.world.BlockNode
import org.cloudea.wirelesslogistics.graph.optimize.GraphOptimizer

/**
 * The analysis of the graph (toolbar button): what [GraphOptimizer] suggests, the work a second before and after,
 * applied by the player as one change that Ctrl+Z takes back. A last, editor-only suggestion arranges the nodes and
 * frames the separate parts of the graph.
 */
internal class OptimizerWindow(private val editor: GraphEditor, private val graph: () -> Graph) {
    private var suggestions: List<GraphOptimizer.Suggestion> = emptyList()
    private var checked: MutableList<ImBoolean> = ArrayList()
    private val tidy = ImBoolean(false)
    private var offerTidy = false
    private var before: GraphOptimizer.Load? = null
    private var after: GraphOptimizer.Load? = null
    private var estimated: List<Boolean>? = null

    /** Looks at the graph again: when the window opens and after the changes **/
    fun analyse() {
        val graph = graph()
        suggestions = GraphOptimizer.analyse(graph)
        // what keeps the timing is ticked, what changes it the player picks
        checked = suggestions.mapTo(ArrayList()) { ImBoolean(!it.changesTiming) }
        offerTidy = graph.frames.isEmpty() && groups(graph).size > 1
        tidy.set(offerTidy)
        before = GraphOptimizer.load(graph)
        estimated = null
    }

    /** For tests: what the analysis found **/
    internal val found: List<GraphOptimizer.Suggestion> get() = suggestions

    /** The contents of the popup; true when it should close **/
    fun draw(): Boolean {
        editor.highlighted = emptyList()
        ImGui.textDisabled(EditorLang.text("optimize.title"))
        loadLine()
        ImGui.separator()
        if (suggestions.isEmpty() && !offerTidy) {
            ImGui.textColored(Theme.rgba(Theme.SUCCESS), "${Icons.CHECK}  ${EditorLang.text("optimize.clean")}")
            ImGui.spacing()
            return ImGui.button(EditorLang.text("optimize.close"))
        }
        ImGui.pushTextWrapPos(ImGui.getCursorPosX() + 460.dp)
        for ((index, suggestion) in suggestions.withIndex()) {
            ImGui.checkbox("##optimize_$index", checked[index])
            val rowHovered = ImGui.isItemHovered()
            ImGui.sameLine()
            if (suggestion.changesTiming) {
                ImGui.textColored(Theme.rgba(Theme.WARNING), Icons.WARNING)
                ImGui.sameLine()
            }
            ImGui.textWrapped(EditorLang.text("optimize.${suggestion.kind.key}", *suggestion.args.toTypedArray()))
            val hovered = rowHovered || ImGui.isItemHovered()
            if (hovered) {
                editor.highlighted = suggestion.nodes
                val hint = EditorLang.text("optimize.${suggestion.kind.key}.hint")
                ImGui.setTooltip(if (suggestion.changesTiming) "$hint\n\n${EditorLang.text("optimize.timing")}" else hint)
            }
        }
        if (offerTidy) {
            ImGui.checkbox("##optimize_tidy", tidy)
            ImGui.sameLine()
            ImGui.textWrapped(EditorLang.text("optimize.tidy", "${groups(graph()).size}"))
            if (ImGui.isItemHovered()) ImGui.setTooltip(EditorLang.text("optimize.tidy.hint"))
        }
        ImGui.popTextWrapPos()
        ImGui.separator()
        val count = checked.count { it.get() } + if (offerTidy && tidy.get()) 1 else 0
        ImGui.beginDisabled(count == 0)
        val apply = ImGui.button("${Icons.CHECK} ${EditorLang.count("optimize.apply", count)}")
        ImGui.endDisabled()
        ImGui.sameLine()
        val close = ImGui.button(EditorLang.text("optimize.close"))
        if (apply) {
            applyChecked()
            return true
        }
        return close
    }

    /** Events and block accesses a second now, and after the ticked changes (worked out on a copy) **/
    private fun loadLine() {
        val now = before ?: return
        val picks = checked.map { it.get() }
        if (picks != estimated) {
            estimated = picks
            after = estimate(picks)
        }
        val later = after ?: now
        ImGui.text(EditorLang.text("optimize.load", format(now.events), format(now.accesses)))
        if (later != now) {
            ImGui.sameLine()
            ImGui.textColored(Theme.rgba(Theme.SUCCESS), "${Icons.ARROW_RIGHT} ${EditorLang.text("optimize.load_after", format(later.events), format(later.accesses))}")
        }
    }

    private fun format(value: Double) = if (value >= 100) "%,.0f".format(value) else "%.1f".format(value)

    private fun estimate(picks: List<Boolean>): GraphOptimizer.Load? {
        val graph = graph()
        val registries = graph.tile.level?.registryAccess() ?: return null
        val copy = Graph(graph.tile)
        copy.deserializeNBT(registries, graph.serializeNBT(registries))
        suggestions.filterIndexed { index, _ -> picks[index] }.forEach { it.apply(copy) }
        return GraphOptimizer.load(copy)
    }

    internal fun applyChecked() {
        val graph = graph()
        val picked = suggestions.filterIndexed { index, _ -> checked[index].get() }
        picked.forEach { it.apply(graph) }
        if (offerTidy && tidy.get()) {
            editor.arrangeAll(record = false)
            for ((index, group) in groups(graph).withIndex()) {
                if (group.size > 1) editor.frames.create(group, title(graph, group, index + 1))
            }
        }
        editor.pushUpdate()
        editor.showMessage(EditorLang.count("optimize.done", picked.size + if (offerTidy && tidy.get()) 1 else 0))
        analyse()
    }

    /** The separate parts of the graph: nodes joined by links, the biggest first **/
    private fun groups(graph: Graph): List<List<Int>> {
        val seen = HashSet<Int>()
        val result = ArrayList<List<Int>>()
        for (start in graph.nodes) {
            if (!seen.add(start.id)) continue
            val group = ArrayList<Int>()
            val queue = ArrayDeque(listOf(start))
            while (queue.isNotEmpty()) {
                val node = queue.removeFirst()
                group += node.id
                for (pin in node.inputs + node.outputs) for (other in pin.links.values) {
                    val next = graph.findByPin(other)?.parent ?: continue
                    if (seen.add(next.id)) queue += next
                }
            }
            result += group
        }
        return result.filter { it.size > 1 }.sortedByDescending { it.size }
    }

    /** A frame's title: the blocks of its part of the graph ("Chest · Furnace"), else a number **/
    private fun title(graph: Graph, group: List<Int>, number: Int): String {
        val level = graph.tile.level
        val names = group.mapNotNull { graph.findByNodeId(it) as? BlockNode }
            .mapNotNull { block -> (block.Position.value as? BlockPos)?.let { level?.getBlockState(it)?.block?.name?.string } }
            .distinct()
        return if (names.isEmpty()) EditorLang.text("optimize.group", "$number") else names.take(3).joinToString(" · ")
    }
}
