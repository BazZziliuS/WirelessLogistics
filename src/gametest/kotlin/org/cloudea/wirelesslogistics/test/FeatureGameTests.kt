package org.cloudea.wirelesslogistics.test

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.LayeredCauldronBlock
import net.neoforged.neoforge.gametest.GameTestHolder
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate
import org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.node.fluids.ExtractFluidNode
import org.cloudea.wirelesslogistics.graph.node.fluids.InsertFluidNode
import org.cloudea.wirelesslogistics.graph.node.items.ExtractNode
import org.cloudea.wirelesslogistics.graph.node.items.FilterNode
import org.cloudea.wirelesslogistics.graph.node.items.InsertNode
import org.cloudea.wirelesslogistics.graph.node.logic.CompareNode
import org.cloudea.wirelesslogistics.graph.node.logic.RedstoneOutputNode
import org.cloudea.wirelesslogistics.graph.node.logic.SensorNode
import org.cloudea.wirelesslogistics.graph.node.utilities.TickNode
import org.cloudea.wirelesslogistics.graph.node.utilities.VarNode
import org.cloudea.wirelesslogistics.network.ServerPayloadHandler
import org.cloudea.wirelesslogistics.test.GraphFixture.Companion.CONTROLLER
import org.cloudea.wirelesslogistics.test.GraphFixture.Companion.SOURCE
import org.cloudea.wirelesslogistics.test.GraphFixture.Companion.TARGET

/**
 * The features added in 1.1 (many inspired by XNet): fluids, logic, redstone, limits, and the server's protection
 * against broken or forged graphs.
 */
@GameTestHolder("wirelesslogistics")
@PrefixGameTestTemplate(false)
object FeatureGameTests {
    private const val TEMPLATE = "empty"

    /** Tick -> Extract(source) -> Insert(target), returns the three nodes **/
    private fun GraphFixture.itemChain(rate: Int = 1): Triple<TickNode, ExtractNode, InsertNode> {
        val tick = node(TickNode()).apply { Rate.value = rate }
        val extract = node(ExtractNode())
        val insert = node(InsertNode())
        link(tick.OnTick, extract.DoAction)
        link(block(SOURCE).Link, extract.InputBlock)
        link(extract.Inventory, insert.Inventory)
        link(extract.PassEvent, insert.DoAction)
        link(block(TARGET).Link, insert.OutputBlock)
        return Triple(tick, extract, insert)
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun fluidNodesMoveWater(helper: GameTestHelper) {
        helper.setBlock(SOURCE, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3))
        helper.setBlock(TARGET, Blocks.CAULDRON)
        with(GraphFixture.create(helper)) {
            val tick = node(TickNode()).apply { Rate.value = 5 }
            val extract = node(ExtractFluidNode())
            val insert = node(InsertFluidNode())
            link(tick.OnTick, extract.DoAction)
            link(block(SOURCE).Link, extract.InputBlock)
            link(extract.Output, insert.Tank)
            link(extract.PassEvent, insert.DoAction)
            link(block(TARGET).Link, insert.OutputBlock)
        }
        helper.succeedWhen {
            helper.assertBlockPresent(Blocks.WATER_CAULDRON, TARGET)
            helper.assertBlockPresent(Blocks.CAULDRON, SOURCE)
        }
    }

