package com.thelads.core.v26_2.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Since 26.4 widgets and tooltips read the mouse from the graphics, so a screen that draws in a scaled pose has to scale it there. */
@Mixin(GuiGraphicsExtractor.class)
public interface GraphicsMouseAccessor {
    @Accessor("mouseX") int lads$rawMouseX();
    @Accessor("mouseY") int lads$rawMouseY();
    @Mutable @Accessor("mouseX") void lads$setMouseX(int x);
    @Mutable @Accessor("mouseY") void lads$setMouseY(int y);
}
