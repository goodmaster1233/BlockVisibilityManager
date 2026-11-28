package com.blockvisibilitymanager.visibility;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class OpacityTest {
    @Test
    void fullOpacityRendersNormally() {
        assertEquals(RenderMode.NORMAL, Opacity.toRenderMode(100));
        assertEquals(RenderMode.NORMAL, Opacity.toRenderMode(250));
    }

    @Test
    void zeroOpacityIsHidden() {
        assertEquals(RenderMode.HIDDEN, Opacity.toRenderMode(0));
        assertEquals(RenderMode.HIDDEN, Opacity.toRenderMode(-5));
    }

    @Test
    void partialOpacityFallsBackToNearestSupportedLevel() {
        assertFalse(Opacity.PARTIAL_TRANSPARENCY_SUPPORTED);
        assertEquals(RenderMode.HIDDEN, Opacity.toRenderMode(25));
        assertEquals(RenderMode.NORMAL, Opacity.toRenderMode(50));
        assertEquals(RenderMode.NORMAL, Opacity.toRenderMode(75));
    }

    @Test
    void disabledEntryIsEffectivelyVisible() {
        BlockVisibility entry = new BlockVisibility(0, false);
        assertEquals(100, entry.effectiveOpacity());
        assertEquals(RenderMode.NORMAL, entry.effectiveRenderMode());
        assertEquals(RenderMode.HIDDEN, entry.withEnabled(true).effectiveRenderMode());
    }

    @Test
    void opacityIsClamped() {
        assertEquals(100, new BlockVisibility(400, true).opacity());
        assertEquals(0, new BlockVisibility(-1, true).opacity());
    }
}
