package com.thelads.core.v1_21_1.hud.chat.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.config.PackProfile;
import com.thelads.core.v1_21_1.gui.ScreenTextGuard121;
import com.thelads.core.v1_21_1.hud.Hud121;
import net.minecraft.client.GameNarrator;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** DisableNarrator: Ctrl+B does not turn the narrator on (nor while typing in a focused Lads text box). */
@Mixin(KeyboardHandler.class)
public abstract class NarratorShortcutMixin {
    @WrapOperation(method = "keyPress", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/GameNarrator;isActive()Z"), require = 1)
    private boolean lads$disableShortcut(GameNarrator narrator, Operation<Boolean> original) {
        return !PackProfile.active()
            && !Hud121.enabled("DisableNarrator")
            && !ScreenTextGuard121.isEditingText(Minecraft.getInstance().screen)
            && original.call(narrator);
    }
}
