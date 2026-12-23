package com.thelads.core.v1_21_1.mixin;

import com.thelads.core.client.hud.HudCover;
import com.thelads.core.client.hud.PotionHudElement;
import com.thelads.core.client.hud.ScoreboardHudElement;
import com.thelads.core.v1_21_1.gui.DraggableHudScreen121;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.scores.Objective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public class ScoreboardMixin {
    @Inject(method = "displayScoreboardSidebar(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/world/scores/Objective;)V",
        at = @At("HEAD"), cancellable = true, require = 1)
    private void ladsSidebar(GuiGraphics graphics, Objective objective, CallbackInfo ci) {
        if (Minecraft.getInstance().screen instanceof DraggableHudScreen121
            || ScoreboardHudElement.shouldReplaceVanillaScoreboard()
            || HudCover.sidebarCovered(graphics.guiWidth(), graphics.guiHeight(), Minecraft.getInstance().font::width)) {
            ci.cancel();
        }
    }

    /** The Lads Potion Effects module replaces vanilla's top-right effect icons; when off, they step aside under the tab list or debug text (HudCover). Forge's potion icons overlay calls this too. */
    @Inject(method = "renderEffects", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$effects(GuiGraphics graphics, net.minecraft.client.DeltaTracker delta, CallbackInfo ci) {
        if (PotionHudElement.shouldReplaceVanillaEffects()) {
            ci.cancel();
            return;
        }
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        int beneficial = 0, harmful = 0;
        for (var effect : player.getActiveEffects()) if (effect.showIcon()) { if (effect.getEffect().value().isBeneficial()) beneficial++; else harmful++; }
        if (HudCover.effectsCovered(graphics.guiWidth(), beneficial, harmful)) ci.cancel();
    }
}
