package com.blockvisibilitymanager.visibility;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.common.world.AuxiliaryLightManager;
import org.jetbrains.annotations.Nullable;

/**
 * A read-only view of a level in which hidden blocks look like air (or their fluid). Used for one-off renders that
 * tesselate a single visible block directly against the live level - e.g. the block-breaking crack overlay - so that
 * their face culling and lighting agree with the chunk meshes.
 */
public final class FilteredBlockAndTintGetter implements BlockAndTintGetter, HiddenBlockLighting.RawLightView {
    private final BlockAndTintGetter delegate;

    public FilteredBlockAndTintGetter(BlockAndTintGetter delegate) {
        this.delegate = delegate;
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        return RenderVisibility.filter(delegate.getBlockState(pos));
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Nullable
    @Override
    public BlockEntity getBlockEntity(BlockPos pos) {
        return RenderVisibility.isHidden(delegate.getBlockState(pos)) ? null : delegate.getBlockEntity(pos);
    }

    @Override
    public int getBrightness(LightLayer layer, BlockPos pos) {
        int raw = delegate.getBrightness(layer, pos);
        if (raw >= 15 || !RenderVisibility.isHidden(delegate.getBlockState(pos))) {
            return raw;
        }
        return HiddenBlockLighting.estimate(this, layer, pos.getX(), pos.getY(), pos.getZ(), raw);
    }

    @Override
    public int bvm$rawLight(LightLayer layer, int x, int y, int z) {
        return delegate.getBrightness(layer, new BlockPos(x, y, z));
    }

    @Override
    public boolean bvm$isHiddenAt(int x, int y, int z) {
        return RenderVisibility.isHidden(delegate.getBlockState(new BlockPos(x, y, z)));
    }

    @Override
    public float getShade(Direction direction, boolean shade) {
        return delegate.getShade(direction, shade);
    }

    @Override
    public float getShade(float normalX, float normalY, float normalZ, boolean shade) {
        return delegate.getShade(normalX, normalY, normalZ, shade);
    }

    @Override
    public LevelLightEngine getLightEngine() {
        return delegate.getLightEngine();
    }

    @Override
    public int getBlockTint(BlockPos pos, ColorResolver colorResolver) {
        return delegate.getBlockTint(pos, colorResolver);
    }

    @Override
    public int getHeight() {
        return delegate.getHeight();
    }

    @Override
    public int getMinBuildHeight() {
        return delegate.getMinBuildHeight();
    }

    @Override
    public ModelData getModelData(BlockPos pos) {
        return delegate.getModelData(pos);
    }

    @Nullable
    @Override
    public AuxiliaryLightManager getAuxLightManager(ChunkPos pos) {
        return delegate.getAuxLightManager(pos);
    }
}
