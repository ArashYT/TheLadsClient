package com.thelads.core.v1_21_1.cosmetics.anim.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.thelads.core.v1_21_1.cosmetics.anim.EmoteAnim121;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Emotes in first person: while the emote moves the arms the normal hand/item lowers as for an item swap (vanilla raises it again
 * afterwards), and the dancing arms are drawn with the hands.
 */
@Mixin(ItemInHandRenderer.class)
public class EmoteItemInHandMixin121 {
    @Shadow private float mainHandHeight, oMainHandHeight, offHandHeight, oOffHandHeight;

    /** The first-person body (ours or First-Person Model while emoting) has its own arms and items: vanilla's hands do not draw. */
    @Inject(method = "renderHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void lads$bodyInstead(CallbackInfo callback) {
        if (EmoteAnim121.firstPersonBody() || (EmoteAnim121.isLocalEmoting() && EmoteAnim121.isFpmBodyActive())) callback.cancel();
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void lads$emoteLowersHands(CallbackInfo callback) {
        if (!EmoteAnim121.handsDown(Minecraft.getInstance().player)) return;
        mainHandHeight = Math.max(0, oMainHandHeight - 0.4f);
        offHandHeight = Math.max(0, oOffHandHeight - 0.4f);
    }

    @Inject(method = "renderHandsWithItems", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;endBatch()V"))
    private void lads$emoteArms(float partialTicks, PoseStack pose, MultiBufferSource.BufferSource buffers, LocalPlayer player, int light,
                                CallbackInfo callback) {
        EmoteAnim121.firstPersonArms((ItemInHandRenderer) (Object) this, pose, buffers, player, light, partialTicks);
    }
}
