package org.cloudea.wirelesslogistics.integration.mekanism

import mekanism.api.Action
import mekanism.api.chemical.IChemicalHandler
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import org.cloudea.wirelesslogistics.config.ServerConfig
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.LinkedPin
import org.cloudea.wirelesslogistics.graph.pin.StorePin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.serialize

/** Moves chemicals, simulating first like [org.cloudea.wirelesslogistics.util.Transfers] **/
internal object ChemicalTransfers {
    fun move(from: IChemicalHandler, to: IChemicalHandler, amount: Long): Long {
        val limit = amount.coerceIn(0, ServerConfig.maxFluidPerOperation.toLong())
        if (limit == 0L) return 0
        val offered = from.extractChemical(limit, Action.SIMULATE)
        if (offered.isEmpty) return 0
        val accepted = offered.amount - to.insertChemical(offered, Action.SIMULATE).amount
        if (accepted <= 0) return 0
        val taken = from.extractChemical(offered.copyWithAmount(accepted), Action.EXECUTE)
        val rest = to.insertChemical(taken, Action.EXECUTE)
        if (!rest.isEmpty) from.insertChemical(rest, Action.EXECUTE)
        return taken.amount - rest.amount
    }

    fun count(handler: IChemicalHandler): Long {
        var total = 0L
        for (tank in 0 until handler.chemicalTanks) total += handler.getChemicalInTank(tank).amount
        return total
    }

    fun handlers(pin: StorePin): List<IChemicalHandler> =
        pin.links<LinkedPin>().mapNotNull { it.capability(ChemicalCapability.BLOCK) }
}

/** Takes chemicals (gas, infusion, pigment, slurry) out of the linked Mekanism blocks **/
class ExtractChemicalNode : Node("Extract Chemical") {
    val DoAction by input(EventPin("event in", ::onEvent))
    val InputBlock by input(StorePin("block in", 0))
    val Rate by input(VarPin("rate in", Type.INT, 1000))
    val PassEvent by output(EventPin("event out", TickEvent::class))
    val Output by output(ChemicalPin("chemical out"))

    private fun onEvent(event: TickEvent) {
        val rate = Rate(1000)!!.toLong()
        val sources = ChemicalTransfers.handlers(InputBlock)
        Output.links<ChemicalPin>().forEach { tank -> sources.forEach { ChemicalTransfers.move(it, tank, rate) } }
        event.sender = PassEvent
        PassEvent.callEvent(event)
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("doAction", DoAction.serializeNBT(registries))
        put("inputBlock", InputBlock.serializeNBT(registries))
        put("rate", Rate.serializeNBT(registries))
        put("pass", PassEvent.serializeNBT(registries))
        put("out", Output.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        DoAction.deserializeNBT(registries, getCompound("doAction"))
        InputBlock.deserializeNBT(registries, getCompound("inputBlock"))
        Rate.deserializeNBT(registries, getCompound("rate"))
        PassEvent.deserializeNBT(registries, getCompound("pass"))
        Output.deserializeNBT(registries, getCompound("out"))
    }
}

/** Puts the chemicals of its tank into the linked Mekanism blocks, optionally only up to a limit **/
class InsertChemicalNode : Node("Insert Chemical") {
    val DoAction by input(EventPin("event in", ::onEvent))
    val OutputBlock by input(StorePin("block in", 0))
    val Rate by input(VarPin("rate in", Type.INT, 1000))
    val Limit by input(VarPin("limit in", Type.INT, 0))
    val Tank by input(ChemicalPin("chemical in", TANK_CAPACITY))
    val PassEvent by output(EventPin("event out", TickEvent::class))

    private fun onEvent(event: TickEvent) {
        val rate = Rate(1000)!!.toLong()
        val limit = Limit(0)!!.toLong()
        for (target in ChemicalTransfers.handlers(OutputBlock)) {
            val amount = if (limit > 0) minOf(rate, limit - ChemicalTransfers.count(target)) else rate
            if (amount > 0) ChemicalTransfers.move(Tank, target, amount)
        }
        event.sender = PassEvent
        PassEvent.callEvent(event)
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("doAction", DoAction.serializeNBT(registries))
        put("outputBlock", OutputBlock.serializeNBT(registries))
        put("rate", Rate.serializeNBT(registries))
        put("limit", Limit.serializeNBT(registries))
        put("tank", Tank.serializeNBT(registries))
        put("pass", PassEvent.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        DoAction.deserializeNBT(registries, getCompound("doAction"))
        OutputBlock.deserializeNBT(registries, getCompound("outputBlock"))
        Rate.deserializeNBT(registries, getCompound("rate"))
        Limit.deserializeNBT(registries, getCompound("limit"))
        Tank.deserializeNBT(registries, getCompound("tank"))
        PassEvent.deserializeNBT(registries, getCompound("pass"))
    }

    companion object {
        const val TANK_CAPACITY = 16_000L
    }
}

/** Factories for [org.cloudea.wirelesslogistics.registry.ModNodes], only called when Mekanism is installed **/
internal object ChemicalNodeFactories {
    fun extract(): Node = ExtractChemicalNode()
    fun insert(): Node = InsertChemicalNode()
}
