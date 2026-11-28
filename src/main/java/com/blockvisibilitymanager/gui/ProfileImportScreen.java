package com.blockvisibilitymanager.gui;

import com.blockvisibilitymanager.BvmClient;
import com.blockvisibilitymanager.gui.widget.GuiUtil;
import com.blockvisibilitymanager.gui.widget.ScrollingListWidget;
import com.blockvisibilitymanager.profile.ProfileIO;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/**
 * Lists exported profile files in {@code config/blockvisibilitymanager/profiles} and imports the selected one.
 * Files can also be dropped onto this screen (or onto the main screen) from the operating system.
 */
public class ProfileImportScreen extends Screen {
    private final Screen parent;
    private final Consumer<Path> importer;
    private final Path directory;
    private ScrollingListWidget<Path> fileList;
    private Button importButton;
    private Path selected;

    /**
     * @param importer imports one file and reports the result (the parent screen shows toasts)
     */
    public ProfileImportScreen(Screen parent, Consumer<Path> importer) {
        super(Component.translatable("blockvisibilitymanager.import.title"));
        this.parent = parent;
        this.importer = importer;
        this.directory = BvmClient.config().exportDirectory();
    }

    @Override
    protected void init() {
        try {
            Files.createDirectories(directory);
        } catch (IOException ignored) {
            // Listing simply shows an empty folder.
        }
        int listWidth = Math.min(320, width - 40);
        int x = (width - listWidth) / 2;
        fileList = new ScrollingListWidget<>(x, 44, listWidth, height - 44 - 36, 14, title);
        fileList.setEmptyText(Component.translatable("blockvisibilitymanager.import.empty"), Component.empty());
        fileList.setRowRenderer((g, path, index, rx, ry, rw, rh, hovered, mx, my) -> {
            boolean isSelected = path.equals(selected);
            if (isSelected) {
                g.fill(rx, ry, rx + rw, ry + rh, 0xFFFFFFFF);
                g.fill(rx + 1, ry + 1, rx + rw - 1, ry + rh - 1, 0xFF000000);
            } else if (hovered) {
                g.fill(rx, ry, rx + rw, ry + rh, 0x20FFFFFF);
            }
            g.drawString(font, GuiUtil.ellipsize(font, path.getFileName().toString(), rw - 8), rx + 4, ry + 3, GuiUtil.WHITE, false);
        });
        fileList.setClickHandler((path, index, lx, ly, rw, button) -> {
            if (path.equals(selected)) {
                importSelected();
            } else {
                selected = path;
                updateButtons();
            }
        });
        addRenderableWidget(fileList);

        int buttonWidth = (listWidth - 12) / 4;
        int by = height - 28;
        importButton = addRenderableWidget(Button.builder(Component.translatable("blockvisibilitymanager.import.button"),
                b -> importSelected()).bounds(x, by, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("blockvisibilitymanager.import.open_folder"),
                b -> Util.getPlatform().openFile(directory.toFile())).bounds(x + (buttonWidth + 4), by, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("blockvisibilitymanager.import.refresh"),
                b -> refresh()).bounds(x + 2 * (buttonWidth + 4), by, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_BACK, b -> onClose())
                .bounds(x + 3 * (buttonWidth + 4), by, listWidth - 3 * (buttonWidth + 4), 20).build());
        refresh();
    }

    private void refresh() {
        List<Path> files = ProfileIO.listJsonFiles(directory);
        if (selected != null && !files.contains(selected)) {
            selected = null;
        }
        fileList.setItems(files);
        updateButtons();
    }

    private void updateButtons() {
        importButton.active = selected != null;
    }

    private void importSelected() {
        if (selected != null) {
            importer.accept(selected);
            minecraft.setScreen(parent);
        }
    }

    @Override
    public void onFilesDrop(List<Path> files) {
        for (Path file : files) {
            importer.accept(file);
        }
        minecraft.setScreen(parent);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, 12, GuiUtil.WHITE);
        g.drawCenteredString(font, Component.translatable("blockvisibilitymanager.import.folder", displayPath(directory)),
                width / 2, 26, GuiUtil.GRAY);
    }

    /** Path relative to the game directory when possible (shorter, and does not show the user's home folder). */
    static String displayPath(Path path) {
        try {
            Path gameDir = net.minecraft.client.Minecraft.getInstance().gameDirectory.toPath().toAbsolutePath();
            return gameDir.relativize(path.toAbsolutePath()).toString().replace('\\', '/');
        } catch (IllegalArgumentException e) {
            return path.toString();
        }
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
