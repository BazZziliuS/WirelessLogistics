package org.cloudea.wirelesslogistics.test

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.neoforged.neoforge.gametest.GameTestHolder
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate
import org.cloudea.wirelesslogistics.block.entity.ControllerTicker
import org.cloudea.wirelesslogistics.graph.BlockLinks
import org.cloudea.wirelesslogistics.graph.node.items.ExtractNode
import org.cloudea.wirelesslogistics.graph.node.items.FilterNode
import org.cloudea.wirelesslogistics.graph.node.items.InsertNode
import org.cloudea.wirelesslogistics.graph.node.logic.NotifyNode
import org.cloudea.wirelesslogistics.graph.node.utilities.TickNode
import org.cloudea.wirelesslogistics.graph.node.world.BlockNode
import org.cloudea.wirelesslogistics.network.packet.PickedBlock
import org.cloudea.wirelesslogistics.test.GraphFixture.Companion.SOURCE
import org.cloudea.wirelesslogistics.test.GraphFixture.Companion.TARGET

/** The editor's helpers on the server: switched off nodes, pause and step, notifications, blocks picked in the world **/
@GameTestHolder("wirelesslogistics")
@PrefixGameTestTemplate(false)
object QualityGameTests {
    /** Tick -> Extract (with a filter for diamonds) -> Insert, from SOURCE to TARGET **/
    private class Chain(val tick: TickNode, val extract: ExtractNode, val filter: FilterNode, val insert: InsertNode)

    private fun GraphFixture.chain(): Chain {
        val tick = node(TickNode()).apply { Rate.value = 5 }
        val extract = node(ExtractNode()).apply { ItemsPerTick.value = 64 }
        val filter = node(FilterNode()).apply {
            Match.value = FilterNode.MATCH_MODES.indexOf(FilterNode.ID)
            NameRegex.value = "minecraft:diamond"
        }
        val insert = node(InsertNode()).apply { ItemsPerTick.value = 64 }
        link(tick.OnTick, extract.DoAction)
        link(extract.Filter, filter.FilterIn)
        link(block(SOURCE).Link, extract.InputBlock)
        link(extract.Inventory, insert.Inventory)
        link(extract.PassEvent, insert.DoAction)
        link(block(TARGET).Link, insert.OutputBlock)
        return Chain(tick, extract, filter, insert)
    }

