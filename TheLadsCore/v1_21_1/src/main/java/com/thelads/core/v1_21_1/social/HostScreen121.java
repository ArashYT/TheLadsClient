package com.thelads.core.v1_21_1.social;

import com.thelads.core.client.social.ui.HostScreenLogic;
import com.thelads.core.v1_21_1.adapter.GuiGraphicsLadsAdapter121;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelResource;

/** Multiplayer Options (replaces Open to LAN) on 1.21.1: host screen for the common HostScreenLogic, forwards render and input only. */
public final class HostScreen121 extends Screen {
    private final HostScreenLogic ui;

    public HostScreen121(Screen parent) {
        super(Component.literal("Multiplayer Options"));
        IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
        this.ui = HostScreenLogic.forWorld(server == null ? null : server.getWorldPath(LevelResource.ROOT),
            () -> Minecraft.getInstance().setScreen(parent));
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
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        return ui.mouseDragged(mx, my, button) || super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        return ui.mouseReleased(mx, my, button) || super.mouseReleased(mx, my, button);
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
}
