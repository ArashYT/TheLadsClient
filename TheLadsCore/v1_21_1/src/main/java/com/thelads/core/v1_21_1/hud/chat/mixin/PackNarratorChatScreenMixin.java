package com.thelads.core.v1_21_1.hud.chat.mixin;

import com.thelads.core.config.PackProfile;
import java.util.Arrays;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.options.ChatOptionsScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Sunflower MC: remove the Narrator button from Chat Settings. */
@Mixin(ChatOptionsScreen.class)
public abstract class PackNarratorChatScreenMixin {
    @Inject(method = "options", at = @At("RETURN"), cancellable = true, require = 1)
    private static void lads$packHideNarratorChatOption(Options options, CallbackInfoReturnable<OptionInstance<?>[]> cir) {
        if (!PackProfile.active()) return;
        OptionInstance<?> narrator = options.narrator();
        cir.setReturnValue(Arrays.stream(cir.getReturnValue())
            .filter(o -> o != narrator)
            .toArray(OptionInstance<?>[]::new));
    }
}
