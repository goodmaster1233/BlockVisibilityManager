package com.blockvisibilitymanager.visibility;

/**
 * Opacity is stored as an integer percentage (0 = invisible, 100 = fully visible) everywhere: in profiles, in the
 * config file and in the visibility manager. Only the conversion to a {@link RenderMode} decides what the renderer can
 * actually do, which keeps the door open for real partial transparency later.
 */
public final class Opacity {
    public static final int INVISIBLE = 0;
    public static final int MOSTLY_TRANSPARENT = 25;
    public static final int SEMI_TRANSPARENT = 50;
    public static final int MOSTLY_VISIBLE = 75;
    public static final int VISIBLE = 100;

    /** Levels a future transparency slider would snap to. */
    public static final int[] PRESET_LEVELS = {INVISIBLE, MOSTLY_TRANSPARENT, SEMI_TRANSPARENT, MOSTLY_VISIBLE, VISIBLE};

    /**
     * Whether this build can render partial opacity. When this becomes {@code true}, {@link #toRenderMode(int)} starts
     * returning {@link RenderMode#TRANSLUCENT} and the renderer handles the extra mode.
     */
    public static final boolean PARTIAL_TRANSPARENCY_SUPPORTED = false;

    private Opacity() {
    }

    public static int clamp(int opacity) {
        return Math.max(INVISIBLE, Math.min(VISIBLE, opacity));
    }

    /**
     * Maps a stored opacity to what the renderer should do. Values written by a future version (e.g. 25 or 75) are
     * preserved in the config but rendered at the nearest level this version supports.
     */
    public static RenderMode toRenderMode(int opacity) {
        int clamped = clamp(opacity);
        if (clamped >= VISIBLE) {
            return RenderMode.NORMAL;
        }
        if (clamped <= INVISIBLE) {
            return RenderMode.HIDDEN;
        }
        if (PARTIAL_TRANSPARENCY_SUPPORTED) {
            return RenderMode.TRANSLUCENT;
        }
        return clamped < SEMI_TRANSPARENT ? RenderMode.HIDDEN : RenderMode.NORMAL;
    }
}
