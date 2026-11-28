package com.blockvisibilitymanager.visibility;

import net.minecraft.world.level.LightLayer;

/**
 * Lighting correction for positions occupied by hidden blocks.
 * <p>
 * The light engine stores 0 light inside opaque blocks (stone, moss, grass blocks...). When such a block is hidden, the
 * faces of its neighbours become visible and are lit by sampling light <em>at the hidden block's position</em>, which
 * would make them pitch black - "dark shading introduced by the hidden block". To avoid that, the light reported for a
 * hidden position is raised towards what light propagation would produce if the hidden blocks were air:
 * <ul>
 *     <li>sky light falls straight down through a column of hidden blocks without loss (like through air);</li>
 *     <li>otherwise light spreads from the brightest neighbour minus one, looking one extra step through hidden
 *     neighbours so thicker hidden volumes (e.g. an ore inside hidden stone) are lit too.</li>
 * </ul>
 * The estimate is bounded (a short column scan plus a depth-1 neighbour search) to keep meshing fast, and it is only
 * evaluated for hidden positions whose stored light is below 15. The real light data is never modified, and the
 * result is cached per position by the vanilla and Sodium light caches during a section rebuild.
 */
public final class HiddenBlockLighting {
    /** How far the straight-down sky scan looks up through hidden blocks. */
    private static final int MAX_SKY_SCAN = 16;

    /** Implemented by the chunk snapshots (vanilla region, Sodium slice, filtered level view). */
    public interface RawLightView {
        /** Unadjusted light value stored at the position. */
        int bvm$rawLight(LightLayer layer, int x, int y, int z);

        /** Whether the real block at the position is hidden (false outside the snapshot). */
        boolean bvm$isHiddenAt(int x, int y, int z);
    }

    private HiddenBlockLighting() {
    }

    public static int estimate(RawLightView view, LightLayer layer, int x, int y, int z, int raw) {
        return Math.max(raw, estimateAsAir(view, layer, x, y, z, 1));
    }

    private static int estimateAsAir(RawLightView view, LightLayer layer, int x, int y, int z, int depthLeft) {
        int best = 0;
        if (layer == LightLayer.SKY) {
            best = skyFromAbove(view, x, y, z);
            if (best >= 15) {
                return 15;
            }
        }
        best = Math.max(best, neighbour(view, layer, x, y + 1, z, depthLeft, true));
        if (best >= 14) {
            return best;
        }
        best = Math.max(best, neighbour(view, layer, x, y - 1, z, depthLeft, false));
        best = Math.max(best, neighbour(view, layer, x + 1, y, z, depthLeft, false));
        best = Math.max(best, neighbour(view, layer, x - 1, y, z, depthLeft, false));
        best = Math.max(best, neighbour(view, layer, x, y, z + 1, depthLeft, false));
        best = Math.max(best, neighbour(view, layer, x, y, z - 1, depthLeft, false));
        return best;
    }

    /** Light contributed to a position by one neighbour, if the position were air. */
    private static int neighbour(RawLightView view, LightLayer layer, int x, int y, int z, int depthLeft, boolean above) {
        int value = view.bvm$rawLight(layer, x, y, z);
        if (depthLeft > 0 && value < 15 && view.bvm$isHiddenAt(x, y, z)) {
            value = Math.max(value, estimateAsAir(view, layer, x, y, z, depthLeft - 1));
        }
        if (above && layer == LightLayer.SKY && value == 15) {
            return 15;
        }
        return value - 1;
    }

    /** Sky light arriving from straight above through a column of hidden blocks. */
    private static int skyFromAbove(RawLightView view, int x, int y, int z) {
        for (int step = 1; step <= MAX_SKY_SCAN; step++) {
            int yy = y + step;
            if (!view.bvm$isHiddenAt(x, yy, z)) {
                int sky = view.bvm$rawLight(LightLayer.SKY, x, yy, z);
                return sky == 15 ? 15 : Math.max(0, sky - step);
            }
        }
        return 0;
    }
}
