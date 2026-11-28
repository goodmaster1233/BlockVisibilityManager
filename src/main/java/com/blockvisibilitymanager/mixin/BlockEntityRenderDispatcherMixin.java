package com.blockvisibilitymanager.mixin;

import com.blockvisibilitymanager.visibility.RenderVisibility;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Skips block entity renderers (chests, signs, banners, beds, skulls, modded BERs...) of hidden blocks in the world.
 * Chunk meshing already stops collecting hidden block entities; this hook additionally covers renderers driven from
 * elsewhere (the Sodium block entity pass, the Iris shadow pass, other mods). GUI/inventory item rendering goes through
 * {@code renderItem}, which is not affected, so icons stay visible.
 */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityRenderDispatcherMixin {
    @Inject(method = "render(Lnet/minecraft/world/level/block/entity/BlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V",
            at = @At("HEAD"), cancellable = true)
    private void bvm$skipHiddenBlockEntity(BlockEntity blockEntity, float partialTick, PoseStack poseStack,
                                           MultiBufferSource bufferSource, CallbackInfo ci) {
        if (RenderVisibility.isHidden(blockEntity.getBlockState())) {
            ci.cancel();
        }
    }
}
