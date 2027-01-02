package com.thelads.core.v26_2.speed.pacing.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.pacing.DeferredWork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.sprite.AtlasManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The next picture of every moving texture is made one frame after the tick. */
@SpeedMixin(feature = "pacing.tickSpread")
@Mixin(Minecraft.class)
abstract class TickSpreadMixin {
    @Unique private final DeferredWork lads$speed$pacing$textures = new DeferredWork();

    @WrapOperation(method = "runTick", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/resources/model/sprite/AtlasManager;tick()V"))
    private void lads$speed$pacing$texturesLater(AtlasManager atlases, Operation<Void> original) {
        if (SpeedFeature.PACING_TICK_SPREAD.on()) lads$speed$pacing$textures.postpone(() -> original.call(atlases));
        else original.call(atlases);
    }

    @Inject(method = "runTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;renderFrame(Z)V"))
    private void lads$speed$pacing$texturesNow(boolean advance, CallbackInfo ci) {
        lads$speed$pacing$textures.frame();
    }
}
