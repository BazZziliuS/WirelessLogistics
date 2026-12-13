package org.cloudea.wirelesslogistics.test

import com.brandon3055.draconicevolution.blocks.reactor.tileentity.TileReactorComponent
import com.brandon3055.draconicevolution.blocks.reactor.tileentity.TileReactorCore
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.level.block.Blocks
import net.neoforged.neoforge.gametest.GameTestHolder
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate
import org.cloudea.wirelesslogistics.graph.node.logic.CompareNode
import org.cloudea.wirelesslogistics.graph.node.logic.MathNode
import org.cloudea.wirelesslogistics.graph.node.utilities.TickNode
import org.cloudea.wirelesslogistics.integration.draconic.DraconicCompat
import org.cloudea.wirelesslogistics.integration.draconic.MoveOpNode
import org.cloudea.wirelesslogistics.integration.draconic.ReactorControlNode
import org.cloudea.wirelesslogistics.integration.draconic.ReactorNode
import org.slf4j.LoggerFactory

/**
 * A real Draconic reactor, run by nothing but a graph: charged and started through Reactor Control, then held by
 * the regulator of the guide (Math nodes): the field fed with what it drains, the output raised step by step
 * towards 8000 °C, a shutdown when the field gets low. At the end the graph shuts the reactor down.
 */
@GameTestHolder("wirelesslogistics")
@PrefixGameTestTemplate(false)
object ReactorGameTests {
    private val log = LoggerFactory.getLogger("wirelesslogistics-reactor")

    private val CORE = BlockPos(6, 6, 6)
    private val INJECTOR = CORE.above(5)
    private val STABILIZERS = listOf(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST)
    private val FEED = BlockPos(0, 1, 12)
    private val SINK = BlockPos(12, 1, 0)
    private val CONTROLLER = BlockPos(1, 1, 1)

    private const val TICK_RATE = 5
    private const val TARGET_TEMPERATURE = 8000f
    private const val RUN_TICKS = 3000
    private val STEP = (System.getProperty("wl.reactor.step") ?: "100").toFloat()

