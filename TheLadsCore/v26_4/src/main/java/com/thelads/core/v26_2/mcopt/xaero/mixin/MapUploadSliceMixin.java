package com.thelads.core.v26_2.mcopt.xaero.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.thelads.core.v26_2.mcopt.xaero.XaeroSlice;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "xaero.map.MapProcessor", remap = false)
public class MapUploadSliceMixin {
    @ModifyExpressionValue(method = "onRenderProcess",
        at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(JJ)J", ordinal = 0, remap = false), remap = false, require = 0)
    private long lads$sliceUpload(long original) {
        return XaeroSlice.uploadWindow(original);
    }
}
