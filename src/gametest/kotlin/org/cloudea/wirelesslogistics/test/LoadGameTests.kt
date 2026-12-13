package org.cloudea.wirelesslogistics.test

import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.block.Blocks
import net.neoforged.neoforge.gametest.GameTestHolder
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate
import org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity
import org.cloudea.wirelesslogistics.graph.node.items.ExtractNode
import org.cloudea.wirelesslogistics.graph.node.items.FilterNode
import org.cloudea.wirelesslogistics.graph.node.items.InsertNode
import org.cloudea.wirelesslogistics.graph.node.logic.CompareNode
import org.cloudea.wirelesslogistics.graph.node.logic.SensorNode
import org.cloudea.wirelesslogistics.graph.node.utilities.TickNode
import org.cloudea.wirelesslogistics.registry.ModBlocks
import org.slf4j.LoggerFactory

/**
 * A load test, only run by `gradlew runLoadTestServer` (it does nothing in the normal GameTest run):
 * many controllers moving items back and forth every tick, plus some at the node limit, while the server tick
 * time is measured. spark's health report and a JFR recording (build/loadtest.jfr) show where the time goes.
 */
@GameTestHolder("wirelesslogistics")
@PrefixGameTestTemplate(false)
object LoadGameTests {
    private val log = LoggerFactory.getLogger("wirelesslogistics-load")
    private val enabled = System.getProperty("wirelesslogistics.loadtest") == "true"
    private val controllers = Integer.getInteger("wirelesslogistics.loadtest.controllers", 200)
    private val fullControllers = Integer.getInteger("wirelesslogistics.loadtest.full", 10)

    private const val BASELINE = 200
    private const val WARMUP = 200
    private const val MEASURE = 1200
    private const val SPACING = 3

    @JvmStatic
    @GameTest(template = "empty", batch = "load", timeoutTicks = BASELINE + WARMUP + MEASURE + 200)
    fun manyBusyControllers(helper: GameTestHelper) {
        if (!enabled) {
            helper.succeed()
            return
        }
        val level = helper.level
        val server = level.server
        val columns = 20
        val rows = (controllers + fullControllers + columns - 1) / columns
        // the test area grows far beyond the structure: keep its chunks loaded and ticking
        val origin = helper.absolutePos(BlockPos(0, 1, 0))
        val chunks = HashSet<ChunkPos>()
        for (x in 0..columns * SPACING) for (z in 0..rows * 4) chunks += ChunkPos(origin.offset(x, 0, z))
        chunks.forEach { level.setChunkForced(it.x, it.z, true) }

        fun spark(command: String) = server.commands.performPrefixedCommand(server.createCommandSourceStack(), "spark $command")
        val baseline = ArrayList<Long>()
        val measured = ArrayList<Long>()
        var tiles = emptyList<Pair<ControllerBlockEntity, BlockPos>>()
        var tick = 0

        helper.onEachTick {
            tick++
            val time = server.tickTimesNanos[server.tickCount % server.tickTimesNanos.size]
            when {
                tick <= BASELINE -> baseline += time
                tick == BASELINE + 1 -> {
                    tiles = build(helper, columns)
                    spark("tickmonitor --threshold-tick 50")
                }
                tick == BASELINE + WARMUP -> spark("health --memory")
                tick in BASELINE + WARMUP + 1..BASELINE + WARMUP + MEASURE -> measured += time
                tick == BASELINE + WARMUP + MEASURE + 1 -> {
                    spark("health --memory")
                    spark("tickmonitor")
                    chunks.forEach { level.setChunkForced(it.x, it.z, false) }
                    report(baseline, measured, tiles.size)
                    // the graphs really worked under load: the items went around
                    val moved = tiles.count { (_, chest) -> helper.count(chest) < 27 * 64 }
                    helper.assertTrue(moved > tiles.size / 2, "most controllers moved items ($moved of ${tiles.size})")
                    val mean = measured.average() / 1e6
                    helper.assertTrue(mean < 50.0, "the server keeps 20 TPS (mean tick ${"%.2f".format(mean)} ms)")
                    helper.succeed()
                }
            }
        }
    }

    /** Places the controllers in a grid, returns them with the chest each one empties **/
    private fun build(helper: GameTestHelper, columns: Int): List<Pair<ControllerBlockEntity, BlockPos>> {
        val result = ArrayList<Pair<ControllerBlockEntity, BlockPos>>()
        for (i in 0 until controllers + fullControllers) {
            val base = BlockPos((i % columns) * SPACING, 1, (i / columns) * 4)
            val controllerPos = base
            val source = base.south()
            val target = base.south(2)
            helper.setBlock(controllerPos, ModBlocks.CONTROLLER.get())
            helper.chest(source, *Array(27) { ItemStack(Items.COBBLESTONE, 64) })
            helper.setBlock(target, Blocks.CHEST)
            val tile = helper.getBlockEntity<ControllerBlockEntity>(controllerPos)
            val fixture = GraphFixture(helper, tile)
            // a typical graph: tick -> extract (filtered) -> insert, and back, with a sensor gating it
            val chains = if (i < controllers) 1 else 14   // 14 chains of 9 nodes, near the 128 node limit
            repeat(chains) { fixture.shuttle(source, target) }
            result += tile to source
        }
        return result
    }

