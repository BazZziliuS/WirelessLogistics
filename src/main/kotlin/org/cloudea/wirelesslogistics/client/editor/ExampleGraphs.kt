package org.cloudea.wirelesslogistics.client.editor

import net.minecraft.core.Direction
import org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity
import org.cloudea.wirelesslogistics.graph.Graph
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.node.items.ExtractNode
import org.cloudea.wirelesslogistics.graph.node.items.FilterNode
import org.cloudea.wirelesslogistics.graph.node.items.InsertNode
import org.cloudea.wirelesslogistics.graph.node.logic.CompareNode
import org.cloudea.wirelesslogistics.graph.node.logic.MathNode
import org.cloudea.wirelesslogistics.graph.node.utilities.TickNode
import org.cloudea.wirelesslogistics.graph.node.world.BlockNode
import org.cloudea.wirelesslogistics.graph.pin.Pin
import org.cloudea.wirelesslogistics.integration.draconic.DraconicCompat
import org.cloudea.wirelesslogistics.integration.draconic.DraconicExamples

/**
 * Ready-made graphs of the guide, offered by the load button next to the saved ones. They are built from the node
 * classes when asked for, so they always match the nodes of this version, and go through the same checks as a
 * paste. Their Block Links point nowhere: the player links them to the real blocks.
 */
object ExampleGraphs {
    class Example(val key: String, val available: () -> Boolean = { true }, val build: Builder.() -> Unit)

    val all = listOf(
        Example("furnace") { furnace() },
        Example("sorting") { sorting() },
        Example("reactor", { DraconicCompat.isLoaded }) { DraconicExamples.reactor(this) },
    )

    val available: List<Example> get() = all.filter { it.available() }

    /** The example in the clipboard format, positions in screen pixels at [scale] (UI scale times zoom) **/
    fun encode(tile: ControllerBlockEntity, example: Example, scale: Float): String = encodeWithColumns(tile, example, scale).first

    /** Also the column of every node, in the order of the clipboard text, for [GraphEditor.pasteExample] **/
    fun encodeWithColumns(tile: ControllerBlockEntity, example: Example, scale: Float): Pair<String, List<Int>> {
        val builder = Builder(Graph(tile))
        example.build(builder)
        val text = GraphClipboard.encode(builder.graph, builder.nodes) { node ->
            val (x, y) = builder.positions.getValue(node)
            x * scale to y * scale
        }
        return text to builder.nodes.map { builder.columns.getValue(it) }
    }

    /** Lays the nodes out in columns, left to right, in the order they are made **/
    class Builder(val graph: Graph) {
        val nodes = ArrayList<Node>()
        val positions = HashMap<Node, Pair<Float, Float>>()
        val columns = HashMap<Node, Int>()
        private var column = 0
        private var y = 0f

        fun <T : Node> node(node: T): T {
            graph.addNode(node)
            nodes += node
            positions[node] = column * COLUMN_WIDTH to y
            columns[node] = column
            // a rough height from the pin rows: the editor lays them out again once imnodes has measured them
            y += HEADER + ROW * maxOf(node.inputs.size, node.outputs.size) + GAP
            return node
        }

        fun nextColumn() {
            column++
            y = 0f
        }

        fun link(output: Pin, input: Pin) = graph.link(input, output)

        fun block(face: Direction = Direction.NORTH) = node(BlockNode()).apply { Face.value = face }

        fun tick(rate: Int) = node(TickNode()).apply { Rate.value = rate }

        fun math(op: String, a: Float? = null, b: Float? = null) = node(MathNode()).apply {
            Operator.value = MathNode.OPERATORS.indexOf(op)
            if (a != null) A.value = a
            if (b != null) B.value = b
        }

        fun compare(op: String, b: Int) = node(CompareNode()).apply {
            Operator.value = CompareNode.OPERATORS.indexOf(op)
            B.value = b
        }

        /** Extract from [from] into a new Insert to [to]: the event and the buffer go from one to the other **/
        fun move(from: BlockNode, to: BlockNode, rate: Int, limit: Int = 0): Pair<ExtractNode, InsertNode> {
            val extract = node(ExtractNode()).apply { ItemsPerTick.value = rate }
            val insert = node(InsertNode()).apply {
                ItemsPerTick.value = rate
                Limit.value = limit
            }
            link(from.Link, extract.InputBlock)
            link(extract.PassEvent, insert.DoAction)
            link(extract.Inventory, insert.Inventory)
            link(to.Link, insert.OutputBlock)
            return extract to insert
        }

        fun tagFilter(extract: ExtractNode, tag: String) = node(FilterNode()).apply {
            NameRegex.value = tag
            Match.value = FilterNode.MATCH_MODES.indexOf(FilterNode.TAG)
            link(extract.Filter, FilterIn)
        }
    }

    /**
     * A furnace that smelts a chest of ores and keeps its own fuel: ores in through the top, coal in through a side
     * (kept at 16), the results out through the bottom into another chest.
     */
    private fun Builder.furnace() {
        val tick = tick(20)
        val ores = block()
        val fuel = block()
        val output = block()
        nextColumn()
        val furnaceTop = block(Direction.UP)
        val furnaceSide = block(Direction.NORTH)
        val furnaceBottom = block(Direction.DOWN)
        nextColumn()
        val (smelt, smeltIn) = move(ores, furnaceTop, 8)
        nextColumn()
        val (refuel, refuelIn) = move(fuel, furnaceSide, 8, limit = 16)
        tagFilter(refuel, "minecraft:coals")
        nextColumn()
        val (collect, _) = move(furnaceBottom, output, 64)
        link(tick.OnTick, smelt.DoAction)
        link(smeltIn.PassEvent, refuel.DoAction)
        link(refuelIn.PassEvent, collect.DoAction)
    }

    /** Sorts a chest by item tags: ingots, gems, and the rest each into their own chest **/
    private fun Builder.sorting() {
        val tick = tick(10)
        val input = block()
        val ingots = block()
        val gems = block()
        val rest = block()
        nextColumn()
        val (takeIngots, putIngots) = move(input, ingots, 64)
        tagFilter(takeIngots, "c:ingots")
        nextColumn()
        val (takeGems, putGems) = move(input, gems, 64)
        tagFilter(takeGems, "c:gems")
        nextColumn()
        // whatever is left once the others took theirs
        val (takeRest, _) = move(input, rest, 64)
        link(tick.OnTick, takeIngots.DoAction)
        link(putIngots.PassEvent, takeGems.DoAction)
        link(putGems.PassEvent, takeRest.DoAction)
    }

    private const val COLUMN_WIDTH = 300f
    private const val HEADER = 44f
    private const val ROW = 30f
    private const val GAP = 24f
}
