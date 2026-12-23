package com.thelads.core.v1_21_1.game.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.thelads.core.v1_21_1.feature.NativeFeatures121;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRenderer.class)
public class ZoomMixin {
    // Not a cancellable RETURN inject: another mod's one can return before ours runs.
    @ModifyReturnValue(method = "getFov(Lnet/minecraft/client/Camera;FZ)D", at = @At("RETURN"), require = 1)
    private double ladsFov(double fov, Camera camera, float delta, boolean world) {
        return NativeFeatures121.fov((float) fov, !world);
    }
}
