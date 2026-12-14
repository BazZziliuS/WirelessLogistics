package org.cloudea.wirelesslogistics.util

import net.minecraft.world.item.ItemStack
import net.neoforged.neoforge.energy.IEnergyStorage
import net.neoforged.neoforge.fluids.capability.IFluidHandler
import net.neoforged.neoforge.items.IItemHandler
import net.neoforged.neoforge.items.ItemHandlerHelper
import org.cloudea.wirelesslogistics.config.ServerConfig

/**
 * Moves things between handlers. Every transfer is simulated first and only what the target accepts is taken out
 * of the source, so nothing is pulled out and pushed back (which costs time and breaks some inventories).
 * All amounts are capped by the [ServerConfig] transfer limits.
 */
object Transfers {
    /**
     * Moves up to [perSlot] items out of every slot of [from] into [to], at most [budget] items in total.
     * [accept] can veto single stacks (filters). Returns the number of items moved.
     */
    fun items(
        from: IItemHandler,
        to: IItemHandler,
        perSlot: Int,
        budget: Int = Int.MAX_VALUE,
        accept: ((ItemStack) -> Boolean)? = null
    ): Int {
        var left = minOf(budget, ServerConfig.maxItemsPerOperation)
        val amount = perSlot.coerceAtMost(left)
        if (amount <= 0 || to.slots == 0) return 0
        var moved = 0
        for (slot in 0 until from.slots) {
            if (left <= 0) break
            val offered = from.extractItem(slot, minOf(amount, left), true)
            if (offered.isEmpty) continue
            if (accept != null && !accept(offered)) continue
            val accepted = offered.count - ItemHandlerHelper.insertItem(to, offered, true).count
            if (accepted <= 0) continue
            val taken = from.extractItem(slot, accepted, false)
            val rest = ItemHandlerHelper.insertItem(to, taken, false)
            // the simulation lied, give back what did not fit
            if (!rest.isEmpty) from.insertItem(slot, rest, false)
            moved += taken.count - rest.count
            left -= taken.count - rest.count
        }
        return moved
    }

    /** Moves up to [amount] FE from [from] to [to], returns the energy moved **/
    fun energy(from: IEnergyStorage, to: IEnergyStorage, amount: Int): Int {
        val limit = amount.coerceIn(0, ServerConfig.maxEnergyPerOperation)
        if (limit == 0 || !from.canExtract() || !to.canReceive()) return 0
        val accepted = to.receiveEnergy(from.extractEnergy(limit, true), true)
        if (accepted <= 0) return 0
        return to.receiveEnergy(from.extractEnergy(accepted, false), false)
    }

    /** Moves up to [amount] mB of the first fluid [from] offers to [to], returns the amount moved **/
    fun fluid(from: IFluidHandler, to: IFluidHandler, amount: Int): Int {
        val limit = amount.coerceIn(0, ServerConfig.maxFluidPerOperation)
        if (limit == 0 || from.tanks == 0 || to.tanks == 0) return 0
        val offered = from.drain(limit, IFluidHandler.FluidAction.SIMULATE)
        if (offered.isEmpty) return 0
        val accepted = to.fill(offered, IFluidHandler.FluidAction.SIMULATE)
        if (accepted <= 0) return 0
        val drained = from.drain(offered.copyWithAmount(accepted), IFluidHandler.FluidAction.EXECUTE)
        return to.fill(drained, IFluidHandler.FluidAction.EXECUTE)
    }

    /**
     * Like [fluid], only the fluids [accept] lets through are taken: tank by tank, so a refused fluid in the first
     * tank does not stop the others.
     */
    fun fluid(from: IFluidHandler, to: IFluidHandler, amount: Int, accept: (net.neoforged.neoforge.fluids.FluidStack) -> Boolean): Int {
        var left = amount.coerceIn(0, ServerConfig.maxFluidPerOperation)
        var moved = 0
        for (tank in 0 until from.tanks) {
            if (left <= 0) break
            val inTank = from.getFluidInTank(tank)
            if (inTank.isEmpty || !accept(inTank)) continue
            val offered = from.drain(inTank.copyWithAmount(minOf(left, inTank.amount)), IFluidHandler.FluidAction.SIMULATE)
            if (offered.isEmpty) continue
            val accepted = to.fill(offered, IFluidHandler.FluidAction.SIMULATE)
            if (accepted <= 0) continue
            val drained = from.drain(offered.copyWithAmount(accepted), IFluidHandler.FluidAction.EXECUTE)
            val filled = to.fill(drained, IFluidHandler.FluidAction.EXECUTE)
            moved += filled
            left -= filled
        }
        return moved
    }

    /** Total number of items in [handler] **/
    fun countItems(handler: IItemHandler): Int {
        var total = 0
        for (slot in 0 until handler.slots) total += handler.getStackInSlot(slot).count
        return total
    }

    /** Total fluid in [handler], in mB **/
    fun countFluid(handler: IFluidHandler): Int {
        var total = 0
        for (tank in 0 until handler.tanks) total += handler.getFluidInTank(tank).amount
        return total
    }
}
