package com.blockvisibilitymanager.mixin.compat.sodium;

import com.blockvisibilitymanager.visibility.HiddenBlockLighting;
import com.blockvisibilitymanager.visibility.RenderVisibility;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.caffeinemc.mods.sodium.client.world.LevelSlice;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Sodium compatibility (and therefore Iris, which renders terrain through Sodium).
 * <p>
 * Sodium does not use the vanilla {@code RenderChunkRegion}; its meshing task, block occlusion cache, fluid renderer and
 * smooth-lighting cache all read from its own snapshot, {@link LevelSlice}. Verified against Sodium 0.6.13 and 0.8.13
 * for NeoForge 1.21.1: every block state read funnels through {@code getBlockState(int, int, int)} (the BlockPos
 * overload and {@code getFluidState} delegate to it), and light is read from the slice's copied arrays via
 * {@code getBrightness} / {@code getRawBrightness}. Filtering those three methods gives the same behaviour as the
 * vanilla hook: hidden blocks are not meshed, neighbouring faces are exposed, no AO from hidden blocks, correct light.
 * <p>
 * This mixin is only applied when Sodium is installed (see {@code CompatMixinPlugin}).
 */
@Mixin(value = LevelSlice.class, remap = false)
public abstract class LevelSliceMixin implements HiddenBlockLighting.RawLightView {
    @Shadow
    @Final
    private BlockState[][] blockArrays;

    @Shadow
    @Final
    private DataLayer[][] lightArrays;

    @Shadow
    private int originBlockX;

    @Shadow
    private int originBlockY;

    @Shadow
    private int originBlockZ;

    @Shadow
    private BoundingBox volume;

    @Shadow
    public static int getLocalBlockIndex(int blockX, int blockY, int blockZ) {
        throw new AssertionError();
    }

    @Shadow
    public static int getLocalSectionIndex(int sectionX, int sectionY, int sectionZ) {
        throw new AssertionError();
    }

    @ModifyReturnValue(method = "getBlockState(III)Lnet/minecraft/world/level/block/state/BlockState;", at = @At("RETURN"))
    private BlockState bvm$hideBlockState(BlockState original) {
        return RenderVisibility.filter(original);
    }

    @ModifyReturnValue(method = "getBrightness", at = @At("RETURN"))
    private int bvm$adjustBrightness(int raw, @Local(argsOnly = true) LightLayer layer, @Local(argsOnly = true) BlockPos pos) {
        if (raw >= 15 || !RenderVisibility.isActive()) {
            return raw;
        }
        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();
        if (!bvm$isHiddenAt(x, y, z)) {
            return raw;
        }
        return HiddenBlockLighting.estimate(this, layer, x, y, z, raw);
    }

    @ModifyReturnValue(method = "getRawBrightness", at = @At("RETURN"))
    private int bvm$adjustRawBrightness(int original, @Local(argsOnly = true) BlockPos pos, @Local(argsOnly = true) int amount) {
        if (!RenderVisibility.isActive() || !bvm$isHiddenAt(pos.getX(), pos.getY(), pos.getZ())) {
            return original;
        }
        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();
        int sky = HiddenBlockLighting.estimate(this, LightLayer.SKY, x, y, z, bvm$rawLight(LightLayer.SKY, x, y, z));
        int block = HiddenBlockLighting.estimate(this, LightLayer.BLOCK, x, y, z, bvm$rawLight(LightLayer.BLOCK, x, y, z));
        return Math.max(block, sky - amount);
    }

    /** Unfiltered light lookup in the slice's copied light data (mirrors {@code LevelSlice#getBrightness}). */
    @Override
    public int bvm$rawLight(LightLayer layer, int x, int y, int z) {
        if (!this.volume.isInside(x, y, z)) {
            return 0;
        }
        int relX = x - this.originBlockX;
        int relY = y - this.originBlockY;
        int relZ = z - this.originBlockZ;
        DataLayer[] layers = this.lightArrays[getLocalSectionIndex(relX >> 4, relY >> 4, relZ >> 4)];
        DataLayer data = layers == null ? null : layers[layer.ordinal()];
        return data == null ? 0 : data.get(relX & 15, relY & 15, relZ & 15);
    }

    /** Unfiltered block state lookup (mirrors {@code LevelSlice#getBlockState(int, int, int)}). */
    @Override
    public boolean bvm$isHiddenAt(int x, int y, int z) {
        if (!this.volume.isInside(x, y, z)) {
            return false;
        }
        int relX = x - this.originBlockX;
        int relY = y - this.originBlockY;
        int relZ = z - this.originBlockZ;
        BlockState state = this.blockArrays[getLocalSectionIndex(relX >> 4, relY >> 4, relZ >> 4)]
                [getLocalBlockIndex(relX & 15, relY & 15, relZ & 15)];
        return state != null && RenderVisibility.isHidden(state);
    }
}
