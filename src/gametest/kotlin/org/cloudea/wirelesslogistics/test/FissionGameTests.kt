package org.cloudea.wirelesslogistics.test

import mekanism.generators.common.content.fission.FissionReactorMultiblockData
import mekanism.generators.common.tile.fission.TileEntityFissionReactorCasing
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.ResourceLocation
import net.neoforged.neoforge.gametest.GameTestHolder
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.utilities.TickNode
import org.cloudea.wirelesslogistics.integration.mekanism.FissionControlNode
import org.cloudea.wirelesslogistics.integration.mekanism.FissionReactorNode
import org.cloudea.wirelesslogistics.integration.mekanism.MekanismGeneratorsCompat

/**
 * A real Mekanism fission reactor (the smallest one: 3 x 4 x 3, one fuel assembly under a control rod), read by
 * Fission Reactor and run by Fission Control through a port of its wall.
 */
@GameTestHolder("wirelesslogistics")
@PrefixGameTestTemplate(false)
object FissionGameTests {
    private val CORNER = BlockPos(4, 1, 4)
    private val PORT = CORNER.offset(1, 1, 0)
    private val CONTROLLER = BlockPos(1, 1, 1)

    private fun block(path: String) = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("mekanismgenerators", path))

    private fun GameTestHelper.buildReactor() {
        val casing = block("fission_reactor_casing")
        for (x in 0..2) for (y in 0..3) for (z in 0..2) {
            val pos = CORNER.offset(x, y, z)
            val inside = x == 1 && z == 1 && y in 1..2
            setBlock(pos, if (inside) (if (y == 1) block("fission_fuel_assembly") else block("control_rod_assembly")) else casing)
        }
        setBlock(PORT, block("fission_reactor_port"))
    }

    @JvmStatic
    @GameTest(template = "reactor", batch = "fission", timeoutTicks = 400)
    fun fissionNodesReadAndControlTheReactor(helper: GameTestHelper) {
        if (!MekanismGeneratorsCompat.isLoaded) return helper.succeed()
        helper.buildReactor()
        val fixture = GraphFixture.create(helper, CONTROLLER)
        val tick = fixture.node(TickNode())
        val reactorNode = fixture.node(FissionReactorNode())
        val control = fixture.node(FissionControlNode())
        val port = fixture.block(PORT)
        fixture.link(port.Link, reactorNode.Reactor)
        fixture.link(port.Link, control.Reactor)
        fixture.link(tick.OnTick, reactorNode.DoAction)
        fixture.link(reactorNode.PassEvent, control.DoAction)
        val event = TickEvent()

        fun fire(action: String, rate: Float = 1f) {
            control.Action.value = FissionControlNode.ACTIONS.indexOf(action)
            control.Rate.value = rate
            event.owner = fixture.tile
            event.sender = tick.OnTick
            tick.OnTick.callEvent(event)
        }

        fun reactor(): FissionReactorMultiblockData? =
            helper.getBlockEntity<TileEntityFissionReactorCasing>(PORT).multiblock.takeIf { it.isFormed }

        helper.succeedWhen {
            val reactor = reactor()
            helper.assertTrue(reactor != null, "the fission reactor is formed")
            reactor!!
            // SCRAM first: the reading comes before the control in the chain, so it shows the state before it
            fire(FissionControlNode.SCRAM)
            fire(FissionControlNode.SCRAM)
            helper.assertTrue(reactorNode.State.value == "inactive", "a stopped reactor reads inactive (${reactorNode.State.value})")
            helper.assertTrue((reactorNode.MaxBurnRate.value as Int) > 0, "the reactor can burn something (${reactorNode.MaxBurnRate.value})")
            helper.assertTrue(reactorNode.Damage.value == 0, "a new reactor is not damaged (${reactorNode.Damage.value})")
            helper.assertTrue((reactorNode.Temperature.value as Float) > 0f, "it has a temperature (${reactorNode.Temperature.value})")

            fire(FissionControlNode.ACTIVATE)
            helper.assertTrue(reactor.isActive, "Fission Control activates the reactor")
            fire(FissionControlNode.ACTIVATE)
            helper.assertTrue(reactorNode.State.value == "active", "and the reading follows (${reactorNode.State.value})")

            fire(FissionControlNode.SET_RATE, 0.5f)
            helper.assertTrue(reactor.rateLimit == 0.5, "the burn rate is set (${reactor.rateLimit})")
            fire(FissionControlNode.SET_RATE, 1e9f)
            helper.assertTrue(reactor.rateLimit == reactor.maxBurnRate.toDouble(), "the burn rate stays within the maximum (${reactor.rateLimit} of ${reactor.maxBurnRate})")
            fire(FissionControlNode.SET_RATE, 0.5f)
            helper.assertTrue(reactorNode.RateLimit.value == reactor.maxBurnRate.toFloat(), "the limit is read (${reactorNode.RateLimit.value})")

            fire(FissionControlNode.SCRAM)
            helper.assertTrue(!reactor.isActive, "SCRAM stops the reactor")
        }
    }

    /** Without a reactor behind the link the reading is "invalid" and nothing breaks **/
    @JvmStatic
    @GameTest(template = "empty")
    fun fissionNodesWithoutAReactor(helper: GameTestHelper) {
        if (!MekanismGeneratorsCompat.isLoaded) return helper.succeed()
        val fixture = GraphFixture.create(helper)
        val tick = fixture.node(TickNode())
        val reactorNode = fixture.node(FissionReactorNode())
        val control = fixture.node(FissionControlNode()).apply { Action.value = FissionControlNode.ACTIONS.indexOf(FissionControlNode.ACTIVATE) }
        // a lone casing is not a formed reactor
        helper.setBlock(GraphFixture.SOURCE, block("fission_reactor_casing"))
        fixture.link(fixture.block(GraphFixture.SOURCE).Link, reactorNode.Reactor)
        fixture.link(fixture.block(GraphFixture.SOURCE).Link, control.Reactor)
        fixture.link(tick.OnTick, reactorNode.DoAction)
        fixture.link(reactorNode.PassEvent, control.DoAction)
        reactorNode.State.value = "something"
        val event = TickEvent().apply { owner = fixture.tile; sender = tick.OnTick }
        tick.OnTick.callEvent(event)
        helper.assertTrue(reactorNode.State.value == "invalid", "no reactor reads invalid (${reactorNode.State.value})")
        helper.succeed()
    }
}
