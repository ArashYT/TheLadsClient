package com.thelads.core.v1_21_1.hud.overlay;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** TabList/TabTweaks, Nametags, PingView, ConnectionStatus, SignalLoss + commands, Crosshair Tweaks and Paperdoll (hud-overlay group). */
public final class OverlayFeatures121 {
    private OverlayFeatures121() {}

    public static void register() {
        Crosshair121.register();
        PaperDoll121.register();
        TabTweaks121.register();
        SignalLoss121.register();
    }

    /** The group's HUD, drawn by HudPipeline121 right after the whole vanilla GUI (the same call on plain Fabric and under Forge). */
    public static void hud(GuiGraphics graphics) {
        SignalLoss121.render(graphics);
    }

    /** GameRenderer.render right after the HUD pass, before overlays and screens (OverlayGameRendererMixin); every frame. */
    public static void afterHud(boolean renderedWorld) {
        Minecraft mc = Minecraft.getInstance();
        if (!renderedWorld || mc.level == null || mc.player == null) return;
        if (!mc.options.hideGui || !Crosshair121.active()) return;
        GuiGraphics graphics = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
        Crosshair121.renderHiddenHud(graphics);
        graphics.flush();
    }
}
