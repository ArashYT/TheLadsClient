package com.thelads.core.v1_21_11.embedded.entityculling.mixin;

import com.thelads.core.v1_21_11.embedded.entityculling.EntityCulling;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The frame's clock, read once before its entities and block entities are extracted (not once per entity). */
@Mixin(LevelRenderer.class)
public abstract class LevelExtractorMixin {
    @Inject(method = "extractVisibleEntities(Lnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/culling/Frustum;Lnet/minecraft/client/DeltaTracker;Lnet/minecraft/client/renderer/state/LevelRenderState;)V", at = @At("HEAD"))
    private void lads$frameClock(CallbackInfo ci) {
        EntityCulling.frame();
    }
}
