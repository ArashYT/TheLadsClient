package com.thelads.core.v1_21_11.mixin.pvp;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.thelads.core.client.PvpVisuals;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.effect.MobEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Overlays' fire options and Totem Animation. The fire call is skipped whole (LowFireMixin's push and pop wrap the same call, so they
 * stay paired); its two quads share one color (alpha 0.9). The totem's 0.8 size is the one scale in the animation.
 */
@Mixin(ScreenEffectRenderer.class)
public class ScreenEffectPvpMixin12111 {
    @WrapWithCondition(method = "renderScreenEffect", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ScreenEffectRenderer;renderFire("
        + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;)V"))
    private boolean lads$fire(PoseStack pose, MultiBufferSource buffers, TextureAtlasSprite sprite) {
        var player = Minecraft.getInstance().player;
        return PvpVisuals.fireOpacity > 0 && !(PvpVisuals.hideFireWithResistance && player != null && player.hasEffect(MobEffects.FIRE_RESISTANCE));
    }

    @ModifyConstant(method = "renderFire", constant = @Constant(floatValue = 0.9F))
    private static float lads$fireOpacity(float alpha) {
        return alpha * Math.max(0, Math.min(1, PvpVisuals.fireOpacity));
    }

    @Inject(method = "renderItemActivationAnimation", at = @At("HEAD"), cancellable = true)
    private void lads$hideTotem(PoseStack pose, float partialTicks, SubmitNodeCollector collector, CallbackInfo ci) {
        if (PvpVisuals.hideTotem) ci.cancel();
    }

    @WrapOperation(method = "renderItemActivationAnimation", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;scale(FFF)V"))
    private void lads$totemScale(PoseStack pose, float x, float y, float z, Operation<Void> original) {
        float s = PvpVisuals.totemScale;
        original.call(pose, x * s, y * s, z * s);
    }
}
