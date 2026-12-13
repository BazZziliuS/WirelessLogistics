package org.cloudea.wirelesslogistics.integration.ae2

import appeng.api.stacks.AEFluidKey
import appeng.api.stacks.AEItemKey
import appeng.api.stacks.AEKey
import net.minecraft.core.registries.BuiltInRegistries
import org.cloudea.wirelesslogistics.graph.node.Node
import org.cloudea.wirelesslogistics.network.packet.MeContentsEntry
import org.cloudea.wirelesslogistics.network.packet.MeContentsPacket

/** What the ME network of an ME node holds and can craft, for the item search of the editor **/
object MeContents {
    /** Null when [node] is not an ME node or reaches no powered network **/
    fun of(node: Node): List<MeContentsEntry>? {
        val me = node as? MeNode ?: return null
        val grids = MeNetwork.grids(me.Network)
        if (grids.isEmpty()) return null
        val stored = HashMap<AEKey, Long>()
        val craftable = HashSet<AEKey>()
        for (grid in grids) {
            for (entry in grid.storageService.cachedInventory) stored.merge(entry.key, entry.longValue, Long::plus)
            craftable += grid.craftingService.getCraftables { true }
        }
        // one entry per id: items that differ only in their data add up
        val entries = HashMap<Pair<String, Boolean>, MeContentsEntry>()
        for (key in stored.keys + craftable) {
            val (id, fluid) = idOf(key) ?: continue
            val amount = stored[key] ?: 0L
            val old = entries[id to fluid]
            entries[id to fluid] = MeContentsEntry(id, fluid, (old?.amount ?: 0L) + amount, (old?.craftable ?: false) || key in craftable)
        }
        // items, then fluids (mB do not compare with items), each the biggest stock first
        return entries.values.sortedWith(compareBy<MeContentsEntry>({ it.fluid }, { -it.amount }))
            .take(MeContentsPacket.MAX_ENTRIES)
    }

    private fun idOf(key: AEKey): Pair<String, Boolean>? = when (key) {
        is AEItemKey -> BuiltInRegistries.ITEM.getKey(key.item).toString() to false
        is AEFluidKey -> BuiltInRegistries.FLUID.getKey(key.fluid).toString() to true
        else -> null
    }
}
