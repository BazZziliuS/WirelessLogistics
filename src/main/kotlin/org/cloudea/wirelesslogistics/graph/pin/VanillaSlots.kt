package org.cloudea.wirelesslogistics.graph.pin

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.crafting.RecipeManager
import net.minecraft.world.item.crafting.RecipeType
import net.minecraft.world.item.crafting.SingleRecipeInput
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.BlastFurnaceBlockEntity
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity
import net.minecraft.world.level.block.entity.FurnaceBlockEntity
import net.minecraft.world.level.block.entity.SmokerBlockEntity
import net.neoforged.neoforge.capabilities.Capabilities
import net.neoforged.neoforge.items.IItemHandler
import net.neoforged.neoforge.items.wrapper.InvWrapper

/**
 * Vanilla blocks whose sides give different slots, so that a link through any side takes from and puts into the
 * right slot:
 *
 * - furnace, blast furnace, smoker: Extract takes the result (not the input or the fuel), Insert puts what can be
 *   smelted into the input and fuel into the fuel slot. An item that is both (logs) goes where the side says:
 *   the top is the input, the other sides the fuel. Items the furnace can neither smelt nor burn are refused;
 * - brewing stand: Extract takes the bottles once nothing is brewing in them, Insert puts bottles into the bottle
 *   slots and ingredients into the ingredient slot; blaze powder goes in as fuel, through the top as an ingredient;
 * - composter: Insert fills it, Extract takes the bone meal;
 * - Create's basin: Extract takes the results, not the ingredients (see CreateSlots).
 *
 * Machines of other mods keep their own side configuration and are not changed: Mekanism, AE2, Draconic Evolution
 * and Create's other blocks already give out only their results.
 */
internal object VanillaSlots {
    fun extractView(level: Level, pos: BlockPos, entity: BlockEntity?): IItemHandler? = when {
        isFurnace(entity) -> level.getCapability(Capabilities.ItemHandler.BLOCK, pos, Direction.DOWN)
        entity?.javaClass == BrewingStandBlockEntity::class.java -> BrewingStandOutput(level, entity as BrewingStandBlockEntity)
        level.getBlockState(pos).`is`(Blocks.COMPOSTER) -> level.getCapability(Capabilities.ItemHandler.BLOCK, pos, Direction.DOWN)
        org.cloudea.wirelesslogistics.integration.create.CreateCompat.isLoaded ->
            org.cloudea.wirelesslogistics.integration.create.CreateSlots.extractView(entity)
        else -> null
    }

    fun insertView(level: Level, pos: BlockPos, face: Direction?, entity: BlockEntity?): IItemHandler? = when {
        isFurnace(entity) -> FurnaceInput(level, entity!!, face)
        entity?.javaClass == BrewingStandBlockEntity::class.java -> BrewingStandInput(level, entity as BrewingStandBlockEntity, face)
        level.getBlockState(pos).`is`(Blocks.COMPOSTER) -> level.getCapability(Capabilities.ItemHandler.BLOCK, pos, Direction.UP)
        else -> null
    }

    // only the vanilla classes: a mod's furnace may have other slots
    private fun isFurnace(entity: BlockEntity?) = entity != null && recipeType(entity) != null

    private fun recipeType(entity: BlockEntity) = when (entity.javaClass) {
        FurnaceBlockEntity::class.java -> RecipeType.SMELTING
        BlastFurnaceBlockEntity::class.java -> RecipeType.BLASTING
        SmokerBlockEntity::class.java -> RecipeType.SMOKING
        else -> null
    }

    // Recipe lookups are not cheap and an Insert asks for every slot of every event: the answers are kept until
    // the recipes are reloaded (a reload makes a new RecipeManager)
    private var cachedFor: RecipeManager? = null
    private val smeltable = HashMap<Pair<RecipeType<*>, Item>, Boolean>()

    private fun canSmelt(level: Level, type: RecipeType<out net.minecraft.world.item.crafting.AbstractCookingRecipe>, stack: ItemStack): Boolean {
        val recipes = level.recipeManager
        if (cachedFor !== recipes) {
            cachedFor = recipes
            smeltable.clear()
        }
        return smeltable.getOrPut(type to stack.item) {
            recipes.getRecipeFor(type, SingleRecipeInput(stack), level).isPresent
        }
    }

