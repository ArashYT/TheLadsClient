package com.thelads.core.v1_21_1.mixin;

import com.thelads.core.v1_21_1.gui.Screenshots121;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Style;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Screen.class)
public abstract class ScreenClickMixin121 {
    @Inject(method = "handleComponentClicked", at = @At("HEAD"), cancellable = true)
    private void ladsHandleScreenshotAction(Style style, CallbackInfoReturnable<Boolean> cir) {
        ClickEvent clickEvent = style == null ? null : style.getClickEvent();
        if (clickEvent instanceof Screenshots121.ScreenshotChatActionClickEvent ae) {
            Screenshots121.handleClick(ae);
            cir.setReturnValue(true);
        }
    }
}
