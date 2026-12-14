package org.cloudea.wirelesslogistics.test

import mekanism.api.MekanismAPI
import mekanism.api.RelativeSide
import mekanism.api.chemical.ChemicalStack
import mekanism.common.lib.transmitter.TransmissionType
import mekanism.common.tile.component.config.DataType
import mekanism.common.tile.prefab.TileEntityConfigurableMachine
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.ResourceLocation
import net.neoforged.neoforge.gametest.GameTestHolder
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate
import org.cloudea.wirelesslogistics.graph.node.utilities.TickNode
import org.cloudea.wirelesslogistics.integration.mekanism.ChemicalCapability
import org.cloudea.wirelesslogistics.integration.mekanism.ExtractChemicalNode
import org.cloudea.wirelesslogistics.integration.mekanism.InsertChemicalNode
import org.cloudea.wirelesslogistics.integration.mekanism.MekanismCompat
import org.cloudea.wirelesslogistics.test.GraphFixture.Companion.SOURCE
import org.cloudea.wirelesslogistics.test.GraphFixture.Companion.TARGET

/** Chemical transport between two Mekanism chemical tanks, like XNet Gases **/
@GameTestHolder("wirelesslogistics")
@PrefixGameTestTemplate(false)
object MekanismGameTests {
    @JvmStatic
    @GameTest(template = "empty")
    fun chemicalNodesMoveHydrogen(helper: GameTestHelper) {
        if (!MekanismCompat.isLoaded) return helper.succeed()
        val tank = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("mekanism", "basic_chemical_tank"))
        helper.setBlock(SOURCE, tank)
        helper.setBlock(TARGET, tank)
        // a tank placed by a test starts without a side configuration: set it like a player would, the source
        // outputs on its front (north) and the target takes input on every side
        helper.configureSides(SOURCE, DataType.OUTPUT)
        helper.configureSides(TARGET, DataType.INPUT)
        val hydrogen = MekanismAPI.CHEMICAL_REGISTRY.get(ResourceLocation.fromNamespaceAndPath("mekanism", "hydrogen"))
        // filled through its top, an input side
        val source = helper.level.getCapability(ChemicalCapability.BLOCK, helper.absolutePos(SOURCE), Direction.UP)
            ?: return helper.fail("the Mekanism tank has no chemical handler")
        source.insertChemical(ChemicalStack(hydrogen, 4000), mekanism.api.Action.EXECUTE)
        helper.assertTrue(source.getChemicalInTank(0).amount == 4000L, "source filled, has ${source.getChemicalInTank(0)}")
        lateinit var buffer: org.cloudea.wirelesslogistics.integration.mekanism.ChemicalPin

