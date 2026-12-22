package com.thelads.core.v1_21_11.gui;

import com.thelads.core.client.hypixel.quickplay.QuickplayScreen;
import com.thelads.core.v1_21_11.adapter.GuiGraphicsLadsAdapter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public class QuickplayScreen12111 extends Screen {
    private final Screen parent;
    private final QuickplayScreen ui;

    public QuickplayScreen12111(Screen parent) {
        super(Component.literal("Hypixel Quickplay"));
        this.parent = parent;
        this.ui = new QuickplayScreen();
        this.ui.setOnClose(this::onClose);
    }

    @Override
    public boolean isInputCaptured() {
        return true;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        minecraft.textInputManager().startTextInput(this); // its search takes every character typed
        ui.render(new GuiGraphicsLadsAdapter(g, this.font), mouseX, mouseY);
        super.render(g, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean isDouble) {
        ui.handleMouseClick((int) event.x(), (int) event.y(), CommonInput.button(event.button()), width, height);
        return super.mouseClicked(event, isDouble);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        ui.handleMouseScroll(verticalAmount);
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (ui.keyPressed(CommonInput.key(event))) return true;
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (ui.charTyped((char) event.codepoint())) return true;
        return super.charTyped(event);
    }

    @Override public void removed() { minecraft.textInputManager().stopTextInput(this); super.removed(); }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
