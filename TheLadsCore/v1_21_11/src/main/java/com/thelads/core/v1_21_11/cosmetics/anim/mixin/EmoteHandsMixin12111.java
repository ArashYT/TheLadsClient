package com.thelads.core.v1_21_11.cosmetics.anim.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.thelads.core.v1_21_11.cosmetics.anim.EmoteAnim12111;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Emotes in first person: the dancing arms are drawn with the hands; the normal hand/item lowers while they show (EmoteHandHeightMixin12111). */
@Mixin(ItemInHandRenderer.class)
public class EmoteHandsMixin12111 {
    /** The first-person body has its own arms and items: vanilla's hands do not draw. */
    @Inject(method = "renderHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void lads$bodyInstead(CallbackInfo callback) {
        if (EmoteAnim12111.firstPersonBody()) callback.cancel();
    }

    // Before the submitted nodes are drawn: at TAIL the frame is already flushed.
    @Inject(method = "renderHandsWithItems", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;renderAllFeatures()V"))
    private void lads$emoteArms(float partialTicks, PoseStack pose, SubmitNodeCollector collector, LocalPlayer player, int light,
                                CallbackInfo callback) {
        EmoteAnim12111.firstPersonArms(pose, collector, partialTicks);
    }
}
