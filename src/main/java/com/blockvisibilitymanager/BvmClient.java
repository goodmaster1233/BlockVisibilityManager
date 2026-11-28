package com.blockvisibilitymanager;

import com.blockvisibilitymanager.config.ConfigManager;
import com.blockvisibilitymanager.profile.ProfileManager;
import com.blockvisibilitymanager.registry.BlockRegistryIndex;
import com.blockvisibilitymanager.visibility.BlockVisibilityManager;

/**
 * Holds the long-lived client-side services and wires them together.
 * <pre>
 *   ConfigManager  -- loads/saves --> ClientConfig (profiles, global toggle, GUI prefs)
 *   ProfileManager -- edits ClientConfig and notifies listeners on every change
 *   BlockVisibilityManager -- listens, resolves IDs to blocks, writes per-block render modes, schedules rebuilds
 *   BlockRegistryIndex -- lazily built searchable view of the block registry for the GUI
 * </pre>
 * Everything here is accessed from the client (render) thread only. Render worker threads never touch these objects;
 * they only read the precomputed per-block render mode through {@link com.blockvisibilitymanager.visibility.RenderVisibility}.
 */
public final class BvmClient {
    private static ConfigManager config;
    private static ProfileManager profiles;
    private static BlockVisibilityManager visibility;
    private static final BlockRegistryIndex INDEX = new BlockRegistryIndex();

    private BvmClient() {
    }

    static void init() {
        if (config != null) {
            return;
        }
        config = new ConfigManager();
        config.load();
        profiles = new ProfileManager(config);
        visibility = new BlockVisibilityManager(profiles);
        profiles.addListener(visibility::refresh);
        profiles.addListener(config::markDirty);
        visibility.refresh();
    }

    public static boolean isReady() {
        return config != null;
    }

    public static ConfigManager config() {
        return config;
    }

    public static ProfileManager profiles() {
        return profiles;
    }

    public static BlockVisibilityManager visibility() {
        return visibility;
    }

    public static BlockRegistryIndex index() {
        return INDEX;
    }
}