    @JvmStatic
    @GameTest(template = "empty", timeoutTicks = 200)
    fun aSwitchedOffFilterLetsEverythingThrough(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.COBBLESTONE, 8))
        helper.chest(TARGET)
        val chain = GraphFixture.create(helper).chain()
        // the filter only wants diamonds: nothing moves
        helper.runAfterDelay(40) {
            helper.assertTrue(helper.count(TARGET) == 0, "the filter keeps the cobblestone back")
            chain.filter.disabled = true
        }
        helper.runAfterDelay(41) {
            helper.succeedWhen { helper.assertTrue(helper.count(TARGET) == 8, "switched off, the filter lets it through (${helper.count(TARGET)})") }
        }
    }

    @JvmStatic
    @GameTest(template = "empty", timeoutTicks = 200)
    fun aSwitchedOffNodePassesTheEventOn(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.DIAMOND, 8))
        helper.chest(TARGET)
        val fixture = GraphFixture.create(helper)
        val chain = fixture.chain()
        // an Extract that is off moves nothing, but the Insert after it still gets its event
        chain.extract.disabled = true
        helper.runAfterDelay(40) {
            helper.assertTrue(helper.count(TARGET) == 0, "the switched off Extract takes nothing")
            helper.assertTrue(helper.count(SOURCE) == 8, "the source keeps everything")
            // a switched off Tick does not fire at all
            chain.extract.disabled = false
            chain.tick.disabled = true
        }
        helper.runAfterDelay(80) {
            helper.assertTrue(helper.count(TARGET) == 0, "a switched off Tick fires nothing")
            // switched off and saved: it stays off after a reload
            val registries = helper.level.registryAccess()
            val copy = org.cloudea.wirelesslogistics.graph.Graph(fixture.tile)
            copy.deserializeNBT(registries, fixture.graph.serializeNBT(registries))
            helper.assertTrue(copy.nodes.filterIsInstance<TickNode>().single().disabled, "switched off survives saving")
            chain.tick.disabled = false
        }
        helper.runAfterDelay(81) {
            helper.succeedWhen { helper.assertTrue(helper.count(TARGET) == 8, "on again, it moves (${helper.count(TARGET)})") }
        }
    }

    @JvmStatic
    @GameTest(template = "empty", timeoutTicks = 200)
    fun aPausedGraphOnlyMovesOnAStep(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.DIAMOND, 64), ItemStack(Items.DIAMOND, 64))
        helper.chest(TARGET)
        val fixture = GraphFixture.create(helper)
        val chain = fixture.chain()
        chain.extract.ItemsPerTick.value = 4
        chain.insert.ItemsPerTick.value = 4
        fixture.graph.paused = true
        helper.runAfterDelay(40) {
            helper.assertTrue(helper.count(TARGET) == 0, "paused, nothing moves (${helper.count(TARGET)})")
            val fired = ControllerTicker.step(fixture.tile)
            helper.assertTrue(fired == 1, "a step fires the one Tick ($fired)")
            helper.assertTrue(helper.count(TARGET) == 4, "one step moves one batch (${helper.count(TARGET)})")
        }
        helper.runAfterDelay(60) {
            helper.assertTrue(helper.count(TARGET) == 4, "and then it waits again (${helper.count(TARGET)})")
            fixture.graph.paused = false
        }
        helper.runAfterDelay(61) {
            helper.succeedWhen { helper.assertTrue(helper.count(TARGET) > 8, "running again it moves on (${helper.count(TARGET)})") }
        }
    }

    @JvmStatic
    @GameTest(template = "empty", timeoutTicks = 200)
    fun notifyTellsTheOwnerWhenItBecomesTrue(helper: GameTestHelper) {
        // an owner who is offline: a mock player would get packets of other mods it cannot take
        val fixture = GraphFixture.create(helper)
        fixture.tile.owner = com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "offline")
        val tick = fixture.node(TickNode()).apply { Rate.value = 5 }
        val notify = fixture.node(NotifyNode()).apply {
            Condition.value = false
            Text.value = "Chest full: {value} items"
            Value.value = 1728f
        }
        fixture.link(tick.OnTick, notify.DoAction)
        helper.assertTrue(notify.message() == "Chest full: 1728 items", "the value goes into the text: ${notify.message()}")
        helper.runAfterDelay(30) {
            helper.assertTrue(notify.sent == 0, "nothing while the condition is false (${notify.sent})")
            notify.Condition.value = true
        }
        helper.runAfterDelay(80) {
            // true for 50 ticks: once, when it became true
            helper.assertTrue(notify.sent == 1, "once when it became true (${notify.sent})")
            notify.When.value = NotifyNode.MOMENTS.indexOf(NotifyNode.EVERY_EVENT)
        }
        helper.runAfterDelay(130) {
            // every event, but at most once a second: 2 or 3 in 50 ticks
            helper.assertTrue(notify.sent in 3..4, "every event, at most once a second (${notify.sent})")
            helper.succeed()
        }
    }

    @JvmStatic
    @GameTest(template = "empty")
    fun blocksPickedInTheWorldBecomeBlockLinks(helper: GameTestHelper) {
        helper.chest(SOURCE)
        helper.chest(TARGET)
        val fixture = GraphFixture.create(helper)
        val source = helper.absolutePos(SOURCE)
        val target = helper.absolutePos(TARGET)
        fixture.node(BlockNode()).apply {
            Position.value = source
            Face.value = Direction.UP
        }
        val picked = listOf(
            PickedBlock(source, Direction.UP), // linked already
            PickedBlock(target, Direction.UP),
            PickedBlock(target, Direction.UP), // twice in the list
            PickedBlock(source, Direction.NORTH), // another side of a linked block
            PickedBlock(fixture.tile.blockPos, Direction.UP) // the controller itself
        )
        val (added, full) = BlockLinks.add(fixture.tile, picked)
        helper.assertTrue(added == 2 && !full, "two new Block Links ($added, full: $full)")
        val links = fixture.graph.nodes.filterIsInstance<BlockNode>().map { it.Position.value to it.Face.value }
        helper.assertTrue((target to Direction.UP) in links && (source to Direction.NORTH) in links, "for the target and the other side: $links")
        helper.assertTrue(links.size == 3, "three in all: $links")
        helper.succeed()
    }
}