        with(GraphFixture.create(helper)) {
            val tick = node(TickNode()).apply { Rate.value = 2 }
            val extract = node(ExtractChemicalNode())
            val insert = node(InsertChemicalNode())
            buffer = insert.Tank
            link(tick.OnTick, extract.DoAction)
            link(block(SOURCE).apply { Face.value = Direction.NORTH }.Link, extract.InputBlock)
            link(extract.Output, insert.Tank)
            link(extract.PassEvent, insert.DoAction)
            link(block(TARGET).apply { Face.value = Direction.UP }.Link, insert.OutputBlock)
        }
        helper.succeedWhen {
            val stored = helper.level.getCapability(ChemicalCapability.BLOCK, helper.absolutePos(TARGET), null)?.getChemicalInTank(0)
            helper.assertTrue(
                stored != null && stored.amount == 4000L && stored.`is`(hydrogen),
                "target should hold 4000 mB hydrogen, has $stored (source ${source.getChemicalInTank(0)}, buffer ${buffer.getChemicalInTank(0)})"
            )
        }
    }

    /** A blacklist of hydrogen on Extract Chemical: the hydrogen stays in its tank **/
    @JvmStatic
    @GameTest(template = "empty")
    fun chemicalFilterKeepsHydrogen(helper: GameTestHelper) {
        if (!MekanismCompat.isLoaded) return helper.succeed()
        val tank = block("basic_chemical_tank")
        helper.setBlock(SOURCE, tank)
        helper.setBlock(TARGET, tank)
        helper.configureSides(SOURCE, DataType.OUTPUT)
        helper.configureSides(TARGET, DataType.INPUT)
        val hydrogen = MekanismAPI.CHEMICAL_REGISTRY.get(ResourceLocation.fromNamespaceAndPath("mekanism", "hydrogen"))
        val source = helper.level.getCapability(ChemicalCapability.BLOCK, helper.absolutePos(SOURCE), Direction.UP)
            ?: return helper.fail("the Mekanism tank has no chemical handler")
        source.insertChemical(ChemicalStack(hydrogen, 4000), mekanism.api.Action.EXECUTE)
        with(GraphFixture.create(helper)) {
            val tick = node(TickNode()).apply { Rate.value = 2 }
            val extract = node(ExtractChemicalNode())
            val insert = node(InsertChemicalNode())
            val filter = node(org.cloudea.wirelesslogistics.graph.node.items.FilterNode()).apply {
                NameRegex.value = "mekanism:hydrogen"
                Match.value = org.cloudea.wirelesslogistics.graph.node.items.FilterNode.MATCH_MODES.indexOf(org.cloudea.wirelesslogistics.graph.node.items.FilterNode.ID)
                Mode.value = org.cloudea.wirelesslogistics.graph.node.items.FilterNode.LIST_MODES.indexOf(org.cloudea.wirelesslogistics.graph.node.items.FilterNode.BLACKLIST)
            }
            link(tick.OnTick, extract.DoAction)
            link(block(SOURCE).apply { Face.value = Direction.NORTH }.Link, extract.InputBlock)
            link(extract.Output, insert.Tank)
            link(extract.Filter, filter.FilterIn)
            link(extract.PassEvent, insert.DoAction)
            link(block(TARGET).apply { Face.value = Direction.UP }.Link, insert.OutputBlock)
        }
        helper.runAtTickTime(40) {
            helper.assertTrue(source.getChemicalInTank(0).amount == 4000L, "the blacklisted hydrogen stays, ${source.getChemicalInTank(0)}")
            helper.succeed()
        }
    }

    private fun block(path: String) = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("mekanism", path))

    /** Energy from one Mekanism energy cube to another, through Extract Power and Insert Power (FE) **/
    @JvmStatic
    @GameTest(template = "empty")
    fun energyFlowsBetweenMekanismCubes(helper: GameTestHelper) {
        if (!MekanismCompat.isLoaded) return helper.succeed()
        helper.setBlock(SOURCE, block("basic_energy_cube"))
        helper.setBlock(TARGET, block("basic_energy_cube"))
        helper.configureSides(SOURCE, DataType.OUTPUT, TransmissionType.ENERGY)
        helper.configureSides(TARGET, DataType.INPUT, TransmissionType.ENERGY)
        val source = helper.level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK, helper.absolutePos(SOURCE), Direction.UP)
            ?: return helper.fail("the energy cube has no FE storage")
        val filled = source.receiveEnergy(20_000, false)
        helper.assertTrue(filled > 0, "the source cube takes energy")
        with(GraphFixture.create(helper)) {
            val tick = node(TickNode()).apply { Rate.value = 5 }
            val extract = node(org.cloudea.wirelesslogistics.graph.node.power.ExtractPowerNode()).apply { EnergyPerTick.value = 5_000 }
            val insert = node(org.cloudea.wirelesslogistics.graph.node.power.InsertPowerNode()).apply { EnergyPerTick.value = 5_000 }
            link(tick.OnTick, extract.DoAction)
            link(block(SOURCE).apply { Face.value = Direction.NORTH }.Link, extract.Input)
            link(extract.Output, insert.Input)
            link(extract.PassEvent, insert.DoAction)
            link(block(TARGET).apply { Face.value = Direction.UP }.Link, insert.OutputBlock)
        }
        helper.succeedWhen {
            val target = helper.level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK, helper.absolutePos(TARGET), null)
            val stored = target?.energyStored ?: 0
            helper.assertTrue(stored >= 5_000, "the target cube should get energy, has $stored FE (source ${source.energyStored})")
        }
    }

    /** Items into a Mekanism bin and back out of it into a chest **/
    @JvmStatic
    @GameTest(template = "empty")
    fun itemsGoThroughAMekanismBin(helper: GameTestHelper) {
        if (!MekanismCompat.isLoaded) return helper.succeed()
        val bin = BlockPos(2, 1, 4)
        helper.chest(SOURCE, net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64))
        helper.setBlock(bin, block("basic_bin"))
        helper.chest(TARGET)
        with(GraphFixture.create(helper)) {
            val tick = node(TickNode()).apply { Rate.value = 5 }
            fun hop(from: BlockPos, to: BlockPos) {
                val extract = node(org.cloudea.wirelesslogistics.graph.node.items.ExtractNode()).apply { ItemsPerTick.value = 16 }
                val insert = node(org.cloudea.wirelesslogistics.graph.node.items.InsertNode()).apply { ItemsPerTick.value = 16 }
                link(tick.OnTick, extract.DoAction)
                link(block(from).Link, extract.InputBlock)
                link(extract.Inventory, insert.Inventory)
                link(extract.PassEvent, insert.DoAction)
                link(block(to).Link, insert.OutputBlock)
            }
            hop(SOURCE, bin)
            hop(bin, TARGET)
        }
        helper.succeedWhen {
            helper.assertTrue(helper.count(TARGET) == 64, "all 64 should pass the bin into the chest, chest has ${helper.count(TARGET)}")
        }
    }

    /** Water from a vanilla-capability source into a Mekanism fluid tank **/
    @JvmStatic
    @GameTest(template = "empty")
    fun fluidsGoIntoAMekanismTank(helper: GameTestHelper) {
        if (!MekanismCompat.isLoaded) return helper.succeed()
        helper.setBlock(SOURCE, block("basic_fluid_tank"))
        helper.setBlock(TARGET, block("basic_fluid_tank"))
        val water = net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 8_000)
        val source = helper.level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.FluidHandler.BLOCK, helper.absolutePos(SOURCE), Direction.UP)
            ?: return helper.fail("the Mekanism tank has no fluid handler")
        val filled = source.fill(water, net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE)
        helper.assertTrue(filled == 8_000, "the source tank takes 8000 mB, took $filled")
        with(GraphFixture.create(helper)) {
            val tick = node(TickNode()).apply { Rate.value = 5 }
            val extract = node(org.cloudea.wirelesslogistics.graph.node.fluids.ExtractFluidNode()).apply { Rate.value = 4_000 }
            val insert = node(org.cloudea.wirelesslogistics.graph.node.fluids.InsertFluidNode()).apply { Rate.value = 4_000 }
            link(tick.OnTick, extract.DoAction)
            link(block(SOURCE).apply { Face.value = Direction.DOWN }.Link, extract.InputBlock)
            link(extract.Output, insert.Tank)
            link(extract.PassEvent, insert.DoAction)
            link(block(TARGET).apply { Face.value = Direction.UP }.Link, insert.OutputBlock)
        }
        helper.succeedWhen {
            val target = helper.level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.FluidHandler.BLOCK, helper.absolutePos(TARGET), null)
            val stored = target?.getFluidInTank(0)
            helper.assertTrue(stored != null && stored.amount == 8_000 && stored.fluid == net.minecraft.world.level.material.Fluids.WATER,
                "the target tank should hold 8000 mB water, has ${stored?.amount}")
        }
    }

    private fun GameTestHelper.configureSides(pos: BlockPos, type: DataType, transmission: TransmissionType = TransmissionType.CHEMICAL) {
        val machine = level.getBlockEntity(absolutePos(pos)) as TileEntityConfigurableMachine
        val config = machine.configComponent.getConfig(transmission) ?: return
        for (side in RelativeSide.entries) {
            config.setDataType(if (type == DataType.OUTPUT && side != RelativeSide.FRONT) DataType.INPUT else type, side)
        }
        machine.invalidateCapabilitiesFull()
    }
}
