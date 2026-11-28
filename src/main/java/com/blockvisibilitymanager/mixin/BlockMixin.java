package com.blockvisibilitymanager.mixin;

import com.blockvisibilitymanager.visibility.VisibilityHolder;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Adds the per-block render mode fields read by the rendering hooks. Both fields default to 0, which means
 * {@link com.blockvisibilitymanager.visibility.RenderMode#NORMAL}, so no constructor injection is needed.
 */
@Mixin(Block.class)
public abstract class BlockMixin implements VisibilityHolder {
    @Unique
    private byte bvm$renderMode;
    @Unique
    private byte bvm$opacity;

    @Override
    public byte bvm$getRenderMode() {
        return this.bvm$renderMode;
    }

    @Override
    public byte bvm$getOpacity() {
        return this.bvm$opacity;
    }

    @Override
    public void bvm$setVisibility(byte renderMode, byte opacity) {
        this.bvm$opacity = opacity;
        this.bvm$renderMode = renderMode;
    }
}