    /** A Filter on Extract Fluid: [pattern] in [match] mode, [mode] whitelist or blacklist **/
    private fun GameTestHelper.filteredWater(pattern: String, match: String, mode: String) {
        setBlock(SOURCE, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3))
        setBlock(TARGET, Blocks.CAULDRON)
        with(GraphFixture.create(this@filteredWater)) {
            val tick = node(TickNode()).apply { Rate.value = 5 }
            val extract = node(ExtractFluidNode())
            val insert = node(InsertFluidNode())
            val filter = node(FilterNode()).apply {
                NameRegex.value = pattern
                Match.value = FilterNode.MATCH_MODES.indexOf(match)
                Mode.value = FilterNode.LIST_MODES.indexOf(mode)
            }
            link(tick.OnTick, extract.DoAction)
            link(block(SOURCE).Link, extract.InputBlock)
            link(extract.Output, insert.Tank)
            link(extract.Filter, filter.FilterIn)
            link(extract.PassEvent, insert.DoAction)
            link(block(TARGET).Link, insert.OutputBlock)
        }
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun fluidFilterBlacklistKeepsWater(helper: GameTestHelper) {
        helper.filteredWater("minecraft:water", FilterNode.ID, FilterNode.BLACKLIST)
        helper.runAtTickTime(40) {
            helper.assertBlockPresent(Blocks.WATER_CAULDRON, SOURCE)
            helper.assertBlockPresent(Blocks.CAULDRON, TARGET)
            helper.succeed()
        }
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun fluidFilterPassesWaterByTag(helper: GameTestHelper) {
        helper.filteredWater("#minecraft:water", FilterNode.TAG, FilterNode.WHITELIST)
        helper.succeedWhen {
            helper.assertBlockPresent(Blocks.WATER_CAULDRON, TARGET)
            helper.assertBlockPresent(Blocks.CAULDRON, SOURCE)
        }
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun fluidFilterByNameRefusesLava(helper: GameTestHelper) {
        // "Lava" is not water: a whitelist of it lets nothing through
        helper.filteredWater("Lava", FilterNode.NAME, FilterNode.WHITELIST)
        helper.runAtTickTime(40) {
            helper.assertBlockPresent(Blocks.WATER_CAULDRON, SOURCE)
            helper.succeed()
        }
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun controllerStacksTo64AndTellsItsGraph(helper: GameTestHelper) {
        val stack = ItemStack(org.cloudea.wirelesslogistics.registry.ModItems.CONTROLLER.get())
        helper.assertTrue(stack.maxStackSize == 64, "a controller stacks to 64, not ${stack.maxStackSize}")
        // a broken controller with a graph: its name is the block's, the graph is in the tooltip
        helper.setBlock(SOURCE, Blocks.CHEST)
        val fixture = GraphFixture.create(helper)
        fixture.itemChain()
        val tile = fixture.tile
        helper.assertTrue(tile.customName == null, "the controller has no made-up name (${tile.customName})")
        val drops = net.minecraft.world.level.block.Block.getDrops(tile.blockState, helper.level, tile.blockPos, tile)
        val drop = drops.single()
        helper.assertTrue(!drop.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME), "the dropped controller has no name of its own")
        val lines = ArrayList<net.minecraft.network.chat.Component>()
        drop.item.appendHoverText(drop, net.minecraft.world.item.Item.TooltipContext.of(helper.level), lines, net.minecraft.world.item.TooltipFlag.NORMAL)
        val graph = lines.mapNotNull { it.contents as? net.minecraft.network.chat.contents.TranslatableContents }
            .firstOrNull { it.key == "tooltip.wirelesslogistics.controller.graph" }
        helper.assertTrue(graph != null && graph.args.toList() == listOf(tile.graph.nodes.size, tile.graph.links.size),
            "the tooltip tells the graph (${lines.map { it.string }})")
        helper.succeed()
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun insertLimitKeepsTargetCount(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.DIAMOND, 20))
        helper.chest(TARGET)
        val fixture = GraphFixture.create(helper)
        val (_, extract, insert) = fixture.itemChain()
        extract.ItemsPerTick.value = 64
        insert.ItemsPerTick.value = 64
        insert.Limit.value = 5
        helper.runAtTickTime(40) {
            helper.assertTrue(helper.count(TARGET) == 5, "insert must stop at its limit of 5, target has ${helper.count(TARGET)}")
            helper.succeed()
        }
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun filterBlacklistById(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.DIAMOND, 3), ItemStack(Items.DIRT, 5))
        helper.chest(TARGET)
        val fixture = GraphFixture.create(helper)
        val (_, extract, _) = fixture.itemChain()
        val filter = fixture.node(FilterNode()).apply {
            NameRegex.value = "minecraft:dirt"
            Match.value = FilterNode.MATCH_MODES.indexOf(FilterNode.ID)
            Mode.value = FilterNode.LIST_MODES.indexOf(FilterNode.BLACKLIST)
        }
        fixture.link(extract.Filter, filter.FilterIn)
        helper.succeedWhen {
            helper.assertTrue(helper.count(TARGET, Items.DIAMOND) == 3, "diamonds are not blacklisted")
            helper.assertTrue(helper.count(SOURCE, Items.DIRT) == 5, "dirt is blacklisted and stays")
        }
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun filterByTag(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.OAK_PLANKS, 4), ItemStack(Items.COBBLESTONE, 4))
        helper.chest(TARGET)
        val fixture = GraphFixture.create(helper)
        val (_, extract, _) = fixture.itemChain()
        val filter = fixture.node(FilterNode()).apply {
            NameRegex.value = "#minecraft:planks"
            Match.value = FilterNode.MATCH_MODES.indexOf(FilterNode.TAG)
        }
        fixture.link(extract.Filter, filter.FilterIn)
        helper.succeedWhen {
            helper.assertTrue(helper.count(TARGET, Items.OAK_PLANKS) == 4, "planks match the tag")
            helper.assertTrue(helper.count(SOURCE, Items.COBBLESTONE) == 4, "cobblestone does not")
        }
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun invalidFilterPatternMatchesNothing(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.DIAMOND, 3))
        helper.chest(TARGET)
        val fixture = GraphFixture.create(helper)
        val (_, extract, _) = fixture.itemChain()
        val filter = fixture.node(FilterNode()).apply { NameRegex.value = "([" }
        fixture.link(extract.Filter, filter.FilterIn)
        helper.runAtTickTime(20) {
            helper.assertTrue(helper.count(SOURCE) == 3, "a broken regex must not let anything through (or crash)")
            helper.succeed()
        }
    }

    /** XNet style: a sensor and a comparison keep 5 diamonds in the source **/
    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun sensorAndCompareGateTheTransfer(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.DIAMOND, 10))
        helper.chest(TARGET)
        with(GraphFixture.create(helper)) {
            val tick = node(TickNode()).apply { Rate.value = 1 }
            val sensor = node(SensorNode())
            val compare = node(CompareNode()).apply { Operator.value = CompareNode.OPERATORS.indexOf("gt") }
            val five = node(VarNode(Type.INT, 5))
            val extract = node(ExtractNode())
            val insert = node(InsertNode())
            val source = block(SOURCE)
            link(tick.OnTick, sensor.DoAction)
            link(source.Link, sensor.Block)
            link(sensor.PassEvent, compare.DoAction)
            link(sensor.Value, compare.A)
            link(five.output, compare.B)
            link(compare.WhenTrue, extract.DoAction)
            link(source.Link, extract.InputBlock)
            link(extract.Inventory, insert.Inventory)
            link(extract.PassEvent, insert.DoAction)
            link(block(TARGET).Link, insert.OutputBlock)
        }
        helper.runAtTickTime(60) {
            helper.assertTrue(helper.count(SOURCE) == 5, "transfer must stop at 5 left in the source, has ${helper.count(SOURCE)}")
            helper.assertTrue(helper.count(TARGET) == 5, "target should have 5, has ${helper.count(TARGET)}")
            helper.succeed()
        }
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun redstoneOutputPowersTheController(helper: GameTestHelper) {
        val fixture = GraphFixture.create(helper)
        val tick = fixture.node(TickNode()).apply { Rate.value = 1 }
        val output = fixture.node(RedstoneOutputNode()).apply { Signal.value = 12 }
        fixture.link(tick.OnTick, output.DoAction)
        val pos = helper.absolutePos(CONTROLLER)
        helper.succeedWhen {
            val signal = helper.getBlockState(CONTROLLER).getSignal(helper.level, pos, Direction.NORTH)
            helper.assertTrue(signal == 12, "controller should emit 12, emits $signal")
        }
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun tickWaitsForRedstoneWhenAsked(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.DIAMOND, 4))
        helper.chest(TARGET)
        val fixture = GraphFixture.create(helper)
        val (tick, _, _) = fixture.itemChain()
        tick.Redstone.value = TickNode.REDSTONE_MODES.indexOf(TickNode.POWERED)
        // the block itself must not react, only the tick node
        fixture.graph.redstoneMode = org.cloudea.wirelesslogistics.graph.RedstoneMode.IGNORED
        helper.runAtTickTime(20) {
            helper.assertTrue(helper.count(TARGET) == 0, "nothing may move without a signal, moved ${helper.count(TARGET)}")
            helper.setBlock(CONTROLLER.below(), Blocks.REDSTONE_BLOCK)
        }
        helper.runAtTickTime(40) {
            helper.assertTrue(helper.count(TARGET) == 4, "with a signal everything moves, moved ${helper.count(TARGET)}")
            helper.succeed()
        }
    }

    /** By default a redstone signal into the block switches the whole controller off, and back on without it **/
    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun redstoneSwitchesTheControllerOff(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.DIAMOND, 4))
        helper.chest(TARGET)
        helper.setBlock(CONTROLLER.below(), Blocks.REDSTONE_BLOCK)
        GraphFixture.create(helper).itemChain()
        helper.runAtTickTime(20) {
            helper.assertTrue(helper.count(TARGET) == 0, "a powered controller moves nothing, moved ${helper.count(TARGET)}")
            helper.assertTrue(!helper.getBlockState(CONTROLLER).getValue(org.cloudea.wirelesslogistics.block.ENABLED), "the block shows it is off")
            helper.setBlock(CONTROLLER.below(), Blocks.STONE)
        }
        helper.runAtTickTime(45) {
            helper.assertTrue(helper.count(TARGET) == 4, "without the signal it runs again, moved ${helper.count(TARGET)}")
            helper.assertTrue(helper.getBlockState(CONTROLLER).getValue(org.cloudea.wirelesslogistics.block.ENABLED), "the block shows it is on")
            helper.succeed()
        }
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun requiredModeRunsOnlyWithASignal(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.DIAMOND, 4))
        helper.chest(TARGET)
        val fixture = GraphFixture.create(helper)
        fixture.itemChain()
        fixture.graph.redstoneMode = org.cloudea.wirelesslogistics.graph.RedstoneMode.REQUIRED
        fixture.tile.signalChanged()
        helper.runAtTickTime(20) {
            helper.assertTrue(helper.count(TARGET) == 0, "nothing moves without a signal, moved ${helper.count(TARGET)}")
            helper.setBlock(CONTROLLER.below(), Blocks.REDSTONE_BLOCK)
        }
        helper.runAtTickTime(45) {
            helper.assertTrue(helper.count(TARGET) == 4, "with a signal everything moves, moved ${helper.count(TARGET)}")
            helper.succeed()
        }
    }

    /** The controller's own redstone output comes back through the dust next to it: that must not switch it off **/
    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun ownRedstoneOutputDoesNotSwitchItOff(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.DIAMOND, 4))
        helper.chest(TARGET)
        val dust = CONTROLLER.south()
        helper.setBlock(dust.below(), Blocks.STONE)
        helper.setBlock(dust, Blocks.REDSTONE_WIRE)
        val fixture = GraphFixture.create(helper)
        val (tick, _, _) = fixture.itemChain()
        val output = fixture.node(RedstoneOutputNode()).apply { Signal.value = 15 }
        fixture.link(tick.OnTick, output.DoAction)
        helper.runAtTickTime(45) {
            val power = helper.getBlockState(dust).getValue(net.minecraft.world.level.block.RedStoneWireBlock.POWER)
            helper.assertTrue(power > 0, "the dust is powered by the controller ($power)")
            helper.assertTrue(helper.count(TARGET) == 4, "the controller keeps running, moved ${helper.count(TARGET)}")
            helper.succeed()
        }
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun mathOperators(helper: GameTestHelper) {
        val calc = org.cloudea.wirelesslogistics.graph.node.logic.MathNode.Companion::calculate
        val cases = listOf(
            Triple("add", 7f to 3f, 10f), Triple("sub", 7f to 3f, 4f), Triple("mul", 7f to 3f, 21f),
            Triple("div", 7f to 2f, 3.5f), Triple("div", 7f to 0f, 0f), Triple("min", 7f to 3f, 3f),
            Triple("max", 7f to 3f, 7f), Triple("mod", 7f to 3f, 1f), Triple("mod", 7f to 0f, 0f),
            Triple("abs", -7f to 0f, 7f), Triple("round", 2.6f to 0f, 3f), Triple("mul", Float.MAX_VALUE to 10f, Float.MAX_VALUE),
        )
        for ((op, ab, expected) in cases) {
            val result = calc(op, ab.first, ab.second)
            helper.assertTrue(result == expected, "$op(${ab.first}, ${ab.second}) should be $expected, is $result")
        }
        helper.succeed()
    }

    /** A Float result drives an Int rate: 4 × 2 = 8 items per event **/
    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun mathDrivesARate(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.DIAMOND, 64))
        helper.chest(TARGET)
        with(GraphFixture.create(helper)) {
            val tick = node(TickNode()).apply { Rate.value = 5 }
            val math = node(org.cloudea.wirelesslogistics.graph.node.logic.MathNode()).apply {
                A.value = 4f
                B.value = 2f
                Operator.value = org.cloudea.wirelesslogistics.graph.node.logic.MathNode.OPERATORS.indexOf("mul")
            }
            val extract = node(ExtractNode())
            val insert = node(InsertNode()).apply { ItemsPerTick.value = 64 }
            link(tick.OnTick, math.DoAction)
            link(math.PassEvent, extract.DoAction)
            link(math.Result, extract.ItemsPerTick)
            helper.assertTrue(extract.ItemsPerTick.isLinked(), "a Float result links to an Int rate")
            link(block(SOURCE).Link, extract.InputBlock)
            link(extract.Inventory, insert.Inventory)
            link(extract.PassEvent, insert.DoAction)
            link(block(TARGET).Link, insert.OutputBlock)
        }
        helper.succeedWhen {
            val moved = helper.count(TARGET)
            helper.assertTrue(moved >= 16 && moved % 8 == 0, "8 items per event, moved $moved")
        }
    }

    /** "a" linked to its own result adds up: a counter that grows by b on every event **/
    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun mathAddsUpThroughItsOwnResult(helper: GameTestHelper) {
        val fixture = GraphFixture.create(helper)
        val tick = fixture.node(TickNode()).apply { Rate.value = 5 }
        val counter = fixture.node(org.cloudea.wirelesslogistics.graph.node.logic.MathNode()).apply { B.value = 10f }
        // an Int variable feeds b of a second Math node, a string never links to a number
        val step = fixture.node(org.cloudea.wirelesslogistics.graph.node.utilities.VarNode(org.cloudea.wirelesslogistics.graph.Type.INT, 3))
        val double = fixture.node(org.cloudea.wirelesslogistics.graph.node.logic.MathNode()).apply {
            Operator.value = org.cloudea.wirelesslogistics.graph.node.logic.MathNode.OPERATORS.indexOf("mul")
        }
        val text = fixture.node(org.cloudea.wirelesslogistics.graph.node.utilities.VarNode(org.cloudea.wirelesslogistics.graph.Type.STRING, "10"))
        fixture.link(tick.OnTick, counter.DoAction)
        fixture.link(counter.Result, counter.A)
        fixture.link(counter.PassEvent, double.DoAction)
        fixture.link(counter.Result, double.A)
        fixture.link(step.output, double.B)
        helper.assertTrue(counter.A.isLinked() && double.B.isLinked(), "own result and an Int variable link")
        val before = fixture.graph.links.size
        fixture.graph.link(counter.B, text.output)
        helper.assertTrue(fixture.graph.links.size == before && !counter.B.isLinked(), "a string does not link to a number")
        helper.succeedWhen {
            val total = counter.Result.value as Float
            helper.assertTrue(total >= 30f && total % 10f == 0f, "the counter grows by 10 per event, is $total")
            helper.assertTrue(double.Result.value == total * 3f, "a second node reads it: ${double.Result.value} for $total")
        }
    }

    /** An event output linked back into its own node would recurse until the server thread dies **/
    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun eventLoopsAreCut(helper: GameTestHelper) {
        val fixture = GraphFixture.create(helper)
        val tick = fixture.node(TickNode()).apply { Rate.value = 1 }
        val compare = fixture.node(CompareNode()).apply { Operator.value = CompareNode.OPERATORS.indexOf("eq") }
        fixture.link(tick.OnTick, compare.DoAction)
        fixture.link(compare.WhenTrue, compare.DoAction)
        helper.runAtTickTime(5) {
            helper.assertTrue(fixture.graph.throttled, "the loop should hit the event limits")
            helper.succeed()
        }
    }

    /** A client can't fill buffers by uploading a graph with made up contents, and deleted buffers drop their items **/
    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun uploadedGraphKeepsServerContents(helper: GameTestHelper) {
        val fixture = GraphFixture.create(helper)
        val insert = fixture.node(InsertNode())
        insert.Inventory.insertItem(0, ItemStack(Items.DIAMOND, 3), false)
        val registries = helper.level.registryAccess()

        // the "client" copy, edited to hold 64 diamonds
        val forged = ControllerBlockEntity(helper.absolutePos(CONTROLLER), fixture.tile.blockState).graph
        forged.deserializeNBT(registries, fixture.graph.serializeNBT(registries))
        val forgedInsert = forged.nodes.filterIsInstance<InsertNode>().single()
        forgedInsert.Inventory.extractItem(0, 64, false)
        forgedInsert.Inventory.insertItem(0, ItemStack(Items.DIAMOND, 64), false)
        forgedInsert.ItemsPerTick.value = 7
        // and a new node that claims to hold items
        val forgedNew = InsertNode()
        forged.addNode(forgedNew)
        forgedNew.Inventory.insertItem(0, ItemStack(Items.NETHERITE_INGOT, 64), false)

        fixture.graph.applyEdit(registries, forged.serializeNBT(registries))
        val kept = fixture.graph.nodes.filterIsInstance<InsertNode>().single { it.id == insert.id }
        helper.assertTrue(kept.ItemsPerTick.value == 7, "settings come from the client")
        helper.assertTrue(kept.Inventory.getStackInSlot(0).count == 3, "contents stay the server's, has ${kept.Inventory.getStackInSlot(0)}")
        val created = fixture.graph.nodes.filterIsInstance<InsertNode>().single { it.id != insert.id }
        helper.assertTrue(created.Inventory.getStackInSlot(0).isEmpty, "a new node starts empty")

        // deleting the node gives its items back
        val withoutInsert = ControllerBlockEntity(helper.absolutePos(CONTROLLER), fixture.tile.blockState).graph
        val dropped = fixture.graph.applyEdit(registries, withoutInsert.serializeNBT(registries))
        helper.assertTrue(dropped.sumOf { it.count } == 3, "the 3 diamonds of the deleted node are returned, got $dropped")
        helper.succeed()
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun uploadsOverTheNodeLimitAreRefused(helper: GameTestHelper) {
        val fixture = GraphFixture.create(helper)
        val registries = helper.level.registryAccess()
        val big = ControllerBlockEntity(helper.absolutePos(CONTROLLER), fixture.tile.blockState).graph
        repeat(org.cloudea.wirelesslogistics.config.ServerConfig.maxNodes + 10) { big.addNode(TickNode()) }
        val refusal = ServerPayloadHandler.validate(fixture.tile, big.serializeNBT(registries))
        helper.assertTrue(refusal?.key == "message.wirelesslogistics.limit.nodes", "more nodes than the limit must be refused, got $refusal")
        val small = ControllerBlockEntity(helper.absolutePos(CONTROLLER), fixture.tile.blockState).graph
        repeat(3) { small.addNode(TickNode()) }
        helper.assertTrue(ServerPayloadHandler.validate(fixture.tile, small.serializeNBT(registries)) == null, "3 nodes are fine")
        helper.succeed()
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun blockLinksOutOfRangeDoNothing(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.DIAMOND, 4))
        helper.chest(TARGET)
        val fixture = GraphFixture.create(helper)
        val (_, extract, _) = fixture.itemChain()
        // a block link 200 blocks away, beyond the default range of 64
        val far = fixture.node(org.cloudea.wirelesslogistics.graph.node.world.BlockNode()).apply {
            Position.value = helper.absolutePos(SOURCE).offset(200, 0, 0)
        }
        val link = far.Link
        helper.assertTrue(!link.reachable(helper.level, link.target!!), "200 blocks is out of range")
        helper.assertTrue(link.itemHandler == null, "an out of range link has no inventory")
        helper.assertTrue(extract.InputBlock.isLinked(), "sanity")
        helper.succeed()
    }

    /** A claim of a test: the owner below may not use the source chest **/
    private val claimedOwner = java.util.UUID.fromString("00000000-0000-0000-0000-00000000c1a1")
    private var claimed: BlockPos? = null
    private val editStranger = java.util.UUID.fromString("00000000-0000-0000-0000-00000000c1a2")
    private var claimedController: BlockPos? = null
    private val claimListener by lazy {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener { event: net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock ->
            if (event.entity.uuid == claimedOwner && event.pos == claimed) event.isCanceled = true
            if (event.entity.uuid == editStranger && event.pos == claimedController) event.isCanceled = true
        }
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun ownerMustBeAllowedToUseTheBlock(helper: GameTestHelper) {
        claimListener
        helper.chest(SOURCE, ItemStack(Items.DIAMOND, 4))
        helper.chest(TARGET)
        val fixture = GraphFixture.create(helper)
        fixture.itemChain()
        claimed = helper.absolutePos(SOURCE)
        fixture.tile.owner = com.mojang.authlib.GameProfile(claimedOwner, "claimed")
        val source = fixture.block(SOURCE).Link
        val target = fixture.block(TARGET).Link
        helper.assertTrue(source.itemHandler == null, "the owner may not open the claimed chest, so the link may not either")
        helper.assertTrue(target.itemHandler != null, "the unclaimed chest stays usable")
        helper.runAfterDelay(40) {
            helper.assertValueEqual(helper.count(SOURCE, Items.DIAMOND), 4, "diamonds left in the claimed chest")
            helper.assertValueEqual(helper.count(TARGET), 0, "items in the target")
            claimed = null
            org.cloudea.wirelesslogistics.access.OwnerPermissions.forget()
            helper.succeed()
        }
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun strangersMayNotEditClaimedController(helper: GameTestHelper) {
        claimListener
        val pos = GraphFixture.create(helper).tile.blockPos
        fun player(id: java.util.UUID) = net.neoforged.neoforge.common.util.FakePlayerFactory
            .get(helper.level, com.mojang.authlib.GameProfile(id, "tester")).apply { setPos(pos.x + 0.5, pos.y + 1.0, pos.z + 0.5) }
        val stranger = player(editStranger)
        val member = player(java.util.UUID.fromString("00000000-0000-0000-0000-00000000c1a3"))
        claimedController = pos
        helper.assertTrue(!ServerPayloadHandler.canEdit(stranger, helper.level, pos), "a stranger may not edit a claimed controller")
        helper.assertTrue(ServerPayloadHandler.canEdit(member, helper.level, pos), "a member may edit it")
        claimedController = null
        org.cloudea.wirelesslogistics.access.OwnerPermissions.forget()
        helper.assertTrue(ServerPayloadHandler.canEdit(stranger, helper.level, pos), "without the claim anybody may edit it")
        org.cloudea.wirelesslogistics.access.OwnerPermissions.forget()
        helper.succeed()
    }

    @Suppress("unused")
    private fun BlockPos.describe() = "$x,$y,$z"
}
