package org.cloudea.wirelesslogistics.graph.pin

import net.minecraft.core.HolderLookup
import net.minecraft.world.item.ItemStack

/**
 * A pin that holds things on the server (items, energy, fluid). The server never takes this state from a client:
 * a player could fill their buffers with anything by editing the graph they upload.
 */
interface StatefulPin {
    /** Takes over the contents of [other], the same pin of the node before the edit **/
    fun copyStateFrom(other: StatefulPin, registries: HolderLookup.Provider)

    /** Empties this pin, for nodes that are new on the server **/
    fun clearState(registries: HolderLookup.Provider)

    /** Removes and returns the items, so a deleted node can drop them **/
    fun takeItems(): List<ItemStack> = emptyList()
}
