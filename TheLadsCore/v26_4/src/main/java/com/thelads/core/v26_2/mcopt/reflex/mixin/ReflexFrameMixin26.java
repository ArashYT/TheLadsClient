package com.thelads.core.v26_2.mcopt.reflex.mixin;

import com.thelads.core.v26_2.mcopt.reflex.Reflex;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class ReflexFrameMixin26 {
    @Inject(method = "renderFrame", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;executePendingTasks()V"))
    private void lads$reflexRenderStart(boolean advanceGameTime, CallbackInfo ci) {
        Reflex.renderStart();
    }
}
