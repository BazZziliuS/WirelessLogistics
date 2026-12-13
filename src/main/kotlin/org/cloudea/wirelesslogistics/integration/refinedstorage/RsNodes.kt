package org.cloudea.wirelesslogistics.integration.refinedstorage

import com.refinedmods.refinedstorage.api.autocrafting.calculation.CancellationToken
import com.refinedmods.refinedstorage.api.network.Network
import com.refinedmods.refinedstorage.api.network.autocrafting.AutocraftingNetworkComponent
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.graph.event.TickEvent
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.graph.node.items.ExtractNode
import org.cloudea.wirelesslogistics.graph.pin.EventPin
import org.cloudea.wirelesslogistics.graph.pin.StorePin
import org.cloudea.wirelesslogistics.graph.pin.VarPin
import org.cloudea.wirelesslogistics.util.warn

/** Base of the Refined Storage nodes: an event in and out, and the Block Link of any block of the network **/
abstract class RsNode(name: String, defaultItem: String = "minecraft:iron_ingot") : Node(name) {
    val DoAction by input(EventPin("event in", ::onEvent))
    val Network by input(StorePin("network in", 0))
    val Item by input(VarPin("item in", Type.STRING, defaultItem))

    private fun onEvent(event: TickEvent) {
        val query = RsNetwork.Query.parse(Item("")!!)
        begin()
        for (network in RsNetwork.networks(Network)) run(network, query)
        finish()
        event.sender = nextEvent
        nextEvent.callEvent(event)
    }

    protected abstract val nextEvent: EventPin<TickEvent>

    protected open fun begin() = Unit
    protected open fun finish() = Unit

    protected abstract fun run(network: Network, query: RsNetwork.Query?)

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

/** How many of an item or mB of a fluid the network holds (an id or a #tag), like a detector **/
class RsCountNode : RsNode("RS Count") {
    val PassEvent by output(EventPin("event out", TickEvent::class))
    val Value by output(VarPin("value out", Type.INT, 0))
    override val nextEvent get() = PassEvent

    // several linked networks add up
    private var total = 0L

    override fun begin() {
        total = 0
    }

    override fun run(network: Network, query: RsNetwork.Query?) {
        if (query != null) total += RsNetwork.count(network, query)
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

/** Takes items or fluid out of the network into the linked Insert / Insert Fluid / RS Insert buffers **/
class RsExtractNode : RsNode("RS Extract") {
    val Rate by input(VarPin("rate in", Type.INT, 64))
    val PassEvent by output(EventPin("event out", TickEvent::class))
    val Output by output(StorePin("out", ExtractNode.BUFFER_SLOTS))
    override val nextEvent get() = PassEvent

    override fun run(network: Network, query: RsNetwork.Query?) {
        query ?: return
        var left = Rate(64)!!.toLong()
        // only into an empty buffer, like Extract: what could not be delivered stays in the network
        for (buffer in Output.links<StorePin>()) {
            if (left <= 0) break
            if (!buffer.holdsNoItems()) continue
            left -= RsNetwork.extract(network, query, buffer, left)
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
class RsInsertNode : RsNode("RS Insert", "") {
    val Rate by input(VarPin("rate in", Type.INT, 64))
    val Buffer by input(StorePin("in", 9, fluidCapacity = 16_000))
    val PassEvent by output(EventPin("event out", TickEvent::class))
    override val nextEvent get() = PassEvent

    override fun run(network: Network, query: RsNetwork.Query?) {
        RsNetwork.insert(network, Buffer, Rate(64)!!.toLong(), query.takeIf { Item("")!!.isNotBlank() })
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
 * Asks the network's autocrafters for [Amount] of an item. Nothing new starts while a task for that item is still
 * running: link it after a Compare (RS Count < 100) to keep a stock.
 */
class RsCraftNode : RsNode("RS Craft") {
    val Amount by input(VarPin("amount in", Type.INT, 1))
    val PassEvent by output(EventPin("event out", TickEvent::class))
    override val nextEvent get() = PassEvent

    override fun run(network: Network, query: RsNetwork.Query?) {
        val key = query?.key ?: return
        val amount = Amount(1)!!.toLong()
        if (amount <= 0) return
        val crafting = network.getComponent(AutocraftingNetworkComponent::class.java) ?: return
        if (key !in crafting.outputs) return
        try {
            crafting.ensureTask(key, amount, RsNetwork.actor, CancellationToken.NONE)
        } catch (e: Exception) {
            warn { "Refined Storage autocrafting failed: $e" }
        }
    }

    override fun CompoundTag.serializeMore(registries: HolderLookup.Provider) {
        put("amount", Amount.serializeNBT(registries))
    }

    override fun CompoundTag.deserializeMore(registries: HolderLookup.Provider) {
        Amount.deserializeNBT(registries, getCompound("amount"))
    }
}

/** Factories for [org.cloudea.wirelesslogistics.registry.ModNodes], only called when Refined Storage is installed **/
internal object RsNodeFactories {
    fun count(): Node = RsCountNode()
    fun extract(): Node = RsExtractNode()
    fun insert(): Node = RsInsertNode()
    fun craft(): Node = RsCraftNode()
}
