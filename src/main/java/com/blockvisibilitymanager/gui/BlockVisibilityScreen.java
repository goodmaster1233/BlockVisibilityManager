package com.blockvisibilitymanager.gui;

import com.blockvisibilitymanager.BvmClient;
import com.blockvisibilitymanager.compat.CompatStatus;
import com.blockvisibilitymanager.config.GuiPreferences;
import com.blockvisibilitymanager.config.GuiPreferences.SortMode;
import com.blockvisibilitymanager.config.GuiPreferences.VisibilityFilter;
import com.blockvisibilitymanager.gui.widget.BlockIconRenderer;
import com.blockvisibilitymanager.gui.widget.DropdownMenu;
import com.blockvisibilitymanager.gui.widget.GuiUtil;
import com.blockvisibilitymanager.gui.widget.ScrollingListWidget;
import com.blockvisibilitymanager.profile.ProfileIO;
import com.blockvisibilitymanager.profile.ProfileManager;
import com.blockvisibilitymanager.profile.VisibilityProfile;
import com.blockvisibilitymanager.registry.BlockEntry;
import com.blockvisibilitymanager.registry.BlockRegistryIndex;
import com.blockvisibilitymanager.visibility.BlockVisibility;
import com.blockvisibilitymanager.visibility.Opacity;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The Block Visibility Manager screen.
 * <pre>
 * +--------------------------------------------------------------------------------------+
 * | [Profile: Default v] [New] [Rename] [Copy] [Delete] [Import] [Export]                 |
 * | Available Blocks (n / total)    3 selected | Hidden Blocks (n)                         |
 * | [search......................................] | [Modifications: ON                     ] |
 * | [Mod: All v] [Show: All] [Sort: Name A-Z]   | [Restore Selected] [Restore All] [Clear] |
 * | +-----------------------------------------+ | +--------------------------------------+ |
 * | | icon  Name                       Hidden | | | icon  Name           [Hidden] [x]    | |
 * | |       namespace:id - Mod               | | |       namespace:id                   | |
 * | +-----------------------------------------+ | +--------------------------------------+ |
 * | [Hide Selected (3)] [Select All] [Select None] | [Done]                                |
 * +--------------------------------------------------------------------------------------+
 * </pre>
 * This class only manipulates profiles through {@link ProfileManager}; the visibility manager and rendering hooks react
 * to those changes on their own.
 */
public class BlockVisibilityScreen extends Screen {
    private static final int PAD = 8;
    private static final int GAP = 8;
    private static final int ROW_HEIGHT = 22;
    private static final int CONTROL_HEIGHT = 18;
    private static final int ENTRY_BUTTON_HEIGHT = 16;
    private static final long DOUBLE_CLICK_MS = 300;

    private enum Status {
        VISIBLE("blockvisibilitymanager.status.visible", 0xFF6FBF6F),
        HIDDEN("blockvisibilitymanager.status.hidden", GuiUtil.RED),
        PAUSED("blockvisibilitymanager.status.paused", GuiUtil.GOLD),
        LISTED("blockvisibilitymanager.status.shown", GuiUtil.GRAY);

        final String key;
        final int color;

        Status(String key, int color) {
            this.key = key;
            this.color = color;
        }

        boolean countsAsHidden() {
            return this == HIDDEN || this == PAUSED;
        }
    }

    /** One row of the right panel. {@code entry} is null for blocks that are not installed. */
    private record HiddenRow(String id, BlockEntry entry, BlockVisibility setting, String sortKey) {
    }

    private final Screen parent;
    private final ProfileManager profiles;
    private final BlockRegistryIndex index;
    private final GuiPreferences prefs;

    // Selection state survives re-initialisation (window resize, returning from dialogs).
    private final Set<Block> selectedBlocks = new ReferenceOpenHashSet<>();
    private final Set<String> selectedHidden = new HashSet<>();
    private int anchorAvailable = -1;
    private int anchorHidden = -1;
    private int lastClickIndex = -1;
    private long lastClickTime;

    private EditBox searchBox;
    private ScrollingListWidget<BlockEntry> availableList;
    private ScrollingListWidget<HiddenRow> hiddenList;
    private Button profileButton;
    private Button renameButton;
    private Button deleteButton;
    private Button exportButton;
    private Button modFilterButton;
    private Button hideSelectedButton;
    private Button selectNoneButton;
    private Button modificationsButton;
    private Button restoreSelectedButton;
    private Button restoreAllButton;
    private Button clearButton;
    private DropdownMenu dropdown;

    private int leftX;
    private int leftWidth;
    private int rightX;
    private int rightWidth;
    private int panelTop;

