package com.thelads.core.v26_2.speed.join.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.join.FirstView;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gives a section of the first view an upload time long past, which the fade reads as finished. 0 means "not uploaded". */
@SpeedMixin(feature = "join.firstView", rivals = {"sodium", "embeddium", "vulkanmod", "nvidium"})
@Mixin(SectionRenderDispatcher.RenderSection.class)
abstract class SectionFirstViewMixin {
    @Shadow private long uploadedTime;

    @Inject(method = "updateUploadTime", at = @At("HEAD"))
    private void lads$speed$join$noFade(CallbackInfo ci) {
        if (uploadedTime == 0L && FirstView.open()) uploadedTime = 1L;
    }
}
