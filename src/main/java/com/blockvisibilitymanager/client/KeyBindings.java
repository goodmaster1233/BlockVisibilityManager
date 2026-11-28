package com.blockvisibilitymanager.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

/** Key mappings, listed under their own "Block Visibility Manager" category in Options > Controls > Key Binds. */
public final class KeyBindings {
    public static final String CATEGORY = "key.categories.blockvisibilitymanager";

    public static final KeyMapping OPEN_GUI = new KeyMapping("key.blockvisibilitymanager.open_gui",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, CATEGORY);

    public static final KeyMapping TOGGLE_ALL = new KeyMapping("key.blockvisibilitymanager.toggle_all",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_N, CATEGORY);

    public static final KeyMapping TOGGLE_TARGET = new KeyMapping("key.blockvisibilitymanager.toggle_target",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_H, CATEGORY);

    private KeyBindings() {
    }

    public static void register(RegisterKeyMappingsEvent event) {
        event.register(OPEN_GUI);
        event.register(TOGGLE_ALL);
        event.register(TOGGLE_TARGET);
    }
}
