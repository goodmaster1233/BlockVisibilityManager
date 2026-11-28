package com.blockvisibilitymanager.visibility;

/**
 * Duck interface mixed into {@link net.minecraft.world.level.block.Block} (see
 * {@link com.blockvisibilitymanager.mixin.BlockMixin}). Storing the render mode directly on the block object makes the
 * hot-path lookup inside chunk meshing a single field read instead of a hash-map lookup or registry ID parse.
 * <p>
 * Only {@link BlockVisibilityManager} writes these values (on the client thread); render worker threads only read them.
 */
public interface VisibilityHolder {
    /** {@link RenderMode} id; defaults to {@link RenderMode#NORMAL_ID} (0) for every block. */
    byte bvm$getRenderMode();

    /** Opacity percentage for {@link RenderMode#TRANSLUCENT}; meaningless for the other modes. */
    byte bvm$getOpacity();

    void bvm$setVisibility(byte renderMode, byte opacity);
}
