package org.cloudea.wirelesslogistics.test

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.alchemy.PotionContents
import net.minecraft.world.item.alchemy.Potions
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.ComposterBlock
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity
import net.minecraft.world.level.block.entity.FurnaceBlockEntity
import net.neoforged.neoforge.gametest.GameTestHolder
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate
import org.cloudea.wirelesslogistics.graph.node.items.ExtractNode
import org.cloudea.wirelesslogistics.graph.node.items.InsertNode
import org.cloudea.wirelesslogistics.graph.node.utilities.TickNode
import org.cloudea.wirelesslogistics.test.GraphFixture.Companion.SOURCE
import org.cloudea.wirelesslogistics.test.GraphFixture.Companion.TARGET

/**
 * Vanilla blocks whose sides give different slots (see VanillaSlots): whatever side a Block Link points at, items
 * are taken from the output and put into the slot they belong in.
 */
@GameTestHolder("wirelesslogistics")
@PrefixGameTestTemplate(false)
object VanillaSlotsGameTests {
    private const val TEMPLATE = "empty"

    /** Tick -> Extract(SOURCE) -> Insert(TARGET), 64 items an event, both links through [face] **/
    private fun GraphFixture.move(face: Direction) {
        val tick = node(TickNode()).apply { Rate.value = 1 }
        val source = block(SOURCE).apply { Face.value = face }
        val target = block(TARGET).apply { Face.value = face }
        val extract = node(ExtractNode()).apply { ItemsPerTick.value = 64 }
        val insert = node(InsertNode()).apply { ItemsPerTick.value = 64 }
        link(tick.OnTick, extract.DoAction)
        link(source.Link, extract.InputBlock)
        link(extract.Inventory, insert.Inventory)
        link(extract.PassEvent, insert.DoAction)
        link(target.Link, insert.OutputBlock)
    }

