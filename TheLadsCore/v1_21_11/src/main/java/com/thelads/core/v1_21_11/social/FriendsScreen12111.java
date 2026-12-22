package com.thelads.core.v1_21_11.social;

import com.thelads.core.client.social.ui.FriendsScreenLogic;
import com.thelads.core.v1_21_11.adapter.GuiGraphicsLadsAdapter;
import com.thelads.core.v1_21_11.gui.CommonInput;
import com.thelads.core.v1_21_11.gui.InputCapture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Lads Friends screen (same O key): the common FriendsScreenLogic. */
// 1.21.11: not possible because vanilla has no Mojang friends presence (authlib) or friends screen here, so the Mojang friends view is absent.
public final class FriendsScreen12111 extends Screen implements InputCapture {
    private final Screen parent;
    private final FriendsScreenLogic ui;
    public FriendsScreen12111(Screen parent) {
        super(Component.literal("Friends"));
        this.parent = parent;
        this.ui = FriendsScreenLogic.social(() -> Minecraft.getInstance().setScreen(parent));
    }

    /** The shared screen this one draws and routes input to (QA drives it). */
    public FriendsScreenLogic ui() { return ui; }

    public boolean isInputCaptured() {
        return ui.isEditingText();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        if (minecraft.level == null) renderPanorama(g, delta); // no background of its own: the panorama (no blur, no dim) or the world shows
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        ui.render(new GuiGraphicsLadsAdapter(g, font), mx, my);
        super.render(g, mx, my, delta);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (ui.mouseClicked(event.x(), event.y(), CommonInput.button(event.button()))) {
            if (ui.isEditingText() && getFocused() != null) setFocused(null);
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (ui.mouseScrolled(mouseX, mouseY, verticalAmount)) return true;
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (ui.keyPressed(CommonInput.key(event), 0, CommonInput.modifiers(event.modifiers()))) return true;
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (ui.charTyped((char) event.codepoint())) return true;
        return super.charTyped(event);
    }

    @Override
    public void onClose() {
        ui.close();
    }
}
