package org.cloudea.wirelesslogistics.registry

import net.minecraft.core.registries.Registries
import net.minecraft.world.level.block.Block
import net.neoforged.neoforge.registries.DeferredHolder
import net.neoforged.neoforge.registries.DeferredRegister
import org.cloudea.wirelesslogistics.WirelessLogistics
import org.cloudea.wirelesslogistics.block.ControllerBlock

object ModBlocks {
    val REGISTER: DeferredRegister<Block> = DeferredRegister.create(Registries.BLOCK, WirelessLogistics.MOD_ID)

    val CONTROLLER: DeferredHolder<Block, ControllerBlock> = REGISTER.register("logistics_controller", ::ControllerBlock)

    init {
        // The block was called quantum_block before, keep worlds that still contain it working
        REGISTER.addAlias(WirelessLogistics.id("quantum_block"), WirelessLogistics.id("logistics_controller"))
    }
}
