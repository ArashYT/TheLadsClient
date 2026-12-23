package com.thelads.core.v1_21_1.render.mixin;

import com.thelads.core.v1_21_1.render.RenderProbe121;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** QA (1.8.5 render capture): each frame's render CPU time while RenderProbe121 measures, and its finished frame. */
@Mixin(GameRenderer.class)
public abstract class GameRendererProbeMixin {
    @Inject(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At("HEAD"))
    private void lads$start(net.minecraft.client.DeltaTracker delta, boolean renderLevel, CallbackInfo ci) { RenderProbe121.frameStart(); }

    @Inject(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At("RETURN"))
    private void lads$end(net.minecraft.client.DeltaTracker delta, boolean renderLevel, CallbackInfo ci) { RenderProbe121.frameEnd(); }
}
