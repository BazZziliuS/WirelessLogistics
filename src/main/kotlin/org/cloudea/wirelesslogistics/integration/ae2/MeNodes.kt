package org.cloudea.wirelesslogistics.integration.ae2

import appeng.api.networking.crafting.CalculationStrategy
import appeng.api.networking.crafting.ICraftingPlan
import appeng.api.networking.crafting.ICraftingSimulationRequester
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.StorePin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.util.warn
import java.util.concurrent.Future

/** Base of the ME nodes: an event in and out, and the Block Link of any block of the network **/
abstract class MeNode(name: String, defaultItem: String = "minecraft:iron_ingot") : Node(name) {
    val DoAction by input(EventPin("event in", ::onEvent))
    val Network by input(StorePin("network in", 0))
    val Item by input(VarPin("item in", Type.STRING, defaultItem))

    private fun onEvent(event: TickEvent) {
        val query = MeNetwork.Query.parse(Item("")!!)
        begin()
        for (grid in MeNetwork.grids(Network)) run(grid, query)
        finish()
        event.sender = nextEvent
        nextEvent.callEvent(event)
    }

    protected abstract val nextEvent: EventPin<TickEvent>

    protected open fun begin() = Unit
    protected open fun finish() = Unit

    protected abstract fun run(grid: appeng.api.networking.IGrid, query: MeNetwork.Query?)

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("doAction", DoAction.serializeNBT(registries))
        put("network", Network.serializeNBT(registries))
        put("item", Item.serializeNBT(registries))
        put("pass", nextEvent.serializeNBT(registries))
        serializeMore(registries)
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        DoAction.deserializeNBT(registries, getCompound("doAction"))
        Network.deserializeNBT(registries, getCompound("network"))
        Item.deserializeNBT(registries, getCompound("item"))
        nextEvent.deserializeNBT(registries, getCompound("pass"))
        deserializeMore(registries)
    }

    protected open fun CompoundTag.serializeMore(registries: HolderLookup.Provider) = Unit
    protected open fun CompoundTag.deserializeMore(registries: HolderLookup.Provider) = Unit
}

/** How many of an item or mB of a fluid the network holds (an id or a #tag), like a level emitter **/
class MeCountNode : MeNode("ME Count") {
    val PassEvent by output(EventPin("event out", TickEvent::class))
    val Value by output(VarPin("value out", Type.INT, 0))
    override val nextEvent get() = PassEvent

    // several linked networks add up
    private var total = 0L

    override fun begin() {
        total = 0
    }

    override fun run(grid: appeng.api.networking.IGrid, query: MeNetwork.Query?) {
        if (query != null) total += MeNetwork.count(grid, query)
    }

    override fun finish() {
        Value.value = total.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    override fun CompoundTag.serializeMore(registries: HolderLookup.Provider) {
        put("value", Value.serializeNBT(registries))
    }

    override fun CompoundTag.deserializeMore(registries: HolderLookup.Provider) {
        Value.deserializeNBT(registries, getCompound("value"))
    }
}

/** Takes items or fluid out of the network into the linked Insert / Insert Fluid / ME Insert buffers **/
class MeExtractNode : MeNode("ME Extract") {
    val Rate by input(VarPin("rate in", Type.INT, 64))
    val PassEvent by output(EventPin("event out", TickEvent::class))
    val Output by output(StorePin("out", org.cloudea.wirelesslogistics.graph.node.items.ExtractNode.BUFFER_SLOTS))
    override val nextEvent get() = PassEvent

    override fun run(grid: appeng.api.networking.IGrid, query: MeNetwork.Query?) {
        query ?: return
        var left = Rate(64)!!.toLong()
        // only into an empty buffer, like Extract: what could not be delivered stays in the network
        for (buffer in Output.links<StorePin>()) {
            if (left <= 0) break
            if (!buffer.holdsNoItems()) continue
            left -= MeNetwork.extract(grid, query, buffer, left)
        }
    }

    override fun CompoundTag.serializeMore(registries: HolderLookup.Provider) {
        put("rate", Rate.serializeNBT(registries))
        put("out", Output.serializeNBT(registries))
    }

    override fun CompoundTag.deserializeMore(registries: HolderLookup.Provider) {
        Rate.deserializeNBT(registries, getCompound("rate"))
        Output.deserializeNBT(registries, getCompound("out"))
    }
}

/**
 * Puts the items and fluid it receives (from Extract, Extract Fluid...) into the network. With an item id or tag
 * only what matches goes in, empty lets everything in.
 */
class MeInsertNode : MeNode("ME Insert", "") {
    val Rate by input(VarPin("rate in", Type.INT, 64))
    val Buffer by input(StorePin("in", 9, fluidCapacity = 16_000))
    val PassEvent by output(EventPin("event out", TickEvent::class))
    override val nextEvent get() = PassEvent

    override fun run(grid: appeng.api.networking.IGrid, query: MeNetwork.Query?) {
        MeNetwork.insert(grid, Buffer, Rate(64)!!.toLong(), query.takeIf { Item("")!!.isNotBlank() })
    }

    override fun CompoundTag.serializeMore(registries: HolderLookup.Provider) {
        put("rate", Rate.serializeNBT(registries))
        put("buffer", Buffer.serializeNBT(registries))
    }

    override fun CompoundTag.deserializeMore(registries: HolderLookup.Provider) {
        Rate.deserializeNBT(registries, getCompound("rate"))
        Buffer.deserializeNBT(registries, getCompound("buffer"))
    }
}

/**
 * Asks the network's crafting CPUs for [Amount] of an item. Nothing is requested while that item is already
 * being crafted or the last request is still being calculated: link it after a Compare (ME Count < 100) to keep
 * a stock.
 */
class MeCraftNode : MeNode("ME Craft") {
    val Amount by input(VarPin("amount in", Type.INT, 1))
    val PassEvent by output(EventPin("event out", TickEvent::class))
    override val nextEvent get() = PassEvent

    @Transient
    private var pending: Future<ICraftingPlan>? = null

    override fun run(grid: appeng.api.networking.IGrid, query: MeNetwork.Query?) {
        val key = query?.key ?: return
        val crafting = grid.craftingService
        pending?.let { calculation ->
            if (!calculation.isDone) return
            pending = null
            val plan = try {
                calculation.get()
            } catch (e: Exception) {
                warn { "ME crafting calculation failed: $e" }
                return
            }
            // a simulation means something is missing, AE2 would refuse the job
            if (!plan.simulation()) crafting.submitJob(plan, null, null, false, MeNetwork.source)
            return
        }
        val amount = Amount(1)!!.toLong()
        if (amount <= 0 || !crafting.isCraftable(key) || crafting.isRequesting(key)) return
        val level = grid.pivot?.level ?: return
        pending = crafting.beginCraftingCalculation(level, Requester, key, amount, CalculationStrategy.REPORT_MISSING_ITEMS)
    }

    private object Requester : ICraftingSimulationRequester {
        override fun getActionSource() = MeNetwork.source
    }

    override fun CompoundTag.serializeMore(registries: HolderLookup.Provider) {
        put("amount", Amount.serializeNBT(registries))
    }

    override fun CompoundTag.deserializeMore(registries: HolderLookup.Provider) {
        Amount.deserializeNBT(registries, getCompound("amount"))
    }
}

/** Factories for [org.cloudea.wirelesslogistics.registry.ModNodes], only called when AE2 is installed **/
internal object MeNodeFactories {
    fun count(): Node = MeCountNode()
    fun extract(): Node = MeExtractNode()
    fun insert(): Node = MeInsertNode()
    fun craft(): Node = MeCraftNode()
}
