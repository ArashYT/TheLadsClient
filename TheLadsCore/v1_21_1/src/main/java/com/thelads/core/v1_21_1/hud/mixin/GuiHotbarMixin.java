package com.thelads.core.v1_21_1.hud.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.client.FrameAnimation;
import com.thelads.core.v1_21_1.hud.Hud121;
import com.thelads.core.v1_21_1.hud.Raised121;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Smooth Hotbar and Raised's frame fix on vanilla's hotbar. The hotbar is Gui.renderItemHotbar in 1.21.1.
 */
@Mixin(Gui.class)
public abstract class GuiHotbarMixin {
    @Unique private final FrameAnimation lads$selection = new FrameAnimation();

    /** The selection frame (the second sprite of renderItemHotbar) glides to its slot, and gets its bottom row once the hotbar is lifted. */
    @WrapOperation(method = "renderItemHotbar", at = @At(value = "INVOKE", ordinal = 1,
        target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lnet/minecraft/resources/ResourceLocation;IIII)V"), require = 1)
    private void lads$selection(GuiGraphics graphics, ResourceLocation sprite, int x, int y, int width, int height, Operation<Void> original) {
        double speed = switch (Hud121.choice("SmoothHotbar", "Speed", 1)) {
            case 0 -> 10;
            case 2 -> 28;
            default -> 18;
        };
        int moved = (int) Math.round(lads$selection.update(x, speed, System.nanoTime(), Hud121.enabled("SmoothHotbar")));
        original.call(graphics, sprite, moved, y, width, height);
        // 1.21.1's selection sprite is 23 rows of a 24-row frame (the last one is off screen in vanilla), which shows once the
        // hotbar leaves the edge: its top row again closes the frame.
        if (Raised121.hotbar() > 0) graphics.blitSprite(sprite, width, height, 0, 0, moved, y + height, width, 1);
    }
}
