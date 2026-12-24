package com.thelads.core.v1_8_9.cosmetics.anim.mixin;

import com.thelads.core.v1_8_9.cosmetics.anim.EmoteAnim189;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.layers.LayerCustomHead;
import net.minecraft.entity.EntityLivingBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** First person body: no skull, pumpkin or block on the head. */
@Mixin(LayerCustomHead.class)
public abstract class EmoteBodyHeadMixin189 {
    @Inject(method = "doRenderLayer(Lnet/minecraft/entity/EntityLivingBase;FFFFFFF)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void ladsBodyNoHeadItem(EntityLivingBase entity, float a, float b, float c, float d, float e, float f, float g, CallbackInfo ci) {
        if (EmoteAnim189.body && entity == Minecraft.getMinecraft().thePlayer) ci.cancel();
    }
}
