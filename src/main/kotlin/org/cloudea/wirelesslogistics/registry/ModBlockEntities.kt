package org.cloudea.wirelesslogistics.registry

import net.minecraft.core.registries.Registries
import net.minecraft.world.level.block.entity.BlockEntityType
import net.neoforged.neoforge.registries.DeferredHolder
import net.neoforged.neoforge.registries.DeferredRegister
import org.cloudea.wirelesslogistics.WirelessLogistics
import org.cloudea.wirelesslogistics.block.entity.ControllerBlockEntity

object ModBlockEntities {
    val REGISTER: DeferredRegister<BlockEntityType<*>> =
        DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, WirelessLogistics.MOD_ID)

    @Suppress("DataFlowIssue") // the data fixer type is allowed to be null
    val CONTROLLER: DeferredHolder<BlockEntityType<*>, BlockEntityType<ControllerBlockEntity>> =
        REGISTER.register("logistics_controller") { ->
            BlockEntityType.Builder.of(::ControllerBlockEntity, ModBlocks.CONTROLLER.get()).build(null)
        }

    init {
        // The block was called quantum_block before, keep worlds that still contain it working
        REGISTER.addAlias(WirelessLogistics.id("quantum_block"), WirelessLogistics.id("logistics_controller"))
    }
}