    private fun GraphFixture.shuttle(source: BlockPos, target: BlockPos) {
        val tick = node(TickNode()).apply { Rate.value = 1 }
        val extract = node(ExtractNode()).apply { ItemsPerTick.value = 8 }
        val insert = node(InsertNode()).apply { ItemsPerTick.value = 8 }
        val filter = node(FilterNode()).apply {
            NameRegex.value = "minecraft:cobble.*"
            Match.value = FilterNode.MATCH_MODES.indexOf(FilterNode.ID)
        }
        val sensor = node(SensorNode())
        val compare = node(CompareNode()).apply { B.value = 0 }
        val back = node(ExtractNode()).apply { ItemsPerTick.value = 4 }
        val backInsert = node(InsertNode()).apply { ItemsPerTick.value = 4 }
        val from = block(source)
        val to = block(target)
        link(tick.OnTick, sensor.DoAction)
        link(to.Link, sensor.Block)
        link(sensor.PassEvent, extract.DoAction)
        link(from.Link, extract.InputBlock)
        link(extract.Filter, filter.FilterIn)
        link(extract.Inventory, insert.Inventory)
        link(extract.PassEvent, insert.DoAction)
        link(to.Link, insert.OutputBlock)
        link(insert.PassEvent, compare.DoAction)
        link(sensor.Value, compare.A)
        link(compare.WhenTrue, back.DoAction)
        link(to.Link, back.InputBlock)
        link(back.Inventory, backInsert.Inventory)
        link(back.PassEvent, backInsert.DoAction)
        link(from.Link, backInsert.OutputBlock)
    }

    private fun report(baseline: List<Long>, measured: List<Long>, count: Int) {
        fun List<Long>.ms(p: Double): Double = sorted()[((size - 1) * p).toInt()] / 1e6
        val nodes = count.toLong()
        log.info("==== Wireless Logistics load test: $controllers controllers x 9 nodes + $fullControllers x 126 nodes ($nodes controllers) ====")
        log.info("baseline  mean %.2f ms, p50 %.2f, p95 %.2f, max %.2f".format(baseline.average() / 1e6, baseline.ms(0.5), baseline.ms(0.95), baseline.ms(1.0)))
        log.info("loaded    mean %.2f ms, p50 %.2f, p95 %.2f, p99 %.2f, max %.2f".format(measured.average() / 1e6, measured.ms(0.5), measured.ms(0.95), measured.ms(0.99), measured.ms(1.0)))
        log.info("cost      %.3f ms per tick for all controllers, %.2f µs per controller".format(
            (measured.average() - baseline.average()) / 1e6, (measured.average() - baseline.average()) / 1e3 / count))
    }

    private val busyControllers = Integer.getInteger("wirelesslogistics.loadtest.busy", 10)

