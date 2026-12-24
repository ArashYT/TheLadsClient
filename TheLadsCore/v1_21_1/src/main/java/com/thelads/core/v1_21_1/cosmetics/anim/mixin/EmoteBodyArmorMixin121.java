package com.thelads.core.v1_21_1.cosmetics.anim.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.thelads.core.v1_21_1.cosmetics.anim.EmoteAnim121;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The helmet would be around the first-person camera. */
@Mixin(HumanoidArmorLayer.class)
public class EmoteBodyArmorMixin121 {
    @Inject(method = "renderArmorPiece", at = @At("HEAD"), cancellable = true)
    private void lads$emoteBody(PoseStack pose, MultiBufferSource buffers, LivingEntity entity, EquipmentSlot slot, int light, HumanoidModel<?> model, CallbackInfo callback) {
        if (EmoteAnim121.body && slot == EquipmentSlot.HEAD) callback.cancel();
    }
}
