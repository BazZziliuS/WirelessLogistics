package org.cloudea.wirelesslogistics.integration.mekanism

import mekanism.api.MekanismAPI

/**
 * The chemicals of Mekanism for the picker of a Filter: loaded only when Mekanism is, so the editor does not need
 * it. Names are in the language of the game, as a Filter matching names sees them.
 */
internal object ChemicalNames {
    /** Every chemical but the empty one: id to name **/
    fun all(): List<Pair<String, String>> = MekanismAPI.CHEMICAL_REGISTRY.entrySet()
        .filter { (_, chemical) -> !chemical.isEmptyType }
        .map { (key, chemical) -> key.location().toString() to chemical.textComponent.string }

    /** Every chemical tag: id to the names of its chemicals **/
    fun tags(): List<Pair<String, String>> = MekanismAPI.CHEMICAL_REGISTRY.tags.toList()
        .map { pair -> pair.first.location().toString() to pair.second.take(16).joinToString(" ") { it.value().textComponent.string } }
}
