package org.cloudea.wirelesslogistics.test

import net.minecraft.core.component.DataComponents
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.nbt.TagParser
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.BlockEntity
import net.neoforged.neoforge.gametest.GameTestHolder
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf
import org.cloudea.wirelesslogistics.block.HALF
import org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.node.functions.CallNode
import org.cloudea.wirelesslogistics.graph.node.functions.FunctionNode
import org.cloudea.wirelesslogistics.graph.node.items.BufferNode
import org.cloudea.wirelesslogistics.graph.node.items.ExtractNode
import org.cloudea.wirelesslogistics.graph.node.items.FilterNode
import org.cloudea.wirelesslogistics.graph.node.items.InsertNode
import org.cloudea.wirelesslogistics.graph.node.utilities.RedstoneNode
import org.cloudea.wirelesslogistics.graph.node.utilities.TickNode
import org.cloudea.wirelesslogistics.graph.node.utilities.VarNode
import org.cloudea.wirelesslogistics.graph.node.world.BlockNode
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.registry.ModBlocks
import org.cloudea.wirelesslogistics.registry.ModItems
import org.cloudea.wirelesslogistics.util.Transfers
import org.cloudea.wirelesslogistics.test.GraphFixture.Companion.CONTROLLER
import org.cloudea.wirelesslogistics.test.GraphFixture.Companion.SOURCE
import org.cloudea.wirelesslogistics.test.GraphFixture.Companion.TARGET

/**
 * Reproduces the behaviour of the original 1.18 mod (bpm): graphs built in the logistics controller move items in the world.
 * Run with `./gradlew runGameTestServer`.
 */
@GameTestHolder("wirelesslogistics")
@PrefixGameTestTemplate(false)
object ControllerGameTests {
    private const val TEMPLATE = "empty"

