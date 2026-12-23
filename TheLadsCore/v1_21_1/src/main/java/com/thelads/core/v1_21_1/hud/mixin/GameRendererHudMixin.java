package com.thelads.core.v1_21_1.hud.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.v1_21_1.hud.HudPipeline121;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The Lads HUD is drawn right after the whole in-game GUI, from the one call GameRenderer makes to it. That call is the same on
 * plain Fabric and under Forge, whose ForgeGui replaces Gui.render itself (a TAIL injection into Gui.render never runs there).
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererHudMixin {
    @WrapOperation(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/Gui;render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V"), require = 1)
    private void lads$hud(Gui gui, GuiGraphics graphics, DeltaTracker delta, Operation<Void> original) {
        HudPipeline121.beforeGui(graphics);
        original.call(gui, graphics, delta);
        HudPipeline121.afterGui(graphics);
    }
}
