package com.thelads.core.v1_21_11.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.thelads.core.v1_21_11.feature.NativeRenderScale;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.GlobalSettingsUniform;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class RenderScaleMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private Camera mainCamera;
    @Shadow @Final private GlobalSettingsUniform globalSettingsUniform;
    @Unique private final NativeRenderScale lads$renderScale = new NativeRenderScale();
    @Unique private RenderTarget lads$nativeTarget;
    @Unique private DeltaTracker lads$delta;

    @WrapMethod(method = "render")
    private void lads$renderFrame(DeltaTracker delta, boolean renderLevel, Operation<Void> original) {
        boolean world = renderLevel && minecraft.level != null && minecraft.isGameLoadFinished();
        RenderTarget mainRenderTarget = minecraft.getMainRenderTarget();
        lads$delta = delta;
        boolean succeeded = false;
        try {
            lads$renderScale.beginFrame(world, mainRenderTarget);
            original.call(delta, renderLevel);
            succeeded = true;
        } finally {
            // Also runs if a renderer or another mod throws during the world pass.
            // An aborted renderer only needs its original Java target restored; avoid
            // secondary GPU/uniform work masking the renderer's original exception.
            lads$restoreNativeTarget(succeeded);
            lads$delta = null;
            mainRenderTarget = minecraft.getMainRenderTarget();
            lads$renderScale.endFrame(mainRenderTarget, world, succeeded);
            if (succeeded) com.thelads.core.v1_21_11.feature.NativeWelcomeProbe.renderedFrame(mainRenderTarget);
            if (succeeded) com.thelads.core.v1_21_11.feature.NativeWorldVerification.renderedFrame(mainRenderTarget);
            if (succeeded) com.thelads.core.v1_21_11.feature.qa.LoadingScreenCapture.frame(mainRenderTarget);
            if (succeeded && com.thelads.core.v1_21_11.feature.qa.BiomeCapture.ACTIVE) com.thelads.core.v1_21_11.feature.qa.BiomeCapture.frame(mainRenderTarget);
        }
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;)V"), require = 1)
    private void lads$beginWorld(CallbackInfo ci) {
        RenderTarget mainRenderTarget = minecraft.getMainRenderTarget();
        RenderTarget scaled = lads$renderScale.beginWorld(mainRenderTarget);
        if (scaled != mainRenderTarget) {
            lads$nativeTarget = mainRenderTarget;
            lads$setTarget(scaled);
            lads$updateScreenUniform();
        }
    }

    // World render, entity outlines and spectator post processing have all finished.
    // The next vanilla operation clears depth for the GUI on the original target.
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/fog/FogRenderer;endFrame()V"), require = 1)
    private void lads$finishWorld(CallbackInfo ci) {
        if (lads$nativeTarget != null) {
            RenderTarget destination = lads$nativeTarget;
            lads$restoreNativeTarget(true);
            lads$renderScale.composite(destination);
        }
        RenderTarget mainRenderTarget = minecraft.getMainRenderTarget();
        com.thelads.core.v1_21_11.pvp.ScreenEffects12111.afterWorld(mainRenderTarget); // Color Saturation, Motion Blur
        com.thelads.core.v1_21_11.feature.HudEditorView.copyWorld(mainRenderTarget);
    }

    @Unique private void lads$restoreNativeTarget(boolean update) {
        if (lads$nativeTarget == null) return;
        lads$setTarget(lads$nativeTarget);
        lads$nativeTarget = null;
        if (update) lads$updateScreenUniform();
    }

    @Unique private void lads$setTarget(RenderTarget target) {
        ((MinecraftMainTargetAccessor) minecraft).lads$setMainRenderTarget(target);
    }

    @Unique private void lads$updateScreenUniform() {
        var options = minecraft.options;
        var target = minecraft.getMainRenderTarget();
        globalSettingsUniform.update(target.width, target.height, options.glintStrength().get(),
            minecraft.level == null ? 0L : minecraft.level.getGameTime(), lads$delta, options.getMenuBackgroundBlurriness(),
            mainCamera, options.textureFiltering().get() == TextureFilteringMethod.RGSS);
    }

    @Inject(method = "resize", at = @At("HEAD"), require = 1)
    private void lads$releaseOnResize(int width, int height, CallbackInfo ci) { lads$renderScale.onVanillaResizeOrClose(); }

    @Inject(method = "close", at = @At("HEAD"), require = 1)
    private void lads$releaseOnClose(CallbackInfo ci) { lads$renderScale.onVanillaResizeOrClose(); }
}
