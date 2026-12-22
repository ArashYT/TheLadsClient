package com.thelads.core.v1_21_1.mixin;

import com.thelads.core.v1_21_1.feature.WindowTitle121;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class WindowTitleMixin121 {
    @Inject(method = "updateTitle", at = @At("HEAD"), cancellable = true)
    private void lads$updateTitle(CallbackInfo ci) {
        WindowTitle121.refresh((Minecraft) (Object) this);
        ci.cancel();
    }

    @Inject(method = "setScreen", at = @At("TAIL"))
    private void lads$afterSetScreen(Screen screen, CallbackInfo ci) {
        WindowTitle121.refresh((Minecraft) (Object) this);
    }
}
