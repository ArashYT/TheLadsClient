package com.thelads.core.v1_21_11.mixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.v1_21_11.feature.NativeFeatures;
import com.thelads.core.v1_21_11.ladsapi.minigame.world.CameraRender12111;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(GameRenderer.class)
public class ZoomMixin {
    // Wraps the whole method: mods that set the return value at RETURN skip anything injected there.
    @WrapMethod(method = "getFov(Lnet/minecraft/client/Camera;FZ)F", require = 1)
    private float ladsFov(Camera camera, float delta, boolean world, Operation<Float> original) {
        float fov = original.call(camera, delta, world);
        if (world && CameraRender12111.current() != null) return fov; // a minigame shot keeps its own field of view
        return NativeFeatures.fov(fov, !world);
    }
}
