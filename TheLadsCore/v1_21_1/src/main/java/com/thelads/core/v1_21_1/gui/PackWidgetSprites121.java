package com.thelads.core.v1_21_1.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** A pack profile shows its resource pack's purple buttons and sliders, so these draw the vanilla sprite, not the Lads surface. */
public final class PackWidgetSprites121 {
    private PackWidgetSprites121() { }

    public static void draw(GuiGraphics g, String sprite, int x, int y, int width, int height, float alpha) {
        RenderSystem.enableBlend();
        RenderSystem.enableDepthTest();
        g.setColor(1.0f, 1.0f, 1.0f, alpha);
        g.blitSprite(ResourceLocation.withDefaultNamespace("widget/" + sprite), x, y, width, height);
        g.setColor(1.0f, 1.0f, 1.0f, 1.0f);
    }
}
