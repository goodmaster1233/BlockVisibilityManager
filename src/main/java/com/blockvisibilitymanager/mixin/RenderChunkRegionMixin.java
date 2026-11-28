package com.blockvisibilitymanager.mixin;

import com.blockvisibilitymanager.visibility.HiddenBlockLighting;
import com.blockvisibilitymanager.visibility.RenderVisibility;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.chunk.RenderChunk;
import net.minecraft.client.renderer.chunk.RenderChunkRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Vanilla chunk meshing reads every block through this per-rebuild snapshot ({@code SectionCompiler.compile}), and so do
 * face culling ({@code Block.shouldRenderFace}), ambient occlusion and the cave-culling visibility graph. Making hidden
 * blocks read as air here therefore:
 * <ul>
 *     <li>removes their model and block-entity renderer from the mesh,</li>
 *     <li>lets neighbouring faces render (no x-ray holes, no occlusion by hidden blocks),</li>
 *     <li>removes their ambient-occlusion shadow on neighbours,</li>
 *     <li>keeps normal culling between visible blocks untouched.</li>
 * </ul>
 * The snapshot is client-side only; the real level data is never changed.
 */
@Mixin(RenderChunkRegion.class)
public abstract class RenderChunkRegionMixin implements BlockAndTintGetter, HiddenBlockLighting.RawLightView {
    @Shadow
    @Final
    protected Level level;

    @Shadow
    @Final
    protected RenderChunk[] chunks;

    @Shadow
    @Final
    private int minChunkX;

    @Shadow
    @Final
    private int minChunkZ;

    /** Scratch positions; a region is only ever used by the single worker thread that compiles its section. */
    @Unique
    private final BlockPos.MutableBlockPos bvm$statePos = new BlockPos.MutableBlockPos();

    @Unique
    private final BlockPos.MutableBlockPos bvm$lightPos = new BlockPos.MutableBlockPos();

    @ModifyReturnValue(method = "getBlockState", at = @At("RETURN"))
    private BlockState bvm$hideBlockState(BlockState original) {
        return RenderVisibility.filter(original);
    }

    /** getFluidState bypasses getBlockState in vanilla; route it through the filtered state when active. */
    @ModifyReturnValue(method = "getFluidState", at = @At("RETURN"))
    private FluidState bvm$hideFluidState(FluidState original, @Local(argsOnly = true) BlockPos pos) {
        return RenderVisibility.isActive() ? this.getBlockState(pos).getFluidState() : original;
    }

    /** Overrides the interface default to lift the light level inside hidden opaque blocks (see HiddenBlockLighting). */
    @Override
    public int getBrightness(LightLayer layer, BlockPos pos) {
        int raw = this.level.getLightEngine().getLayerListener(layer).getLightValue(pos);
        if (raw >= 15 || !RenderVisibility.isActive() || !bvm$isHiddenAt(pos.getX(), pos.getY(), pos.getZ())) {
            return raw;
        }
        return HiddenBlockLighting.estimate(this, layer, pos.getX(), pos.getY(), pos.getZ(), raw);
    }

    @Override
    public int getRawBrightness(BlockPos pos, int amount) {
        if (!RenderVisibility.isActive()) {
            return this.level.getLightEngine().getRawBrightness(pos, amount);
        }
        int sky = this.getBrightness(LightLayer.SKY, pos) - amount;
        int block = this.getBrightness(LightLayer.BLOCK, pos);
        return Math.max(block, sky);
    }

    /** Unadjusted light, straight from the light engine (what vanilla's region returns). */
    @Override
    public int bvm$rawLight(LightLayer layer, int x, int y, int z) {
        return this.level.getLightEngine().getLayerListener(layer).getLightValue(this.bvm$lightPos.set(x, y, z));
    }

    /** Reads the real (unfiltered) state from the snapshot; positions outside the snapshot count as not hidden. */
    @Override
    public boolean bvm$isHiddenAt(int x, int y, int z) {
        int dx = SectionPos.blockToSectionCoord(x) - this.minChunkX;
        int dz = SectionPos.blockToSectionCoord(z) - this.minChunkZ;
        if (dx < 0 || dx >= RenderChunkRegion.SIZE || dz < 0 || dz >= RenderChunkRegion.SIZE) {
            return false;
        }
        RenderChunk chunk = this.chunks[RenderChunkRegion.index(this.minChunkX, this.minChunkZ, this.minChunkX + dx, this.minChunkZ + dz)];
        return RenderVisibility.isHidden(chunk.getBlockState(this.bvm$statePos.set(x, y, z)));
    }
}
