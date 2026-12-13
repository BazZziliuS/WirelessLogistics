package org.cloudea.wirelesslogistics.integration.computercraft

import net.neoforged.fml.ModList
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent

/** CC: Tweaked is optional: its classes are only touched in [ControllerPeripheral] and [PeripheralRegistration] **/
object ComputerCraftCompat {
    val isLoaded: Boolean by lazy { ModList.get()?.isLoaded("computercraft") ?: false }

    fun registerCapabilities(event: RegisterCapabilitiesEvent) {
        if (isLoaded) PeripheralRegistration.register(event)
    }
}
