package org.cloudea.wirelesslogistics.graph.pin

import net.neoforged.neoforge.energy.IEnergyStorage
import net.neoforged.neoforge.fluids.capability.IFluidHandler
import net.neoforged.neoforge.items.IItemHandler
import org.cloudea.wirelesslogistics.graph.event.FilterEvent
import org.cloudea.wirelesslogistics.util.Transfers

/** A pin that is an inventory, an energy storage and a fluid tank at once: a block in the world or a node's buffer **/
interface CapabilityPin : IItemHandler, IEnergyStorage, IFluidHandler {

    /** What items are taken from, by default the pin itself (see [LinkedPin.extractSource]) **/
    val extractSource: IItemHandler get() = this

    /** What items are put into, by default the pin itself (see [LinkedPin.insertTarget]) **/
    val insertTarget: IItemHandler get() = this

    /** Moves up to [count] items per slot into [inventory], at most [budget] items in total **/
    fun extractTo(inventory: IItemHandler, count: Int = 64, budget: Int = Int.MAX_VALUE): Int =
        Transfers.items(extractSource, inventory, count, budget)

    fun extractTo(storage: IEnergyStorage, amount: Int): Int = Transfers.energy(this, storage, amount)

    fun extractFluidTo(tank: IFluidHandler, amount: Int): Int = Transfers.fluid(this, tank, amount)

    /** Like [extractFluidTo], every fluid first has to pass the filter linked to [filterEventPin] **/
    fun extractFluidToFiltered(filterEventPin: EventPin<FilterEvent>, tank: IFluidHandler, amount: Int): Int {
        val event = FilterEvent(null, false)
        return Transfers.fluid(this, tank, amount) { fluid ->
            event.subject = org.cloudea.wirelesslogistics.graph.event.FilterSubject(
                fluid.hoverName.string,
                net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(fluid.fluid).toString(),
            ) { tag -> fluid.`is`(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.FLUID, tag)) }
            event.accepted = false
            filterEventPin.callEvent(event)
            event.accepted
        }
    }

    /** Like [extractTo], every stack first has to pass the filter linked to [filterEventPin] **/
    fun extractToFiltered(filterEventPin: EventPin<FilterEvent>, inventory: IItemHandler, count: Int = 64): Int {
        val event = FilterEvent(null, false)
        return Transfers.items(extractSource, inventory, count) { stack ->
            event.itemStack = stack
            event.accepted = false
            filterEventPin.callEvent(event)
            event.accepted
        }
    }
}
