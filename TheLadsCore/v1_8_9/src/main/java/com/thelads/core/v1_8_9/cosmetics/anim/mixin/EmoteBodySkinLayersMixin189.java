package com.thelads.core.v1_8_9.cosmetics.anim.mixin;

import com.thelads.core.v1_8_9.cosmetics.anim.EmoteAnim189;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** First person body: the bundled 3D Skin Layers' head layer is left out too. */
@Pseudo
@Mixin(targets = "dev.tr7zw.skinlayers.renderlayers.HeadLayerFeatureRenderer", remap = false)
public abstract class EmoteBodySkinLayersMixin189 {
    @Inject(method = "doRenderLayer", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void ladsBodyNoHeadLayer(AbstractClientPlayer player, float a, float b, float c, float d, float e, float f, float g, CallbackInfo ci) {
        if (EmoteAnim189.body && player == Minecraft.getMinecraft().thePlayer) ci.cancel();
    }
}
