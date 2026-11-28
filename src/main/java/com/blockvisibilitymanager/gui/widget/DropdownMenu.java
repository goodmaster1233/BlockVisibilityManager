package com.blockvisibilitymanager.gui.widget;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.List;

/**
 * A simple pop-up list shown under a button (profile picker, mod filter). Drawn on top of everything else; while open
 * it captures mouse input, and any click outside closes it.
 */
public final class DropdownMenu {
    public record Option(Component label, Component detail, boolean selected, Runnable action) {
    }

    private static final int ROW_HEIGHT = 12;
    private static final int MAX_ROWS = 12;

    private final int x;
    private final int y;
    private final int width;
    private final List<Option> options;
    private final int visibleRows;
    private int scroll;

    public DropdownMenu(int x, int y, int width, List<Option> options, int screenHeight) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.options = options;
        int fit = Math.max(3, (screenHeight - y - 6) / ROW_HEIGHT);
        this.visibleRows = Math.min(Math.min(MAX_ROWS, fit), options.size());
        int selected = 0;
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i).selected()) {
                selected = i;
            }
        }
        this.scroll = Mth.clamp(selected - visibleRows / 2, 0, Math.max(0, options.size() - visibleRows));
    }

    private int height() {
        return visibleRows * ROW_HEIGHT + 4;
    }

    public boolean isMouseOver(double mouseX, double mouseY) {
        return GuiUtil.inside(mouseX, mouseY, x, y, width, height());
    }

    public void render(GuiGraphics g, int mouseX, int mouseY) {
        Font font = Minecraft.getInstance().font;
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        int h = height();
        g.fill(x, y, x + width, y + h, 0xF0100010);
        g.renderOutline(x, y, width, h, 0xFFA0A0A0);
        for (int row = 0; row < visibleRows; row++) {
            int index = scroll + row;
            if (index >= options.size()) {
                break;
            }
            Option option = options.get(index);
            int rowY = y + 2 + row * ROW_HEIGHT;
            boolean hovered = GuiUtil.inside(mouseX, mouseY, x + 1, rowY, width - 2, ROW_HEIGHT);
            if (hovered) {
                g.fill(x + 1, rowY, x + width - 1, rowY + ROW_HEIGHT, 0x40FFFFFF);
            }
            int detailWidth = option.detail() == null ? 0 : font.width(option.detail());
            String label = GuiUtil.ellipsize(font, option.label().getString(), width - 16 - detailWidth);
            g.drawString(font, (option.selected() ? "▶ " : "  ") + label, x + 4, rowY + 2,
                    option.selected() ? GuiUtil.GOLD : GuiUtil.WHITE, false);
            if (option.detail() != null) {
                g.drawString(font, option.detail(), x + width - 4 - detailWidth, rowY + 2, GuiUtil.GRAY, false);
            }
        }
        if (options.size() > visibleRows) {
            int trackHeight = h - 4;
            int barHeight = Math.max(8, trackHeight * visibleRows / options.size());
            int barY = y + 2 + (trackHeight - barHeight) * scroll / Math.max(1, options.size() - visibleRows);
            g.fill(x + width - 3, barY, x + width - 1, barY + barHeight, 0xFFC0C0C0);
        }
        g.pose().popPose();
    }

    /** @return true if the click hit an option (the dropdown should then close) or the dropdown itself */
    public boolean mouseClicked(double mouseX, double mouseY) {
        if (!isMouseOver(mouseX, mouseY)) {
            return false;
        }
        int row = (int) ((mouseY - y - 2) / ROW_HEIGHT);
        int index = scroll + row;
        if (row >= 0 && row < visibleRows && index < options.size()) {
            GuiUtil.playClick();
            options.get(index).action().run();
        }
        return true;
    }

    public void mouseScrolled(double scrollY) {
        scroll = Mth.clamp(scroll - (int) Math.signum(scrollY) * 2, 0, Math.max(0, options.size() - visibleRows));
    }
}
