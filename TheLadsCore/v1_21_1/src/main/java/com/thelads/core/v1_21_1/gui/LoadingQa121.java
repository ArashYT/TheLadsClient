package com.thelads.core.v1_21_1.gui;

import com.mojang.blaze3d.platform.NativeImage;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.slf4j.LoggerFactory;

/**
 * QA only (-Dthelads.verifyLoadingScreen, set by the harness): up to two completed frames of the startup loading screen, at least
 * 0.25 s apart, saved as screenshots/lads-loading-N.png like 26.3's capture. Called right after the Lads loading screen drew.
 * {@code -Dthelads.verifyLoadingFrames=N} (more than 2) films it instead: N frames in a row, fading ones too, and every later
 * loading screen (F3+T) as its own series lads-loading-sK-N-t<ms>.png (ms since the series began).
 */
final class LoadingQa121 {
    private static final boolean ENABLED = Boolean.getBoolean("thelads.verifyLoadingScreen");
    private static final int FRAMES = Integer.getInteger("thelads.verifyLoadingFrames", 2);
    private static long lastCapture, lastCall, first;
    private static int taken, series;

    private LoadingQa121() {}

    static void frame(float alpha) {
        if (!ENABLED) return;
        long now = System.nanoTime();
        boolean film = FRAMES > 2;
        if (film && lastCall != 0 && now - lastCall > 2_000_000_000L) { taken = 0; series++; first = 0; }
        lastCall = now;
        if (alpha < (film ? .01f : 1f) || taken >= FRAMES) return;
        if (!film && taken > 0 && now - lastCapture < 250_000_000L) return;
        lastCapture = now;
        int index = ++taken;
        if (first == 0) first = now;
        String stamp = film ? "-t" + (now - first) / 1_000_000L : ""; // film: when the frame was drawn, in ms
        try {
            Minecraft mc = Minecraft.getInstance();
            Path output = Files.createDirectories(mc.gameDirectory.toPath().resolve("screenshots")).resolve("lads-loading-" + (series > 0 ? "s" + series + "-" : "") + index + stamp + ".png");
            NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget());
            Util.ioPool().execute(() -> {
                try (image) {
                    image.writeToFile(output);
                    LoggerFactory.getLogger("TheLadsCore").info("Lads loading screen capture {}: {}", index, output);
                } catch (Exception failure) {
                    LoggerFactory.getLogger("TheLadsCore").error("Lads loading screen capture failed", failure);
                }
            });
        } catch (Exception failure) {
            LoggerFactory.getLogger("TheLadsCore").error("Lads loading screen capture failed", failure);
        }
    }
}
