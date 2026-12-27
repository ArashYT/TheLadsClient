package com.thelads.core.v1_21_1.hud.chat.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.config.PackProfile;
import java.util.function.Supplier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Sunflower MC: skip Narrator mode when cycling modes on Supplementaries' Speaker Block screen. */
@Pseudo
@Mixin(targets = "net.mehvahdjukaar.supplementaries.client.screens.SpeakerBlockScreen", remap = false)
public abstract class PackSupplementariesSpeakerMixin {
    @WrapOperation(
        method = "toggleMode",
        at = @At(value = "INVOKE", target = "Ljava/util/function/Supplier;get()Ljava/lang/Object;"),
        require = 0)
    private Object lads$packDisableSpeakerNarratorMode(Supplier<?> supplier, Operation<Object> original) {
        return PackProfile.active() ? Boolean.FALSE : original.call(supplier);
    }
}
