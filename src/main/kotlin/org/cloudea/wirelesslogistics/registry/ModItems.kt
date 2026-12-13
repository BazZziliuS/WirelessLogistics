package org.cloudea.wirelesslogistics.registry

import net.minecraft.core.registries.Registries
import net.minecraft.world.item.Item
import net.neoforged.neoforge.registries.DeferredHolder
import net.neoforged.neoforge.registries.DeferredRegister
import org.cloudea.wirelesslogistics.WirelessLogistics
import org.cloudea.wirelesslogistics.item.ControllerBlockItem

object ModItems {
    val REGISTER: DeferredRegister<Item> = DeferredRegister.create(Registries.ITEM, WirelessLogistics.MOD_ID)

    val CONTROLLER: DeferredHolder<Item, ControllerBlockItem> =
        REGISTER.register("logistics_controller") { -> ControllerBlockItem(ModBlocks.CONTROLLER.get()) }

    init {
        // The block was called quantum_block before, keep worlds that still contain it working
        REGISTER.addAlias(WirelessLogistics.id("quantum_block"), WirelessLogistics.id("logistics_controller"))
    }
}
