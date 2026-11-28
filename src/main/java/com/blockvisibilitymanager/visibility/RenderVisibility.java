package com.blockvisibilitymanager.visibility;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/**
 * Hot-path queries used by the rendering hooks (vanilla and Sodium). These methods run on chunk-meshing worker threads
 * millions of times per second, so they:
 * <ul>
 *     <li>never parse registry IDs or touch collections - the render mode is a byte field on the {@link Block} object;</li>
 *     <li>bail out after a single volatile read when nothing is hidden or modifications are globally paused.</li>
 * </ul>
 * The rendering hooks only ever call into this class; they never talk to the GUI, profiles or config.
 */
public final class RenderVisibility {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    /**
     * {@code true} only while modifications are enabled <em>and</em> at least one block type has a non-normal render
     * mode. Written by {@link BlockVisibilityManager} on the client thread.
     */
    private static volatile boolean active;

    private RenderVisibility() {
    }

    public static boolean isActive() {
        return active;
    }

    static void setActive(boolean value) {
        active = value;
    }

    public static boolean isHidden(BlockState state) {
        return active && ((VisibilityHolder) state.getBlock()).bvm$getRenderMode() == RenderMode.HIDDEN_ID;
    }

    public static boolean isHidden(Block block) {
        return active && ((VisibilityHolder) block).bvm$getRenderMode() == RenderMode.HIDDEN_ID;
    }

    /**
     * Returns the state the chunk renderer should "see" at a position whose real state is {@code state}.
     * Hidden blocks become air, so every renderer feature that queries the snapshot - the block model, face culling of
     * neighbours, ambient occlusion, the cave-culling visibility graph and block entity collection - behaves as if the
     * block were not there. A hidden waterlogged block keeps its water.
     */
    public static BlockState filter(BlockState state) {
        if (!active) {
            return state;
        }
        if (((VisibilityHolder) state.getBlock()).bvm$getRenderMode() != RenderMode.HIDDEN_ID) {
            return state;
        }
        return replacementFor(state);
    }

    /** Replacement for a hidden state: its fluid (if any, and if that fluid is not hidden itself), otherwise air. */
    public static BlockState replacementFor(BlockState hiddenState) {
        FluidState fluid = hiddenState.getFluidState();
        if (!fluid.isEmpty()) {
            BlockState fluidBlock = fluid.createLegacyBlock();
            if (fluidBlock.getBlock() != hiddenState.getBlock()
                    && ((VisibilityHolder) fluidBlock.getBlock()).bvm$getRenderMode() != RenderMode.HIDDEN_ID) {
                return fluidBlock;
            }
        }
        return AIR;
    }
}
