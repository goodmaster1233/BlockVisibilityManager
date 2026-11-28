package com.blockvisibilitymanager.client;

import com.blockvisibilitymanager.BvmClient;
import com.blockvisibilitymanager.gui.BlockVisibilityScreen;
import com.blockvisibilitymanager.profile.ProfileManager;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Reacts to the three key mappings. Runs on the client tick. */
public final class KeybindHandler {
    private KeybindHandler() {
    }

    static void handleKeys(Minecraft mc) {
        while (KeyBindings.OPEN_GUI.consumeClick()) {
            if (mc.screen == null) {
                mc.setScreen(new BlockVisibilityScreen(null));
            }
        }
        while (KeyBindings.TOGGLE_ALL.consumeClick()) {
            toggleAll(mc);
        }
        while (KeyBindings.TOGGLE_TARGET.consumeClick()) {
            toggleTargetedBlock(mc);
        }
    }

    public static void toggleAll(Minecraft mc) {
        ProfileManager profiles = BvmClient.profiles();
        boolean enabled = !profiles.modificationsEnabled();
        profiles.setModificationsEnabled(enabled);
        showMessage(mc, Component.translatable(enabled
                ? "blockvisibilitymanager.message.modifications_on"
                : "blockvisibilitymanager.message.modifications_off"));
    }

    /**
     * Toggles the whole block type the player is looking at. The look-at ray still hits hidden blocks (their collision
     * shape is unchanged), so a hidden block can be shown again the same way.
     *
     * @return the registry ID that was toggled, or null if no block was targeted
     */
    public static String toggleTargetedBlock(Minecraft mc) {
        HitResult hit = mc.hitResult;
        if (mc.level == null || !(hit instanceof BlockHitResult blockHit) || hit.getType() != HitResult.Type.BLOCK) {
            showMessage(mc, Component.translatable("blockvisibilitymanager.message.no_target"));
            return null;
        }
        BlockState state = mc.level.getBlockState(blockHit.getBlockPos());
        if (state.isAir()) {
            showMessage(mc, Component.translatable("blockvisibilitymanager.message.no_target"));
            return null;
        }
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        ProfileManager profiles = BvmClient.profiles();
        boolean hidden = profiles.toggle(id);
        MutableComponent blockText = state.getBlock().getName().copy()
                .append(Component.literal(" (" + id + ")").withStyle(ChatFormatting.GRAY));
        MutableComponent message = Component.translatable(hidden
                ? "blockvisibilitymanager.message.hidden_block"
                : "blockvisibilitymanager.message.shown_block", blockText);
        if (!profiles.modificationsEnabled()) {
            message.append(Component.translatable("blockvisibilitymanager.message.paused_note").withStyle(ChatFormatting.GOLD));
        }
        showMessage(mc, message);
        return id;
    }

    private static void showMessage(Minecraft mc, Component message) {
        if (mc.gui != null) {
            mc.gui.setOverlayMessage(message, false);
        }
    }
}
