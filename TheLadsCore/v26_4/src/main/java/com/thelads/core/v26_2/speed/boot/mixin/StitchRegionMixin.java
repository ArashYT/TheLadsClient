package com.thelads.core.v26_2.speed.boot.mixin;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.client.renderer.texture.Stitcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads. Sprites come sorted by size, so every region is asked again and again
 * for room for the same size and searches all of its parts each time. A region only ever gets fuller: once it has refused a
 * size it always will, so the last refused size is answered at once.
 */
@SpeedMixin(feature = "boot.stitchFast")
@Mixin(Stitcher.Region.class)
abstract class StitchRegionMixin {
    /** Width and height of the last refused sprite; 0 is none. */
    @Unique private long lads$speed$boot$refused;

    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
    private void lads$speed$boot$refuseAgain(@Coerce Object holder, CallbackInfoReturnable<Boolean> cir) {
        if (lads$speed$boot$refused != 0 && lads$speed$boot$refused == lads$speed$boot$size(holder) && SpeedFeature.BOOT_STITCH_FAST.on()) cir.setReturnValue(false);
    }

    @Inject(method = "add", at = @At("RETURN"))
    private void lads$speed$boot$keepRefusal(@Coerce Object holder, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ()) lads$speed$boot$refused = lads$speed$boot$size(holder);
    }

    @Unique
    private static long lads$speed$boot$size(Object holder) {
        return holder instanceof StitchHolderAccess h ? (long) h.lads$speed$boot$width() << 32 | h.lads$speed$boot$height() : 0;
    }
}
