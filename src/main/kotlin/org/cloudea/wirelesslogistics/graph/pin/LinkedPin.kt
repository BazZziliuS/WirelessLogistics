package org.cloudea.wirelesslogistics.graph.pin

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.neoforged.neoforge.capabilities.BlockCapability
import net.neoforged.neoforge.capabilities.BlockCapabilityCache
import net.neoforged.neoforge.capabilities.Capabilities
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.energy.IEnergyStorage
import net.neoforged.neoforge.fluids.FluidStack
import net.neoforged.neoforge.fluids.capability.IFluidHandler
import net.neoforged.neoforge.items.IItemHandler
import org.cloudea.wirelesslogistics.access.OwnerPermissions
import org.cloudea.wirelesslogistics.config.ServerConfig
import org.cloudea.wirelesslogistics.graph.Type
import org.cloudea.wirelesslogistics.util.deserialize
import org.cloudea.wirelesslogistics.util.serialize

/**
 * Represents a real world block (entity), resolved through NeoForge block capabilities
 */
class LinkedPin(
    name: String = "itemstack",
    private val position: VarPin,
    private val faceIn: VarPin
) : Pin(name), CapabilityPin {
    private val lookups = HashMap<BlockCapability<*, Direction?>, CapabilityLookup<*>>(4)

    /**
     * Gets the capability linked to the position/face nodes
     */
    @Suppress("UNCHECKED_CAST")
    inline fun <reified T : Any> capability(): T? = when (T::class) {
        IItemHandler::class -> itemHandler as T?
        IEnergyStorage::class -> energyStorage as T?
        IFluidHandler::class -> fluidHandler as T?
        else -> null
    }

    val itemHandler: IItemHandler? get() = capability(Capabilities.ItemHandler.BLOCK)
    val energyStorage: IEnergyStorage? get() = capability(Capabilities.EnergyStorage.BLOCK)
    val fluidHandler: IFluidHandler? get() = capability(Capabilities.FluidHandler.BLOCK)

    /** The block this pin points at, null when the position is not set or out of reach (see [reachable]) **/
    val target: BlockPos?
        get() {
            if (position.type != Type.BLOCK_POS) return null
            return position<BlockPos>()
        }

    val face: Direction?
        get() = if (faceIn.type == Type.BLOCK_FACE) faceIn<Direction>() else null

    /** The level of the controller, null while it is not placed **/
    val level: Level? get() = world

    /**
     * Any block capability of the target, e.g. Mekanism chemicals. Never loads chunks and respects the
     * maximum link distance of the server config.
     */
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> capability(capability: BlockCapability<T, Direction?>): T? {
        val level = world ?: return null
        val block = target ?: return null
        if (!reachableNow(level, block)) return null
        val lookup = lookups.getOrPut(capability) { CapabilityLookup(capability) } as CapabilityLookup<T>
        // the capability cache itself notices removed blocks, it is asked every time
        return lookup.get(level, block, face)
    }

    /**
     * The block entity of the target, for mods whose blocks have no capability for what a node reads (Draconic
     * reactors). Same rules as [capability]: loaded chunks only, in range, allowed for the owner.
     */
    fun blockEntity(): net.minecraft.world.level.block.entity.BlockEntity? {
        val level = world ?: return null
        val block = target ?: return null
        if (!reachableNow(level, block)) return null
        return level.getBlockEntity(block)
    }

    private var reachableAt = Long.MIN_VALUE
    private var reachablePos: BlockPos? = null
    private var reachableAnswer = false

    /** [reachable], remembered for the rest of the game tick: a transfer asks for every slot **/
    private fun reachableNow(level: Level, block: BlockPos): Boolean {
        val now = level.gameTime
        if (reachableAt == now && reachablePos == block) return reachableAnswer
        reachableAnswer = reachable(level, block)
        reachableAt = now
        reachablePos = block
        return reachableAnswer
    }

    /**
     * Loaded, within [ServerConfig.maxLinkDistance] of the controller, and (on the server) a block the owner of
     * the controller may use, see [OwnerPermissions]
     */
    fun reachable(level: Level, block: BlockPos): Boolean {
        if (!level.isLoaded(block)) return false
        val tile = parent.graph.tile
        val range = ServerConfig.maxLinkDistance
        if (range > 0 && tile.blockPos.distSqr(block) > range.toDouble() * range) return false
        if (level is ServerLevel && !OwnerPermissions.allowed(level, tile.owner, block, face)) return false
        return true
    }

    /**
     * Caches the capability lookup on the server, where [BlockCapabilityCache] keeps it valid for us.
     */
    private class CapabilityLookup<T : Any>(val capability: BlockCapability<T, Direction?>) {
        private var cache: BlockCapabilityCache<T, Direction?>? = null

        fun get(level: Level, pos: BlockPos, face: Direction?): T? {
            if (level !is ServerLevel) return level.getCapability(capability, pos, face)
            var current = cache
            if (current == null || current.level() != level || current.pos() != pos || current.context() != face) {
                current = BlockCapabilityCache.create(capability, level, pos.immutable(), face)
                cache = current
            }
            return current.capability
        }
    }

    /**
     * This makes it so that only capability connectors can connect to capability connectors
     */
    override fun validate(other: Pin): Boolean {
        return other is CapabilityPin
    }

    //Serialization not required because we're linking to virtual in world objects dynamically
    override fun CompoundTag.serialize(registries: HolderLookup.Provider) = Unit

    override fun CompoundTag.deserialize(registries: HolderLookup.Provider) = Unit

    // the slots of vanilla blocks whose sides give different slots, see VanillaSlots
    override val extractSource: IItemHandler
        get() {
            val level = world ?: return this
            val block = target ?: return this
            if (!reachableNow(level, block)) return this
            return VanillaSlots.extractView(level, block, level.getBlockEntity(block)) ?: this
        }

    override val insertTarget: IItemHandler
        get() {
            val level = world ?: return this
            val block = target ?: return this
            if (!reachableNow(level, block)) return this
            return VanillaSlots.insertView(level, block, face, level.getBlockEntity(block)) ?: this
        }

    override fun getSlots(): Int = itemHandler?.slots ?: 0

    override fun getStackInSlot(slot: Int): ItemStack = itemHandler?.getStackInSlot(slot) ?: ItemStack.EMPTY

    override fun insertItem(slot: Int, stack: ItemStack, simulate: Boolean): ItemStack =
        itemHandler?.insertItem(slot, stack, simulate) ?: ItemStack.EMPTY

    override fun extractItem(slot: Int, amount: Int, simulate: Boolean): ItemStack =
        itemHandler?.extractItem(slot, amount, simulate) ?: ItemStack.EMPTY

    override fun getSlotLimit(slot: Int): Int = itemHandler?.getSlotLimit(slot) ?: 0

    override fun isItemValid(slot: Int, stack: ItemStack): Boolean = itemHandler?.isItemValid(slot, stack) ?: false

    override fun receiveEnergy(maxReceive: Int, simulate: Boolean): Int =
        energyStorage?.receiveEnergy(maxReceive, simulate) ?: 0

    override fun extractEnergy(maxExtract: Int, simulate: Boolean): Int =
        energyStorage?.extractEnergy(maxExtract, simulate) ?: 0

    override fun getEnergyStored(): Int = energyStorage?.energyStored ?: 0

    override fun getMaxEnergyStored(): Int = energyStorage?.maxEnergyStored ?: 0

    override fun canExtract(): Boolean = energyStorage?.canExtract() ?: false

    override fun canReceive(): Boolean = energyStorage?.canReceive() ?: false

    override fun getTanks(): Int = fluidHandler?.tanks ?: 0

    override fun getFluidInTank(tank: Int): FluidStack = fluidHandler?.getFluidInTank(tank) ?: FluidStack.EMPTY

    override fun getTankCapacity(tank: Int): Int = fluidHandler?.getTankCapacity(tank) ?: 0

    override fun isFluidValid(tank: Int, stack: FluidStack): Boolean = fluidHandler?.isFluidValid(tank, stack) ?: false

    override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction): Int =
        fluidHandler?.fill(resource, action) ?: 0

    override fun drain(resource: FluidStack, action: IFluidHandler.FluidAction): FluidStack =
        fluidHandler?.drain(resource, action) ?: FluidStack.EMPTY

    override fun drain(maxDrain: Int, action: IFluidHandler.FluidAction): FluidStack =
        fluidHandler?.drain(maxDrain, action) ?: FluidStack.EMPTY
}
