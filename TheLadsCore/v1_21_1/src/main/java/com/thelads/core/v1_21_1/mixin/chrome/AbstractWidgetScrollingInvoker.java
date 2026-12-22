package com.thelads.core.v1_21_1.mixin.chrome;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** AbstractWidget's protected static label drawing (it scrolls a label that does not fit). */
@Mixin(AbstractWidget.class)
public interface AbstractWidgetScrollingInvoker {
    @Invoker("renderScrollingString")
    static void lads$renderScrolling(GuiGraphics g, Font font, Component text, int left, int top, int right, int bottom, int color) {
        throw new AssertionError();
    }
}
