package com.thelads.core.v1_21_11.mixin;

import com.thelads.core.v1_21_11.feature.crosshair.NativeCrosshair;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import net.minecraft.client.renderer.state.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DebugScreenOverlay.class)
public class CrosshairDebugMixin {
    @Inject(method="render3dCrosshair",at=@At("HEAD"),cancellable=true,require=1)
    private void lads$debugVisibility(CallbackInfo callback){if(NativeCrosshair.suppressDebugAxes())callback.cancel();}
}
