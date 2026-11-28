package com.blockvisibilitymanager.compat;

import net.neoforged.fml.loading.LoadingModList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Detection of optional rendering mods. Deliberately free of Minecraft imports: it is used by the mixin config plugin,
 * which runs before game classes may be loaded.
 */
public final class CompatStatus {
    private static final Logger LOGGER = LoggerFactory.getLogger("BlockVisibilityManager/Compat");

    private static Boolean sodiumPresent;
    private static volatile boolean sodiumHooksApplied;

    private CompatStatus() {
    }

    public static boolean isSodiumPresent() {
        if (sodiumPresent == null) {
            sodiumPresent = isModPresent("sodium");
        }
        return sodiumPresent;
    }

    public static boolean isIrisPresent() {
        return isModPresent("iris");
    }

    public static boolean isEmbeddiumPresent() {
        return isModPresent("embeddium");
    }

    /** True when Sodium is installed but our LevelSlice hooks did not apply (unsupported Sodium version). */
    public static boolean isSodiumHookMissing() {
        return isSodiumPresent() && !sodiumHooksApplied;
    }

    public static void markSodiumHooksApplied() {
        sodiumHooksApplied = true;
    }

    public static void logStatus() {
        if (isSodiumPresent() && !sodiumHooksApplied) {
            // Mixins are applied when the target class loads; Sodium loads LevelSlice lazily, so load it now to find
            // out right away whether our hooks applied.
            try {
                Class.forName("net.caffeinemc.mods.sodium.client.world.LevelSlice", true, CompatStatus.class.getClassLoader());
            } catch (Throwable t) {
                LOGGER.warn("Could not load Sodium's LevelSlice class", t);
            }
        }
        if (isSodiumPresent()) {
            if (sodiumHooksApplied) {
                LOGGER.info("Sodium detected - LevelSlice visibility hooks active{}", isIrisPresent() ? " (Iris detected: terrain and shadows use the same Sodium meshes)" : "");
            } else {
                LOGGER.error("Sodium detected but the LevelSlice visibility hooks were not applied. Hidden blocks will still be rendered by Sodium. Please report your Sodium version.");
            }
        } else {
            LOGGER.info("Using vanilla chunk rendering hooks");
        }
        if (isEmbeddiumPresent()) {
            LOGGER.warn("Embeddium detected - it replaces the chunk renderer and is not supported; hidden blocks may still render");
        }
    }

    private static boolean isModPresent(String modId) {
        try {
            LoadingModList list = LoadingModList.get();
            if (list != null) {
                return list.getModFileById(modId) != null;
            }
        } catch (Throwable t) {
            LOGGER.debug("LoadingModList unavailable while checking for {}", modId, t);
        }
        return false;
    }
}
