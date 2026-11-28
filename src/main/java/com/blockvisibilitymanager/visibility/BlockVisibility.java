package com.blockvisibilitymanager.visibility;

/**
 * One entry in a visibility profile: the opacity configured for a block type and whether the entry is currently
 * switched on (the per-entry toggle in the "Hidden Blocks" panel). An entry that is switched off is kept in the profile
 * but has no effect on rendering.
 *
 * @param opacity percentage, see {@link Opacity}
 * @param enabled whether the entry currently applies
 */
public record BlockVisibility(int opacity, boolean enabled) {
    public static final BlockVisibility HIDDEN = new BlockVisibility(Opacity.INVISIBLE, true);

    public BlockVisibility {
        opacity = Opacity.clamp(opacity);
    }

    /** The opacity this entry effectively requests (100 when the entry is switched off). */
    public int effectiveOpacity() {
        return enabled ? opacity : Opacity.VISIBLE;
    }

    public RenderMode effectiveRenderMode() {
        return Opacity.toRenderMode(effectiveOpacity());
    }

    public BlockVisibility withEnabled(boolean value) {
        return value == enabled ? this : new BlockVisibility(opacity, value);
    }

    public BlockVisibility withOpacity(int value) {
        return new BlockVisibility(value, enabled);
    }
}
