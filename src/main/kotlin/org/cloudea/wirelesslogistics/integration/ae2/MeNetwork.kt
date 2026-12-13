package org.cloudea.wirelesslogistics.integration.ae2

import appeng.api.config.Actionable
import appeng.api.networking.GridHelper
import appeng.api.networking.IGrid
import appeng.api.networking.security.IActionSource
import appeng.api.stacks.AEFluidKey
import appeng.api.stacks.AEItemKey
import appeng.api.stacks.AEKey
import appeng.api.storage.MEStorage
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceLocation
import net.minecraft.tags.TagKey
import net.minecraft.world.item.Items
import net.minecraft.world.level.material.Fluids
import net.neoforged.neoforge.fluids.capability.IFluidHandler
import net.neoforged.neoforge.items.IItemHandler
import net.neoforged.neoforge.items.ItemHandlerHelper
import org.cloudea.wirelesslogistics.config.ServerConfig
import org.cloudea.wirelesslogistics.graph.pin.LinkedPin
import org.cloudea.wirelesslogistics.graph.pin.StorePin

/**
 * Access to the ME network of the block a Block Link points at: any block of the network works (cable, drive,
 * interface...), it has to be powered and online.
 */
object MeNetwork {
    /** Machines (the controller) act without a player, AE2 treats them like an import / export bus **/
    val source: IActionSource = IActionSource.empty()

    fun grids(pin: StorePin): List<IGrid> = pin.links<LinkedPin>().mapNotNull(::grid).distinct()

    fun grid(link: LinkedPin): IGrid? {
        val level = link.level ?: return null
        val pos = link.target ?: return null
        if (level.isClientSide || !link.reachable(level, pos)) return null
        val host = GridHelper.getNodeHost(level, pos) ?: return null
        val node = link.face?.let(host::getGridNode)
            ?: Direction.entries.firstNotNullOfOrNull(host::getGridNode)
            ?: return null
        return if (node.isActive) node.grid else null
    }

    /**
     * What a text in a node means: an item or fluid id (`minecraft:iron_ingot`, `minecraft:water`), or a tag of
     * items or fluids (`#c:ingots/iron`). Null when it names nothing.
     */
    class Query private constructor(private val exact: AEKey?, private val itemTag: TagKey<*>?, private val fluidTag: TagKey<*>?) {
        fun matches(key: AEKey): Boolean = when {
            exact != null -> key == exact
            key is AEItemKey && itemTag != null -> key.isTagged(itemTag)
            key is AEFluidKey && fluidTag != null -> key.isTagged(fluidTag)
            else -> false
        }

        /** The one key this query names, null for tags **/
        val key: AEKey? get() = exact

        /** Keys in [storage] this query matches, a single lookup for exact ids **/
        fun keysIn(storage: MEStorage): List<AEKey> =
            exact?.let(::listOf) ?: storage.availableStacks.keySet().filter(::matches)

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
                if (item != Items.AIR) return Query(AEItemKey.of(item), null, null)
                val fluid = BuiltInRegistries.FLUID.get(id)
                if (fluid != Fluids.EMPTY) return Query(AEFluidKey.of(fluid), null, null)
                return null
            }
        }
    }

    fun count(grid: IGrid, query: Query): Long {
        val stacks = grid.storageService.cachedInventory
        query.key?.let { return stacks.get(it) }
        var total = 0L
        for (entry in stacks) if (query.matches(entry.key)) total += entry.longValue
        return total
    }

    /** Moves up to [amount] items or mB matching [query] out of the network into [buffer], returns how much **/
    fun extract(grid: IGrid, query: Query, buffer: StorePin, amount: Long): Long {
        val storage = grid.storageService.inventory
        var left = amount
        for (key in query.keysIn(storage)) {
            if (left <= 0) break
            left -= when (key) {
                is AEItemKey -> extractItems(storage, key, buffer, left)
                is AEFluidKey -> extractFluid(storage, key, buffer, left)
                else -> 0
            }
        }
        return amount - left
    }

    private fun extractItems(storage: MEStorage, key: AEItemKey, buffer: IItemHandler, amount: Long): Long {
        var moved = 0L
        val limit = minOf(amount, ServerConfig.maxItemsPerOperation.toLong())
        while (moved < limit) {
            val chunk = minOf(limit - moved, key.maxStackSize.toLong()).toInt()
            // how much the buffer takes, then only that much leaves the network
            val accepted = chunk - ItemHandlerHelper.insertItemStacked(buffer, key.toStack(chunk), true).count
            if (accepted <= 0) break
            val taken = storage.extract(key, accepted.toLong(), Actionable.MODULATE, source).toInt()
            if (taken <= 0) break
            val rest = ItemHandlerHelper.insertItemStacked(buffer, key.toStack(taken), false)
            if (!rest.isEmpty) storage.insert(key, rest.count.toLong(), Actionable.MODULATE, source)
            moved += taken - rest.count
            if (taken < accepted) break
        }
        return moved
    }

    private fun extractFluid(storage: MEStorage, key: AEFluidKey, buffer: IFluidHandler, amount: Long): Long {
        val limit = minOf(amount, ServerConfig.maxFluidPerOperation.toLong()).toInt()
        val accepted = buffer.fill(key.toStack(limit), IFluidHandler.FluidAction.SIMULATE)
        if (accepted <= 0) return 0
        val taken = storage.extract(key, accepted.toLong(), Actionable.MODULATE, source).toInt()
        val filled = buffer.fill(key.toStack(taken), IFluidHandler.FluidAction.EXECUTE)
        if (filled < taken) storage.insert(key, (taken - filled).toLong(), Actionable.MODULATE, source)
        return filled.toLong()
    }

    /** Moves the items and fluid of [buffer] into the network, at most [amount] of each, returns how much **/
    fun insert(grid: IGrid, buffer: StorePin, amount: Long, filter: Query? = null): Long {
        val storage = grid.storageService.inventory
        var moved = 0L
        var items = minOf(amount, ServerConfig.maxItemsPerOperation.toLong())
        for (slot in 0 until buffer.slots) {
            if (items <= 0) break
            val stack = buffer.getStackInSlot(slot)
            if (stack.isEmpty) continue
            val key = AEItemKey.of(stack) ?: continue
            if (filter != null && !filter.matches(key)) continue
            val inserted = storage.insert(key, minOf(items, stack.count.toLong()), Actionable.MODULATE, source)
            if (inserted > 0) buffer.extractItem(slot, inserted.toInt(), false)
            items -= inserted
            moved += inserted
        }
        val fluid = buffer.getFluidInTank(0)
        val fluidKey = if (fluid.isEmpty) null else AEFluidKey.of(fluid)
        if (fluidKey != null && (filter == null || filter.matches(fluidKey))) {
            val key = fluidKey
            val limit = minOf(amount, fluid.amount.toLong(), ServerConfig.maxFluidPerOperation.toLong())
            val inserted = storage.insert(key, limit, Actionable.MODULATE, source)
            if (inserted > 0) buffer.drain(inserted.toInt(), IFluidHandler.FluidAction.EXECUTE)
            moved += inserted
        }
        return moved
    }
}
