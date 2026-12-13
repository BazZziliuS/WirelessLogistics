package org.cloudea.wirelesslogistics.integration.jei

import net.minecraft.client.Minecraft
import net.minecraft.world.item.ItemStack
import net.neoforged.fml.ModList

/**
 * Recipes and uses of items shown in the editor (R / U, like in JEI). JEI is optional: its classes are only
 * touched in [JeiPlugin], which JEI itself loads.
 */
object JeiCompat {
    val isLoaded: Boolean by lazy { ModList.get()?.isLoaded("jei") ?: false }

    /** Set by [JeiPlugin] once JEI is ready **/
    internal var show: ((ItemStack, Boolean) -> Unit)? = null

    val isAvailable: Boolean get() = show != null

    /**
     * Opens JEI on the recipes ([uses] false) or uses of [stack]. Runs after the current frame: JEI replaces the
     * editor screen, which must not go away in the middle of drawing.
     */
    fun open(stack: ItemStack, uses: Boolean) {
        val show = show ?: return
        if (stack.isEmpty) return
        Minecraft.getInstance().tell { show(stack, uses) }
    }
}
