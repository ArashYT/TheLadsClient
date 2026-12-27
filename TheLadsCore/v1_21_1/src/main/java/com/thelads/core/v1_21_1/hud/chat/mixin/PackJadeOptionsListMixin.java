package com.thelads.core.v1_21_1.hud.chat.mixin;

import com.thelads.core.config.PackProfile;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Sunflower MC: omit Jade's Narrate keybind row and Text to Speech Mode option from Jade's config screen. */
@Pseudo
@Mixin(targets = "snownee.jade.gui.config.OptionsList", remap = false)
public abstract class PackJadeOptionsListMixin {
    @Inject(method = "keybind", at = @At("HEAD"), cancellable = true, require = 0)
    private void lads$packHideJadeNarrateKeybind(KeyMapping key, CallbackInfo ci) {
        if (PackProfile.active() && key != null && "key.jade.narrate".equals(key.getName())) ci.cancel();
    }

    @Inject(
        method = "choices(Ljava/lang/String;Ljava/util/function/Supplier;Ljava/util/function/Consumer;)Lsnownee/jade/gui/config/value/OptionValue;",
        at = @At("HEAD"),
        cancellable = true,
        require = 0)
    private void lads$packHideJadeTtsMode(String key, Supplier<?> getter, Consumer<?> setter, CallbackInfoReturnable<Object> cir) {
        if (PackProfile.active() && "tts_mode".equals(key)) cir.setReturnValue(null);
    }
}