    /**
     * A few controllers with as many blocks as their node limit allows, all at full speed: every controller has a
     * ring of chests, each tick every chest hands as many items as the server allows (maxItemsPerOperation) to
     * the next one. Items must neither vanish nor appear: the total is checked at the end.
     */
    @JvmStatic
    @GameTest(template = "empty", batch = "load_blocks", timeoutTicks = BASELINE + WARMUP + MEASURE + 200)
    fun manyBlocksAtFullSpeed(helper: GameTestHelper) {
        if (!enabled) {
            helper.succeed()
            return
        }
        val level = helper.level
        val server = level.server
        // tick + one Block Link, one Extract and one Insert per chest, within the node limit
        val chestsPerController = (org.cloudea.wirelesslogistics.config.ServerConfig.maxNodes - 1) / 3
        val origin = helper.absolutePos(BlockPos(0, 1, 0))
        val chunks = HashSet<ChunkPos>()
        for (x in 0..chestsPerController + 1) for (z in 0..busyControllers * 3) chunks += ChunkPos(origin.offset(x, 0, z))
        chunks.forEach { level.setChunkForced(it.x, it.z, true) }

        val baseline = ArrayList<Long>()
        val measured = ArrayList<Long>()
        val chests = ArrayList<BlockPos>()
        val extracts = ArrayList<ExtractNode>()
        val inserts = ArrayList<InsertNode>()
        var startTotal = 0L
        var tick = 0
        fun total(): Long = chests.sumOf { helper.count(it).toLong() } +
            extracts.sumOf { e -> (0 until e.Inventory.slots).sumOf { e.Inventory.getStackInSlot(it).count.toLong() } } +
            inserts.sumOf { e -> (0 until e.Inventory.slots).sumOf { e.Inventory.getStackInSlot(it).count.toLong() } }
        val snapshot = HashMap<BlockPos, Int>()
        val kinds = HashMap<BlockPos, Pair<Int, Int>>()
        var movedInOneTick = 0

        helper.onEachTick {
            tick++
            val time = server.tickTimesNanos[server.tickCount % server.tickTimesNanos.size]
            when {
                // the first half of the baseline still has the previous batch being cleared away
                tick <= BASELINE -> if (tick > BASELINE / 2) baseline += time
                tick == BASELINE + 1 -> {
                    for (c in 0 until busyControllers) {
                        val controllerPos = BlockPos(0, 1, c * 3)
                        helper.setBlock(controllerPos, ModBlocks.CONTROLLER.get())
                        val fixture = GraphFixture(helper, helper.getBlockEntity(controllerPos))
                        val ring = (0 until chestsPerController).map { i ->
                            val pos = BlockPos(1 + i, 1, c * 3)
                            // half full: there is always somewhere to put items and something to take
                            helper.chest(pos, *Array(13) { ItemStack(if (i % 2 == 0) Items.COBBLESTONE else Items.IRON_INGOT, 64) })
                            chests += pos
                            fixture.block(pos)
                        }
                        val ticker = fixture.node(TickNode()).apply { Rate.value = org.cloudea.wirelesslogistics.config.ServerConfig.minTickInterval }
                        for (i in ring.indices) {
                            val extract = fixture.node(ExtractNode()).apply { ItemsPerTick.value = org.cloudea.wirelesslogistics.config.ServerConfig.maxItemsPerOperation }
                            val insert = fixture.node(InsertNode()).apply { ItemsPerTick.value = org.cloudea.wirelesslogistics.config.ServerConfig.maxItemsPerOperation }
                            fixture.link(ticker.OnTick, extract.DoAction)
                            fixture.link(ring[i].Link, extract.InputBlock)
                            fixture.link(extract.Inventory, insert.Inventory)
                            fixture.link(extract.PassEvent, insert.DoAction)
                            fixture.link(ring[(i + 1) % ring.size].Link, insert.OutputBlock)
                            extracts += extract
                            inserts += insert
                        }
                        log.info("controller ${c + 1}: ${fixture.graph.nodes.size} nodes, ${fixture.graph.links.size} links, ${ring.size} chests")
                    }
                    startTotal = total()
                    chests.forEach { snapshot[it] = helper.count(it) }
                    chests.forEach { kinds[it] = helper.count(it, Items.COBBLESTONE) to helper.count(it, Items.IRON_INGOT) }
                }
                // the first tick the rings run: every chest still holds one kind of item, so what changed kind is
                // exactly what moved (each chest hands its stacks on and gets the other kind from its neighbour)
                tick > BASELINE + 1 && movedInOneTick == 0 && tick < BASELINE + WARMUP -> {
                    movedInOneTick = chests.sumOf { pos ->
                        val (cobble, iron) = kinds[pos]!!
                        kotlin.math.abs(helper.count(pos, Items.COBBLESTONE) - cobble) + kotlin.math.abs(helper.count(pos, Items.IRON_INGOT) - iron)
                    } / 2
                }
                tick in BASELINE + WARMUP + 1..BASELINE + WARMUP + MEASURE -> {
                    measured += time
                }
                tick == BASELINE + WARMUP + MEASURE + 1 -> {
                    chunks.forEach { level.setChunkForced(it.x, it.z, false) }
                    val endTotal = total()
                    val changed = chests.count { helper.count(it) != snapshot[it] }
                    val mixed = chests.count { pos ->
                        helper.count(pos, Items.COBBLESTONE) > 0 && helper.count(pos, Items.IRON_INGOT) > 0
                    }
                    fun List<Long>.ms(p: Double): Double = sorted()[((size - 1) * p).toInt()] / 1e6
                    log.info("==== Wireless Logistics load test: $busyControllers controllers x ${chestsPerController * 3 + 1} nodes, ${chests.size} chests, every tick at ${org.cloudea.wirelesslogistics.config.ServerConfig.maxItemsPerOperation} items ====")
                    log.info("baseline  mean %.2f ms, p50 %.2f, p95 %.2f".format(baseline.average() / 1e6, baseline.ms(0.5), baseline.ms(0.95)))
                    log.info("loaded    mean %.2f ms, p50 %.2f, p95 %.2f, p99 %.2f, max %.2f".format(measured.average() / 1e6, measured.ms(0.5), measured.ms(0.95), measured.ms(0.99), measured.ms(1.0)))
                    log.info("cost      %.3f ms per tick, %.2f µs per chest link".format(
                        (measured.average() - baseline.average()) / 1e6, (measured.average() - baseline.average()) / 1e3 / chests.size))
                    log.info("throughput $movedInOneTick items per tick (${movedInOneTick * 20} per second)")
                    log.info("items     $startTotal at the start, $endTotal at the end; $changed of ${chests.size} chests changed, $mixed hold both kinds")
                    helper.assertTrue(endTotal == startTotal, "no item lost or created ($startTotal -> $endTotal)")
                    helper.assertTrue(movedInOneTick >= chests.size * 64, "the rings move items every tick ($movedInOneTick)")
                    helper.assertTrue(mixed > chests.size / 2, "the items went around the rings ($mixed of ${chests.size} chests mixed)")
                    val mean = measured.average() / 1e6
                    helper.assertTrue(mean < 50.0, "the server keeps 20 TPS (mean tick ${"%.2f".format(mean)} ms)")
                    helper.succeed()
                }
            }
        }
    }
}
