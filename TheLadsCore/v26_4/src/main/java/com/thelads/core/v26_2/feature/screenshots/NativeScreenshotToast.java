package com.thelads.core.v26_2.feature.screenshots;

import com.mojang.blaze3d.platform.NativeImage;
import com.thelads.core.client.gui.LadsPalette;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;

public class NativeScreenshotToast implements Toast {
    private final File file;
    private final Component title;
    private final Component description;
    private Identifier textureId;
    private long firstRender = 0;
    private Visibility visibility = Visibility.SHOW;
    private boolean finished;
    /** Last frame this toast was drawn (System.nanoTime); and the newest toast with a thumbnail. A toast the manager dropped without
     *  onFinishedRendering (ToastManager.clear on disconnect) has its thumbnail released when the next one loads. */
    private volatile long lastDrawn = System.nanoTime();
    private static NativeScreenshotToast newest;

    public NativeScreenshotToast(File file) {
        this.file = file;
        this.title = Component.literal("Screenshot Captured");
        this.description = Component.literal(file.getName());
        loadThumbnailAsync();
    }

    private void loadThumbnailAsync() {
        ScreenshotFileIO.IMAGE_EXECUTOR.execute(() -> {
            try (InputStream in = new FileInputStream(file)) {
                NativeImage image = NativeImage.read(in);
                Minecraft.getInstance().execute(() -> {
                    if (finished) { image.close(); return; } // the toast is already gone: nothing would release it
                    NativeScreenshotToast previous = newest;
                    if (previous != null && previous != this && System.nanoTime() - previous.lastDrawn > 2_000_000_000L) previous.onFinishedRendering();
                    newest = this;
                    try {
                        TextureResources res = TextureResources.from2dImage(() -> "Lads screenshot preview", image);
                        image.close();
                        String path = "screenshot_preview_" + Math.abs(file.getName().hashCode());
                        this.textureId = Identifier.fromNamespaceAndPath("theladscore", path);
                        Minecraft.getInstance().getTextureManager().registerProvider(this.textureId, new ExternalTextureProvider(res));
                    } catch (Throwable ignored) {}
                });
            } catch (Throwable ignored) {}
        });
    }

    @Override
    public int width() {
        return 190;
    }

    @Override
    public int height() {
        return 38;
    }

    @Override
    public @NotNull Visibility getWantedVisibility() {
        return visibility;
    }

    @Override
    public void update(ToastManager toastManager, long currentTime) {
        if (firstRender == 0) return;
        if (currentTime - firstRender >= 5000L * toastManager.getNotificationDisplayTimeMultiplier()) {
            // The texture stays: the toast still draws while it slides out (closing it here crashed the next frame, "Texture view
            // does not exist", 1.9.12 bench). It is released in onFinishedRendering, once the toast is gone.
            visibility = Visibility.HIDE;
        }
    }

    /** Called by the toast manager when the toast has finished (slid out): the thumbnail is released here. */
    @Override
    public void onFinishedRendering() {
        finished = true;
        if (textureId != null) Minecraft.getInstance().getTextureManager().release(textureId); // closes dynamicTexture
        textureId = null;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, Font font, long currentTime) {
        if (firstRender == 0) {
            firstRender = currentTime;
        }
        lastDrawn = System.nanoTime();

        int w = width();
        int h = height();

        // Background card
        graphics.fill(0, 0, w, h, 0xF0130B10);
        graphics.fill(1, 1, w - 1, h - 1, 0xF01E1219);
        // Top accent line
        graphics.fill(0, 0, w, 2, LadsPalette.ACCENT);

        int textX = 8;
        if (textureId != null) {
            int thumbW = 44;
            int thumbH = 26;
            int thumbX = 6;
            int thumbY = (h - thumbH) / 2 + 1;
            ScreenshotViewerUtils.drawTexture(graphics, textureId, thumbX, thumbY, thumbW, thumbH, 0, 0, thumbW, thumbH, thumbW, thumbH);
            graphics.fill(thumbX - 1, thumbY - 1, thumbX + thumbW + 1, thumbY, 0x55FFFFFF);
            graphics.fill(thumbX - 1, thumbY + thumbH, thumbX + thumbW + 1, thumbY + thumbH + 1, 0x55FFFFFF);
            graphics.fill(thumbX - 1, thumbY, thumbX, thumbY + thumbH, 0x55FFFFFF);
            graphics.fill(thumbX + thumbW, thumbY, thumbX + thumbW + 1, thumbY + thumbH, 0x55FFFFFF);
            textX = thumbX + thumbW + 8;
        }

        graphics.text(font, title, textX, 7, LadsPalette.TEXT, false);
        graphics.text(font, description, textX, 19, LadsPalette.MUTED, false);
    }
}
