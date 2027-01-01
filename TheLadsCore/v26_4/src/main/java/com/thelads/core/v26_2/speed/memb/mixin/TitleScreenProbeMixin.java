package com.thelads.core.v26_2.speed.memb.mixin;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.memb.SpeedMemoryProbe;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@SpeedMixin(feature = "mem.probe")
@Mixin(TitleScreen.class)
public abstract class TitleScreenProbeMixin {
    @Inject(method = "init", at = @At("TAIL"))
    private void lads$speed$memb$probe(CallbackInfo ci) {
        if (SpeedFeature.MEM_PROBE.on()) SpeedMemoryProbe.titleShown();
    }
}
