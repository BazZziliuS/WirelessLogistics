package org.cloudea.wirelesslogistics.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The preview of Building Gadgets 2 takes it for granted that an {@code EntityBlock} has a block entity in every state.
 * The top of the logistics controller has none, which the game allows, and the client crashed. The rest of the preview
 * copes with a missing block entity.
 */
@Pseudo
@Mixin(targets = "com.direwolf20.buildinggadgets2.util.FakeRenderingWorld")
abstract class FakeRenderingWorldMixin {
    @WrapWithCondition(
            method = "getBlockEntity",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/entity/BlockEntity;setLevel(Lnet/minecraft/world/level/Level;)V"),
            require = 0
    )
    private boolean wirelesslogistics$onlyWhenPresent(BlockEntity blockEntity, Level level) {
        return blockEntity != null;
    }
}
