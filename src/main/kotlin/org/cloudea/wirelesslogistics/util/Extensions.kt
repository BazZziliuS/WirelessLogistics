package org.cloudea.wirelesslogistics.util

import net.neoforged.neoforge.items.IItemHandler

/** Moves up to [count] items from every slot of this handler into [to], see [Transfers.items] **/
internal fun IItemHandler.extractTo(to: IItemHandler, count: Int) {
    Transfers.items(this, to, count)
}
