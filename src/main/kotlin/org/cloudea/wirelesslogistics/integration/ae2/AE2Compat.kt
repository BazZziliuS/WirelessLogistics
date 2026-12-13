package org.cloudea.wirelesslogistics.integration.ae2

import net.neoforged.fml.ModList

/** Applied Energistics 2 is optional: its classes are only touched through the nodes in this package **/
object AE2Compat {
    val isLoaded: Boolean by lazy { ModList.get()?.isLoaded("ae2") ?: false }
}
