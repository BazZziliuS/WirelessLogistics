package org.cloudea.wirelesslogistics.test

import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.neoforged.neoforge.gametest.GameTestHolder
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate
import org.cloudea.wirelesslogistics.config.ServerConfig
import org.cloudea.wirelesslogistics.graph.node.items.ExtractNode
import org.cloudea.wirelesslogistics.graph.node.items.InsertNode
import org.cloudea.wirelesslogistics.graph.node.logic.CompareNode
import org.cloudea.wirelesslogistics.graph.node.utilities.TickNode
import org.cloudea.wirelesslogistics.graph.node.world.BlockNode
import org.cloudea.wirelesslogistics.graph.optimize.GraphOptimizer
import org.cloudea.wirelesslogistics.graph.optimize.GraphOptimizer.Kind
import org.cloudea.wirelesslogistics.test.GraphFixture.Companion.SOURCE
import org.cloudea.wirelesslogistics.test.GraphFixture.Companion.TARGET

/** The graph analysis of the editor: what it finds, and that a graph still works after its changes **/
@GameTestHolder("wirelesslogistics")
@PrefixGameTestTemplate(false)
object OptimizerGameTests {
    private val SOURCE_2 = BlockPos(1, 1, 3)

    private fun GameTestHelper.applyAll(fixture: GraphFixture, vararg kinds: Kind) {
        val found = GraphOptimizer.analyse(fixture.graph)
        for (kind in kinds) assertTrue(found.any { it.kind == kind }, "the analysis finds $kind: ${found.map { it.kind }}")
        found.forEach { it.apply(fixture.graph) }
    }

