package org.cloudea.wirelesslogistics.integration.refinedstorage

import com.refinedmods.refinedstorage.api.core.Action
import com.refinedmods.refinedstorage.api.network.Network
import com.refinedmods.refinedstorage.api.network.impl.node.AbstractNetworkNode
import com.refinedmods.refinedstorage.api.network.storage.StorageNetworkComponent
import com.refinedmods.refinedstorage.api.resource.ResourceKey
import com.refinedmods.refinedstorage.api.storage.Actor
import com.refinedmods.refinedstorage.common.support.resource.FluidResource
import com.refinedmods.refinedstorage.common.support.resource.ItemResource
import com.refinedmods.refinedstorage.neoforge.api.RefinedStorageNeoForgeApi
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceLocation
import net.minecraft.tags.TagKey
import net.minecraft.world.item.Item
import net.minecraft.world.item.Items
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.material.Fluids
import net.neoforged.fml.ModList
import net.neoforged.neoforge.fluids.FluidStack
import net.neoforged.neoforge.fluids.capability.IFluidHandler
import net.neoforged.neoforge.items.IItemHandler
import net.neoforged.neoforge.items.ItemHandlerHelper
import org.cloudea.wirelesslogistics.config.ServerConfig
import org.cloudea.wirelesslogistics.graph.pin.LinkedPin
import org.cloudea.wirelesslogistics.graph.pin.StorePin

/** Refined Storage 2 is optional: its classes are only touched through the nodes in this package **/
object RsCompat {
    val isLoaded: Boolean by lazy { ModList.get()?.isLoaded("refinedstorage") ?: false }
}

/**
 * Access to the Refined Storage network of the block a Block Link points at: any block of the network works (cable,
 * disk drive, interface...), it has to be powered and active.
 */
object RsNetwork {
    /** Machines (the controller) act without a player, like an importer or exporter **/
    val actor: Actor = Actor.EMPTY

    fun networks(pin: StorePin): List<Network> = pin.links<LinkedPin>().mapNotNull(::network).distinct()

    fun network(link: LinkedPin): Network? {
        val level = link.level ?: return null
        val pos = link.target ?: return null
        if (level.isClientSide || !link.reachable(level, pos)) return null
        val capability = RefinedStorageNeoForgeApi.INSTANCE.networkNodeContainerProviderCapability
        val sides = listOfNotNull(link.face) + Direction.entries
        val provider = sides.firstNotNullOfOrNull { level.getCapability(capability, pos, it) } ?: return null
        for (container in provider.containers) {
            val node = container.node
            // an unpowered network keeps its storage, but it must not be used, like a machine without energy
            if (node is AbstractNetworkNode && !node.isActive) continue
            return node.network ?: continue
        }
        return null
    }

    fun storage(network: Network): StorageNetworkComponent = network.getComponent(StorageNetworkComponent::class.java)

    /**
     * What a text in a node means: an item or fluid id (`minecraft:iron_ingot`, `minecraft:water`), or a tag of
     * items or fluids (`#c:ingots/iron`). Null when it names nothing.
     */
    class Query private constructor(
        private val exact: ResourceKey?,
        private val itemTag: TagKey<Item>?,
        private val fluidTag: TagKey<Fluid>?,
    ) {
        fun matches(key: ResourceKey): Boolean = when {
            exact != null -> key == exact
            key is ItemResource && itemTag != null -> key.item().builtInRegistryHolder().`is`(itemTag)
            key is FluidResource && fluidTag != null -> key.fluid().builtInRegistryHolder().`is`(fluidTag)
            else -> false
        }

        /** The one resource this query names, null for tags **/
        val key: ResourceKey? get() = exact

        /** Resources in [storage] this query matches, a single lookup for exact ids **/
        fun keysIn(storage: StorageNetworkComponent): List<ResourceKey> =
            exact?.let(::listOf) ?: storage.all.map { it.resource() }.filter(::matches)

        companion object {
            private val cache = HashMap<String, Query?>()

            fun parse(text: String): Query? = cache.getOrPut(text.trim()) { create(text.trim()) }

            private fun create(text: String): Query? {
                if (text.startsWith("#")) {
                    val id = ResourceLocation.tryParse(text.substring(1)) ?: return null
                    return Query(null, TagKey.create(Registries.ITEM, id), TagKey.create(Registries.FLUID, id))
                }
                val id = ResourceLocation.tryParse(text) ?: return null
                val item = BuiltInRegistries.ITEM.get(id)
                if (item != Items.AIR) return Query(ItemResource(item), null, null)
                val fluid = BuiltInRegistries.FLUID.get(id)
                if (fluid != Fluids.EMPTY) return Query(FluidResource(fluid), null, null)
                return null
            }
        }
    }

