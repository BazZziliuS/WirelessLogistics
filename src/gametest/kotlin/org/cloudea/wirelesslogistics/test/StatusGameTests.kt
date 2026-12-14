package org.cloudea.wirelesslogistics.test

import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.neoforged.neoforge.gametest.GameTestHolder
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate
import org.cloudea.wirelesslogistics.graph.Graph
import org.cloudea.wirelesslogistics.graph.GraphFrame
import org.cloudea.wirelesslogistics.graph.node.items.ExtractNode
import org.cloudea.wirelesslogistics.graph.node.items.InsertNode
import org.cloudea.wirelesslogistics.graph.node.utilities.TickNode
import org.cloudea.wirelesslogistics.graph.status.GraphActivity
import org.cloudea.wirelesslogistics.graph.status.GraphProblems
import org.cloudea.wirelesslogistics.graph.status.Problem
import org.cloudea.wirelesslogistics.test.GraphFixture.Companion.SOURCE
import org.cloudea.wirelesslogistics.test.GraphFixture.Companion.TARGET

/** Problems of the nodes, the activity recorder and the comment frames of the editor **/
@GameTestHolder("wirelesslogistics")
@PrefixGameTestTemplate(false)
object StatusGameTests {
    private const val TEMPLATE = "empty"

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun problemsAreFound(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.DIAMOND))
        helper.setBlock(BlockPos(4, 1, 4), net.minecraft.world.level.block.Blocks.AIR)
        with(GraphFixture.create(helper)) {
            val lonely = node(ExtractNode())
            val gone = block(BlockPos(4, 1, 4))
            val far = node(org.cloudea.wirelesslogistics.graph.node.world.BlockNode()).apply { Position.value = helper.absolutePos(SOURCE).offset(5000, 0, 0) }
            val tick = node(TickNode())
            val extract = node(ExtractNode())
            val source = block(SOURCE)
            link(tick.OnTick, extract.DoAction)
            link(source.Link, extract.InputBlock)
            val problems = GraphProblems.of(graph)
            helper.assertTrue(problems[lonely.id] == listOf(Problem.NEVER_RUNS, Problem.NO_BLOCK), "an unlinked extract never runs and has no block: ${problems[lonely.id]}")
            helper.assertTrue(problems[gone.id] == listOf(Problem.BLOCK_GONE), "a link to air: ${problems[gone.id]}")
            helper.assertTrue(problems[far.id] == listOf(Problem.TOO_FAR), "a link out of range: ${problems[far.id]}")
            helper.assertTrue(tick.id !in problems && extract.id !in problems && source.id !in problems, "a linked chain has no problems: $problems")
        }
        helper.succeed()
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun activityIsRecordedOnlyWhenAsked(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.DIAMOND, 64))
        helper.chest(TARGET)
        val fixture = GraphFixture.create(helper)
        lateinit var extract: ExtractNode
        lateinit var insert: InsertNode
        lateinit var tick: TickNode
        with(fixture) {
            tick = node(TickNode()).apply { Rate.value = 1000 }
            extract = node(ExtractNode()).apply { ItemsPerTick.value = 2 }
            insert = node(InsertNode()).apply { ItemsPerTick.value = 2 }
            link(tick.OnTick, extract.DoAction)
            link(block(SOURCE).Link, extract.InputBlock)
            link(extract.Inventory, insert.Inventory)
            link(extract.PassEvent, insert.DoAction)
            link(block(TARGET).Link, insert.OutputBlock)
        }
        val graph = fixture.graph
        helper.assertTrue(graph.activity == null, "no recorder without an editor")
        helper.runAtTickTime(5) {
            graph.activity = GraphActivity()
            // nobody watches: the once-a-second status takes the recorder away again
            fixture.tile.sendStatus()
            helper.assertTrue(graph.activity == null, "no recorder while nobody watches")
            // recorded: two ticks of the graph, fired by hand within this tick
            val activity = GraphActivity()
            graph.activity = activity
            val event = org.cloudea.wirelesslogistics.graph.event.TickEvent()
            repeat(2) {
                event.owner = fixture.tile
                event.sender = tick.OnTick
                tick.OnTick.callEvent(event)
            }
            helper.assertTrue(activity.moved.get(extract.id) > 0 && activity.moved.get(insert.id) > 0, "moved items are counted: ${activity.moved}")
            helper.assertTrue(activity.events.get(insert.id) > 0, "events into the insert node are counted: ${activity.events}")
            helper.assertTrue(activity.links.size >= 2, "both event links fired: ${activity.links}")
            helper.succeed()
        }
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun framesAreSavedWithinLimits(helper: GameTestHelper) {
        val fixture = GraphFixture.create(helper)
        val graph = fixture.graph
        val registries = helper.level.registryAccess()
        graph.frames += GraphFrame(1, 10f, 20f, 300f, 200f, "Furnaces", GraphFrame.COLORS[2])
        val copy = Graph(fixture.tile).also { it.deserializeNBT(registries, graph.serializeNBT(registries)) }
        val frame = copy.frames.single()
        helper.assertTrue(frame.title == "Furnaces" && frame.x == 10f && frame.width == 300f && frame.color == GraphFrame.COLORS[2], "a frame survives saving")

        // an edited upload: too many frames, a long title, a tiny size and an unknown colour
        val tag = graph.serializeNBT(registries)
        val list = net.minecraft.nbt.ListTag()
        repeat(GraphFrame.MAX_FRAMES + 10) { i ->
            list.add(GraphFrame(i, 0f, 0f, 1f, 1f, "x".repeat(500), 0x123456).save())
        }
        tag.put("frames", list)
        val checked = Graph(fixture.tile).also { it.deserializeNBT(registries, tag) }
        helper.assertTrue(checked.frames.size == GraphFrame.MAX_FRAMES, "at most ${GraphFrame.MAX_FRAMES} frames (${checked.frames.size})")
        val first = checked.frames.first()
        helper.assertTrue(first.title.length == GraphFrame.MAX_TITLE && first.width == GraphFrame.MIN_SIZE && first.color == GraphFrame.COLORS[0], "titles, sizes and colours are kept in bounds")
        helper.succeed()
    }
}
