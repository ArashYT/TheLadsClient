package com.thelads.core.v26_2.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.modules.FreelookModule;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Freelook on 26.3: Camera.alignWithEntity turns the camera to Freelook's yaw and pitch instead of the entity's view (riding a minecart
 * too); the third-person distance check, frustum, name tags and particles all follow the camera. The front view's mirror still applies.
 */
@Mixin(Camera.class)
public abstract class FreelookCameraMixin {
    @WrapOperation(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewYRot(F)F"), require = 1)
    private float lads$freelookYaw(Entity entity, float partialTick, Operation<Float> original) {
        FreelookModule look = FreelookModule.get();
        return look.detached() ? look.yaw() : original.call(entity, partialTick);
    }

    @WrapOperation(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewXRot(F)F"), require = 1)
    private float lads$freelookPitch(Entity entity, float partialTick, Operation<Float> original) {
        FreelookModule look = FreelookModule.get();
        return look.detached() ? look.pitch() : original.call(entity, partialTick);
    }
}
