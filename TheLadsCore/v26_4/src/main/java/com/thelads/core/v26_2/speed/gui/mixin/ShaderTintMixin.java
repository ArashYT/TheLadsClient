package com.thelads.core.v26_2.speed.gui.mixin;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.gui.PlainTint;
import net.minecraft.client.renderer.ShaderManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Looks whose GUI shader is in use whenever new shaders take over; without this the vignette is never left out. */
@SpeedMixin(feature = "gui.vignetteSkip", rivals = {"immediatelyfast", "exordium", "iris", "oculus"})
@Mixin(ShaderManager.class)
abstract class ShaderTintMixin {
    @Inject(method = "apply", at = @At("RETURN"))
    private void lads$speed$gui$shadersLoaded(CallbackInfo ci) {
        try {
            PlainTint.shadersLoaded();
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.GUI_VIGNETTE_SKIP, t);
        }
    }
}
