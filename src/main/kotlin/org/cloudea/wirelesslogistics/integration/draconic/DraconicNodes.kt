package org.cloudea.wirelesslogistics.integration.draconic

import com.brandon3055.brandonscore.api.power.IOPStorage
import com.brandon3055.brandonscore.capability.CapabilityOP
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.neoforged.fml.ModList
import org.cloudea.wirelesslogistics.config.ServerConfig
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.LinkedPin
import org.cloudea.wirelesslogistics.graph.pin.StorePin
import org.cloudea.wirelesslogistics.graph.pin.VarPin

/**
 * Optional Draconic Evolution support: its energy (OP) is a long, an energy core holds far more than the int
 * FE of the power nodes can say or move. Only [isLoaded] may be touched when Draconic Evolution is absent.
 */
object DraconicCompat {
    const val MOD_ID = "draconicevolution"

    val isLoaded: Boolean by lazy { ModList.get()?.isLoaded(MOD_ID) ?: false }
}

/** OP storages of the blocks linked to [pin]: energy pylons of a core, the core itself, OP capacitors... **/
internal fun opStorages(pin: StorePin): List<IOPStorage> =
    pin.links<LinkedPin>().mapNotNull { it.capability(CapabilityOP.BLOCK) }

/** Reads the energy of the linked Draconic blocks (an energy core through its pylon): how full, and how much **/
class EnergyCoreNode : Node("Energy Core") {
    val DoAction by input(EventPin("event in", ::onEvent))
    val Storage by input(StorePin("block in", 0))
    val PassEvent by output(EventPin("event out", TickEvent::class))
    val Percent by output(VarPin("percent out", Type.INT, 0))
    val Stored by output(VarPin("stored out", Type.FLOAT, 0f))

    private fun onEvent(event: TickEvent) {
        var stored = 0L
        var capacity = 0L
        for (storage in opStorages(Storage)) {
            stored = saturatedAdd(stored, storage.opStored)
            capacity = saturatedAdd(capacity, storage.maxOPStored)
        }
        Stored.value = stored.toFloat()
        Percent.value = if (capacity <= 0) 0 else (stored.toDouble() * 100.0 / capacity.toDouble()).toInt().coerceIn(0, 100)
        event.sender = PassEvent
        PassEvent.callEvent(event)
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("doAction", DoAction.serializeNBT(registries))
        put("storage", Storage.serializeNBT(registries))
        put("pass", PassEvent.serializeNBT(registries))
        put("percent", Percent.serializeNBT(registries))
        put("stored", Stored.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        DoAction.deserializeNBT(registries, getCompound("doAction"))
        Storage.deserializeNBT(registries, getCompound("storage"))
        PassEvent.deserializeNBT(registries, getCompound("pass"))
        Percent.deserializeNBT(registries, getCompound("percent"))
        Stored.deserializeNBT(registries, getCompound("stored"))
    }
}

/** Moves OP straight from the linked source blocks to the linked target blocks, amounts far beyond an int **/
class MoveOpNode : Node("Move OP") {
    val DoAction by input(EventPin("event in", ::onEvent))
    val From by input(StorePin("from in", 0))
    val To by input(StorePin("to in", 0))
    val Rate by input(VarPin("rate in", Type.FLOAT, 1_000_000f))
    val PassEvent by output(EventPin("event out", TickEvent::class))

    private fun onEvent(event: TickEvent) {
        val rate = Rate(0f)!!
        var budget = if (rate.isFinite() && rate > 0f) minOf(rate.toDouble(), ServerConfig.maxOpPerOperation.toDouble()).toLong() else 0L
        if (budget > 0) {
            val targets = opStorages(To)
            for (source in opStorages(From)) for (target in targets) {
                if (budget <= 0) break
                if (source === target) continue
                budget -= move(source, target, budget)
            }
        }
        event.sender = PassEvent
        PassEvent.callEvent(event)
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("doAction", DoAction.serializeNBT(registries))
        put("from", From.serializeNBT(registries))
        put("to", To.serializeNBT(registries))
        put("rate", Rate.serializeNBT(registries))
        put("pass", PassEvent.serializeNBT(registries))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        DoAction.deserializeNBT(registries, getCompound("doAction"))
        From.deserializeNBT(registries, getCompound("from"))
        To.deserializeNBT(registries, getCompound("to"))
        Rate.deserializeNBT(registries, getCompound("rate"))
        PassEvent.deserializeNBT(registries, getCompound("pass"))
    }

    companion object {
        /** Simulates both ends first, like the other transfers: nothing is taken that cannot be stored **/
        fun move(from: IOPStorage, to: IOPStorage, amount: Long): Long {
            if (amount <= 0 || !from.canExtract() || !to.canReceive()) return 0
            val offered = from.extractOP(amount, true)
            if (offered <= 0) return 0
            val accepted = to.receiveOP(offered, true)
            if (accepted <= 0) return 0
            val taken = from.extractOP(accepted, false)
            val stored = to.receiveOP(taken, false)
            // the simulation lied, give back what did not fit
            if (stored < taken) from.receiveOP(taken - stored, false)
            return stored
        }
    }
}

private fun saturatedAdd(a: Long, b: Long): Long = if (b > 0 && a > Long.MAX_VALUE - b) Long.MAX_VALUE else a + b

/** Keeps Draconic Evolution's classes from loading unless the nodes are created **/
internal object DraconicNodeFactories {
    fun energyCore(): Node = EnergyCoreNode()
    fun moveOp(): Node = MoveOpNode()
    fun reactor(): Node = ReactorNode()
    fun reactorControl(): Node = ReactorControlNode()
}
