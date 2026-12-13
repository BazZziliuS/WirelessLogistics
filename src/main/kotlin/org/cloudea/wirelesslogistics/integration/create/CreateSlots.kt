package org.cloudea.wirelesslogistics.integration.create

import com.simibubi.create.content.processing.basin.BasinBlockEntity
import net.minecraft.world.level.block.entity.BlockEntity
import net.neoforged.neoforge.items.IItemHandler

/**
 * Create blocks whose item handler also gives out what they still have to process. Only loaded when Create is
 * (see VanillaSlots).
 */
internal object CreateSlots {
    /** A basin gives its ingredients and its results through every side: Extract takes the results only **/
    fun extractView(entity: BlockEntity?): IItemHandler? = (entity as? BasinBlockEntity)?.outputInventory
}