    private fun block(path: String) = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("draconicevolution", path))

    @JvmStatic
    @GameTest(template = "reactor", batch = "reactor", timeoutTicks = 9000)
    fun graphRunsADraconicReactor(helper: GameTestHelper) {
        if (!DraconicCompat.isLoaded) return helper.succeed()
        // the reactor: core, four stabilizers around the vertical axis and an injector on top, all facing the core
        helper.setBlock(CORE, block("reactor_core"))
        for (side in STABILIZERS) {
            val pos = CORE.relative(side, 5)
            helper.setBlock(pos, block("reactor_stabilizer"))
            helper.getBlockEntity<TileReactorComponent>(pos).facing.set(side.opposite)
        }
        helper.setBlock(INJECTOR, block("reactor_injector"))
        helper.getBlockEntity<TileReactorComponent>(INJECTOR).facing.set(Direction.DOWN)
        val core = helper.getBlockEntity<TileReactorCore>(CORE)
        core.attemptInitialization()
        helper.assertTrue(core.structureValid.get(), "the reactor structure is valid (${core.structureError.get()})")
        // one block of awakened draconium
        core.reactableFuel.set(1296.0)
        // creative capacitors: one feeds the injector, the other takes what the reactor makes
        helper.setBlock(FEED, block("creative_op_capacitor"))
        helper.setBlock(SINK, block("creative_op_capacitor"))

        val fixture = GraphFixture.create(helper, CONTROLLER)
        // start up: charge, pump energy in through the injector, activate once the reactor allows it
        val startTick = fixture.node(TickNode()).apply { Rate.value = TICK_RATE }
        val charge = fixture.node(ReactorControlNode()).apply { Action.value = ReactorControlNode.ACTIONS.indexOf(ReactorControlNode.CHARGE) }
        val pump = fixture.node(MoveOpNode()).apply { Rate.value = 1e9f }
        val activate = fixture.node(ReactorControlNode()).apply { Action.value = ReactorControlNode.ACTIONS.indexOf(ReactorControlNode.ACTIVATE) }
        val coreLink = fixture.block(CORE)
        // an injector only takes energy through its back, the side away from the core
        val injectorLink = fixture.block(INJECTOR).apply { Face.value = Direction.UP }
        fixture.link(startTick.OnTick, charge.DoAction)
        fixture.link(coreLink.Link, charge.Reactor)
        fixture.link(charge.PassEvent, pump.DoAction)
        fixture.link(fixture.block(FEED).Link, pump.From)
        fixture.link(injectorLink.Link, pump.To)
        fixture.link(pump.PassEvent, activate.DoAction)
        fixture.link(coreLink.Link, activate.Reactor)
        val startup = listOf(startTick, charge, pump, activate)

        lateinit var safety: CompareNode
        lateinit var output: MathNode
        var runningSince = -1L
        var minField = 100
        var maxTemperature = 0.0
        var peakGeneration = 0.0
        var stopAt = -1L

        var time = 0L
        helper.onEachTick {
            time++
            val state = core.reactorState.get()
            // never let a broken regulator blow the test server up
            if (state == TileReactorCore.ReactorState.BEYOND_HOPE) {
                helper.setBlock(CORE, Blocks.AIR)
                helper.fail("the reactor went critical (temperature ${core.temperature.get()}, field ${core.shieldCharge.get()} of ${core.maxShieldCharge.get()})")
            }
            if (runningSince < 0 && state == TileReactorCore.ReactorState.RUNNING) {
                runningSince = time
                log.info("reactor running after $time ticks: temperature %.0f, field %.0f%%".format(core.temperature.get(), percent(core.shieldCharge.get(), core.maxShieldCharge.get())))
                startup.forEach { fixture.graph.removeNode(it.id) }
                val parts = regulator(fixture, coreLink.Link, injectorLink.Link, fixture.block(FEED).Link)
                safety = parts.first
                output = parts.second
                return@onEachTick
            }
            if (runningSince < 0) {
                helper.assertTrue(time < 2000L, "the reactor should start within 2000 ticks, is $state at %.0f °C".format(core.temperature.get()))
                return@onEachTick
            }
            val running = time - runningSince
            if (stopAt < 0) {
                val field = percent(core.shieldCharge.get(), core.maxShieldCharge.get()).toInt()
                minField = minOf(minField, field)
                maxTemperature = maxOf(maxTemperature, core.temperature.get())
                peakGeneration = maxOf(peakGeneration, core.generationRate.get())
                if (running % 100 == 0L) log.info("reactor %5d t: %s, %.0f °C, field %d%%, saturation %.0f%%, generation %.0f OP/t, output rate %.0f OP/event".format(
                    running, state, core.temperature.get(), field, percent(core.saturation.get().toDouble(), core.maxSaturation.get().toDouble()),
                    core.generationRate.get(), output.Result.value as Float))
                helper.assertTrue(field >= 30, "the field must stay above 30 %, is $field %")
                helper.assertTrue(core.temperature.get() < 9000.0, "the temperature must stay below 9000 °C, is %.0f".format(core.temperature.get()))
                if (running >= RUN_TICKS.toLong()) {
                    helper.assertTrue(maxTemperature > 6000.0, "the output ramp heats the reactor up (max %.0f °C)".format(maxTemperature))
                    helper.assertTrue(peakGeneration > 0.0, "the reactor generates energy")
                    // the graph's own safety shuts it down: make its condition true
                    safety.B.value = 101
                    stopAt = time
                }
            } else if (state == TileReactorCore.ReactorState.STOPPING || state == TileReactorCore.ReactorState.COOLING) {
                log.info("reactor stopped by the graph: min field $minField %%, max %.0f °C, peak generation %.0f OP/t".format(maxTemperature, peakGeneration))
                helper.succeed()
            } else {
                helper.assertTrue(time - stopAt < 200L, "Reactor Control should shut the reactor down, it is $state")
            }
        }
    }

    /**
     * The regulator of the guide. Returns the safety Compare and the Math node holding the output rate.
     *
     * Per event (every [TICK_RATE] ticks):
     * - field: inject drain × ticks ÷ (1 - 0.5), keeps the containment field at 50 %
     * - output: rate = max(generation × ticks + (8000 - temperature) × step, 0), moved from a stabilizer to the
     *   sink: a little more than the reactor makes while it is cooler than the target, less when hotter. As the
     *   fuel converts the reactor generates more, and the output follows.
     * - safety: field < 20 % → shut down
     */
    private fun regulator(
        fixture: GraphFixture,
        reactorLink: org.cloudea.wirelesslogistics.graph.pin.LinkedPin,
        injector: org.cloudea.wirelesslogistics.graph.pin.LinkedPin,
        feed: org.cloudea.wirelesslogistics.graph.pin.LinkedPin,
    ): Pair<CompareNode, MathNode> = with(fixture) {
        fun op(name: String) = MathNode.OPERATORS.indexOf(name)
        val tick = node(TickNode()).apply { Rate.value = TICK_RATE }
        val reactor = node(ReactorNode())
        link(tick.OnTick, reactor.DoAction)
        link(reactorLink, reactor.Reactor)

        // the field
        val fieldRate = node(MathNode()).apply { Operator.value = op("mul"); B.value = TICK_RATE / 0.5f }
        val inject = node(MoveOpNode())
        link(reactor.PassEvent, fieldRate.DoAction)
        link(reactor.FieldDrain, fieldRate.A)
        link(fieldRate.PassEvent, inject.DoAction)
        link(fieldRate.Result, inject.Rate)
        link(feed, inject.From)
        link(injector, inject.To)

        // the output: what the reactor generates, plus a share of how far it is below the target temperature
        val generated = node(MathNode()).apply { Operator.value = op("mul"); B.value = TICK_RATE.toFloat() }
        val error = node(MathNode()).apply { Operator.value = op("sub"); A.value = TARGET_TEMPERATURE }
        val step = node(MathNode()).apply { Operator.value = op("mul"); B.value = STEP }
        val sum = node(MathNode()).apply { Operator.value = op("add") }
        val rate = node(MathNode()).apply { Operator.value = op("max"); B.value = 0f }
        val extract = node(MoveOpNode())
        link(inject.PassEvent, generated.DoAction)
        link(reactor.Generation, generated.A)
        link(generated.PassEvent, error.DoAction)
        link(reactor.Temperature, error.B)
        link(error.PassEvent, step.DoAction)
        link(error.Result, step.A)
        link(step.PassEvent, sum.DoAction)
        link(generated.Result, sum.A)
        link(step.Result, sum.B)
        link(sum.PassEvent, rate.DoAction)
        link(sum.Result, rate.A)
        link(rate.PassEvent, extract.DoAction)
        link(rate.Result, extract.Rate)
        link(block(CORE.north(5)).Link, extract.From)
        link(block(SINK).Link, extract.To)

        // the safety
        val compare = node(CompareNode()).apply { Operator.value = CompareNode.OPERATORS.indexOf("lt"); B.value = 20 }
        val shutdown = node(ReactorControlNode()).apply { Action.value = ReactorControlNode.ACTIONS.indexOf(ReactorControlNode.SHUTDOWN) }
        link(extract.PassEvent, compare.DoAction)
        link(reactor.Field, compare.A)
        link(compare.WhenTrue, shutdown.DoAction)
        link(reactorLink, shutdown.Reactor)
        compare to rate
    }

    private fun percent(value: Double, max: Double) = if (max <= 0.0) 0.0 else value * 100.0 / max
}
