package com.blockvisibilitymanager.gui;

import com.blockvisibilitymanager.gui.widget.GuiUtil;
import com.blockvisibilitymanager.profile.ProfileManager;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.function.Consumer;
import java.util.function.Function;

/** Small dialog asking for a profile name (create / rename / duplicate). */
public class ProfileNameScreen extends Screen {
    private final Screen parent;
    private final String initialValue;
    private final Function<String, String> validator;
    private final Consumer<String> onConfirm;
    private EditBox nameBox;
    private Button doneButton;
    private String errorKey;

    /**
     * @param validator returns null when the name is valid, otherwise a translation key describing the problem
     */
    public ProfileNameScreen(Screen parent, Component title, String initialValue, Function<String, String> validator,
                             Consumer<String> onConfirm) {
        super(title);
        this.parent = parent;
        this.initialValue = initialValue;
        this.validator = validator;
        this.onConfirm = onConfirm;
    }

    @Override
    protected void init() {
        int boxWidth = Math.min(240, width - 40);
        int x = (width - boxWidth) / 2;
        int y = height / 2 - 20;
        String current = nameBox != null ? nameBox.getValue() : initialValue;
        nameBox = new EditBox(font, x, y, boxWidth, 20, Component.translatable("blockvisibilitymanager.profile.name"));
        nameBox.setMaxLength(ProfileManager.MAX_NAME_LENGTH);
        nameBox.setValue(current);
        nameBox.setResponder(value -> validate());
        addRenderableWidget(nameBox);

        int buttonWidth = (boxWidth - 4) / 2;
        doneButton = addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> confirm())
                .bounds(x, y + 36, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
                .bounds(x + buttonWidth + 4, y + 36, buttonWidth, 20).build());
        setInitialFocus(nameBox);
        validate();
    }

    private void validate() {
        errorKey = validator.apply(nameBox.getValue());
        doneButton.active = errorKey == null;
    }

    private void confirm() {
        validate();
        if (errorKey == null) {
            onConfirm.accept(nameBox.getValue().trim());
            minecraft.setScreen(parent);
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            confirm();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, height / 2 - 52, GuiUtil.WHITE);
        g.drawString(font, Component.translatable("blockvisibilitymanager.profile.name"), nameBox.getX(), nameBox.getY() - 11, GuiUtil.GRAY);
        if (errorKey != null && !nameBox.getValue().isEmpty()) {
            g.drawCenteredString(font, Component.translatable(errorKey, ProfileManager.MAX_NAME_LENGTH), width / 2,
                    nameBox.getY() + 24, GuiUtil.RED);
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