    @JvmStatic
    @GameTest(template = "empty", timeoutTicks = 400)
    fun duplicatesAndUnusedNodesGo(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.COBBLESTONE, 16))
        helper.chest(TARGET)
        val fixture = GraphFixture.create(helper)
        with(fixture) {
            // two ticks with the same settings, the source linked twice, a lonely Compare
            val tick = node(TickNode()).apply { Rate.value = 20 }
            val tick2 = node(TickNode()).apply { Rate.value = 20 }
            val extract = node(ExtractNode()).apply { ItemsPerTick.value = 16 }
            val insert = node(InsertNode()).apply { ItemsPerTick.value = 16 }
            val extract2 = node(ExtractNode()).apply { ItemsPerTick.value = 16 }
            val insert2 = node(InsertNode()).apply { ItemsPerTick.value = 16 }
            node(CompareNode())
            link(tick.OnTick, extract.DoAction)
            link(tick2.OnTick, extract2.DoAction)
            link(block(SOURCE).Link, extract.InputBlock)
            link(block(SOURCE).Link, extract2.InputBlock)
            link(extract.Inventory, insert.Inventory)
            link(extract.PassEvent, insert.DoAction)
            link(extract2.Inventory, insert2.Inventory)
            link(extract2.PassEvent, insert2.DoAction)
            link(block(TARGET).Link, insert.OutputBlock)
            link(block(TARGET).Link, insert2.OutputBlock)
        }
        val before = GraphOptimizer.load(fixture.graph)
        helper.applyAll(fixture, Kind.DUPLICATE_BLOCKS, Kind.DUPLICATE_TICKS, Kind.UNUSED)
        val graph = fixture.graph
        helper.assertTrue(graph.nodes.none { it is CompareNode }, "the lonely Compare is gone")
        helper.assertTrue(graph.nodes.count { it is TickNode } == 1, "one Tick is left: ${graph.nodes.map { it.name }}")
        helper.assertTrue(graph.nodes.count { it is BlockNode } <= 2, "one Block Link a block: ${graph.nodes.map { it.name }}")
        val after = GraphOptimizer.load(graph)
        helper.assertTrue(after.events <= before.events, "no more work than before ($before -> $after)")
        // and it still moves everything
        helper.succeedWhen { helper.assertTrue(helper.count(TARGET) == 16, "16 items moved, ${helper.count(TARGET)} so far") }
    }

    @JvmStatic
    @GameTest(template = "empty", timeoutTicks = 400)
    fun smallTransfersBecomeStacks(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.COBBLESTONE, 32))
        helper.chest(TARGET)
        val fixture = GraphFixture.create(helper)
        lateinit var tick: TickNode
        lateinit var extract: ExtractNode
        with(fixture) {
            tick = node(TickNode()).apply { Rate.value = ServerConfig.minTickInterval }
            extract = node(ExtractNode()).apply { ItemsPerTick.value = 1 }
            val insert = node(InsertNode()).apply { ItemsPerTick.value = 1 }
            link(tick.OnTick, extract.DoAction)
            link(block(SOURCE).Link, extract.InputBlock)
            link(extract.Inventory, insert.Inventory)
            link(extract.PassEvent, insert.DoAction)
            link(block(TARGET).Link, insert.OutputBlock)
        }
        val before = GraphOptimizer.load(fixture.graph)
        val batch = GraphOptimizer.analyse(fixture.graph).firstOrNull { it.kind == Kind.BATCH }
        helper.assertTrue(batch != null && batch.changesTiming, "a batch is suggested, marked as changing the timing")
        batch!!.apply(fixture.graph)
        val k = 20 / ServerConfig.minTickInterval
        helper.assertTrue(tick.Rate.value == ServerConfig.minTickInterval * k, "the tick fires $k times less often (${tick.Rate.value})")
        helper.assertTrue(extract.ItemsPerTick.value == k, "and moves $k times more (${extract.ItemsPerTick.value})")
        val after = GraphOptimizer.load(fixture.graph)
        helper.assertTrue(after.events * k <= before.events + 0.01, "$k times fewer events ($before -> $after)")
        helper.succeedWhen { helper.assertTrue(helper.count(TARGET) == 32, "32 items moved, ${helper.count(TARGET)} so far") }
    }

    @JvmStatic
    @GameTest(template = "empty", timeoutTicks = 400)
    fun chainsIntoOneTargetMerge(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.COBBLESTONE, 20))
        helper.chest(SOURCE_2, ItemStack(Items.DIRT, 20))
        helper.chest(TARGET)
        val fixture = GraphFixture.create(helper)
        with(fixture) {
            for (source in listOf(SOURCE, SOURCE_2)) {
                val tick = node(TickNode()).apply { Rate.value = 20 }
                val extract = node(ExtractNode()).apply { ItemsPerTick.value = 10 }
                val insert = node(InsertNode()).apply { ItemsPerTick.value = 10 }
                link(tick.OnTick, extract.DoAction)
                link(block(source).Link, extract.InputBlock)
                link(extract.Inventory, insert.Inventory)
                link(extract.PassEvent, insert.DoAction)
                link(block(TARGET).Link, insert.OutputBlock)
            }
        }
        val before = GraphOptimizer.load(fixture.graph)
        helper.applyAll(fixture, Kind.MERGE_CHAINS)
        val graph = fixture.graph
        val extracts = graph.nodes.filterIsInstance<ExtractNode>()
        val inserts = graph.nodes.filterIsInstance<InsertNode>()
        helper.assertTrue(extracts.size == 1 && inserts.size == 1, "one chain is left: ${graph.nodes.map { it.name }}")
        helper.assertTrue(extracts.single().InputBlock.links.size == 2, "it takes from both chests")
        helper.assertTrue(inserts.single().ItemsPerTick.value == 20, "its insert moves both shares (${inserts.single().ItemsPerTick.value})")
        val after = GraphOptimizer.load(graph)
        helper.assertTrue(after.events < before.events, "fewer events ($before -> $after)")
        helper.succeedWhen {
            helper.assertTrue(helper.count(TARGET, Items.COBBLESTONE) == 20 && helper.count(TARGET, Items.DIRT) == 20,
                "both chests emptied into the target: ${helper.count(TARGET)}")
        }
    }

    /** A graph that is already fine gets no suggestion **/
    @JvmStatic
    @GameTest(template = "empty")
    fun aGoodGraphIsLeftAlone(helper: GameTestHelper) {
        helper.chest(SOURCE)
        helper.chest(TARGET)
        val fixture = GraphFixture.create(helper)
        with(fixture) {
            val tick = node(TickNode()).apply { Rate.value = 20 }
            val extract = node(ExtractNode()).apply { ItemsPerTick.value = 64 }
            val insert = node(InsertNode()).apply { ItemsPerTick.value = 64 }
            link(tick.OnTick, extract.DoAction)
            link(block(SOURCE).Link, extract.InputBlock)
            link(extract.Inventory, insert.Inventory)
            link(extract.PassEvent, insert.DoAction)
            link(block(TARGET).Link, insert.OutputBlock)
        }
        val found = GraphOptimizer.analyse(fixture.graph)
        helper.assertTrue(found.isEmpty(), "nothing to improve: ${found.map { it.kind }}")
        helper.succeed()
    }
}
