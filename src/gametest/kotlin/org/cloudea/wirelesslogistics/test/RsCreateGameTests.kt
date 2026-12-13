package org.cloudea.wirelesslogistics.test

import com.refinedmods.refinedstorage.api.core.Action
import com.refinedmods.refinedstorage.common.support.resource.ItemResource
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.neoforged.neoforge.gametest.GameTestHolder
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate
import org.cloudea.wirelesslogistics.graph.node.items.ExtractNode
import org.cloudea.wirelesslogistics.graph.node.items.InsertNode
import org.cloudea.wirelesslogistics.graph.node.utilities.TickNode
import org.cloudea.wirelesslogistics.graph.node.world.TimeWeatherNode
import org.cloudea.wirelesslogistics.integration.create.CreateCompat
import org.cloudea.wirelesslogistics.integration.create.KineticsNode
import org.cloudea.wirelesslogistics.integration.create.SetSpeedNode
import org.cloudea.wirelesslogistics.integration.refinedstorage.RsCompat
import org.cloudea.wirelesslogistics.integration.refinedstorage.RsCountNode
import org.cloudea.wirelesslogistics.integration.refinedstorage.RsExtractNode
import org.cloudea.wirelesslogistics.integration.refinedstorage.RsInsertNode
import org.cloudea.wirelesslogistics.integration.refinedstorage.RsNetwork
import org.cloudea.wirelesslogistics.test.GraphFixture.Companion.SOURCE
import org.cloudea.wirelesslogistics.test.GraphFixture.Companion.TARGET

/** Refined Storage and Create integrations (skipped without those mods) and the Time & Weather node **/
@GameTestHolder("wirelesslogistics")
@PrefixGameTestTemplate(false)
object RsCreateGameTests {
    private val STORAGE = BlockPos(1, 1, 3)
    private val RS_CONTROLLER = BlockPos(0, 1, 3)
    private val MOTOR = BlockPos(1, 1, 3)

