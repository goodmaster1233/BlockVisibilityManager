package com.blockvisibilitymanager.mixin;

import com.blockvisibilitymanager.visibility.RenderVisibility;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Hidden blocks do not run their client-side ambient effects (leaf drips, spore blossoms, torch flames, ...). */
@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin {
    @WrapOperation(method = "doAnimateTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Block;animateTick(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V"))
    private void bvm$skipHiddenAnimateTick(Block block, BlockState state, Level level, BlockPos pos, RandomSource random,
                                           Operation<Void> original) {
        if (!RenderVisibility.isHidden(state)) {
            original.call(block, state, level, pos, random);
        }
    }
}
