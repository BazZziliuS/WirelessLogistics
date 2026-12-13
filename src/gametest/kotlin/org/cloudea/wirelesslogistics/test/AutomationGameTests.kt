package org.cloudea.wirelesslogistics.test

import appeng.api.stacks.AEItemKey
import mekanism.api.RelativeSide
import mekanism.common.lib.transmitter.TransmissionType
import mekanism.common.tile.component.config.DataType
import mekanism.common.tile.prefab.TileEntityConfigurableMachine
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.neoforged.neoforge.capabilities.Capabilities
import net.neoforged.neoforge.gametest.GameTestHolder
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate
import org.cloudea.wirelesslogistics.graph.node.items.ExtractNode
import org.cloudea.wirelesslogistics.graph.node.items.InsertNode
import org.cloudea.wirelesslogistics.graph.node.power.ExtractPowerNode
import org.cloudea.wirelesslogistics.graph.node.power.InsertPowerNode
import org.cloudea.wirelesslogistics.graph.node.utilities.TickNode
import org.cloudea.wirelesslogistics.integration.ae2.AE2Compat
import org.cloudea.wirelesslogistics.integration.ae2.MeCountNode
import org.cloudea.wirelesslogistics.integration.ae2.MeInsertNode
import org.cloudea.wirelesslogistics.integration.ae2.MeNetwork
import org.cloudea.wirelesslogistics.integration.mekanism.MekanismCompat

/**
 * Whole automation setups built from several mods, the way a player would wire them: one controller drives
 * everything, nothing but the graph moves items and energy.
 */
@GameTestHolder("wirelesslogistics")
@PrefixGameTestTemplate(false)
object AutomationGameTests {
    private val ORE_CHEST = BlockPos(0, 1, 0)
    private val CHAMBER = BlockPos(2, 1, 0)
    private val POWER = BlockPos(4, 1, 0)
    private val DRIVE = BlockPos(1, 1, 4)
    private val CELL = BlockPos(0, 1, 4)

