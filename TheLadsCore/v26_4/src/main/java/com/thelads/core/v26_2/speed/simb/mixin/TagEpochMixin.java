package com.thelads.core.v26_2.speed.simb.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.simb.TagEpoch;
import net.minecraft.core.MappedRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** See {@link TagEpoch}. */
@SpeedMixin(feature = "sim.recipes", rivals = {"fastsuite"})
@Mixin(MappedRegistry.class)
public abstract class TagEpochMixin {
    @Inject(method = "refreshTagsInHolders()V", at = @At("RETURN"))
    private void lads$speed$simb$newTags(CallbackInfo ci) {
        TagEpoch.bump();
    }
}
