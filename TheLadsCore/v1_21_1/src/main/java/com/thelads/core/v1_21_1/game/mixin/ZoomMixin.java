package com.thelads.core.v1_21_1.game.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.v1_21_1.feature.NativeFeatures121;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(GameRenderer.class)
public class ZoomMixin {
    // Wraps the whole method: mods that set the return value at RETURN skip anything injected there.
    @WrapMethod(method = "getFov(Lnet/minecraft/client/Camera;FZ)D", require = 1)
    private double ladsFov(Camera camera, float delta, boolean world, Operation<Double> original) {
        return NativeFeatures121.fov(original.call(camera, delta, world).floatValue(), !world);
    }
}
