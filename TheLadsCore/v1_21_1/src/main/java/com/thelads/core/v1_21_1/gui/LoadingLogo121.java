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
    private static boolean tried, ready;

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

    /** One frame of the Lads loading screen (vanilla's overlay and Forge's both draw it). */
    public static void draw(GuiGraphics graphics, float progress, float alpha, float barAlpha) {
        var adapter = new GuiGraphicsLadsAdapter121(graphics, Minecraft.getInstance().font);
        adapter.managed(() -> LoadingScreenTheme.render(adapter, graphics.guiWidth(), graphics.guiHeight(),
            progress, alpha, barAlpha, (x, y, width, height, a) -> {
                if (ready()) {
                    graphics.flush(); // the glow fills before the logo are still buffered; the logo is a direct draw
                    RenderSystem.enableBlend();
                    RenderSystem.defaultBlendFunc();
                    graphics.setColor(1f, 1f, 1f, a);
                    graphics.blit(ID, x, y, width, height, 0, 0, LoadingScreenTheme.LOGO_WIDTH, LoadingScreenTheme.LOGO_HEIGHT,
                        LoadingScreenTheme.LOGO_WIDTH, LoadingScreenTheme.LOGO_HEIGHT);
                    graphics.setColor(1f, 1f, 1f, 1f);
                }
            }));
        if (com.thelads.core.client.qa.QaProgress.on()) adapter.managed(() -> com.thelads.core.client.qa.QaProgress.drawLoading(adapter)); // QA only: the bar over the loading screen
        if (alpha >= 1f) LoadingQa121.frame();
    }
}
