package com.thelads.core.v1_21_1.gui;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.thelads.core.v1_21_1.adapter.GuiGraphicsLadsAdapter121;
import net.minecraft.client.gui.GuiGraphics;
import com.thelads.core.client.title.LoadingScreenTheme;
import java.io.InputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.LoggerFactory;

/** The loading screen's wordmark, read from the jar on first use (before resource packs exist) and sampled linearly. */
public final class LoadingLogo121 {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("theladscore", "loading_logo");
    private static final ResourceLocation PARTS = ResourceLocation.fromNamespaceAndPath("theladscore", "loading_logo_parts");
    private static boolean tried, ready, partsTried, partsReady;

    private LoadingLogo121() {}

    public static boolean ready() {
        if (tried) return ready;
        tried = true;
        try (InputStream in = LoadingScreenTheme.class.getResourceAsStream(LoadingScreenTheme.LOGO)) {
            if (in == null) throw new IllegalStateException(LoadingScreenTheme.LOGO + " is missing");
            DynamicTexture texture = new DynamicTexture(NativeImage.read(in));
            Minecraft.getInstance().getTextureManager().register(ID, texture);
            texture.setFilter(true, false); // linear, no mipmaps: the 1024 px wordmark is drawn small
            ready = true;
        } catch (Exception failure) {
            LoggerFactory.getLogger("TheLadsCore").error("Lads loading screen logo unavailable", failure);
        }
        return ready;
    }

    /** Sunflower MC: the logo in layers, for the letters, flowers and hearts coming in one after another. */
    private static boolean partsReady() {
        if (partsTried || LoadingScreenTheme.LOGO_PARTS == null) return partsReady;
        partsTried = true;
        try (InputStream in = LoadingScreenTheme.class.getResourceAsStream(LoadingScreenTheme.LOGO_PARTS)) {
            if (in == null) throw new IllegalStateException(LoadingScreenTheme.LOGO_PARTS + " is missing");
            DynamicTexture texture = new DynamicTexture(NativeImage.read(in));
            Minecraft.getInstance().getTextureManager().register(PARTS, texture);
            texture.setFilter(true, false);
            partsReady = true;
        } catch (Exception failure) {
            LoggerFactory.getLogger("TheLadsCore").error("Sunflower MC logo intro unavailable, showing the plain logo", failure);
        }
        return partsReady;
    }

    /** One frame of the Lads loading screen (vanilla's overlay and Forge's both draw it). */
    public static void draw(GuiGraphics graphics, float progress, float alpha, float barAlpha) {
        var adapter = new GuiGraphicsLadsAdapter121(graphics, Minecraft.getInstance().font);
        adapter.managed(() -> LoadingScreenTheme.render(adapter, graphics.guiWidth(), graphics.guiHeight(),
            progress, alpha, barAlpha, new LoadingScreenTheme.PartLogo() {
                @Override public void draw(int x, int y, int width, int height, float a) {
                    if (!ready()) return;
                    begin(a);
                    graphics.blit(ID, x, y, width, height, 0, 0, LoadingScreenTheme.LOGO_WIDTH, LoadingScreenTheme.LOGO_HEIGHT,
                        LoadingScreenTheme.LOGO_WIDTH, LoadingScreenTheme.LOGO_HEIGHT);
                    graphics.setColor(1f, 1f, 1f, 1f);
                }

                @Override public boolean parts() { return partsReady(); }

                @Override public void part(int layer, int sx, int sy, int sw, int sh, float x, float y, float scale, float a) {
                    if (a <= 0) return;
                    begin(a);
                    graphics.pose().pushPose();
                    graphics.pose().translate(x, y, 0);
                    graphics.pose().scale(scale, scale, 1);
                    graphics.blit(PARTS, 0, 0, sw, sh, sx, sy + layer * LoadingScreenTheme.LOGO_HEIGHT, sw, sh,
                        LoadingScreenTheme.LOGO_WIDTH, LoadingScreenTheme.LOGO_HEIGHT * LoadingScreenTheme.LOGO_LAYERS);
                    graphics.pose().popPose();
                    graphics.setColor(1f, 1f, 1f, 1f);
                }

                private void begin(float a) {
                    graphics.flush(); // the glow fills before the logo are still buffered; the logo is a direct draw
                    RenderSystem.enableBlend();
                    RenderSystem.defaultBlendFunc();
                    graphics.setColor(1f, 1f, 1f, a);
                }
            }));
        if (com.thelads.core.client.qa.QaProgress.on()) adapter.managed(() -> com.thelads.core.client.qa.QaProgress.drawLoading(adapter)); // QA only: the bar over the loading screen
        LoadingQa121.frame(alpha);
    }
}
