package org.cloudea.wirelesslogistics.graph.pin

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.IntTag
import net.minecraft.world.item.ItemStack
import net.neoforged.neoforge.energy.EnergyStorage
import net.neoforged.neoforge.fluids.FluidStack
import net.neoforged.neoforge.fluids.capability.IFluidHandler
import net.neoforged.neoforge.fluids.capability.templates.FluidTank
import net.neoforged.neoforge.items.IItemHandler
import net.neoforged.neoforge.items.ItemHandlerHelper
import net.neoforged.neoforge.items.ItemStackHandler
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.serialize

/** The buffer of a node: some item slots, an energy storage and a fluid tank, each may have no capacity **/
open class StorePin(
    name: String = "itemstack",
    maxStacks: Int,
    energyCapacity: Int = 0,
    maxReceive: Int = energyCapacity,
    maxExtract: Int = energyCapacity,
    private val fluidCapacity: Int = 0
) : Pin(name), CapabilityPin, StatefulPin {
    private val items = ItemStackHandler(maxStacks)
    private val energy = EnergyStorage(energyCapacity, maxReceive, maxExtract)
    private val fluid = FluidTank(fluidCapacity)

    /**
     * This makes it so that only capability connectors can connect to capability connectors
     */
    override fun validate(other: Pin): Boolean {
        return other is CapabilityPin
    }

    override fun CompoundTag.serialize(registries: HolderLookup.Provider) {
        put("items", items.serializeNBT(registries))
        put("energy", energy.serializeNBT(registries))
        if (fluidCapacity > 0) put("fluid", fluid.writeToNBT(registries, CompoundTag()))
    }

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) {
        loadItems(registries, getCompound("items"))
        get("energy")?.let { energy.deserializeNBT(registries, it) }
        if (fluidCapacity > 0 && contains("fluid")) fluid.readFromNBT(registries, getCompound("fluid"))
    }

    override fun copyStateFrom(other: StatefulPin, registries: HolderLookup.Provider) {
        if (other !is StorePin) return
        loadItems(registries, other.items.serializeNBT(registries))
        energy.deserializeNBT(registries, other.energy.serializeNBT(registries))
        fluid.fluid = other.fluid.fluid.copy()
    }

    /**
     * Reads saved items without letting the save shrink the buffer: ItemStackHandler takes its size from the save,
     * a node saved with fewer slots (an older version) keeps the slots it has now.
     */
    private fun loadItems(registries: HolderLookup.Provider, tag: CompoundTag) {
        val size = items.slots
        items.deserializeNBT(registries, tag)
        if (items.slots >= size) return
        val saved = (0 until items.slots).map { items.getStackInSlot(it) }
        items.setSize(size)
        saved.forEachIndexed { slot, stack -> items.setStackInSlot(slot, stack) }
    }

    override fun clearState(registries: HolderLookup.Provider) {
        for (slot in 0 until items.slots) items.setStackInSlot(slot, ItemStack.EMPTY)
        energy.deserializeNBT(registries, IntTag.valueOf(0))
        fluid.fluid = FluidStack.EMPTY
    }

    /**
     * How many items like a stack the owner of this buffer can deliver right now in all (Insert: what its targets
     * accept), null for no limit. Not saved: the owning node sets it.
     */
    var demand: ((ItemStack) -> Int)? = null

    /** What fills this buffer goes through here: with a [demand] it takes only what can be delivered **/
    fun intake(): IItemHandler {
        val limit = demand ?: return this
        return object : IItemHandler {
            override fun getSlots() = 1
            override fun getStackInSlot(slot: Int): ItemStack = ItemStack.EMPTY
            override fun getSlotLimit(slot: Int) = Int.MAX_VALUE
            override fun isItemValid(slot: Int, stack: ItemStack) = true
            override fun extractItem(slot: Int, amount: Int, simulate: Boolean): ItemStack = ItemStack.EMPTY
            override fun insertItem(slot: Int, stack: ItemStack, simulate: Boolean): ItemStack {
                if (stack.isEmpty) return stack
                val buffered = (0 until items.slots).sumOf {
                    val held = items.getStackInSlot(it)
                    if (ItemStack.isSameItemSameComponents(held, stack)) held.count else 0
                }
                val allowed = minOf(stack.count, limit(stack.copy()) - buffered)
                if (allowed <= 0) return stack
                val rest = ItemHandlerHelper.insertItem(this@StorePin, stack.copyWithCount(allowed), simulate)
                return stack.copyWithCount(stack.count - allowed + rest.count)
            }
        }
    }

    /** True when no slot holds an item **/
    fun holdsNoItems(): Boolean = (0 until items.slots).all { items.getStackInSlot(it).isEmpty }

    override fun takeItems(): List<ItemStack> {
        val taken = ArrayList<ItemStack>()
        for (slot in 0 until items.slots) {
            val stack = items.getStackInSlot(slot)
            if (!stack.isEmpty) taken += stack.copy()
            items.setStackInSlot(slot, ItemStack.EMPTY)
        }
        return taken
    }

    override fun getSlots(): Int = items.slots

    override fun getStackInSlot(slot: Int): ItemStack = items.getStackInSlot(slot)

    override fun insertItem(slot: Int, stack: ItemStack, simulate: Boolean): ItemStack =
        items.insertItem(slot, stack, simulate)

    override fun extractItem(slot: Int, amount: Int, simulate: Boolean): ItemStack =
        items.extractItem(slot, amount, simulate)

    override fun getSlotLimit(slot: Int): Int = items.getSlotLimit(slot)

    override fun isItemValid(slot: Int, stack: ItemStack): Boolean = items.isItemValid(slot, stack)

    override fun receiveEnergy(maxReceive: Int, simulate: Boolean): Int = energy.receiveEnergy(maxReceive, simulate)

    override fun extractEnergy(maxExtract: Int, simulate: Boolean): Int = energy.extractEnergy(maxExtract, simulate)

    override fun getEnergyStored(): Int = energy.energyStored

    override fun getMaxEnergyStored(): Int = energy.maxEnergyStored

    override fun canExtract(): Boolean = energy.canExtract()

    override fun canReceive(): Boolean = energy.canReceive()

    override fun getTanks(): Int = if (fluidCapacity > 0) 1 else 0

    override fun getFluidInTank(tank: Int): FluidStack = if (fluidCapacity > 0) fluid.fluid else FluidStack.EMPTY

    override fun getTankCapacity(tank: Int): Int = fluidCapacity

    override fun isFluidValid(tank: Int, stack: FluidStack): Boolean = fluidCapacity > 0

    override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction): Int =
        if (fluidCapacity > 0) fluid.fill(resource, action) else 0

    override fun drain(resource: FluidStack, action: IFluidHandler.FluidAction): FluidStack =
        if (fluidCapacity > 0) fluid.drain(resource, action) else FluidStack.EMPTY

    override fun drain(maxDrain: Int, action: IFluidHandler.FluidAction): FluidStack =
        if (fluidCapacity > 0) fluid.drain(maxDrain, action) else FluidStack.EMPTY
}
