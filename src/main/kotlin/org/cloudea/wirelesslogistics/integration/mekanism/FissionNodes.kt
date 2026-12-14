package org.cloudea.wirelesslogistics.integration.mekanism

import mekanism.common.capabilities.merged.MergedTank
import mekanism.generators.common.content.fission.FissionReactorMultiblockData
import mekanism.generators.common.tile.fission.TileEntityFissionReactorCasing
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.neoforged.fml.ModList
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.LinkedPin
import org.cloudea.wirelesslogistics.graph.pin.StorePin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.util.warn

/** Optional Mekanism Generators support: the fission reactor. Only [isLoaded] may be touched without the mod **/
object MekanismGeneratorsCompat {
    const val MOD_ID = "mekanismgenerators"

    val isLoaded: Boolean by lazy { ModList.get()?.isLoaded(MOD_ID) ?: false }
}

/**
 * Fission reactors. Mekanism has no capability for a reactor's state, so these nodes read the multiblock of a
 * linked casing, port or logic adapter. Those are Mekanism's own classes, not its API: should a future version
 * change them, the nodes stop doing anything instead of breaking the graph.
 */
internal object FissionReactors {
    private var broken = false

    fun reactors(pin: StorePin): List<FissionReactorMultiblockData> {
        if (broken) return emptyList()
        return try {
            pin.links<LinkedPin>().mapNotNull { link ->
                (link.blockEntity() as? TileEntityFissionReactorCasing)?.multiblock?.takeIf { it.isFormed }
            }.distinct()
        } catch (e: LinkageError) {
            broken = true
            warn { "This Mekanism Generators version is not supported by the fission reactor nodes: $e" }
            emptyList()
        }
    }

    fun percent(stored: Long, capacity: Long): Int = if (capacity <= 0L) 0 else (stored * 100.0 / capacity).toInt().coerceIn(0, 100)

    /** The coolant tank holds water (a fluid) or sodium (a chemical) **/
    fun coolant(tank: MergedTank): Int = when (tank.currentType) {
        MergedTank.CurrentType.FLUID -> percent(tank.fluidTank.fluidAmount.toLong(), tank.fluidTank.capacity.toLong())
        MergedTank.CurrentType.CHEMICAL -> percent(tank.chemicalTank.stored, tank.chemicalTank.capacity)
        else -> 0
    }
}

/** What the reactor's GUI shows, as values for Compare nodes: keep it cool, or scram it in time **/
class FissionReactorNode : Node("Fission Reactor") {
    val DoAction by input(EventPin("event in", ::onEvent))
    val Reactor by input(StorePin("block in", 0))
    val PassEvent by output(EventPin("event out", TickEvent::class))
    val State by output(VarPin("state out", Type.STRING, "invalid"))
    val Temperature by output(VarPin("temperature out", Type.FLOAT, 0f))
    val Damage by output(VarPin("damage out", Type.INT, 0))
    val BurnRate by output(VarPin("burn out", Type.FLOAT, 0f))
    val RateLimit by output(VarPin("limit out", Type.FLOAT, 0f))
    val MaxBurnRate by output(VarPin("max out", Type.INT, 0))
    val Fuel by output(VarPin("fuel out", Type.INT, 0))
    val Coolant by output(VarPin("coolant out", Type.INT, 0))
    val Heated by output(VarPin("heated out", Type.INT, 0))
    val Waste by output(VarPin("waste out", Type.INT, 0))

    private fun onEvent(event: TickEvent) {
        val reactor = FissionReactors.reactors(Reactor).firstOrNull()
        if (reactor == null) {
            State.value = "invalid"
            Temperature.value = 0f
            Damage.value = 0
            BurnRate.value = 0f
            RateLimit.value = 0f
            MaxBurnRate.value = 0
            Fuel.value = 0
            Coolant.value = 0
            Heated.value = 0
            Waste.value = 0
        } else {
            State.value = when {
                reactor.isForceDisabled -> "disabled"
                reactor.isActive -> "active"
                else -> "inactive"
            }
            Temperature.value = reactor.heatCapacitor.temperature.toFloat()
            Damage.value = reactor.damagePercent.toInt()
            BurnRate.value = reactor.lastBurnRate.toFloat()
            RateLimit.value = reactor.rateLimit.toFloat()
            MaxBurnRate.value = reactor.maxBurnRate.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            Fuel.value = FissionReactors.percent(reactor.fuelTank.stored, reactor.fuelTank.capacity)
            Coolant.value = FissionReactors.coolant(reactor.coolantTank)
            Heated.value = FissionReactors.percent(reactor.heatedCoolantTank.stored, reactor.heatedCoolantTank.capacity)
            Waste.value = FissionReactors.percent(reactor.wasteTank.stored, reactor.wasteTank.capacity)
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
 * The buttons of the reactor's GUI: SCRAM, activate, and the burn rate. A reactor the meltdown protection has
 * disabled cannot be activated, the burn rate is kept between 0 and what the reactor can burn.
 */
class FissionControlNode : Node("Fission Control") {
    val DoAction by input(EventPin("event in", ::onEvent))
    val Reactor by input(StorePin("block in", 0))
    val Action by input(VarPin("action in", Type.INT, 0, ACTIONS))
    val Rate by input(VarPin("rate in", Type.FLOAT, 1f))
    val PassEvent by output(EventPin("event out", TickEvent::class))

    private fun onEvent(event: TickEvent) {
        for (reactor in FissionReactors.reactors(Reactor)) {
            when (Action.choice) {
                SCRAM -> reactor.setActive(false)
                ACTIVATE -> reactor.setActive(true)
                SET_RATE -> reactor.setRateLimit((Rate(1f) ?: 1f).toDouble())
            }
        }
        event.sender = PassEvent
        PassEvent.callEvent(event)
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("doAction", DoAction.serializeNBT(registries))
        put("reactor", Reactor.serializeNBT(registries))
        put("action", Action.serializeNBT(registries))
        put("rate", Rate.serializeNBT(registries))
        put("pass", PassEvent.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        DoAction.deserializeNBT(registries, getCompound("doAction"))
        Reactor.deserializeNBT(registries, getCompound("reactor"))
        Action.deserializeNBT(registries, getCompound("action"))
        Rate.deserializeNBT(registries, getCompound("rate"))
        PassEvent.deserializeNBT(registries, getCompound("pass"))
    }

    companion object {
        const val SCRAM = "scram"
        const val ACTIVATE = "activate"
        const val SET_RATE = "set_rate"
        /** SCRAM first: the safe choice for a node fresh from the palette **/
        val ACTIONS = listOf(SCRAM, ACTIVATE, SET_RATE)
    }
}

/** Keeps Mekanism Generators' classes from loading unless the nodes are created **/
internal object FissionNodeFactories {
    fun reactor(): Node = FissionReactorNode()
    fun control(): Node = FissionControlNode()
}
