package com.thelads.core.v1_21_1.cosmetics.anim.mixin;

import com.thelads.core.v1_21_1.cosmetics.anim.EmoteAnim121;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A skull or block worn on the head would fill the first-person view. */
@Mixin(CustomHeadLayer.class)
public class EmoteBodyHeadMixin121 {
    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V", at = @At("HEAD"), cancellable = true)
    private void lads$emoteBody(CallbackInfo callback) {
        if (EmoteAnim121.body) callback.cancel();
    }
}
