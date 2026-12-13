package org.cloudea.wirelesslogistics.integration.draconic

import com.brandon3055.draconicevolution.blocks.reactor.tileentity.TileReactorComponent
import com.brandon3055.draconicevolution.blocks.reactor.tileentity.TileReactorCore
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.LinkedPin
import org.cloudea.wirelesslogistics.graph.pin.StorePin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.util.warn

/**
 * Draconic reactors. The reactor has no capability for its state, so these nodes read its block entity: the
 * core itself or any of its stabilizers and injectors. Those are Draconic Evolution's own classes, not its API:
 * should a future version change them, the nodes stop doing anything instead of breaking the graph.
 */
internal object Reactors {
    private var broken = false

    fun cores(pin: StorePin): List<TileReactorCore> {
        if (broken) return emptyList()
        return try {
            pin.links<LinkedPin>().mapNotNull { link ->
                when (val tile = link.blockEntity()) {
                    is TileReactorCore -> tile
                    is TileReactorComponent -> tile.tryGetCore()
                    else -> null
                }
            }.distinct()
        } catch (e: LinkageError) {
            broken = true
            warn { "This Draconic Evolution version is not supported by the reactor nodes: $e" }
            emptyList()
        }
    }

    fun percent(value: Double, max: Double): Int = if (max <= 0.0) 0 else (value * 100.0 / max).toInt().coerceIn(0, 100)
}

/** Everything a reactor shows in its GUI, as values for Compare nodes: keep it safe, or shut it down in time **/
class ReactorNode : Node("Reactor") {
    val DoAction by input(EventPin("event in", ::onEvent))
    val Reactor by input(StorePin("block in", 0))
    val PassEvent by output(EventPin("event out", TickEvent::class))
    val State by output(VarPin("state out", Type.STRING, "invalid"))
    val Temperature by output(VarPin("temperature out", Type.FLOAT, 0f))
    val Field by output(VarPin("field out", Type.INT, 0))
    val Saturation by output(VarPin("saturation out", Type.INT, 0))
    val Fuel by output(VarPin("fuel out", Type.INT, 0))
    val Generation by output(VarPin("generation out", Type.FLOAT, 0f))
    val FieldDrain by output(VarPin("drain out", Type.FLOAT, 0f))

    private fun onEvent(event: TickEvent) {
        val core = Reactors.cores(Reactor).firstOrNull()
        if (core == null) {
            State.value = "invalid"
            Temperature.value = 0f
            Field.value = 0
            Saturation.value = 0
            Fuel.value = 0
            Generation.value = 0f
            FieldDrain.value = 0f
        } else {
            State.value = core.reactorState.get().name.lowercase()
            Temperature.value = core.temperature.get().toFloat()
            Field.value = Reactors.percent(core.shieldCharge.get(), core.maxShieldCharge.get())
            Saturation.value = Reactors.percent(core.saturation.get().toDouble(), core.maxSaturation.get().toDouble())
            // the fuel left: what is not converted to chaos yet
            val fuel = core.reactableFuel.get()
            Fuel.value = Reactors.percent(fuel, fuel + core.convertedFuel.get())
            Generation.value = core.generationRate.get().toFloat()
            FieldDrain.value = core.fieldDrain.get().toFloat()
        }
        event.sender = PassEvent
        PassEvent.callEvent(event)
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("doAction", DoAction.serializeNBT(registries))
        put("reactor", Reactor.serializeNBT(registries))
        put("pass", PassEvent.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        DoAction.deserializeNBT(registries, getCompound("doAction"))
        Reactor.deserializeNBT(registries, getCompound("reactor"))
        PassEvent.deserializeNBT(registries, getCompound("pass"))
    }
}

/**
 * Presses the buttons of a reactor's GUI: charge, activate, shut down. Only what the reactor allows right now
 * happens (it cannot be activated before it is charged, a cold reactor cannot be stopped).
 */
class ReactorControlNode : Node("Reactor Control") {
    val DoAction by input(EventPin("event in", ::onEvent))
    val Reactor by input(StorePin("block in", 0))
    val Action by input(VarPin("action in", Type.INT, 0, ACTIONS))
    val PassEvent by output(EventPin("event out", TickEvent::class))

    private fun onEvent(event: TickEvent) {
        for (core in Reactors.cores(Reactor)) {
            when (Action.choice) {
                CHARGE -> if (core.canCharge()) core.chargeReactor()
                ACTIVATE -> if (core.canActivate()) core.activateReactor()
                SHUTDOWN -> if (core.canStop()) core.shutdownReactor()
            }
        }
        event.sender = PassEvent
        PassEvent.callEvent(event)
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("doAction", DoAction.serializeNBT(registries))
        put("reactor", Reactor.serializeNBT(registries))
        put("action", Action.serializeNBT(registries))
        put("pass", PassEvent.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        DoAction.deserializeNBT(registries, getCompound("doAction"))
        Reactor.deserializeNBT(registries, getCompound("reactor"))
        Action.deserializeNBT(registries, getCompound("action"))
        PassEvent.deserializeNBT(registries, getCompound("pass"))
    }

    companion object {
        const val SHUTDOWN = "shutdown"
        const val CHARGE = "charge"
        const val ACTIVATE = "activate"
        /** Shut down first: the safe choice for a node fresh from the palette **/
        val ACTIONS = listOf(SHUTDOWN, CHARGE, ACTIVATE)
    }
}