    private fun block(mod: String, id: String) = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(mod, id))

    /** A tiny Refined Storage network: a creative controller next to a 1k storage block **/
    private fun GameTestHelper.rsNetwork() {
        setBlock(RS_CONTROLLER, block("refinedstorage", "creative_controller"))
        setBlock(STORAGE, block("refinedstorage", "1k_storage_block"))
    }

    /** Items go chest -> RS network -> chest, through RS Insert and RS Extract **/
    @JvmStatic
    @GameTest(template = "empty", timeoutTicks = 200)
    fun itemsTravelThroughAnRsNetwork(helper: GameTestHelper) {
        if (!RsCompat.isLoaded) return helper.succeed()
        helper.rsNetwork()
        helper.chest(SOURCE, ItemStack(Items.DIAMOND, 10))
        helper.chest(TARGET)
        helper.runAfterDelay(20) {
            with(GraphFixture.create(helper)) {
                val tick = node(TickNode()).apply { Rate.value = 2 }
                val extract = node(ExtractNode()).apply { ItemsPerTick.value = 64 }
                val rsInsert = node(RsInsertNode())
                val rsExtract = node(RsExtractNode()).apply { Item.value = "minecraft:diamond" }
                val insert = node(InsertNode()).apply { ItemsPerTick.value = 64 }
                val storage = block(STORAGE)
                link(tick.OnTick, extract.DoAction)
                link(block(SOURCE).Link, extract.InputBlock)
                link(extract.Inventory, rsInsert.Buffer)
                link(extract.PassEvent, rsInsert.DoAction)
                link(storage.Link, rsInsert.Network)
                link(rsInsert.PassEvent, rsExtract.DoAction)
                link(storage.Link, rsExtract.Network)
                link(rsExtract.Output, insert.Inventory)
                link(rsExtract.PassEvent, insert.DoAction)
                link(block(TARGET).Link, insert.OutputBlock)
            }
        }
        helper.succeedWhen {
            helper.assertTrue(helper.count(TARGET, Items.DIAMOND) == 10, "target should get the 10 diamonds, has ${helper.count(TARGET)}")
            helper.assertTrue(helper.count(SOURCE) == 0, "source should be empty")
        }
    }

    @JvmStatic
    @GameTest(template = "empty", timeoutTicks = 200)
    fun rsCountReadsTheNetwork(helper: GameTestHelper) {
        if (!RsCompat.isLoaded) return helper.succeed()
        helper.rsNetwork()
        lateinit var count: RsCountNode
        helper.runAfterDelay(20) {
            val fixture = GraphFixture.create(helper)
            val link = fixture.block(STORAGE).Link
            val network = RsNetwork.network(link) ?: return@runAfterDelay helper.fail("no active RS network at the storage block")
            val stored = RsNetwork.storage(network).insert(ItemResource(Items.IRON_INGOT), 37, Action.EXECUTE, RsNetwork.actor)
            helper.assertTrue(stored == 37L, "the storage should take 37 ingots, took $stored")
            val tick = fixture.node(TickNode()).apply { Rate.value = 1 }
            count = fixture.node(RsCountNode()).apply { Item.value = "#c:ingots" }
            fixture.link(tick.OnTick, count.DoAction)
            fixture.link(link, count.Network)
        }
        helper.runAfterDelay(30) {
            helper.assertTrue(count.Value.value == 37, "RS Count by tag should read 37, reads ${count.Value.value}")
            helper.succeed()
        }
    }

    /** Extract from a basin takes what it made, the ingredients stay for the mixer **/
    @JvmStatic
    @GameTest(template = "empty")
    fun createBasinGivesOnlyItsResults(helper: GameTestHelper) {
        if (!CreateCompat.isLoaded) return helper.succeed()
        helper.setBlock(SOURCE, block("create", "basin"))
        val basin = helper.getBlockEntity<com.simibubi.create.content.processing.basin.BasinBlockEntity>(SOURCE)
        basin.inputInventory.setStackInSlot(0, ItemStack(Items.WHEAT, 8))
        basin.outputInventory.setStackInSlot(0, ItemStack(Items.BREAD, 5))
        helper.chest(TARGET)
        with(GraphFixture.create(helper)) {
            val tick = node(TickNode()).apply { Rate.value = 1 }
            val source = block(SOURCE)
            val target = block(TARGET)
            val extract = node(ExtractNode()).apply { ItemsPerTick.value = 64 }
            val insert = node(InsertNode()).apply { ItemsPerTick.value = 64 }
            link(tick.OnTick, extract.DoAction)
            link(source.Link, extract.InputBlock)
            link(extract.Inventory, insert.Inventory)
            link(extract.PassEvent, insert.DoAction)
            link(target.Link, insert.OutputBlock)
        }
        helper.runAtTickTime(20) {
            helper.assertTrue(helper.count(TARGET, Items.BREAD) == 5, "the bread is taken: ${helper.count(TARGET, Items.BREAD)}")
            helper.assertTrue(helper.count(TARGET, Items.WHEAT) == 0, "the wheat stays in the basin: ${helper.count(TARGET, Items.WHEAT)}")
            helper.succeed()
        }
    }

    /** Set Speed turns a creative motor to 64 RPM, Kinetics reads the speed and the capacity of its network **/
    @JvmStatic
    @GameTest(template = "empty", timeoutTicks = 100)
    fun createSpeedIsSetAndRead(helper: GameTestHelper) {
        if (!CreateCompat.isLoaded) return helper.succeed()
        helper.setBlock(MOTOR, block("create", "creative_motor"))
        var kinetics: KineticsNode? = null
        helper.runAfterDelay(5) {
            with(GraphFixture.create(helper)) {
                val tick = node(TickNode()).apply { Rate.value = 2 }
                val set = node(SetSpeedNode()).apply { Speed.value = 64 }
                kinetics = node(KineticsNode())
                val motor = block(MOTOR)
                link(tick.OnTick, set.DoAction)
                link(motor.Link, set.Block)
                link(set.PassEvent, kinetics.DoAction)
                link(motor.Link, kinetics.Block)
            }
        }
        helper.succeedWhen {
            val kinetics = kinetics ?: return@succeedWhen helper.fail("the graph is not built yet")
            helper.assertTrue(kinetics.Speed.value == 64f, "Kinetics should read 64 RPM, reads ${kinetics.Speed.value}")
            helper.assertTrue((kinetics.Capacity.value as Float) > 0f, "the motor gives its network capacity, reads ${kinetics.Capacity.value}")
            helper.assertTrue(kinetics.Overstressed.value == false, "nothing loads the motor")
        }
    }

    /** Time & Weather reads the dimension of the controller **/
    @JvmStatic
    @GameTest(template = "empty", timeoutTicks = 60)
    fun timeAndWeatherAreRead(helper: GameTestHelper) {
        lateinit var node: TimeWeatherNode
        with(GraphFixture.create(helper)) {
            val tick = node(TickNode()).apply { Rate.value = 1 }
            node = node(TimeWeatherNode())
            link(tick.OnTick, node.DoAction)
        }
        helper.runAfterDelay(5) {
            val level = helper.level
            val time = Math.floorMod(level.dayTime, 24_000L).toInt()
            val read = node.Time.value as Int
            // the node read it a tick or two ago, and time may stand still (doDaylightCycle)
            helper.assertTrue(Math.floorMod(time - read, 24_000) <= 2, "time should be about $time, reads $read")
            helper.assertTrue(node.Day.value == TimeWeatherNode.isDay(read), "is day should follow the time")
            helper.assertTrue(node.DayNumber.value == Math.floorDiv(level.dayTime, 24_000L).toInt(), "day number")
            helper.assertTrue(node.Rain.value == level.isRaining, "rain")
            helper.assertTrue(node.Thunder.value == level.isThundering, "thunder")
            helper.assertTrue(node.Moon.value == level.moonPhase, "moon phase")
            helper.assertTrue(TimeWeatherNode.isDay(6000) && !TimeWeatherNode.isDay(18000), "noon is day, midnight is night")
            helper.succeed()
        }
    }
}
