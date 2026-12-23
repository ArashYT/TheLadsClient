package com.thelads.core.v26_2.mixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.v26_2.feature.NativeFeatures;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Camera.class)
public class ZoomMixin {
    // Wraps the whole method: mods that set the return value at RETURN skip anything injected there.
    // A minigame shot replaces the result at the call site (MgCameraMixin26), outside this wrapper.
    @WrapMethod(method = "calculateFov(F)F", require = 1)
    private float ladsWorldFov(float delta, Operation<Float> original) {
        return NativeFeatures.fov(original.call(delta), false);
    }
    @WrapMethod(method = "calculateHudFov(F)F", require = 1)
    private float ladsHandFov(float delta, Operation<Float> original) {
        return NativeFeatures.fov(original.call(delta), true);
    }
}
