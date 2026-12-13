package org.cloudea.wirelesslogistics.integration.draconic

import net.minecraft.core.Direction
import org.cloudea.wirelesslogistics.client.editor.ExampleGraphs

/** The reactor regulator of the guide's Logic page, only built when Draconic Evolution is installed **/
internal object DraconicExamples {
    fun reactor(graph: ExampleGraphs.Builder) = with(graph) {
        val tick = tick(5)
        val core = block()
        val feed = block()
        // an injector takes energy only through its back, the side away from the core
        val injector = block(Direction.UP)
        nextColumn()
        val reactor = node(ReactorNode())
        val generated = math("mul", b = 5f)
        nextColumn()
        val fieldRate = math("mul", b = 10f)
        val inject = node(MoveOpNode())
        nextColumn()
        val error = math("sub", a = 8000f)
        val step = math("mul", b = 100f)
        nextColumn()
        val sum = math("add")
        val rate = math("max", b = 0f)
        nextColumn()
        val extract = node(MoveOpNode())
        val stabilizer = block()
        val energyCore = block()
        nextColumn()
        val compare = compare("lt", 20)
        val shutdown = node(ReactorControlNode())

        link(tick.OnTick, reactor.DoAction)
        link(core.Link, reactor.Reactor)
        link(reactor.PassEvent, fieldRate.DoAction)
        link(reactor.FieldDrain, fieldRate.A)
        link(fieldRate.PassEvent, inject.DoAction)
        link(fieldRate.Result, inject.Rate)
        link(feed.Link, inject.From)
        link(injector.Link, inject.To)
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
        link(stabilizer.Link, extract.From)
        link(energyCore.Link, extract.To)
        link(extract.PassEvent, compare.DoAction)
        link(reactor.Field, compare.A)
        link(compare.WhenTrue, shutdown.DoAction)
        link(core.Link, shutdown.Reactor)
    }
}