    /** Furnace slots 0 (input) and 1 (fuel), filled by what the item is **/
    private class FurnaceInput(val level: Level, val furnace: BlockEntity, val face: Direction?) : IItemHandler {
        private val container = furnace as net.minecraft.world.Container
        private val slots = InvWrapper(container)
        private val type = recipeType(furnace)!!

        private fun allowed(slot: Int, stack: ItemStack): Boolean {
            val smelts = canSmelt(level, type, stack)
            val fuel = stack.getBurnTime(type) > 0
            return when (slot) {
                0 -> smelts && (face == Direction.UP || !fuel)
                // an empty bucket is accepted too, vanilla gives it back once the lava has burnt
                1 -> container.canPlaceItem(1, stack) && (face != Direction.UP || !smelts)
                else -> false
            }
        }

        override fun getSlots() = 2
        override fun getStackInSlot(slot: Int): ItemStack = container.getItem(slot)
        override fun insertItem(slot: Int, stack: ItemStack, simulate: Boolean): ItemStack =
            if (stack.isEmpty || !allowed(slot, stack)) stack else slots.insertItem(slot, stack, simulate)
        override fun extractItem(slot: Int, amount: Int, simulate: Boolean): ItemStack = ItemStack.EMPTY
        override fun getSlotLimit(slot: Int) = slots.getSlotLimit(slot)
        override fun isItemValid(slot: Int, stack: ItemStack) = allowed(slot, stack)
    }

    /** Brewing stand slots 0-2 (bottles), 3 (ingredient) and 4 (fuel) **/
    private class BrewingStandInput(val level: Level, stand: BrewingStandBlockEntity, val face: Direction?) : IItemHandler {
        private val container = stand
        private val slots = InvWrapper(stand)

        private fun allowed(slot: Int, stack: ItemStack): Boolean {
            if (!container.canPlaceItem(slot, stack)) return false
            val blazePowder = stack.`is`(Items.BLAZE_POWDER)
            return when (slot) {
                in 0..2 -> true
                3 -> !blazePowder || face == Direction.UP
                4 -> face != Direction.UP
                else -> false
            }
        }

        override fun getSlots() = 5
        override fun getStackInSlot(slot: Int): ItemStack = container.getItem(slot)
        override fun insertItem(slot: Int, stack: ItemStack, simulate: Boolean): ItemStack =
            if (stack.isEmpty || !allowed(slot, stack)) stack else slots.insertItem(slot, stack, simulate)
        override fun extractItem(slot: Int, amount: Int, simulate: Boolean): ItemStack = ItemStack.EMPTY
        override fun getSlotLimit(slot: Int) = slots.getSlotLimit(slot)
        override fun isItemValid(slot: Int, stack: ItemStack) = allowed(slot, stack)
    }

    /** The bottle slots of a brewing stand, a bottle can be taken once the ingredient does not brew it any more **/
    private class BrewingStandOutput(val level: Level, val stand: BrewingStandBlockEntity) : IItemHandler {
        private val slots = InvWrapper(stand)

        private fun brewing(slot: Int): Boolean {
            val ingredient = stand.getItem(3)
            return !ingredient.isEmpty && level.potionBrewing().hasMix(stand.getItem(slot), ingredient)
        }

        override fun getSlots() = 3
        override fun getStackInSlot(slot: Int): ItemStack = stand.getItem(slot)
        // only to give back what an insert could not take after all
        override fun insertItem(slot: Int, stack: ItemStack, simulate: Boolean): ItemStack = slots.insertItem(slot, stack, simulate)
        override fun extractItem(slot: Int, amount: Int, simulate: Boolean): ItemStack =
            if (brewing(slot)) ItemStack.EMPTY else slots.extractItem(slot, amount, simulate)
        override fun getSlotLimit(slot: Int) = slots.getSlotLimit(slot)
        override fun isItemValid(slot: Int, stack: ItemStack) = false
    }
}
