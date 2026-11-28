package com.blockvisibilitymanager.mixin;

import com.blockvisibilitymanager.visibility.FilteredBlockAndTintGetter;
import com.blockvisibilitymanager.visibility.RenderVisibility;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The crack overlay of a <em>visible</em> block is tesselated directly against the live level, so without this its face
 * culling would still treat hidden neighbours as solid and leave the newly exposed faces without cracks. Rendering it
 * against a filtered view keeps it consistent with the chunk mesh.
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/block/BlockRenderDispatcher;renderBreakingTexture(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/BlockAndTintGetter;Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/neoforged/neoforge/client/model/data/ModelData;)V"))
    private void bvm$filterBreakingTexture(BlockRenderDispatcher dispatcher, BlockState state, BlockPos pos, BlockAndTintGetter level,
                                           PoseStack poseStack, VertexConsumer consumer, ModelData modelData, Operation<Void> original) {
        if (RenderVisibility.isActive()) {
            if (RenderVisibility.isHidden(state)) {
                return;
            }
            level = new FilteredBlockAndTintGetter(level);
        }
        original.call(dispatcher, state, pos, level, poseStack, consumer, modelData);
    }
}
