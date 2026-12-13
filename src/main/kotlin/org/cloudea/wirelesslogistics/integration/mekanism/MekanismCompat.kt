package org.cloudea.wirelesslogistics.integration.mekanism

import net.minecraft.core.Direction
import net.minecraft.resources.ResourceLocation
import net.neoforged.fml.ModList
import net.neoforged.neoforge.capabilities.BlockCapability

/**
 * Optional Mekanism support: chemicals (gases, infusion types, pigments, slurries), like XNet Gases.
 * Only [isLoaded] may be touched when Mekanism is absent, everything else of this package needs its classes.
 */
object MekanismCompat {
    const val MOD_ID = "mekanism"

    val isLoaded: Boolean by lazy { ModList.get()?.isLoaded(MOD_ID) ?: false }
}

/**
 * Mekanism's chemical block capability. Capabilities are looked up by name, so this is the same object Mekanism
 * registers, without touching Mekanism's internal (non-API) classes.
 */
internal object ChemicalCapability {
    val BLOCK: BlockCapability<mekanism.api.chemical.IChemicalHandler, Direction?> = BlockCapability.createSided(
        ResourceLocation.fromNamespaceAndPath(MekanismCompat.MOD_ID, "chemical_handler"),
        mekanism.api.chemical.IChemicalHandler::class.java
    )
}
