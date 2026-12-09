package com.thelads.core.v26_2.feature.pvp.mixin;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.thelads.core.v26_2.feature.pvp.PvpVisuals26;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(OverlayTexture.class)
public final class OverlayTextureMixin26 {
    @Inject(method = "getTextureView", at = @At("RETURN"), cancellable = true)
    private void lads$customOverlayView(CallbackInfoReturnable<GpuTextureView> cir) {
        GpuTextureView custom = PvpVisuals26.customOverlayView();
        if (custom != null && !custom.isClosed()) cir.setReturnValue(custom);
    }
}
