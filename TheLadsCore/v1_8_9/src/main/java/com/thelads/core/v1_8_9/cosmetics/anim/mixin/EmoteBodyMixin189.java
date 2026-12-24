package com.thelads.core.v1_8_9.cosmetics.anim.mixin;

import com.thelads.core.v1_8_9.cosmetics.anim.EmoteAnim189;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.culling.ICamera;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * First person while emoting: vanilla leaves the camera's own player out of the entity pass unless the view is third person, so the
 * view counts as third person for that pass only (the camera is already placed). A shader shadow pass is third person already.
 */
@Mixin(RenderGlobal.class)
public abstract class EmoteBodyMixin189 {
    @Inject(method = "renderEntities", at = @At("HEAD"), require = 1)
    private void ladsBodyBegin(Entity view, ICamera camera, float partialTicks, CallbackInfo ci) {
        if (!EmoteAnim189.firstPersonBody()) return;
        EmoteAnim189.body = true;
        Minecraft.getMinecraft().gameSettings.thirdPersonView = 1;
    }

    @Inject(method = "renderEntities", at = @At("RETURN"), require = 1)
    private void ladsBodyEnd(Entity view, ICamera camera, float partialTicks, CallbackInfo ci) {
        if (!EmoteAnim189.body) return;
        EmoteAnim189.body = false;
        Minecraft.getMinecraft().gameSettings.thirdPersonView = 0;
    }
}