    fun count(network: Network, query: Query): Long {
        val storage = storage(network)
        query.key?.let { return storage.get(it) }
        var total = 0L
        for (entry in storage.all) if (query.matches(entry.resource())) total += entry.amount()
        return total
    }

    /** Moves up to [amount] items or mB matching [query] out of the network into [buffer], returns how much **/
    fun extract(network: Network, query: Query, buffer: StorePin, amount: Long): Long {
        val storage = storage(network)
        var left = amount
        for (key in query.keysIn(storage)) {
            if (left <= 0) break
            left -= when (key) {
                is ItemResource -> extractItems(storage, key, buffer, left)
                is FluidResource -> extractFluid(storage, key, buffer, left)
                else -> 0
            }
        }
        return amount - left
    }

    private fun extractItems(storage: StorageNetworkComponent, key: ItemResource, buffer: IItemHandler, amount: Long): Long {
        var moved = 0L
        val limit = minOf(amount, ServerConfig.maxItemsPerOperation.toLong())
        val maxStack = key.toItemStack().maxStackSize.toLong()
        while (moved < limit) {
            val chunk = minOf(limit - moved, maxStack).toInt()
            // how much the buffer takes, then only that much leaves the network
            val accepted = chunk - ItemHandlerHelper.insertItemStacked(buffer, key.toItemStack(chunk.toLong()), true).count
            if (accepted <= 0) break
            val taken = storage.extract(key, accepted.toLong(), Action.EXECUTE, actor).toInt()
            if (taken <= 0) break
            val rest = ItemHandlerHelper.insertItemStacked(buffer, key.toItemStack(taken.toLong()), false)
            if (!rest.isEmpty) storage.insert(key, rest.count.toLong(), Action.EXECUTE, actor)
            moved += taken - rest.count
            if (taken < accepted) break
        }
        return moved
    }

    private fun extractFluid(storage: StorageNetworkComponent, key: FluidResource, buffer: IFluidHandler, amount: Long): Long {
        val limit = minOf(amount, ServerConfig.maxFluidPerOperation.toLong()).toInt()
        val accepted = buffer.fill(fluidStack(key, limit), IFluidHandler.FluidAction.SIMULATE)
        if (accepted <= 0) return 0
        val taken = storage.extract(key, accepted.toLong(), Action.EXECUTE, actor).toInt()
        val filled = buffer.fill(fluidStack(key, taken), IFluidHandler.FluidAction.EXECUTE)
        if (filled < taken) storage.insert(key, (taken - filled).toLong(), Action.EXECUTE, actor)
        return filled.toLong()
    }

    private fun fluidStack(key: FluidResource, amount: Int): FluidStack =
        FluidStack(key.fluid().builtInRegistryHolder(), amount, key.components())

    /** Moves the items and fluid of [buffer] into the network, at most [amount] of each, returns how much **/
    fun insert(network: Network, buffer: StorePin, amount: Long, filter: Query? = null): Long {
        val storage = storage(network)
        var moved = 0L
        var items = minOf(amount, ServerConfig.maxItemsPerOperation.toLong())
        for (slot in 0 until buffer.slots) {
            if (items <= 0) break
            val stack = buffer.getStackInSlot(slot)
            if (stack.isEmpty) continue
            val key = ItemResource.ofItemStack(stack)
            if (filter != null && !filter.matches(key)) continue
            val inserted = storage.insert(key, minOf(items, stack.count.toLong()), Action.EXECUTE, actor)
            if (inserted > 0) buffer.extractItem(slot, inserted.toInt(), false)
            items -= inserted
            moved += inserted
        }
        val fluid = buffer.getFluidInTank(0)
        if (!fluid.isEmpty) {
            val key = FluidResource(fluid.fluid, fluid.componentsPatch)
            if (filter == null || filter.matches(key)) {
                val limit = minOf(amount, fluid.amount.toLong(), ServerConfig.maxFluidPerOperation.toLong())
                val inserted = storage.insert(key, limit, Action.EXECUTE, actor)
                if (inserted > 0) buffer.drain(inserted.toInt(), IFluidHandler.FluidAction.EXECUTE)
                moved += inserted
            }
        }
        return moved
    }
}
