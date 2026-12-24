package com.thelads.core.v1_20_1.cosmetics.anim.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.thelads.core.v1_20_1.cosmetics.anim.EmoteAnim1201;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** First-person body while emoting: the world draws the local player as F5 would, and only that draw is marked headless. */
@Mixin(LevelRenderer.class)
public class EmoteBodyMixin1201 {
    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;isDetached()Z"))
    private boolean lads$seeSelf(Camera camera, Operation<Boolean> original) {
        return original.call(camera) || EmoteAnim1201.firstPersonBody();
    }

    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/LevelRenderer;renderEntity(Lnet/minecraft/world/entity/Entity;DDDFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V"))
    private void lads$body(LevelRenderer renderer, Entity entity, double x, double y, double z, float partial, PoseStack pose,
                           MultiBufferSource buffers, Operation<Void> original) {
        EmoteAnim1201.body = entity == Minecraft.getInstance().player && EmoteAnim1201.firstPersonBody();
        try {
            original.call(renderer, entity, x, y, z, partial, pose, buffers);
        } finally {
            EmoteAnim1201.body = false;
        }
    }
}
