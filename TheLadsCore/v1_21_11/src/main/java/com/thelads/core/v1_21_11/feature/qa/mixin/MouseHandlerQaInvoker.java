package com.thelads.core.v1_21_11.feature.qa.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The GLFW scroll callback, so QA scrolls take a physical wheel's path (ZoomCapture: the hotbar must keep its slot). */
@Mixin(MouseHandler.class)
public interface MouseHandlerQaInvoker {
    @Invoker("onScroll") void ladsQaScroll(long window, double horizontal, double vertical);
    @Accessor("xpos") void ladsQaXpos(double value);
    @Accessor("ypos") void ladsQaYpos(double value);
    @org.spongepowered.asm.mixin.gen.Invoker("onButton") void ladsQaButton(long window, net.minecraft.client.input.MouseButtonInfo info, int action);
    @org.spongepowered.asm.mixin.gen.Invoker("onMove") void ladsQaMove(long window, double x, double y);
}
