package com.thelads.core.v1_20_1.game.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.v1_20_1.feature.NativeFeatures1201;
import com.thelads.core.v1_20_1.ladsapi.minigame.world.CameraRender1201;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(GameRenderer.class)
public class ZoomMixin {
    // Wraps the whole method: mods that set the return value at RETURN skip anything injected there.
    @WrapMethod(method = "getFov(Lnet/minecraft/client/Camera;FZ)D", require = 1)
    private double ladsFov(Camera camera, float delta, boolean world, Operation<Double> original) {
        double fov = original.call(camera, delta, world);
        if (world && CameraRender1201.current() != null) return fov; // a minigame shot keeps its own field of view
        double out = NativeFeatures1201.fov((float) fov, !world);
        if (world) CameraRender1201.fov = out; // waypoints are placed with the zoomed view
        return out;
    }
}