    /** Through a side (the fuel slot): ore goes into the input, coal into the fuel, dirt is refused **/
    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun furnaceGetsInputAndFuelThroughOneSide(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.RAW_IRON, 8), ItemStack(Items.COAL, 8), ItemStack(Items.DIRT, 8))
        helper.setBlock(TARGET, Blocks.FURNACE)
        val furnace = helper.getBlockEntity<FurnaceBlockEntity>(TARGET)
        GraphFixture.create(helper).move(Direction.NORTH)
        helper.runAtTickTime(20) {
            val input = furnace.getItem(0)
            val fuel = furnace.getItem(1)
            helper.assertTrue(input.`is`(Items.RAW_IRON) && input.count == 8, "the ore is in the input: $input")
            // one coal is already burning
            helper.assertTrue(fuel.`is`(Items.COAL) && fuel.count >= 7, "the coal is in the fuel slot: $fuel")
            helper.assertTrue(helper.count(SOURCE, Items.DIRT) == 8, "the dirt stays in the chest: ${helper.count(SOURCE, Items.DIRT)}")
            helper.succeed()
        }
    }

    /** Through the top (the input): coal still goes into the fuel slot, it cannot be smelted **/
    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun furnaceGetsFuelThroughTheTop(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.COAL, 8))
        helper.setBlock(TARGET, Blocks.FURNACE)
        val furnace = helper.getBlockEntity<FurnaceBlockEntity>(TARGET)
        GraphFixture.create(helper).move(Direction.UP)
        helper.runAtTickTime(20) {
            helper.assertTrue(furnace.getItem(0).isEmpty, "nothing in the input: ${furnace.getItem(0)}")
            helper.assertTrue(furnace.getItem(1).`is`(Items.COAL) && furnace.getItem(1).count == 8, "the coal is in the fuel slot: ${furnace.getItem(1)}")
            helper.succeed()
        }
    }

    /** Taken through a side, a furnace gives its result, not its fuel or input **/
    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun furnaceGivesItsResultThroughASide(helper: GameTestHelper) {
        helper.setBlock(SOURCE, Blocks.FURNACE)
        val furnace = helper.getBlockEntity<FurnaceBlockEntity>(SOURCE)
        // no fuel that burns: nothing smelts during the test
        furnace.setItem(0, ItemStack(Items.RAW_IRON, 10))
        furnace.setItem(1, ItemStack(Items.BUCKET))
        furnace.setItem(2, ItemStack(Items.IRON_INGOT, 7))
        helper.chest(TARGET)
        GraphFixture.create(helper).move(Direction.EAST)
        helper.runAtTickTime(20) {
            helper.assertTrue(helper.count(TARGET, Items.IRON_INGOT) == 7, "the ingots are taken: ${helper.count(TARGET, Items.IRON_INGOT)}")
            helper.assertTrue(helper.count(TARGET, Items.RAW_IRON) == 0, "the input stays: ${furnace.getItem(0)}")
            // an empty bucket in the fuel slot is given out too, like vanilla gives it to a hopper below
            helper.assertTrue(helper.count(TARGET, Items.BUCKET) == 1, "the empty bucket is taken: ${furnace.getItem(1)}")
            helper.assertTrue(furnace.getItem(0).count == 10, "the input stays: ${furnace.getItem(0)}")
            helper.succeed()
        }
    }

    /** Through a side: bottles into the bottle slots, nether wart into the ingredient, blaze powder into the fuel **/
    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun brewingStandIsFilledThroughOneSide(helper: GameTestHelper) {
        val water = PotionContents.createItemStack(Items.POTION, Potions.WATER)
        helper.chest(SOURCE, water.copy(), water.copy(), water.copy(), ItemStack(Items.NETHER_WART, 4), ItemStack(Items.BLAZE_POWDER, 2))
        helper.setBlock(TARGET, Blocks.BREWING_STAND)
        val stand = helper.getBlockEntity<BrewingStandBlockEntity>(TARGET)
        GraphFixture.create(helper).move(Direction.NORTH)
        helper.runAtTickTime(20) {
            for (slot in 0..2) helper.assertTrue(stand.getItem(slot).`is`(Items.POTION), "a bottle in slot $slot: ${stand.getItem(slot)}")
            helper.assertTrue(stand.getItem(3).`is`(Items.NETHER_WART), "the wart is the ingredient: ${stand.getItem(3)}")
            // one blaze powder is already used as fuel
            helper.assertTrue(stand.getItem(4).`is`(Items.BLAZE_POWDER), "the blaze powder is the fuel: ${stand.getItem(4)}")
            helper.assertTrue(helper.count(SOURCE) == 0, "the chest is empty: ${helper.count(SOURCE)}")
            helper.succeed()
        }
    }

    /** A bottle that is still brewing stays, a finished one is taken **/
    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun brewingStandGivesOnlyFinishedBottles(helper: GameTestHelper) {
        helper.setBlock(SOURCE, Blocks.BREWING_STAND)
        val stand = helper.getBlockEntity<BrewingStandBlockEntity>(SOURCE)
        // no fuel: nothing brews during the test
        stand.setItem(0, PotionContents.createItemStack(Items.POTION, Potions.WATER))
        stand.setItem(1, PotionContents.createItemStack(Items.POTION, Potions.AWKWARD))
        stand.setItem(3, ItemStack(Items.NETHER_WART))
        helper.chest(TARGET)
        GraphFixture.create(helper).move(Direction.NORTH)
        helper.runAtTickTime(20) {
            helper.assertTrue(stand.getItem(0).`is`(Items.POTION), "the water bottle waits for the wart: ${stand.getItem(0)}")
            helper.assertTrue(stand.getItem(1).isEmpty, "the awkward potion is taken: ${stand.getItem(1)}")
            helper.assertTrue(stand.getItem(3).`is`(Items.NETHER_WART), "the ingredient stays: ${stand.getItem(3)}")
            helper.assertTrue(helper.count(TARGET, Items.POTION) == 1, "one potion in the chest: ${helper.count(TARGET)}")
            helper.succeed()
        }
    }

    /** A composter linked through a side is filled and gives its bone meal **/
    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun composterIsFilledAndEmptiedThroughASide(helper: GameTestHelper) {
        helper.setBlock(SOURCE, Blocks.COMPOSTER.defaultBlockState().setValue(ComposterBlock.LEVEL, ComposterBlock.READY))
        helper.chest(TARGET)
        GraphFixture.create(helper).move(Direction.NORTH)
        helper.runAtTickTime(20) {
            helper.assertTrue(helper.count(TARGET, Items.BONE_MEAL) == 1, "the bone meal is taken: ${helper.count(TARGET)}")
            helper.succeed()
        }
    }

    @JvmStatic
    @GameTest(template = TEMPLATE)
    fun composterIsFilledThroughASide(helper: GameTestHelper) {
        helper.chest(SOURCE, ItemStack(Items.WHEAT_SEEDS, 64))
        helper.setBlock(TARGET, Blocks.COMPOSTER)
        GraphFixture.create(helper).move(Direction.NORTH)
        helper.runAtTickTime(20) {
            helper.assertTrue(helper.count(SOURCE, Items.WHEAT_SEEDS) < 64, "seeds went into the composter: ${helper.count(SOURCE)}")
            helper.succeed()
        }
    }
}
