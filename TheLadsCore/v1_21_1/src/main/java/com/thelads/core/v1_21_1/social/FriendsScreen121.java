package com.thelads.core.v1_21_1.social;

import com.thelads.core.client.social.ui.FriendsScreenLogic;
import com.thelads.core.v1_21_1.adapter.GuiGraphicsLadsAdapter121;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Host screen for the common FriendsScreenLogic on 1.21.1: forwards render and input only. */
public final class FriendsScreen121 extends Screen {
    private final Screen parent;
    private final FriendsScreenLogic ui;

    public FriendsScreen121(Screen parent) {
        super(Component.literal("Friends"));
        this.parent = parent;
        this.ui = FriendsScreenLogic.social(() -> Minecraft.getInstance().setScreen(parent));
    }

    public FriendsScreenLogic ui() {
        return ui;
    }

    public boolean isEditingText() {
        return ui.isEditingText();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        ui.render(new GuiGraphicsLadsAdapter121(g, font), mx, my);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        return ui.mouseClicked(mx, my, button) || super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double delta) {
        return ui.mouseScrolled(mx, my, delta) || super.mouseScrolled(mx, my, scrollX, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return ui.keyPressed(keyCode, scanCode, modifiers) || super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return ui.charTyped(codePoint) || super.charTyped(codePoint, modifiers);
    }

    @Override
    public void onClose() {
        ui.close();
    }

    @Override
    public boolean isPauseScreen() {
        return parent == null || parent.isPauseScreen();
    }
}
