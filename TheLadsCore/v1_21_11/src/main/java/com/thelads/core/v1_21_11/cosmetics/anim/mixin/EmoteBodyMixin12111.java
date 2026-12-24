package com.thelads.core.v1_21_11.cosmetics.anim.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.v1_21_11.cosmetics.anim.EmoteAnim12111;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * First-person body while emoting: the world's extraction, which leaves out the camera's own entity in first person, keeps the local
 * player, and marks its state. Only this pass: the inventory preview and a shader's shadow pass extract their own, unmarked.
 */
@Mixin(LevelRenderer.class)
public class EmoteBodyMixin12111 {
    @WrapOperation(method = "extractVisibleEntities", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;isDetached()Z"))
    private boolean lads$keepSelf(Camera camera, Operation<Boolean> original) {
        return original.call(camera) || EmoteAnim12111.firstPersonBody();
    }

    @Inject(method = "extractVisibleEntities", at = @At("TAIL"))
    private void lads$markSelf(Camera camera, Frustum frustum, DeltaTracker delta, LevelRenderState output, CallbackInfo callback) {
        EmoteAnim12111.markFirstPersonBody(output);
    }
}