    /** Tick -> Extract(source chest) -> Insert(target chest), the basic setup of the original mod. */
    private fun GraphFixture.transferChain(rate: Int = 1): Pair<ExtractNode, InsertNode> {
        val tick = node(TickNode()).apply { Rate.value = rate }
        val source = block(SOURCE)
        val target = block(TARGET)
        val extract = node(ExtractNode())
        val insert = node(InsertNode())
        link(tick.OnTick, extract.DoAction)
        link(source.Link, extract.InputBlock)
        link(extract.Inventory, insert.Inventory)
        link(extract.PassEvent, insert.DoAction)
        link(target.Link, insert.OutputBlock)
        return extract to insert
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun extractMovesItemsBetweenChests(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.DIAMOND, 4))
        helper.chest(TARGET)
        GraphFixture.create(helper).transferChain()
        helper.succeedWhen {
            helper.assertTrue(helper.count(TARGET, Items.DIAMOND) == 4, "target should have 4 diamonds, has ${helper.count(TARGET)}")
            helper.assertTrue(helper.count(SOURCE) == 0, "source should be empty, has ${helper.count(SOURCE)}")
        }
    }

    /**
     * A furnace whose input is taken: Extract must leave the logs in the chest, not pile them up in the buffer
     * (they looked eaten). Once the input is free they go in from the top.
     */
    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun extractTakesOnlyWhatTheFurnaceAccepts(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.OAK_LOG, 64), ItemStack(Items.OAK_LOG, 64))
        helper.setBlock(TARGET, Blocks.FURNACE)
        val furnace = helper.getBlockEntity<net.minecraft.world.level.block.entity.FurnaceBlockEntity>(TARGET)
        furnace.setItem(0, ItemStack(Items.IRON_ORE, 60))
        val fixture = GraphFixture.create(helper)
        val (extract, insert) = fixture.transferChain()
        extract.ItemsPerTick.value = 64
        insert.ItemsPerTick.value = 64
        fixture.graph.nodes.filterIsInstance<BlockNode>().first { it.Position.value == helper.absolutePos(TARGET) }
            .Face.value = net.minecraft.core.Direction.UP
        helper.runAtTickTime(40) {
            helper.assertTrue(helper.count(SOURCE, Items.OAK_LOG) == 128, "the logs stay in the chest, it has ${helper.count(SOURCE)}")
            helper.assertTrue(Transfers.countItems(insert.Inventory) == 0, "nothing piles up in the buffer (${Transfers.countItems(insert.Inventory)})")
            helper.assertTrue(furnace.getItem(1).isEmpty, "no logs in the fuel slot")
            furnace.setItem(0, ItemStack.EMPTY)
        }
        helper.runAtTickTime(80) {
            helper.assertTrue(furnace.getItem(0).`is`(Items.OAK_LOG) && furnace.getItem(0).count == 64, "the input gets a stack of logs: ${furnace.getItem(0)}")
            helper.assertTrue(helper.count(SOURCE, Items.OAK_LOG) == 64, "one stack left the chest, it has ${helper.count(SOURCE)}")
            helper.assertTrue(Transfers.countItems(insert.Inventory) == 0, "the buffer is empty again")
            helper.succeed()
        }
    }

    /**
     * Extract from a furnace linked through its top: the result is taken, the input stays (the top face alone
     * would only give the input slot).
     */
    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun extractTakesTheFurnaceResult(helper: GameTestHelper) {
        helper.setBlock(SOURCE, Blocks.FURNACE)
        val furnace = helper.getBlockEntity<net.minecraft.world.level.block.entity.FurnaceBlockEntity>(SOURCE)
        // no fuel, nothing smelts during the test
        furnace.setItem(0, ItemStack(Items.IRON_ORE, 10))
        furnace.setItem(2, ItemStack(Items.IRON_INGOT, 7))
        helper.chest(TARGET)
        val fixture = GraphFixture.create(helper)
        val (extract, insert) = fixture.transferChain()
        extract.ItemsPerTick.value = 64
        insert.ItemsPerTick.value = 64
        fixture.graph.nodes.filterIsInstance<BlockNode>().first { it.Position.value == helper.absolutePos(SOURCE) }
            .Face.value = net.minecraft.core.Direction.UP
        helper.runAtTickTime(20) {
            helper.assertTrue(helper.count(TARGET, Items.IRON_INGOT) == 7, "the ingots are taken: ${helper.count(TARGET, Items.IRON_INGOT)}")
            helper.assertTrue(helper.count(TARGET, Items.IRON_ORE) == 0, "the ore is not taken: ${helper.count(TARGET, Items.IRON_ORE)}")
            helper.assertTrue(furnace.getItem(0).count == 10, "the input stays: ${furnace.getItem(0)}")
            helper.succeed()
        }
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun tickRateControlsSpeed(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.DIAMOND, 4))
        helper.chest(TARGET)
        GraphFixture.create(helper).transferChain(rate = 20)
        // one transfer of one item every 20 ticks
        helper.runAtTickTime(30) {
            helper.assertTrue(helper.count(TARGET) == 1, "after 30 ticks exactly 1 item should be moved, got ${helper.count(TARGET)}")
            helper.succeed()
        }
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun variableNodeDrivesItemsPerTick(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.DIAMOND, 9))
        helper.chest(TARGET)
        val fixture = GraphFixture.create(helper)
        val (extract, insert) = fixture.transferChain(rate = 20)
        val variable = fixture.node(VarNode(Type.INT, 3))
        // Both ends have their own rate (insert defaults to 1), one variable output can feed both
        fixture.link(variable.output, extract.ItemsPerTick)
        fixture.link(variable.output, insert.ItemsPerTick)
        helper.runAtTickTime(30) {
            helper.assertTrue(helper.count(TARGET) == 3, "one tick event should move 3 items, got ${helper.count(TARGET)}")
            helper.succeed()
        }
    }

    /**
     * The "item with data" mode: only the sword with the listed data passes, as the item search writes it out
     * (/give syntax) from a stack.
     */
    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun filterMatchesItemData(helper: GameTestHelper) {
        val registries = helper.level.registryAccess()
        val named = ItemStack(Items.DIAMOND_SWORD).apply {
            set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Excalibur"))
            set(DataComponents.DAMAGE, 5)
        }
        val plain = ItemStack(Items.DIAMOND_SWORD)
        val other = ItemStack(Items.DIAMOND_SWORD).apply { set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Stick")) }
        val written = FilterNode.describe(named, registries)!!
        helper.assertTrue("minecraft:custom_name" in written && "minecraft:damage=5" in written, "the stack is written with its data: $written")
        val parsed = FilterNode.parseItem(written, registries)
        helper.assertTrue(parsed != null && FilterNode.matchesExactly(named, parsed), "the written stack parses back and matches itself")
        helper.assertTrue(FilterNode.parseItem("minecraft:diamond_sword[minecraft:nonsense=1]", registries) == null, "a broken pattern matches nothing")

        helper.chest(SOURCE, plain, named.copy(), other)
        helper.chest(TARGET)
        val fixture = GraphFixture.create(helper)
        val (extract, _) = fixture.transferChain()
        // only the name is listed: the damage may be anything
        val filter = fixture.node(FilterNode()).apply {
            Match.value = FilterNode.MATCH_MODES.indexOf(FilterNode.ITEM)
            NameRegex.value = """minecraft:diamond_sword[minecraft:custom_name='"Excalibur"']"""
        }
        fixture.link(extract.Filter, filter.FilterIn)
        helper.succeedWhen {
            helper.assertTrue(helper.count(TARGET) == 1, "one sword moved, ${helper.count(TARGET)} did")
            val moved = helper.getBlockEntity<net.minecraft.world.level.block.entity.ChestBlockEntity>(TARGET).getItem(0)
            helper.assertTrue(moved.hoverName.string == "Excalibur", "the named sword moved, not ${moved.hoverName.string}")
            helper.assertTrue(helper.count(SOURCE) == 2, "the other swords stay")
        }
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun filterOnlyPassesMatchingItems(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.DIAMOND, 4), ItemStack(Items.DIRT, 8))
        helper.chest(TARGET)
        val fixture = GraphFixture.create(helper)
        val (extract, _) = fixture.transferChain()
        val filter = fixture.node(FilterNode()).apply { NameRegex.value = "Diamond" }
        fixture.link(extract.Filter, filter.FilterIn)
        helper.succeedWhen {
            helper.assertTrue(helper.count(TARGET, Items.DIAMOND) == 4, "all diamonds should pass the filter")
            helper.assertTrue(helper.count(TARGET, Items.DIRT) == 0, "dirt must not pass the filter")
            helper.assertTrue(helper.count(SOURCE, Items.DIRT) == 8, "dirt must stay in the source")
        }
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun bufferNodePassesItemsThrough(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.IRON_INGOT, 5))
        helper.chest(TARGET)
        val fixture = GraphFixture.create(helper)
        with(fixture) {
            val tick = node(TickNode()).apply { Rate.value = 1 }
            val extract = node(ExtractNode())
            val buffer = node(BufferNode())
            val insert = node(InsertNode())
            link(tick.OnTick, extract.DoAction)
            link(block(SOURCE).Link, extract.InputBlock)
            link(extract.Inventory, buffer.InventoryIn)
            link(extract.PassEvent, buffer.DoAction)
            link(buffer.InventoryOut, insert.Inventory)
            link(buffer.PassEvent, insert.DoAction)
            link(block(TARGET).Link, insert.OutputBlock)
        }
        helper.succeedWhen {
            helper.assertTrue(helper.count(TARGET, Items.IRON_INGOT) == 5, "all ingots should go through the buffer, got ${helper.count(TARGET)}")
        }
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun callNodeRunsFunction(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.GOLD_INGOT, 2))
        helper.chest(TARGET)
        with(GraphFixture.create(helper)) {
            val tick = node(TickNode()).apply { Rate.value = 1 }
            val call = node(CallNode()).apply { NameIn.value = "move" }
            val function = node(FunctionNode()).apply { NameIn.value = "move" }
            val extract = node(ExtractNode())
            val insert = node(InsertNode())
            link(tick.OnTick, call.EventIn)
            link(function.EventOut, extract.DoAction)
            link(block(SOURCE).Link, extract.InputBlock)
            link(extract.Inventory, insert.Inventory)
            link(extract.PassEvent, insert.DoAction)
            link(block(TARGET).Link, insert.OutputBlock)
        }
        helper.succeedWhen {
            helper.assertTrue(helper.count(TARGET, Items.GOLD_INGOT) == 2, "the function body should move the ingots")
        }
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun redstoneNodeReadsSignal(helper: GameTestHelper) {
        helper.setBlock(SOURCE, Blocks.REDSTONE_BLOCK)
        val fixture = GraphFixture.create(helper)
        val redstone = fixture.node(RedstoneNode()).apply { SignalIn.value = helper.absolutePos(SOURCE) }
        val tick = fixture.node(TickNode()).apply { Rate.value = 1 }
        fixture.link(tick.OnTick, redstone.DoAction)
        helper.succeedWhen {
            helper.assertTrue(redstone.PowerOut.value == 15, "redstone out should be 15, is ${redstone.PowerOut.value}")
        }
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun linksAreValidated(helper: GameTestHelper) {
        val fixture = GraphFixture.create(helper)
        val graph = fixture.graph
        val intVar = fixture.node(VarNode(Type.INT, 1))
        val stringVar = fixture.node(VarNode(Type.STRING, "x"))
        val extract = fixture.node(ExtractNode())
        val tick = fixture.node(TickNode())

        graph.link(extract.ItemsPerTick, stringVar.output)
        helper.assertTrue(!extract.ItemsPerTick.isLinked(), "a string variable must not link to an int input")
        graph.link(extract.DoAction, intVar.output)
        helper.assertTrue(!extract.DoAction.isLinked(), "a variable must not link to an event input")
        graph.link(extract.ItemsPerTick, intVar.output)
        helper.assertTrue(extract.ItemsPerTick.isLinked(), "an int variable must link to an int input")
        graph.link(extract.ItemsPerTick, fixture.node(VarNode(Type.INT, 2)).output)
        helper.assertTrue(extract.ItemsPerTick.links.size == 1, "an input variable pin accepts only one link")
        graph.link(extract.DoAction, tick.OnTick)
        helper.assertTrue(extract.DoAction.isLinked(), "tick event must link to an event input")

        graph.removeNode(tick.id)
        helper.assertTrue(!extract.DoAction.isLinked(), "removing a node must remove its links")
        helper.succeed()
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun graphSurvivesSaveAndLoad(helper: GameTestHelper) {
        helper.chest(SOURCE)
        helper.chest(TARGET)
        val fixture = GraphFixture.create(helper)
        val (extract, insert) = fixture.transferChain(rate = 7)
        extract.ItemsPerTick.value = 5
        // single-link inputs (variables) must survive a reload too
        fixture.link(fixture.node(VarNode(Type.INT, 9)).output, insert.ItemsPerTick)
        val registries = helper.level.registryAccess()
        val tag = fixture.tile.saveWithFullMetadata(registries)

        val loaded = BlockEntity.loadStatic(helper.absolutePos(CONTROLLER), fixture.tile.blockState, tag, registries) as? ControllerBlockEntity
            ?: return helper.fail("the saved tag did not load back into a controller block entity")
        val graph = loaded.graph
        helper.assertTrue(graph.nodes.size == fixture.graph.nodes.size, "node count differs: ${graph.nodes.size}")
        helper.assertTrue(graph.links.size == fixture.graph.links.size, "link count differs: ${graph.links.size}")
        val tick = graph.nodes.filterIsInstance<TickNode>().single()
        helper.assertTrue(tick.Rate.value == 7, "tick rate should be 7, is ${tick.Rate.value}")
        helper.assertTrue(tick.OnTick.isLinked(), "links must be restored")
        val loadedExtract = graph.nodes.filterIsInstance<ExtractNode>().single()
        helper.assertTrue(loadedExtract.ItemsPerTick.value == 5, "items per tick should be 5")
        val loadedInsert = graph.nodes.filterIsInstance<InsertNode>().single()
        helper.assertTrue(loadedInsert.ItemsPerTick(0) == 9, "linked variable must still drive the insert rate")
        val positions = graph.nodes.filterIsInstance<BlockNode>().map { it.Position.value }.toSet()
        helper.assertTrue(
            positions == setOf(helper.absolutePos(SOURCE), helper.absolutePos(TARGET)),
            "block link positions must be restored, got $positions"
        )
        helper.succeed()
    }

    /** Graphs saved before the package refactoring store the old class names of their nodes and pins **/
    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun graphWithLegacyClassNamesLoads(helper: GameTestHelper) {
        helper.chest(SOURCE)
        helper.chest(TARGET)
        val fixture = GraphFixture.create(helper)
        fixture.transferChain(rate = 7)
        val registries = helper.level.registryAccess()
        val legacy = fixture.graph.serializeNBT(registries).toString()
            .replace("org.cloudea.wirelesslogistics.graph.pin.", "org.cloudea.wirelesslogistics.api.graph.connector.")
            .replace("org.cloudea.wirelesslogistics.graph.node.", "org.cloudea.wirelesslogistics.api.graph.node.")
        helper.assertTrue(legacy.contains(".api.graph."), "the test graph must contain class names")

        val graph = ControllerBlockEntity(helper.absolutePos(CONTROLLER), fixture.tile.blockState).graph
        graph.deserializeNBT(registries, TagParser.parseTag(legacy))
        helper.assertTrue(graph.nodes.size == fixture.graph.nodes.size, "legacy graph lost nodes: ${graph.nodes.size}")
        helper.assertTrue(graph.links.size == fixture.graph.links.size, "legacy graph lost links: ${graph.links.size}")
        helper.succeed()
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun brokenBlockKeepsItsGraph(helper: GameTestHelper) {
        val fixture = GraphFixture.create(helper)
        fixture.node(TickNode())
        fixture.node(ExtractNode())
        val pos = helper.absolutePos(CONTROLLER)
        val drops = Block.getDrops(fixture.tile.blockState, helper.level, pos, fixture.tile)
        val drop = drops.singleOrNull() ?: return helper.fail("expected exactly one drop, got $drops")
        helper.assertTrue(drop.`is`(ModItems.CONTROLLER.get()), "the block must drop itself")
        val data = drop.get(DataComponents.BLOCK_ENTITY_DATA) ?: return helper.fail("the drop has no block entity data")
        helper.assertTrue(data.contains("graph"), "the drop must carry the graph")
        // the name stays the block's, in the player's language: what the graph holds is in the tooltip
        helper.assertTrue(!drop.has(DataComponents.CUSTOM_NAME), "the drop has no name of its own, is '${drop.get(DataComponents.CUSTOM_NAME)?.string}'")

        // Placing it again restores the graph
        helper.setBlock(TARGET, ModBlocks.CONTROLLER.get())
        val placed = helper.getBlockEntity<ControllerBlockEntity>(TARGET)
        data.loadInto(placed, helper.level.registryAccess())
        helper.assertTrue(placed.graph.nodes.size == 2, "placed block should get the 2 nodes back, has ${placed.graph.nodes.size}")
        helper.succeed()
    }

    /**
     * The controller is a rack two blocks tall: it grows its top, breaking the top breaks it all and drops it once,
     * with its graph; breaking the bottom takes the top along; the top passes nothing of its own.
     */
    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun controllerIsTwoBlocksTall(helper: GameTestHelper) {
        val fixture = GraphFixture.create(helper)
        fixture.node(TickNode())
        val pos = helper.absolutePos(CONTROLLER)
        val level = helper.level
        val top = pos.above()
        helper.runAfterDelay(2) {
            // a controller set without its top (like the ones of older versions) gets it on its first tick
            val state = level.getBlockState(top)
            helper.assertTrue(state.`is`(ModBlocks.CONTROLLER.get()) && state.getValue(HALF) == DoubleBlockHalf.UPPER, "the controller grows its top, above is $state")
            helper.assertTrue(level.getBlockEntity(top) == null, "the top holds no block entity")
            helper.assertTrue(Block.getDrops(state, level, top, null).isEmpty(), "the top drops nothing")

            // breaking the top breaks the bottom, which drops the controller with its graph
            val player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL)
            val topState = level.getBlockState(top)
            ModBlocks.CONTROLLER.get().playerWillDestroy(level, top, topState, player)
            level.removeBlock(top, false)
            helper.assertTrue(level.getBlockState(pos).isAir, "breaking the top breaks the bottom")
            val drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity::class.java, net.minecraft.world.phys.AABB(pos).inflate(2.0))
            val items = drops.map { it.item }.filter { it.`is`(ModItems.CONTROLLER.get()) }
            helper.assertTrue(items.size == 1 && items[0].count == 1, "one controller drops, got $items")
            helper.assertTrue(items[0].get(DataComponents.BLOCK_ENTITY_DATA)?.contains("graph") == true, "the drop carries the graph")
            drops.forEach { it.discard() }

            // breaking the bottom takes the top along, without a drop of its own
            GraphFixture.create(helper)
            level.setBlock(top, level.getBlockState(pos).setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL)
            level.destroyBlock(pos, true)
            helper.assertTrue(level.getBlockState(top).isAir, "the top goes with the bottom")
            val after = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity::class.java, net.minecraft.world.phys.AABB(pos).inflate(2.0))
            helper.assertTrue(after.sumOf { it.item.count } == 1, "breaking the bottom drops one controller, got ${after.map { it.item }}")
            after.forEach { it.discard() }

            // placed from the item it stands with its top; with no room above it is not placed
            fun place(at: net.minecraft.core.BlockPos): net.minecraft.world.InteractionResult {
                val stack = ItemStack(ModItems.CONTROLLER.get())
                player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack)
                // a click on the air of [at] itself: air is replaced, the controller goes right there
                val hit = net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(at), net.minecraft.core.Direction.UP, at, false)
                return (stack.item as net.minecraft.world.item.BlockItem).place(
                    net.minecraft.world.item.context.BlockPlaceContext(level, player, net.minecraft.world.InteractionHand.MAIN_HAND, stack, hit))
            }
            // where the controller stood
            level.setBlock(top, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL)
            val refused = place(pos)
            helper.assertTrue(!refused.consumesAction() && !level.getBlockState(pos).`is`(ModBlocks.CONTROLLER.get()), "no room above: not placed, $refused, at it ${level.getBlockState(pos)}, above ${level.getBlockState(top)}")
            level.setBlock(top, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL)
            val placed = place(pos)
            helper.assertTrue(placed.consumesAction(), "the controller is placed where there is room: $placed")
            val placedTop = level.getBlockState(top)
            helper.assertTrue(placedTop.`is`(ModBlocks.CONTROLLER.get()) && placedTop.getValue(HALF) == DoubleBlockHalf.UPPER, "placed with its top, above is $placedTop")
            helper.succeed()
        }
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun functionParametersAreCopied(helper: GameTestHelper) {
        val fixture = GraphFixture.create(helper)
        val function = fixture.node(FunctionNode()).apply { NameIn.value = "f" }
        val param = VarPin("amount", Type.INT, 0)
        function.addParameter(param)
        fixture.graph.addPin(param)
        val call = fixture.node(CallNode()).apply { NameIn.value = "f" }
        val arg = VarPin("amount", Type.INT, 42)
        call.addParameter(arg)
        fixture.graph.addPin(arg)
        val tick = fixture.node(TickNode()).apply { Rate.value = 1 }
        fixture.link(tick.OnTick, call.EventIn)
        helper.succeedWhen {
            helper.assertTrue(function.getParameter("amount")?.value == 42, "calling must copy the argument into the function parameter")
        }
    }
}
