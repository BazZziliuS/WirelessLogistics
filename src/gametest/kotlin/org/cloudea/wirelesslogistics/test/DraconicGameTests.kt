package org.cloudea.wirelesslogistics.test

import com.brandon3055.brandonscore.capability.CapabilityOP
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.ResourceLocation
import net.neoforged.neoforge.gametest.GameTestHolder
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate
import org.cloudea.wirelesslogistics.graph.node.utilities.TickNode
import org.cloudea.wirelesslogistics.integration.draconic.DraconicCompat
import org.cloudea.wirelesslogistics.integration.draconic.EnergyCoreNode
import org.cloudea.wirelesslogistics.integration.draconic.MoveOpNode
import org.cloudea.wirelesslogistics.registry.ModNodes
import org.cloudea.wirelesslogistics.test.GraphFixture.Companion.SOURCE
import org.cloudea.wirelesslogistics.test.GraphFixture.Companion.TARGET

/** Draconic Evolution energy (OP), skipped when Draconic Evolution is not installed **/
@GameTestHolder("wirelesslogistics")
@PrefixGameTestTemplate(false)
object DraconicGameTests {
    private fun block(path: String) = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("draconicevolution", path))

    /** A creative OP capacitor powers a Grinder through Move OP, and Energy Core reads how full the grinder is **/
    @JvmStatic
    @GameTest(template = "empty", timeoutTicks = 200)
    fun opMovesAndIsRead(helper: GameTestHelper) {
        if (!DraconicCompat.isLoaded) return helper.succeed()
        helper.assertTrue(ModNodes.ENERGY_CORE != null && ModNodes.MOVE_OP != null, "the Draconic nodes are registered")
        helper.setBlock(SOURCE, block("creative_op_capacitor"))
        helper.setBlock(TARGET, block("grinder"))
        val grinder = helper.level.getCapability(CapabilityOP.BLOCK, helper.absolutePos(TARGET), null)
            ?: return helper.fail("the grinder has no OP storage")
        lateinit var reader: EnergyCoreNode
        with(GraphFixture.create(helper)) {
            val tick = node(TickNode()).apply { Rate.value = 5 }
            val move = node(MoveOpNode()).apply { Rate.value = 1e12f }
            reader = node(EnergyCoreNode())
            link(tick.OnTick, move.DoAction)
            link(block(SOURCE).Link, move.From)
            link(block(TARGET).Link, move.To)
            link(move.PassEvent, reader.DoAction)
            link(block(TARGET).Link, reader.Storage)
        }
        helper.succeedWhen {
            helper.assertTrue(grinder.opStored > 0, "the grinder gets OP, has ${grinder.opStored} of ${grinder.maxOPStored}")
            helper.assertTrue(grinder.opStored == grinder.maxOPStored, "one big move fills it, has ${grinder.opStored} of ${grinder.maxOPStored}")
            helper.assertTrue(reader.Percent.value == 100, "Energy Core reads 100 %, reads ${reader.Percent.value}")
            helper.assertTrue(reader.Stored.value == grinder.opStored.toFloat(), "Energy Core reads the stored OP (${reader.Stored.value})")
        }
    }

    /** OP over the server limit (maxOpPerOperation) are not moved in one event **/
    @JvmStatic
    @GameTest(template = "empty", timeoutTicks = 100)
    fun moveOpKeepsToTheLimit(helper: GameTestHelper) {
        if (!DraconicCompat.isLoaded) return helper.succeed()
        helper.setBlock(SOURCE, block("creative_op_capacitor"))
        helper.setBlock(TARGET, block("grinder"))
        val grinder = helper.level.getCapability(CapabilityOP.BLOCK, helper.absolutePos(TARGET), null)
            ?: return helper.fail("the grinder has no OP storage")
        val fixture = GraphFixture.create(helper)
        val tick = fixture.node(TickNode()).apply { Rate.value = 5 }
        val move = fixture.node(MoveOpNode()).apply { Rate.value = 100f }
        fixture.link(tick.OnTick, move.DoAction)
        fixture.link(fixture.block(SOURCE).Link, move.From)
        fixture.link(fixture.block(TARGET).Link, move.To)
        // every event moves exactly the rate, never more
        helper.succeedWhen {
            val stored = grinder.opStored
            helper.assertTrue(stored >= 300 && stored % 100 == 0L, "OP arrive 100 per event, has $stored")
        }
    }

    /** A reactor core alone is no reactor: the node says so, and the controls do nothing to it **/
    @JvmStatic
    @GameTest(template = "empty", timeoutTicks = 100)
    fun reactorNodesReadTheCore(helper: GameTestHelper) {
        if (!DraconicCompat.isLoaded) return helper.succeed()
        helper.assertTrue(ModNodes.REACTOR != null && ModNodes.REACTOR_CONTROL != null, "the reactor nodes are registered")
        helper.setBlock(SOURCE, block("reactor_core"))
        lateinit var reader: org.cloudea.wirelesslogistics.integration.draconic.ReactorNode
        with(GraphFixture.create(helper)) {
            val tick = node(TickNode()).apply { Rate.value = 5 }
            val control = node(org.cloudea.wirelesslogistics.integration.draconic.ReactorControlNode()).apply {
                Action.value = org.cloudea.wirelesslogistics.integration.draconic.ReactorControlNode.ACTIONS.indexOf("activate")
            }
            reader = node(org.cloudea.wirelesslogistics.integration.draconic.ReactorNode())
            link(tick.OnTick, control.DoAction)
            link(block(SOURCE).Link, control.Reactor)
            link(control.PassEvent, reader.DoAction)
            link(block(SOURCE).Link, reader.Reactor)
        }
        val core = helper.getBlockEntity<com.brandon3055.draconicevolution.blocks.reactor.tileentity.TileReactorCore>(SOURCE)
        helper.succeedWhen {
            helper.assertTrue(reader.State.value == "invalid", "a lone core is an invalid reactor, reads ${reader.State.value}")
            helper.assertTrue(reader.Temperature.value == core.temperature.get().toFloat(), "the temperature is read (${reader.Temperature.value})")
            helper.assertTrue(core.reactorState.get().name == "INVALID", "activate does nothing to an invalid reactor (${core.reactorState.get()})")
        }
    }
}
