package com.thelads.core.v1_21_1.ladsapi.minigame.world.mixin;

import net.minecraft.client.DeltaTracker;
import com.thelads.core.client.ladsapi.minigame.CameraState;
import com.thelads.core.client.ladsapi.minigame.Minigame;
import com.thelads.core.v1_21_1.ladsapi.minigame.world.CameraRender121;
import com.thelads.core.v1_21_1.ladsapi.minigame.world.FxPost121;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Minigame fx shaders, the shot's field of view and the hidden hand on 1.21.1. Runs after the other Lads world hooks (priority) so its
 * post effect sees the finished picture; vanilla's own post effect is processed before the point used here and is left alone.
 */
@Mixin(value = GameRenderer.class, priority = 1100)
public abstract class MgGameRendererMixin121 {
    @Shadow @Final private Minecraft minecraft;

    // Same point as RenderScaleMixin: the world pass and vanilla's post effect are done, vanilla now binds the main target for the HUD.
    @Inject(method = "render", at = @At(value = "INVOKE", ordinal = 0,
        target = "Lnet/minecraft/client/Minecraft;getMainRenderTarget()Lcom/mojang/blaze3d/pipeline/RenderTarget;"))
    private void lads$fxShader(DeltaTracker delta, boolean renderLevel, CallbackInfo ci) {
        FxPost121.afterWorld(minecraft);
    }

    @Inject(method = "reloadShaders", at = @At("HEAD"))
    private void lads$fxReload(net.minecraft.server.packs.resources.ResourceProvider provider, CallbackInfo ci) {
        FxPost121.reload();
    }

    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void lads$shotFov(Camera camera, float partial, boolean useFovSetting, CallbackInfoReturnable<Double> cir) {
        if (!useFovSetting) return;
        CameraState.Pose p = CameraRender121.current();
        if (p != null) cir.setReturnValue(p.fov());
        CameraRender121.fov = cir.getReturnValueD();
    }

    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void lads$noHand(CallbackInfo ci) {
        if (CameraRender121.current() != null || Minigame.camera.hidesHud(Minigame.now())) ci.cancel(); // the shot's view has no held item
    }
}
