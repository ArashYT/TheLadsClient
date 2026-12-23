package com.thelads.core.v1_21_1.feature;

import com.thelads.core.client.gui.DraggableHudScreen;
import com.thelads.core.client.hud.HudCoverQa;
import com.thelads.core.client.hud.HudLayoutQa;
import com.thelads.core.client.hud.HudTextQa;
import com.thelads.core.v1_21_1.gui.DraggableHudScreen121;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/** QA script step "hudlayout": the 1.9.0 HUD layout sequence (HudLayoutQa) on 1.21.1 and in Zero SMP. */
final class HudLayoutQa121 implements HudLayoutQa.Driver {
    private static final HudLayoutQa121 DRIVER = new HudLayoutQa121();
    private int windowWidth, windowHeight;

    private HudLayoutQa121() {}

    static void register() {
        if (Boolean.getBoolean("thelads.verifyAutoWorld") || System.getProperty("thelads.qaScript") != null)
            QaProbe121.registerStep("hudlayout", args -> {
                if (!HudLayoutQa.tick(DRIVER)) return false;
                if (HudLayoutQa.failed() > 0) throw new IllegalStateException(HudLayoutQa.failed() + " HUD layout checks failed (Lads hud layout FAILED)");
                return true;
            });
        // "hudtext": the 1.9.1 HUD text sequence (HudTextQa).
        if (Boolean.getBoolean("thelads.verifyAutoWorld") || System.getProperty("thelads.qaScript") != null)
            QaProbe121.registerStep("hudtext", args -> {
                if (!HudTextQa.tick(DRIVER)) return false;
                if (HudTextQa.failed() > 0) throw new IllegalStateException(HudTextQa.failed() + " HUD text steps failed (Lads hud layout FAILED)");
                return true;
            });
        // "f3qa": the 1.9.11 Better F3 sequence (BetterF3Qa).
        if (Boolean.getBoolean("thelads.verifyAutoWorld") || System.getProperty("thelads.qaScript") != null)
            QaProbe121.registerStep("f3qa", args -> {
                if (!com.thelads.core.client.hud.BetterF3Qa.tick(DRIVER)) return false;
                if (com.thelads.core.client.hud.BetterF3Qa.failed() > 0) throw new IllegalStateException(com.thelads.core.client.hud.BetterF3Qa.failed() + " Better F3 checks failed (Lads hud layout FAILED)");
                return true;
            });
        // "bgshadow": the 1.9.11 Backgrounds / Text Shadow buttons (BgShadowQa).
        if (Boolean.getBoolean("thelads.verifyAutoWorld") || System.getProperty("thelads.qaScript") != null)
            QaProbe121.registerStep("bgshadow", args -> {
                if (!com.thelads.core.client.hud.BgShadowQa.tick(DRIVER)) return false;
                if (com.thelads.core.client.hud.BgShadowQa.failed() > 0) throw new IllegalStateException(com.thelads.core.client.hud.BgShadowQa.failed() + " Backgrounds/Text Shadow checks failed (Lads hud layout FAILED)");
                return true;
            });
        // "hudedit": the HUD editor's wheel and drags at several window sizes (HudEditorQa).
        if (Boolean.getBoolean("thelads.verifyAutoWorld") || System.getProperty("thelads.qaScript") != null)
            QaProbe121.registerStep("hudedit", args -> {
                if (!com.thelads.core.client.hud.HudEditorQa.tick(DRIVER)) return false;
                if (com.thelads.core.client.hud.HudEditorQa.failed() > 0) throw new IllegalStateException(com.thelads.core.client.hud.HudEditorQa.failed() + " HUD editor checks failed (Lads hud layout FAILED)");
                return true;
            });
        // "hudcover": the 1.9.0 HUD cover sequence (HudCoverQa).
        if (Boolean.getBoolean("thelads.verifyAutoWorld") || System.getProperty("thelads.qaScript") != null)
            QaProbe121.registerStep("hudcover", args -> {
                if (!HudCoverQa.tick(DRIVER)) return false;
                if (HudCoverQa.failed() > 0) throw new IllegalStateException(HudCoverQa.failed() + " HUD cover checks failed (Lads hud layout FAILED)");
                return true;
            });
    }

    @Override public void window(int width, int height) {
        var window = Minecraft.getInstance().getWindow();
        if (width > 0 && windowWidth == 0) { windowWidth = window.getWidth(); windowHeight = window.getHeight(); }
        if (width == 0) { width = windowWidth; height = windowHeight; }
        if (width > 0) GLFW.glfwSetWindowSize(window.getWindow(), width, height);
    }

    @Override public void guiScale(int scale) {
        Minecraft mc = Minecraft.getInstance();
        mc.options.guiScale().set(scale);
        mc.resizeDisplay();
    }

    @Override public void command(String command) {
        var server = Minecraft.getInstance().getSingleplayerServer();
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
    }

    @Override public void effect(String name, int id) { command(name == null ? "effect clear @a" : "effect give @a minecraft:" + name + " 300 0 true"); }

    @Override public void shot(String name) {
        try { QaProbe121.shot(Minecraft.getInstance(), name); }
        catch (java.io.IOException failure) { throw new IllegalStateException("shot " + name, failure); }
    }

    @Override public void quickShot(String name) {
        Minecraft mc = Minecraft.getInstance();
        java.nio.file.Path dir = mc.gameDirectory.toPath().resolve("screenshots");
        com.mojang.blaze3d.platform.NativeImage image = net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget());
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            try (image) {
                java.nio.file.Files.createDirectories(dir);
                image.writeToFile(dir.resolve(name + ".png"));
            } catch (java.io.IOException failure) {
                throw new java.io.UncheckedIOException("shot " + name, failure);
            }
        });
    }

    @Override public boolean scroll(double x, double y, double amount) {
        return Minecraft.getInstance().screen instanceof DraggableHudScreen121 screen && screen.mouseScrolled(x, y, 0, amount);
    }

    @Override public void openEditor() { Minecraft.getInstance().setScreen(new DraggableHudScreen121(null)); }

    @Override public DraggableHudScreen editor() { return Minecraft.getInstance().screen instanceof DraggableHudScreen121 screen ? screen.ui() : null; }

    @Override public void closeScreen() { Minecraft.getInstance().setScreen(null); }

    @Override public void openSettings() { Minecraft.getInstance().setScreen(new com.thelads.core.v1_21_1.gui.LadsSettingsScreen121(null)); }

    @Override public com.thelads.core.client.gui.LadsSettingsScreen settings() {
        return Minecraft.getInstance().screen instanceof com.thelads.core.v1_21_1.gui.LadsSettingsScreen121 screen ? screen.ui() : null;
    }

    @Override public void tab(boolean down) { Minecraft.getInstance().options.keyPlayerList.setDown(down); }

    @Override public void debug(boolean open) { var overlay = Minecraft.getInstance().getDebugOverlay(); if (overlay.showDebugScreen() != open) overlay.toggleOverlay(); }

    @Override public void chat(boolean open) { Minecraft.getInstance().setScreen(open ? new net.minecraft.client.gui.screens.ChatScreen("") : null); }
}
