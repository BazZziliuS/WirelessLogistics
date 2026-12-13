package org.cloudea.wirelesslogistics.integration.jei

import mezz.jei.api.IModPlugin
import mezz.jei.api.JeiPlugin
import mezz.jei.api.constants.VanillaTypes
import mezz.jei.api.recipe.RecipeIngredientRole
import mezz.jei.api.registration.IRecipeRegistration
import mezz.jei.api.runtime.IJeiRuntime
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
import org.cloudea.wirelesslogistics.WirelessLogistics
import org.cloudea.wirelesslogistics.registry.ModItems

@JeiPlugin
class WirelessLogisticsJeiPlugin : IModPlugin {
    // JEI asks for this while the mods are still being constructed, on its own thread: touching the
    // WirelessLogistics object there would construct our mod from the wrong mod container
    override fun getPluginUid(): ResourceLocation = ResourceLocation.fromNamespaceAndPath(WirelessLogistics.MOD_ID, "jei")

    override fun registerRecipes(registration: IRecipeRegistration) {
        registration.addIngredientInfo(
            ItemStack(ModItems.CONTROLLER.get()), VanillaTypes.ITEM_STACK,
            Component.translatable("jei.wirelesslogistics.controller")
        )
    }

    override fun onRuntimeAvailable(runtime: IJeiRuntime) {
        JeiCompat.show = { stack, uses ->
            val role = if (uses) RecipeIngredientRole.INPUT else RecipeIngredientRole.OUTPUT
            runtime.recipesGui.show(runtime.jeiHelpers.focusFactory.createFocus(role, VanillaTypes.ITEM_STACK, stack))
        }
    }

    override fun onRuntimeUnavailable() {
        JeiCompat.show = null
    }
}
