package com.thelads.core.v1_21_11.mixin;
import com.thelads.core.v1_21_11.feature.NativeFeatures;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
public class KeyboardInputMixin extends ClientInput {
    @Inject(method = "tick()V", at = @At("TAIL"), require = 1)
    private void ladsMovement(CallbackInfo ci) {
        // Typing in a Lads text box must never walk the player, whatever state the walk keys were left in.
        var screen = net.minecraft.client.Minecraft.getInstance().screen;
        if (screen != null && com.thelads.core.v1_21_11.gui.InputCapture.captured(screen)) { keyPresses = net.minecraft.world.entity.player.Input.EMPTY; return; }
        keyPresses = NativeFeatures.movement(keyPresses);
    }

    /** Inventory Move (gated): the walk and jump keys with a container screen open (ChatTweaks12111.moveKey). */
    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "tick()V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;isDown()Z"), require = 7)
    private boolean ladsInventoryMove(net.minecraft.client.KeyMapping key, com.llamalad7.mixinextras.injector.wrapoperation.Operation<Boolean> original) {
        return original.call(key) || com.thelads.core.v1_21_11.feature.ChatTweaks12111.moveKey(key);
    }
}
