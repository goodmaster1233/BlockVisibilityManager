package com.blockvisibilitymanager.gui.widget;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;

/** Small drawing helpers shared by the GUI widgets. */
public final class GuiUtil {
    public static final ResourceLocation BUTTON = ResourceLocation.withDefaultNamespace("widget/button");
    public static final ResourceLocation BUTTON_HIGHLIGHTED = ResourceLocation.withDefaultNamespace("widget/button_highlighted");
    public static final SystemToast.SystemToastId TOAST_ID = new SystemToast.SystemToastId(4000L);

    public static final int WHITE = 0xFFFFFFFF;
    public static final int GRAY = 0xFFA0A0A0;
    public static final int DARK_GRAY = 0xFF707070;
    public static final int RED = 0xFFFF6B6B;
    public static final int GREEN = 0xFF7CDB7C;
    public static final int GOLD = 0xFFFFC857;

    private GuiUtil() {
    }

    /** Cuts a string to fit {@code maxWidth}, adding an ellipsis when shortened. */
    public static String ellipsize(Font font, String text, int maxWidth) {
        if (maxWidth <= 0) {
            return "";
        }
        if (font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int available = maxWidth - font.width(ellipsis);
        if (available <= 0) {
            return "";
        }
        return font.plainSubstrByWidth(text, available) + ellipsis;
    }

    /** Draws a vanilla-looking small button with centered text. */
    public static void drawButton(GuiGraphics g, Font font, int x, int y, int w, int h, String label, int textColor, boolean hovered) {
        g.blitSprite(hovered ? BUTTON_HIGHLIGHTED : BUTTON, x, y, w, h);
        int textX = x + (w - font.width(label)) / 2;
        int textY = y + (h - 8) / 2;
        g.drawString(font, label, textX, textY, textColor, true);
    }

    public static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    public static void playClick() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    public static void toast(Component title, Component message) {
        Minecraft mc = Minecraft.getInstance();
        mc.getToasts().addToast(SystemToast.multiline(mc, TOAST_ID, title, message));
    }
}