    private Component statusMessage;
    private long statusUntil;

    public BlockVisibilityScreen(Screen parent) {
        super(Component.translatable("blockvisibilitymanager.screen.title"));
        this.parent = parent;
        this.profiles = BvmClient.profiles();
        this.index = BvmClient.index();
        this.prefs = profiles.guiPreferences();
    }

    // ------------------------------------------------------------------------------------------------------------
    // Layout
    // ------------------------------------------------------------------------------------------------------------

    @Override
    protected void init() {
        index.ensureBuilt();
        double availableScroll = availableList != null ? availableList.scrollAmount() : 0;
        double hiddenScroll = hiddenList != null ? hiddenList.scrollAmount() : 0;
        dropdown = null;

        int contentWidth = width - 2 * PAD;
        leftX = PAD;
        leftWidth = (contentWidth - GAP) / 2;
        rightX = leftX + leftWidth + GAP;
        rightWidth = width - PAD - rightX;
        int warningOffset = CompatStatus.isSodiumHookMissing() ? 11 : 0;

        // ---- profile row
        int y = 20;
        int profileWidth = Math.max(90, Math.min(180, contentWidth * 3 / 10));
        profileButton = addRenderableWidget(Button.builder(Component.empty(), b -> openProfileDropdown())
                .bounds(PAD, y, profileWidth, 20)
                .tooltip(Tooltip.create(Component.translatable("blockvisibilitymanager.profile.button.tooltip"))).build());
        String[] keys = {"new", "rename", "duplicate", "delete", "import", "export"};
        Runnable[] actions = {this::createProfile, this::renameProfile, this::duplicateProfile, this::deleteProfile,
                this::importProfile, this::exportProfile};
        Button[] buttons = new Button[keys.length];
        int remaining = contentWidth - profileWidth - 4;
        int buttonWidth = (remaining - (keys.length - 1) * 2) / keys.length;
        int x = PAD + profileWidth + 4;
        for (int i = 0; i < keys.length; i++) {
            Runnable action = actions[i];
            int w = i == keys.length - 1 ? PAD + contentWidth - x : buttonWidth;
            buttons[i] = addRenderableWidget(Button.builder(Component.translatable("blockvisibilitymanager.profile." + keys[i]), b -> action.run())
                    .bounds(x, y, w, 20)
                    .tooltip(Tooltip.create(Component.translatable("blockvisibilitymanager.profile." + keys[i] + ".tooltip"))).build());
            x += buttonWidth + 2;
        }
        renameButton = buttons[1];
        deleteButton = buttons[3];
        exportButton = buttons[5];

        panelTop = 46 + warningOffset;
        int controlsY = panelTop + 11;

        // ---- left panel: search + filters
        searchBox = new EditBox(font, leftX + 1, controlsY, leftWidth - 2, CONTROL_HEIGHT,
                Component.translatable("blockvisibilitymanager.screen.search"));
        searchBox.setMaxLength(128);
        searchBox.setHint(Component.translatable("blockvisibilitymanager.screen.search").withStyle(ChatFormatting.DARK_GRAY));
        searchBox.setValue(prefs.lastSearch);
        searchBox.setResponder(text -> {
            if (!text.equals(prefs.lastSearch)) {
                prefs.lastSearch = text;
                profiles.guiPreferencesChanged();
                refreshAvailable();
                availableList.setScrollAmount(0);
            }
        });
        addRenderableWidget(searchBox);

        int filterY = controlsY + CONTROL_HEIGHT + 4;
        int modWidth = leftWidth * 40 / 100;
        int showWidth = (leftWidth - modWidth - 4) / 2;
        int sortWidth = leftWidth - modWidth - showWidth - 4;
        modFilterButton = addRenderableWidget(Button.builder(Component.empty(), b -> openModDropdown())
                .bounds(leftX, filterY, modWidth, CONTROL_HEIGHT)
                .tooltip(Tooltip.create(Component.translatable("blockvisibilitymanager.filter.mod.tooltip"))).build());
        addRenderableWidget(CycleButton.<VisibilityFilter>builder(v -> Component.translatable(v.translationKey()))
                .withValues(VisibilityFilter.values())
                .withInitialValue(prefs.visibilityFilter)
                .withTooltip(v -> Tooltip.create(Component.translatable("blockvisibilitymanager.filter.visibility.tooltip")))
                .create(leftX + modWidth + 2, filterY, showWidth, CONTROL_HEIGHT,
                        Component.translatable("blockvisibilitymanager.filter.visibility"), (button, value) -> {
                            prefs.visibilityFilter = value;
                            profiles.guiPreferencesChanged();
                            refreshAvailable();
                        }));
        addRenderableWidget(CycleButton.<SortMode>builder(v -> Component.translatable(v.translationKey()))
                .withValues(SortMode.values())
                .withInitialValue(prefs.sortMode)
                .withTooltip(v -> Tooltip.create(Component.translatable("blockvisibilitymanager.sort.tooltip")))
                .create(leftX + modWidth + showWidth + 4, filterY, sortWidth, CONTROL_HEIGHT,
                        Component.translatable("blockvisibilitymanager.sort"), (button, value) -> {
                            prefs.sortMode = value;
                            profiles.guiPreferencesChanged();
                            refreshAvailable();
                        }));

        int listTop = filterY + CONTROL_HEIGHT + 5;
        int listBottom = height - 30;
        availableList = new ScrollingListWidget<>(leftX, listTop, leftWidth, Math.max(ROW_HEIGHT, listBottom - listTop), ROW_HEIGHT,
                Component.translatable("blockvisibilitymanager.screen.available", "", ""));
        availableList.setRowRenderer(this::renderAvailableRow);
        availableList.setClickHandler(this::clickAvailableRow);
        availableList.setEmptyText(Component.translatable("blockvisibilitymanager.screen.empty_available"), Component.empty());
        addRenderableWidget(availableList);

        int bottomY = height - 25;
        int hideWidth = leftWidth * 46 / 100;
        int selectWidth = (leftWidth - hideWidth - 4) / 2;
        hideSelectedButton = addRenderableWidget(Button.builder(Component.empty(), b -> hideSelected())
                .bounds(leftX, bottomY, hideWidth, 20)
                .tooltip(Tooltip.create(Component.translatable("blockvisibilitymanager.button.hide_selected.tooltip"))).build());
        addRenderableWidget(Button.builder(Component.translatable("blockvisibilitymanager.button.select_all"), b -> selectAllFiltered())
                .bounds(leftX + hideWidth + 2, bottomY, selectWidth, 20)
                .tooltip(Tooltip.create(Component.translatable("blockvisibilitymanager.button.select_all.tooltip"))).build());
        selectNoneButton = addRenderableWidget(Button.builder(Component.translatable("blockvisibilitymanager.button.select_none"), b -> {
            selectedBlocks.clear();
            anchorAvailable = -1;
            updateButtons();
        }).bounds(leftX + hideWidth + selectWidth + 4, bottomY, leftWidth - hideWidth - selectWidth - 4, 20).build());

        // ---- right panel
        modificationsButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
                    profiles.setModificationsEnabled(!profiles.modificationsEnabled());
                    refreshAll();
                }).bounds(rightX, controlsY, rightWidth, CONTROL_HEIGHT)
                .tooltip(Tooltip.create(Component.translatable("blockvisibilitymanager.button.modifications.tooltip"))).build());
        int restoreSelectedWidth = (rightWidth - 4) * 40 / 100;
        int restoreAllWidth = (rightWidth - 4 - restoreSelectedWidth) / 2;
        int clearWidth = rightWidth - 4 - restoreSelectedWidth - restoreAllWidth;
        restoreSelectedButton = addRenderableWidget(Button.builder(Component.translatable("blockvisibilitymanager.button.restore_selected"),
                        b -> restoreSelected()).bounds(rightX, filterY, restoreSelectedWidth, CONTROL_HEIGHT)
                .tooltip(Tooltip.create(Component.translatable("blockvisibilitymanager.button.restore_selected.tooltip"))).build());
        restoreAllButton = addRenderableWidget(Button.builder(Component.translatable("blockvisibilitymanager.button.restore_all"),
                        b -> restoreAll()).bounds(rightX + restoreSelectedWidth + 2, filterY, restoreAllWidth, CONTROL_HEIGHT)
                .tooltip(Tooltip.create(Component.translatable("blockvisibilitymanager.button.restore_all.tooltip"))).build());
        clearButton = addRenderableWidget(Button.builder(Component.translatable("blockvisibilitymanager.button.clear"),
                        b -> confirmClear()).bounds(rightX + restoreSelectedWidth + restoreAllWidth + 4, filterY, clearWidth, CONTROL_HEIGHT)
                .tooltip(Tooltip.create(Component.translatable("blockvisibilitymanager.button.clear.tooltip"))).build());

        hiddenList = new ScrollingListWidget<>(rightX, listTop, rightWidth, Math.max(ROW_HEIGHT, listBottom - listTop), ROW_HEIGHT,
                Component.translatable("blockvisibilitymanager.screen.hidden", ""));
        hiddenList.setRowRenderer(this::renderHiddenRow);
        hiddenList.setClickHandler(this::clickHiddenRow);
        hiddenList.setEmptyText(Component.translatable("blockvisibilitymanager.screen.empty_hidden"),
                Component.translatable("blockvisibilitymanager.screen.empty_hidden.hint"));
        addRenderableWidget(hiddenList);

        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(rightX, bottomY, rightWidth, 20).build());

        refreshAll();
        availableList.setScrollAmount(availableScroll);
        hiddenList.setScrollAmount(hiddenScroll);
        setInitialFocus(searchBox);
    }

    // ------------------------------------------------------------------------------------------------------------
    // Data refresh
    // ------------------------------------------------------------------------------------------------------------

    private void refreshAll() {
        refreshAvailable();
        refreshHidden();
        updateButtons();
    }

    private Status statusOf(String id) {
        BlockVisibility setting = profiles.active().get(id);
        if (setting == null) {
            return Status.VISIBLE;
        }
        if (setting.effectiveOpacity() < Opacity.VISIBLE) {
            return profiles.modificationsEnabled() ? Status.HIDDEN : Status.PAUSED;
        }
        return Status.LISTED;
    }

    /** Filters the (pre-sorted) registry index: one linear pass over precomputed lowercase strings. */
    private void refreshAvailable() {
        List<String> terms = new ArrayList<>();
        List<String> modTerms = new ArrayList<>();
        for (String token : prefs.lastSearch.toLowerCase(Locale.ROOT).trim().split("\\s+")) {
            if (token.isEmpty()) {
                continue;
            }
            if (token.startsWith("@")) {
                if (token.length() > 1) {
                    modTerms.add(token.substring(1));
                }
            } else {
                terms.add(token);
            }
        }
        String modFilter = prefs.modFilter;
        VisibilityFilter visibilityFilter = prefs.visibilityFilter;
        List<BlockEntry> result = new ArrayList<>();
        outer:
        for (BlockEntry entry : index.sorted(prefs.sortMode)) {
            if (!modFilter.isEmpty() && !entry.namespace().equals(modFilter)) {
                continue;
            }
            if (visibilityFilter != VisibilityFilter.ALL) {
                boolean hidden = statusOf(entry.idString()).countsAsHidden();
                if (hidden != (visibilityFilter == VisibilityFilter.HIDDEN)) {
                    continue;
                }
            }
            for (String term : modTerms) {
                if (!entry.namespace().contains(term) && !entry.modName().toLowerCase(Locale.ROOT).contains(term)) {
                    continue outer;
                }
            }
            for (String term : terms) {
                if (!entry.searchName().contains(term) && !entry.searchId().contains(term)) {
                    continue outer;
                }
            }
            result.add(entry);
        }
        availableList.setItems(result);
        anchorAvailable = -1;
        modFilterButton.setMessage(Component.translatable("blockvisibilitymanager.filter.mod",
                modFilter.isEmpty() ? Component.translatable("blockvisibilitymanager.filter.mod.all") : Component.literal(index.modName(modFilter))));
    }

    private void refreshHidden() {
        VisibilityProfile active = profiles.active();
        List<HiddenRow> rows = new ArrayList<>(active.size());
        for (Map.Entry<String, BlockVisibility> e : active.entries().entrySet()) {
            BlockEntry entry = index.get(e.getKey());
            String sortKey = entry != null ? "0" + entry.nameString().toLowerCase(Locale.ROOT) : "1" + e.getKey();
            rows.add(new HiddenRow(e.getKey(), entry, e.getValue(), sortKey));
        }
        rows.sort(Comparator.comparing(HiddenRow::sortKey).thenComparing(HiddenRow::id));
        selectedHidden.retainAll(active.entries().keySet());
        hiddenList.setItems(rows);
        anchorHidden = -1;
    }

    private void updateButtons() {
        VisibilityProfile active = profiles.active();
        profileButton.setMessage(Component.translatable("blockvisibilitymanager.profile.button",
                GuiUtil.ellipsize(font, active.name(), profileButton.getWidth() - font.width("Profile: ") - 12)));
        deleteButton.active = profiles.profiles().size() > 1;
        renameButton.active = true;
        exportButton.active = true;
        hideSelectedButton.setMessage(Component.translatable("blockvisibilitymanager.button.hide_selected", selectedBlocks.size()));
        hideSelectedButton.active = !selectedBlocks.isEmpty();
        selectNoneButton.active = !selectedBlocks.isEmpty();
        boolean enabled = profiles.modificationsEnabled();
        modificationsButton.setMessage(Component.translatable("blockvisibilitymanager.button.modifications",
                Component.translatable(enabled ? "blockvisibilitymanager.button.modifications.on" : "blockvisibilitymanager.button.modifications.off")
                        .withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.GOLD)));
        restoreSelectedButton.active = selectedHidden.stream().anyMatch(id -> {
            BlockVisibility v = active.get(id);
            return v != null && v.enabled();
        });
        restoreAllButton.active = active.entries().values().stream().anyMatch(BlockVisibility::enabled);
        clearButton.active = !active.isEmpty();
    }

    // ------------------------------------------------------------------------------------------------------------
    // Rows
    // ------------------------------------------------------------------------------------------------------------

    private void drawRowBackground(GuiGraphics g, int x, int y, int w, int h, boolean hovered, boolean selected) {
        if (selected) {
            g.fill(x, y, x + w, y + h, 0xFFFFFFFF);
            g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF000000);
            if (hovered) {
                g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0x20FFFFFF);
            }
        } else if (hovered) {
            g.fill(x, y, x + w, y + h, 0x24FFFFFF);
        }
    }

    private void renderAvailableRow(GuiGraphics g, BlockEntry entry, int index, int x, int y, int w, int h,
                                    boolean hovered, int mouseX, int mouseY) {
        drawRowBackground(g, x, y, w, h, hovered, selectedBlocks.contains(entry.block()));
        BlockIconRenderer.render(g, entry, x + 3, y + (h - 16) / 2);
        Status status = statusOf(entry.idString());
        Component statusText = Component.translatable(status.key);
        int statusWidth = font.width(statusText);
        int textX = x + 23;
        int textWidth = w - 23 - statusWidth - 8;
        g.drawString(font, GuiUtil.ellipsize(font, entry.nameString(), textWidth), textX, y + 3, GuiUtil.WHITE, false);
        String detail = entry.idString() + " · " + entry.modName();
        if (!entry.hasItem()) {
            detail += " · " + Component.translatable("blockvisibilitymanager.status.no_item").getString();
        }
        g.drawString(font, GuiUtil.ellipsize(font, detail, textWidth), textX, y + 12, 0xFF909090, false);
        g.drawString(font, statusText, x + w - statusWidth - 4, y + (h - 8) / 2, status.color, false);
    }

    private void clickAvailableRow(BlockEntry entry, int index, double localX, double localY, int rowWidth, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return;
        }
        long now = Util.getMillis();
        boolean doubleClick = index == lastClickIndex && now - lastClickTime < DOUBLE_CLICK_MS;
        lastClickIndex = index;
        lastClickTime = now;
        if (doubleClick) {
            // Double-click: quick toggle of this single block (and undo the selection change of the first click).
            toggleSelection(entry.block());
            String id = entry.idString();
            boolean hidden = profiles.toggle(id);
            showStatus(Component.translatable(hidden ? "blockvisibilitymanager.message.hidden_block" : "blockvisibilitymanager.message.shown_block",
                    entry.displayName()));
            lastClickIndex = -1;
            refreshAvailableKeepScroll();
            refreshHidden();
            updateButtons();
            return;
        }
        if (hasShiftDown() && anchorAvailable >= 0 && anchorAvailable < availableList.items().size()) {
            int from = Math.min(anchorAvailable, index);
            int to = Math.max(anchorAvailable, index);
            for (int i = from; i <= to; i++) {
                selectedBlocks.add(availableList.items().get(i).block());
            }
        } else {
            toggleSelection(entry.block());
            anchorAvailable = index;
        }
        updateButtons();
    }

    private void toggleSelection(Block block) {
        if (!selectedBlocks.remove(block)) {
            selectedBlocks.add(block);
        }
    }

    private int toggleButtonWidth() {
        return Math.max(font.width(Component.translatable("blockvisibilitymanager.button.entry_hidden")),
                font.width(Component.translatable("blockvisibilitymanager.button.entry_shown"))) + 10;
    }

    private void renderHiddenRow(GuiGraphics g, HiddenRow row, int index, int x, int y, int w, int h,
                                 boolean hovered, int mouseX, int mouseY) {
        drawRowBackground(g, x, y, w, h, hovered, selectedHidden.contains(row.id()));
        int removeWidth = 16;
        int toggleWidth = toggleButtonWidth();
        int removeX = x + w - removeWidth - 2;
        int toggleX = removeX - 2 - toggleWidth;
        int buttonY = y + (h - ENTRY_BUTTON_HEIGHT) / 2;
        int textX = x + 23;
        int textWidth = toggleX - textX - 4;

        if (row.entry() != null) {
            BlockIconRenderer.render(g, row.entry(), x + 3, y + (h - 16) / 2);
            g.drawString(font, GuiUtil.ellipsize(font, row.entry().nameString(), textWidth), textX, y + 3,
                    row.setting().enabled() ? GuiUtil.WHITE : GuiUtil.GRAY, false);
            g.drawString(font, GuiUtil.ellipsize(font, row.id(), textWidth), textX, y + 12, 0xFF909090, false);
        } else {
            BlockIconRenderer.renderPlaceholder(g, x + 3, y + (h - 16) / 2);
            g.drawString(font, GuiUtil.ellipsize(font, row.id(), textWidth), textX, y + 3, GuiUtil.GRAY, false);
            g.drawString(font, Component.translatable("blockvisibilitymanager.status.missing"), textX, y + 12, GuiUtil.RED, false);
        }

        boolean enabled = row.setting().enabled() && row.setting().opacity() < Opacity.VISIBLE;
        boolean toggleHovered = hovered && GuiUtil.inside(mouseX, mouseY, toggleX, buttonY, toggleWidth, ENTRY_BUTTON_HEIGHT);
        boolean removeHovered = hovered && GuiUtil.inside(mouseX, mouseY, removeX, buttonY, removeWidth, ENTRY_BUTTON_HEIGHT);
        String toggleLabel = Component.translatable(enabled ? "blockvisibilitymanager.button.entry_hidden" : "blockvisibilitymanager.button.entry_shown").getString();
        GuiUtil.drawButton(g, font, toggleX, buttonY, toggleWidth, ENTRY_BUTTON_HEIGHT, toggleLabel,
                enabled ? (profiles.modificationsEnabled() ? GuiUtil.RED : GuiUtil.GOLD) : GuiUtil.GREEN, toggleHovered);
        GuiUtil.drawButton(g, font, removeX, buttonY, removeWidth, ENTRY_BUTTON_HEIGHT, "×", GuiUtil.WHITE, removeHovered);
        if (toggleHovered) {
            setTooltipForNextRenderPass(Component.translatable("blockvisibilitymanager.button.entry_toggle.tooltip"));
        } else if (removeHovered) {
            setTooltipForNextRenderPass(Component.translatable("blockvisibilitymanager.button.entry_remove.tooltip"));
        }
    }

    private void clickHiddenRow(HiddenRow row, int index, double localX, double localY, int rowWidth, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return;
        }
        int removeWidth = 16;
        int toggleWidth = toggleButtonWidth();
        int removeX = rowWidth - removeWidth - 2;
        int toggleX = removeX - 2 - toggleWidth;
        int buttonY = (ROW_HEIGHT - ENTRY_BUTTON_HEIGHT) / 2;
        if (GuiUtil.inside(localX, localY, removeX, buttonY, removeWidth, ENTRY_BUTTON_HEIGHT)) {
            GuiUtil.playClick();
            profiles.remove(List.of(row.id()));
            selectedHidden.remove(row.id());
            refreshAvailableKeepScroll();
            refreshHidden();
            updateButtons();
            return;
        }
        if (GuiUtil.inside(localX, localY, toggleX, buttonY, toggleWidth, ENTRY_BUTTON_HEIGHT)) {
            GuiUtil.playClick();
            boolean currentlyHidden = row.setting().enabled() && row.setting().opacity() < Opacity.VISIBLE;
            if (currentlyHidden) {
                profiles.setEnabled(List.of(row.id()), false);
            } else {
                profiles.hide(List.of(row.id()));
            }
            refreshAvailableKeepScroll();
            refreshHidden();
            updateButtons();
            return;
        }
        if (hasShiftDown() && anchorHidden >= 0 && anchorHidden < hiddenList.items().size()) {
            int from = Math.min(anchorHidden, index);
            int to = Math.max(anchorHidden, index);
            for (int i = from; i <= to; i++) {
                selectedHidden.add(hiddenList.items().get(i).id());
            }
        } else {
            if (!selectedHidden.remove(row.id())) {
                selectedHidden.add(row.id());
            }
            anchorHidden = index;
        }
        updateButtons();
    }

    private void refreshAvailableKeepScroll() {
        double scroll = availableList.scrollAmount();
        refreshAvailable();
        availableList.setScrollAmount(scroll);
    }

    // ------------------------------------------------------------------------------------------------------------
    // Actions
    // ------------------------------------------------------------------------------------------------------------

    private void hideSelected() {
        List<String> ids = new ArrayList<>(selectedBlocks.size());
        for (Block block : selectedBlocks) {
            ids.add(BuiltInRegistries.BLOCK.getKey(block).toString());
        }
        int count = profiles.hide(ids);
        selectedBlocks.clear();
        anchorAvailable = -1;
        showStatus(Component.translatable("blockvisibilitymanager.message.hidden_count", count));
        refreshAvailableKeepScroll();
        refreshHidden();
        updateButtons();
    }

    private void selectAllFiltered() {
        for (BlockEntry entry : availableList.items()) {
            selectedBlocks.add(entry.block());
        }
        updateButtons();
    }

    private void restoreSelected() {
        int count = profiles.setEnabled(new ArrayList<>(selectedHidden), false);
        selectedHidden.clear();
        showStatus(Component.translatable("blockvisibilitymanager.message.restored_count", count));
        refreshAll();
    }

    private void restoreAll() {
        int count = profiles.restoreAll();
        showStatus(Component.translatable("blockvisibilitymanager.message.restored_count", count));
        refreshAll();
    }

    private void confirmClear() {
        VisibilityProfile active = profiles.active();
        minecraft.setScreen(new ConfirmScreen(confirmed -> {
            if (confirmed) {
                profiles.clearActive();
                selectedHidden.clear();
                showStatus(Component.translatable("blockvisibilitymanager.message.cleared"));
            }
            minecraft.setScreen(this);
        }, Component.translatable("blockvisibilitymanager.button.clear.confirm.title"),
                Component.translatable("blockvisibilitymanager.button.clear.confirm.message", active.size(), active.name())));
    }

    private void openProfileDropdown() {
        List<DropdownMenu.Option> options = new ArrayList<>();
        VisibilityProfile active = profiles.active();
        for (VisibilityProfile profile : profiles.profiles()) {
            options.add(new DropdownMenu.Option(Component.literal(profile.name()), Component.literal(String.valueOf(profile.size())),
                    profile == active, () -> {
                profiles.switchTo(profile.name());
                selectedHidden.clear();
                showStatus(Component.translatable("blockvisibilitymanager.profile.switched", profile.name()));
                refreshAll();
            }));
        }
        dropdown = new DropdownMenu(profileButton.getX(), profileButton.getBottom() + 1, Math.max(profileButton.getWidth(), 140), options, height);
    }

    private void openModDropdown() {
        List<DropdownMenu.Option> options = new ArrayList<>();
        options.add(new DropdownMenu.Option(Component.translatable("blockvisibilitymanager.filter.mod.all"),
                Component.literal(String.valueOf(index.entries().size())), prefs.modFilter.isEmpty(), () -> setModFilter("")));
        for (BlockRegistryIndex.ModInfo mod : index.mods()) {
            options.add(new DropdownMenu.Option(Component.literal(mod.displayName()), Component.literal(String.valueOf(mod.blockCount())),
                    mod.namespace().equals(prefs.modFilter), () -> setModFilter(mod.namespace())));
        }
        dropdown = new DropdownMenu(modFilterButton.getX(), modFilterButton.getBottom() + 1, Math.max(modFilterButton.getWidth(), 150), options, height);
    }

    private void setModFilter(String namespace) {
        prefs.modFilter = namespace;
        profiles.guiPreferencesChanged();
        refreshAvailable();
        availableList.setScrollAmount(0);
    }

    private void createProfile() {
        minecraft.setScreen(new ProfileNameScreen(this, Component.translatable("blockvisibilitymanager.profile.new.title"),
                profiles.uniqueName("New Profile"), name -> profiles.validateName(name, null), name -> {
            profiles.create(name);
            selectedHidden.clear();
        }));
    }

    private void renameProfile() {
        VisibilityProfile active = profiles.active();
        minecraft.setScreen(new ProfileNameScreen(this, Component.translatable("blockvisibilitymanager.profile.rename.title"),
                active.name(), name -> profiles.validateName(name, active), profiles::renameActive));
    }

    private void duplicateProfile() {
        VisibilityProfile active = profiles.active();
        minecraft.setScreen(new ProfileNameScreen(this, Component.translatable("blockvisibilitymanager.profile.duplicate.title"),
                profiles.uniqueName(active.name() + " Copy"), name -> profiles.validateName(name, null), name -> {
            profiles.duplicateActive(name);
            selectedHidden.clear();
        }));
    }

    private void deleteProfile() {
        VisibilityProfile active = profiles.active();
        if (profiles.profiles().size() <= 1) {
            showStatus(Component.translatable("blockvisibilitymanager.profile.delete.last"));
            return;
        }
        minecraft.setScreen(new ConfirmScreen(confirmed -> {
            if (confirmed) {
                profiles.delete(active.name());
                selectedHidden.clear();
            }
            minecraft.setScreen(this);
        }, Component.translatable("blockvisibilitymanager.profile.delete.confirm.title", active.name()),
                Component.translatable("blockvisibilitymanager.profile.delete.confirm.message", active.size())));
    }

    private void importProfile() {
        minecraft.setScreen(new ProfileImportScreen(this, this::importFile));
    }

    private void importFile(Path file) {
        try {
            VisibilityProfile read = ProfileIO.read(file);
            VisibilityProfile added = profiles.addImported(read);
            selectedHidden.clear();
            GuiUtil.toast(Component.translatable("blockvisibilitymanager.screen.title"),
                    Component.translatable("blockvisibilitymanager.profile.imported", added.name(), added.size()));
        } catch (IOException | RuntimeException e) {
            GuiUtil.toast(Component.translatable("blockvisibilitymanager.screen.title"),
                    Component.translatable("blockvisibilitymanager.profile.import_failed", e.getMessage()));
        }
    }

    private void exportProfile() {
        VisibilityProfile active = profiles.active();
        try {
            Path file = ProfileIO.export(active, BvmClient.config().exportDirectory());
            GuiUtil.toast(Component.translatable("blockvisibilitymanager.screen.title"),
                    Component.translatable("blockvisibilitymanager.profile.exported", active.name(), ProfileImportScreen.displayPath(file)));
        } catch (IOException e) {
            GuiUtil.toast(Component.translatable("blockvisibilitymanager.screen.title"),
                    Component.translatable("blockvisibilitymanager.profile.export_failed", e.getMessage()));
        }
    }

    private void showStatus(Component message) {
        statusMessage = message;
        statusUntil = Util.getMillis() + 3000;
    }

    // ------------------------------------------------------------------------------------------------------------
    // Rendering & input
    // ------------------------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // While a dropdown is open, widgets underneath must not react to hovering.
        int effectiveMouseX = dropdown != null && dropdown.isMouseOver(mouseX, mouseY) ? -1000 : mouseX;
        int effectiveMouseY = dropdown != null && dropdown.isMouseOver(mouseX, mouseY) ? -1000 : mouseY;
        super.render(g, effectiveMouseX, effectiveMouseY, partialTick);

        g.drawCenteredString(font, title, width / 2, 7, GuiUtil.WHITE);
        if (statusMessage != null && Util.getMillis() < statusUntil) {
            String text = GuiUtil.ellipsize(font, statusMessage.getString(), width / 2 - PAD - font.width(title) / 2 - 8);
            g.drawString(font, text, width - PAD - font.width(text), 7, GuiUtil.GOLD, true);
        }
        if (CompatStatus.isSodiumHookMissing()) {
            g.drawCenteredString(font, Component.translatable("blockvisibilitymanager.warning.sodium_hooks"), width / 2, 45, GuiUtil.RED);
        }

        Component available = Component.translatable("blockvisibilitymanager.screen.available",
                availableList.items().size(), index.entries().size());
        g.drawString(font, available, leftX + 1, panelTop, GuiUtil.WHITE, true);
        if (!selectedBlocks.isEmpty()) {
            Component selected = Component.translatable("blockvisibilitymanager.screen.selected", selectedBlocks.size());
            g.drawString(font, selected, leftX + leftWidth - font.width(selected) - 1, panelTop, GuiUtil.GOLD, true);
        }
        g.drawString(font, Component.translatable("blockvisibilitymanager.screen.hidden", profiles.active().size()),
                rightX + 1, panelTop, GuiUtil.WHITE, true);
        if (!selectedHidden.isEmpty()) {
            Component selected = Component.translatable("blockvisibilitymanager.screen.selected", selectedHidden.size());
            g.drawString(font, selected, rightX + rightWidth - font.width(selected) - 1, panelTop, GuiUtil.GOLD, true);
        }

        if (dropdown != null) {
            dropdown.render(g, mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (dropdown != null) {
            DropdownMenu open = dropdown;
            dropdown = null;
            open.mouseClicked(mouseX, mouseY);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (dropdown != null) {
            if (dropdown.isMouseOver(mouseX, mouseY)) {
                dropdown.mouseScrolled(scrollY);
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (dropdown != null && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            dropdown = null;
            return true;
        }
        if (Screen.isSelectAll(keyCode) && getFocused() == availableList) {
            selectAllFiltered();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onFilesDrop(List<Path> files) {
        for (Path file : files) {
            if (file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json")) {
                importFile(file);
            }
        }
        refreshAll();
    }

    @Override
    public void onClose() {
        BvmClient.config().saveIfDirty();
        minecraft.setScreen(parent);
    }

    @Override
    public void removed() {
        BvmClient.config().saveIfDirty();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