    private fun block(namespace: String, path: String) =
        BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(namespace, path))

    private fun item(namespace: String, path: String) =
        BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(namespace, path))

    /**
     * Ore processing: iron ore from a chest goes into a Mekanism Enrichment Chamber, a Mekanism energy cube powers
     * the chamber, the iron dust it makes goes into an AE2 network, and an ME Count node watches the stock.
     */
    @JvmStatic
    @GameTest(template = "empty", timeoutTicks = 1400)
    fun oreProcessingIntoAnMeNetwork(helper: GameTestHelper) {
        if (!AE2Compat.isLoaded || !MekanismCompat.isLoaded) return helper.succeed()
        // AE2: a creative energy cell and a drive with a 1k cell
        helper.setBlock(CELL, block("ae2", "creative_energy_cell"))
        helper.setBlock(DRIVE, block("ae2", "drive"))
        helper.level.getCapability(Capabilities.ItemHandler.BLOCK, helper.absolutePos(DRIVE), null)!!
            .insertItem(0, ItemStack(item("ae2", "item_storage_cell_1k")), false)
        // Mekanism: the chamber takes ore on top and gives dust at the bottom, takes energy on every side
        helper.setBlock(CHAMBER, block("mekanism", "enrichment_chamber"))
        helper.sides(CHAMBER, TransmissionType.ITEM) { side ->
            when (side) {
                RelativeSide.TOP -> DataType.INPUT
                RelativeSide.BOTTOM -> DataType.OUTPUT
                else -> DataType.NONE
            }
        }
        helper.sides(CHAMBER, TransmissionType.ENERGY) { DataType.INPUT }
        helper.setBlock(POWER, block("mekanism", "basic_energy_cube"))
        helper.sides(POWER, TransmissionType.ENERGY) { if (it == RelativeSide.FRONT) DataType.OUTPUT else DataType.INPUT }
        val cube = helper.level.getCapability(Capabilities.EnergyStorage.BLOCK, helper.absolutePos(POWER), Direction.UP)
            ?: return helper.fail("the energy cube has no FE storage")
        helper.assertTrue(cube.receiveEnergy(200_000, false) > 0, "the cube takes energy")
        helper.chest(ORE_CHEST, ItemStack(Items.IRON_ORE, 2))

        val dust = item("mekanism", "dust_iron")
        lateinit var stock: MeCountNode
        // the ME network boots during its first ticks
        helper.runAfterDelay(20) {
            with(GraphFixture.create(helper, BlockPos(2, 1, 2))) {
                val tick = node(TickNode()).apply { Rate.value = 5 }
                // ore into the chamber
                val takeOre = node(ExtractNode()).apply { ItemsPerTick.value = 64 }
                val feedOre = node(InsertNode()).apply { ItemsPerTick.value = 64 }
                link(tick.OnTick, takeOre.DoAction)
                link(block(ORE_CHEST).Link, takeOre.InputBlock)
                link(takeOre.Inventory, feedOre.Inventory)
                link(takeOre.PassEvent, feedOre.DoAction)
                link(block(CHAMBER).apply { Face.value = Direction.UP }.Link, feedOre.OutputBlock)
                // energy into the chamber
                val takePower = node(ExtractPowerNode()).apply { EnergyPerTick.value = 10_000 }
                val feedPower = node(InsertPowerNode()).apply { EnergyPerTick.value = 10_000 }
                link(feedOre.PassEvent, takePower.DoAction)
                link(block(POWER).apply { Face.value = Direction.NORTH }.Link, takePower.Input)
                link(takePower.Output, feedPower.Input)
                link(takePower.PassEvent, feedPower.DoAction)
                link(block(CHAMBER).apply { Face.value = Direction.NORTH }.Link, feedPower.OutputBlock)
                // dust out of the chamber into the ME network
                val takeDust = node(ExtractNode()).apply { ItemsPerTick.value = 64 }
                val storeDust = node(MeInsertNode())
                val drive = block(DRIVE)
                link(feedPower.PassEvent, takeDust.DoAction)
                link(block(CHAMBER).apply { Face.value = Direction.DOWN }.Link, takeDust.InputBlock)
                link(takeDust.Inventory, storeDust.Buffer)
                link(takeDust.PassEvent, storeDust.DoAction)
                link(drive.Link, storeDust.Network)
                // and the stock of dust, read from the network
                stock = node(MeCountNode()).apply { Item.value = "mekanism:dust_iron" }
                link(storeDust.PassEvent, stock.DoAction)
                link(drive.Link, stock.Network)
            }
        }
        helper.succeedWhen {
            val grid = MeNetwork.grid(GraphFixture(helper, helper.getBlockEntity(BlockPos(2, 1, 2))).graph.nodes
                .filterIsInstance<org.cloudea.wirelesslogistics.graph.node.world.BlockNode>()
                .first { it.Position.value == helper.absolutePos(DRIVE) }.Link)
            val stored = grid?.storageService?.cachedInventory?.get(AEItemKey.of(dust)) ?: 0L
            helper.assertTrue(helper.count(ORE_CHEST) == 0, "the ore left the chest (${helper.count(ORE_CHEST)} left)")
            helper.assertTrue(stored >= 4, "the ME network should hold the iron dust of 2 ore, holds $stored")
            helper.assertTrue(stock.Value.value == stored.toInt(), "ME Count reads the stock (${stock.Value.value} of $stored)")
        }
    }

    /** Sets the side configuration of a Mekanism machine like a player would with the configurator **/
    private fun GameTestHelper.sides(pos: BlockPos, type: TransmissionType, dataType: (RelativeSide) -> DataType) {
        val machine = level.getBlockEntity(absolutePos(pos)) as TileEntityConfigurableMachine
        val config = machine.configComponent.getConfig(type) ?: throw IllegalStateException("${machine.javaClass.simpleName} has no $type config")
        for (side in RelativeSide.entries) config.setDataType(dataType(side), side)
        machine.invalidateCapabilitiesFull()
    }
}
