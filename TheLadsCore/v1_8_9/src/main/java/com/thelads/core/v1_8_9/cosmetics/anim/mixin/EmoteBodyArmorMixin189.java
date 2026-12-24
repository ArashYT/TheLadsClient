package com.thelads.core.v1_8_9.cosmetics.anim.mixin;

import com.thelads.core.v1_8_9.cosmetics.anim.EmoteAnim189;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.layers.LayerArmorBase;
import net.minecraft.entity.EntityLivingBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** First person body: no helmet around the camera. */
@Mixin(LayerArmorBase.class)
public abstract class EmoteBodyArmorMixin189 {
    @Inject(method = "renderLayer(Lnet/minecraft/entity/EntityLivingBase;FFFFFFFI)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void ladsBodyNoHelmet(EntityLivingBase entity, float a, float b, float c, float d, float e, float f, float g, int slot, CallbackInfo ci) {
        if (slot == 4 && EmoteAnim189.body && entity == Minecraft.getMinecraft().thePlayer) ci.cancel();
    }
}
