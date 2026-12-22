package com.thelads.core.v1_21_1.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.v1_21_1.feature.NativeFeatures;
import com.thelads.core.v1_21_1.feature.NativeMenuKey;
import com.thelads.core.v1_21_1.gui.DraggableHudScreen121;
import com.thelads.core.v1_21_1.gui.LadsSettingsScreen121;
import net.minecraft.client.GameNarrator;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public class KeyboardHandlerMixin {
    @Inject(method = "keyPress(JIIII)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void ladsKey(long window, int key, int scancode, int action, int modifiers, CallbackInfo ci) {
        if (window != Minecraft.getInstance().getWindow().getWindow()) return;
        if (NativeMenuKey.key(key, scancode, action, modifiers)) { ci.cancel(); return; }
        NativeFeatures.key(key, scancode, action);
    }

    @WrapOperation(method = "keyPress(JIIII)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;matches(II)Z"))
    private boolean ladsGuardFocusedTextInput(KeyMapping mapping, int key, int scancode, Operation<Boolean> original) {
        if (!isFunctionKey(key) && isEditingText(Minecraft.getInstance().screen)) {
            return false;
        }
        return original.call(mapping, key, scancode);
    }

    @WrapOperation(method = "keyPress(JIIII)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/GameNarrator;isActive()Z"))
    private boolean ladsGuardNarratorWhileEditing(GameNarrator narrator, Operation<Boolean> original) {
        if (isEditingText(Minecraft.getInstance().screen)) return false;
        return original.call(narrator);
    }

    private static boolean isEditingText(Screen screen) {
        if (screen == null) return false;
        if (screen.getFocused() instanceof EditBox editBox && editBox.canConsumeInput()) return true;
        var path = screen.getCurrentFocusPath();
        if (path != null && path.component() instanceof EditBox pathEdit && pathEdit.canConsumeInput()) return true;
        if (screen instanceof LadsSettingsScreen121 ls) return ls.ui().isEditingText();
        return screen instanceof DraggableHudScreen121 ds && ds.ui().isEditingText();
    }

    private static boolean isFunctionKey(int key) {
        return key >= GLFW.GLFW_KEY_F1 && key <= GLFW.GLFW_KEY_F25;
    }
}
