// Derived from Dynamic FPS 3.11.9 (MIT); see licenses/DynamicFPS-LICENSE.txt.
package com.thelads.core.v1_21_11.feature.dynamicfps.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.TracyFrameCapture;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.FramerateLimitTracker;
import com.mojang.blaze3d.platform.Window;
import com.thelads.core.v1_21_11.feature.dynamicfps.Constants;
import com.thelads.core.v1_21_11.feature.dynamicfps.DynamicFPSMod;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	@Shadow
	@Final
    private Window window;

	@Shadow
	@Final
	public Options options;

	@Shadow
	public abstract boolean isWindowActive();

	@Shadow
	public abstract void pauseGame(boolean pauseOnly);

	// 1.21.11 has no separate renderFrame: the frame is rendered, blitted, presented and limited inside runTick.
	// While Dynamic FPS withholds a frame only those steps are replaced; game ticks keep running.
	@Unique
	private boolean lads$skipFrame;

	@Unique
	private long lads$lastActiveTime;

	@Inject(method = "<init>", at = @At("TAIL"))
	private void onInit(CallbackInfo callbackInfo) {
		com.thelads.core.v1_21_11.feature.NativeWorldVerification.initialize();
		com.thelads.core.v1_21_11.feature.dynamicfps.LadsBackgroundBridge.initialize();
		DynamicFPSMod.init();
		DynamicFPSMod.setWindow(this.window.handle());
	}

	@Inject(method = "runTick", at = @At("HEAD"))
	private void lads$decideFrame(boolean advanceGameTime, CallbackInfo callbackInfo) {
		this.lads$skipFrame = !DynamicFPSMod.checkForRender();
		if (this.isWindowActive() || !this.lads$skipFrame) this.lads$lastActiveTime = Util.getMillis();
	}

	@WrapOperation(method = "runTick", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/GameRenderer;render(Lnet/minecraft/client/DeltaTracker;Z)V"))
	private void lads$render(GameRenderer renderer, DeltaTracker deltaTracker, boolean advanceGameTime, Operation<Void> original) {
		if (!this.lads$skipFrame) {
			original.call(renderer, deltaTracker, advanceGameTime);
		} else if (!this.isWindowActive() && this.options.pauseOnLostFocus
				&& Util.getMillis() - this.lads$lastActiveTime > 500L) {
			this.pauseGame(false); // vanilla does this from GameRenderer.render
		}
	}

	@WrapOperation(method = "runTick", at = @At(value = "INVOKE",
		target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;blitToScreen()V"))
	private void lads$blit(RenderTarget target, Operation<Void> original) {
		if (!this.lads$skipFrame) original.call(target);
	}

	@WrapOperation(method = "runTick", at = @At(value = "INVOKE",
		target = "Lcom/mojang/blaze3d/platform/Window;updateDisplay(Lcom/mojang/blaze3d/TracyFrameCapture;)V"))
	private void lads$present(Window instance, TracyFrameCapture capture, Operation<Void> original) {
		if (this.lads$skipFrame) GLFW.glfwPollEvents(); // keep input and focus events flowing without a swap
		else original.call(instance, capture);
	}

	@WrapOperation(method = "runTick", at = @At(value = "INVOKE",
		target = "Lcom/mojang/blaze3d/platform/FramerateLimitTracker;getFramerateLimit()I"))
	private int lads$limit(FramerateLimitTracker tracker, Operation<Integer> original) {
		return this.lads$skipFrame ? Constants.MIN_FRAME_RATE_LIMIT : original.call(tracker);
	}

	@Inject(method = "close", at = @At("HEAD"))
	private void close(CallbackInfo callbackInfo) {
		com.thelads.core.v1_21_11.feature.NativeWorldVerification.close();
		DynamicFPSMod.close();
	}
}
