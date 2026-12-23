package com.thelads.core.v1_21_11.cosmetics.anim.mixin;

import com.thelads.core.v1_21_11.cosmetics.anim.ShowcaseEmote12111;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Showcase only (ShowcaseEmote12111): first person keeps the hand with the HUD hidden (F1), as the clean shots need. */
@Mixin(GameRenderer.class)
public class ShowcaseHandsMixin12111 {
    @Redirect(method = "renderItemInHand", at = @At(value = "FIELD", target = "Lnet/minecraft/client/Options;hideGui:Z"))
    private boolean lads$showcaseHands(Options options) {
        return options.hideGui && !ShowcaseEmote12111.handsWithHudHidden();
    }
}