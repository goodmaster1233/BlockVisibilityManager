package com.blockvisibilitymanager.mixin;

import com.blockvisibilitymanager.visibility.RenderVisibility;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Suppresses particles that can be reliably attributed to a hidden block type:
 * <ul>
 *     <li>break particles ({@code destroy}),</li>
 *     <li>hit/crack particles while mining ({@code crack} and NeoForge's {@code addBlockHitEffects}),</li>
 *     <li>any particle created from a {@link BlockParticleOption} of a hidden state - sprinting/landing dust,
 *     falling dust, block markers and server-sent block particles.</li>
 * </ul>
 */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
    @Shadow
    protected ClientLevel level;

    @Inject(method = "destroy", at = @At("HEAD"), cancellable = true)
    private void bvm$skipDestroyParticles(BlockPos pos, BlockState state, CallbackInfo ci) {
        if (RenderVisibility.isHidden(state)) {
            ci.cancel();
        }
    }

    @Inject(method = "crack", at = @At("HEAD"), cancellable = true)
    private void bvm$skipCrackParticles(BlockPos pos, Direction side, CallbackInfo ci) {
        if (RenderVisibility.isActive() && this.level != null && RenderVisibility.isHidden(this.level.getBlockState(pos))) {
            ci.cancel();
        }
    }

    @Inject(method = "addBlockHitEffects", at = @At("HEAD"), cancellable = true)
    private void bvm$skipHitEffects(BlockPos pos, BlockHitResult target, CallbackInfo ci) {
        if (RenderVisibility.isActive() && this.level != null && RenderVisibility.isHidden(this.level.getBlockState(pos))) {
            ci.cancel();
        }
    }

    @Inject(method = "createParticle", at = @At("HEAD"), cancellable = true)
    private void bvm$skipBlockStateParticles(ParticleOptions options, double x, double y, double z,
                                             double xSpeed, double ySpeed, double zSpeed, CallbackInfoReturnable<Particle> cir) {
        if (options instanceof BlockParticleOption blockOption && RenderVisibility.isHidden(blockOption.getState())) {
            cir.setReturnValue(null);
        }
    }
}
