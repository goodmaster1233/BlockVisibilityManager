package com.blockvisibilitymanager.gui.widget;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.List;

/**
 * A lightweight vanilla-styled scrolling list. Only the rows inside the viewport are drawn, so lists with thousands of
 * entries scroll smoothly. Row drawing and click handling are delegated to the owning screen, which keeps this widget
 * free of any visibility/profile logic.
 */
public class ScrollingListWidget<T> extends AbstractWidget {
    private static final ResourceLocation SCROLLER = ResourceLocation.withDefaultNamespace("widget/scroller");
    private static final ResourceLocation SCROLLER_BACKGROUND = ResourceLocation.withDefaultNamespace("widget/scroller_background");
    private static final ResourceLocation MENU_LIST_BACKGROUND = ResourceLocation.withDefaultNamespace("textures/gui/menu_list_background.png");
    private static final ResourceLocation INWORLD_MENU_LIST_BACKGROUND = ResourceLocation.withDefaultNamespace("textures/gui/inworld_menu_list_background.png");
    private static final int SCROLLBAR_WIDTH = 6;

    @FunctionalInterface
    public interface RowRenderer<T> {
        void render(GuiGraphics g, T item, int index, int x, int y, int width, int height, boolean hovered, int mouseX, int mouseY);
    }

    @FunctionalInterface
    public interface RowClickHandler<T> {
        /**
         * @param localX mouse x relative to the row's left edge
         * @param localY mouse y relative to the row's top edge
         */
        void onClick(T item, int index, double localX, double localY, int rowWidth, int button);
    }

    private final Minecraft minecraft = Minecraft.getInstance();
    private final int rowHeight;
    private List<T> items = List.of();
    private double scrollAmount;
    private boolean draggingScrollbar;
    private RowRenderer<T> rowRenderer = (g, item, index, x, y, w, h, hovered, mx, my) -> {
    };
    private RowClickHandler<T> clickHandler = (item, index, lx, ly, w, b) -> {
    };
    private Component emptyText = Component.empty();
    private Component emptyHint = Component.empty();

    public ScrollingListWidget(int x, int y, int width, int height, int rowHeight, Component narration) {
        super(x, y, width, height, narration);
        this.rowHeight = rowHeight;
    }

    public void setRowRenderer(RowRenderer<T> renderer) {
        this.rowRenderer = renderer;
    }

    public void setClickHandler(RowClickHandler<T> handler) {
        this.clickHandler = handler;
    }

    public void setEmptyText(Component text, Component hint) {
        this.emptyText = text;
        this.emptyHint = hint;
    }

    public void setItems(List<T> items) {
        this.items = items;
        setScrollAmount(scrollAmount);
    }

    public List<T> items() {
        return items;
    }

    public double scrollAmount() {
        return scrollAmount;
    }

    public void setScrollAmount(double amount) {
        this.scrollAmount = Mth.clamp(amount, 0, maxScroll());
    }

    public int rowHeight() {
        return rowHeight;
    }

    private int maxScroll() {
        return Math.max(0, items.size() * rowHeight - (height - 4));
    }

    private boolean scrollbarVisible() {
        return maxScroll() > 0;
    }

    public int rowLeft() {
        return getX() + 2;
    }

    public int rowWidth() {
        return width - 4 - (scrollbarVisible() ? SCROLLBAR_WIDTH + 2 : 0);
    }

    private int scrollbarX() {
        return getX() + width - SCROLLBAR_WIDTH - 1;
    }

    /** Index of the row under the mouse, or -1. */
    public int rowAt(double mouseX, double mouseY) {
        if (!isMouseOver(mouseX, mouseY) || mouseX >= rowLeft() + rowWidth()) {
            return -1;
        }
        int index = (int) Math.floor((mouseY - getY() - 2 + scrollAmount) / rowHeight);
        return index >= 0 && index < items.size() ? index : -1;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Background + separators, exactly like vanilla 1.21 selection lists.
        RenderSystem.enableBlend();
        ResourceLocation background = minecraft.level == null ? MENU_LIST_BACKGROUND : INWORLD_MENU_LIST_BACKGROUND;
        g.blit(background, getX(), getY(), getRight(), getBottom() + (int) scrollAmount, width, height, 32, 32);
        ResourceLocation header = minecraft.level == null ? Screen.HEADER_SEPARATOR : Screen.INWORLD_HEADER_SEPARATOR;
        ResourceLocation footer = minecraft.level == null ? Screen.FOOTER_SEPARATOR : Screen.INWORLD_FOOTER_SEPARATOR;
        g.blit(header, getX(), getY() - 2, 0.0F, 0.0F, width, 2, 32, 2);
        g.blit(footer, getX(), getBottom(), 0.0F, 0.0F, width, 2, 32, 2);
        RenderSystem.disableBlend();

        int hoveredIndex = rowAt(mouseX, mouseY);
        g.enableScissor(getX(), getY(), getRight(), getBottom());
        if (!items.isEmpty()) {
            int first = Math.max(0, (int) (scrollAmount / rowHeight));
            int last = Math.min(items.size() - 1, (int) ((scrollAmount + height) / rowHeight) + 1);
            int left = rowLeft();
            int rowWidth = rowWidth();
            for (int i = first; i <= last; i++) {
                int rowY = getY() + 2 + i * rowHeight - (int) scrollAmount;
                rowRenderer.render(g, items.get(i), i, left, rowY, rowWidth, rowHeight, i == hoveredIndex, mouseX, mouseY);
            }
        } else {
            var font = minecraft.font;
            int centerY = getY() + height / 2 - 10;
            g.drawCenteredString(font, emptyText, getX() + width / 2, centerY, GuiUtil.GRAY);
            g.drawCenteredString(font, emptyHint, getX() + width / 2, centerY + 12, GuiUtil.DARK_GRAY);
        }
        g.disableScissor();

        if (scrollbarVisible()) {
            int contentHeight = items.size() * rowHeight + 4;
            int barHeight = Mth.clamp((int) ((float) (height * height) / contentHeight), 32, height - 8);
            int barY = (int) scrollAmount * (height - barHeight) / maxScroll() + getY();
            RenderSystem.enableBlend();
            g.blitSprite(SCROLLER_BACKGROUND, scrollbarX(), getY(), SCROLLBAR_WIDTH, height);
            g.blitSprite(SCROLLER, scrollbarX(), Math.max(getY(), barY), SCROLLBAR_WIDTH, barHeight);
            RenderSystem.disableBlend();
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!this.active || !this.visible || !isMouseOver(mouseX, mouseY)) {
            return false;
        }
        if (scrollbarVisible() && mouseX >= scrollbarX() && button == 0) {
            draggingScrollbar = true;
            scrollToMouse(mouseY);
            return true;
        }
        int index = rowAt(mouseX, mouseY);
        if (index >= 0) {
            int rowY = getY() + 2 + index * rowHeight - (int) scrollAmount;
            clickHandler.onClick(items.get(index), index, mouseX - rowLeft(), mouseY - rowY, rowWidth(), button);
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingScrollbar) {
            scrollToMouse(mouseY);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        draggingScrollbar = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void scrollToMouse(double mouseY) {
        double fraction = (mouseY - getY()) / Math.max(1, height);
        setScrollAmount(fraction * maxScroll());
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!isMouseOver(mouseX, mouseY)) {
            return false;
        }
        setScrollAmount(scrollAmount - scrollY * rowHeight * 1.5);
        return true;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }

    @Override
    public void playDownSound(net.minecraft.client.sounds.SoundManager handler) {
        // Rows play their own sounds where appropriate.
    }
}
