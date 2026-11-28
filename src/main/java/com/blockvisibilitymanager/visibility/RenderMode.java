package com.blockvisibilitymanager.visibility;

/**
 * How the renderer should treat a block type. This is the value the rendering hooks look at; it is derived from a
 * per-block opacity percentage so that partial transparency can be added later without changing the hooks' contract.
 *
 * <ul>
 *     <li>{@link #NORMAL} - render exactly like vanilla (opacity 100%).</li>
 *     <li>{@link #HIDDEN} - remove from client rendering entirely (opacity 0%).</li>
 *     <li>{@link #TRANSLUCENT} - reserved for a future release (opacity 1-99%). Not produced by this version; see
 *     {@link Opacity#toRenderMode(int)}.</li>
 * </ul>
 */
public enum RenderMode {
    NORMAL((byte) 0),
    HIDDEN((byte) 1),
    TRANSLUCENT((byte) 2);

    public static final byte NORMAL_ID = 0;
    public static final byte HIDDEN_ID = 1;
    public static final byte TRANSLUCENT_ID = 2;

    private final byte id;

    RenderMode(byte id) {
        this.id = id;
    }

    public byte id() {
        return id;
    }

    public static RenderMode byId(byte id) {
        return switch (id) {
            case HIDDEN_ID -> HIDDEN;
            case TRANSLUCENT_ID -> TRANSLUCENT;
            default -> NORMAL;
        };
    }
}
