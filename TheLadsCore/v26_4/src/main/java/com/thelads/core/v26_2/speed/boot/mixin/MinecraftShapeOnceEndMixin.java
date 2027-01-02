package com.thelads.core.v26_2.speed.boot.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.boot.ShapeOnce;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Loading has ended: lets go of the kept shapes. */
@SpeedMixin(feature = "boot.shapeOnce")
@Mixin(Minecraft.class)
abstract class MinecraftShapeOnceEndMixin {
    @Inject(method = "onGameLoadFinished", at = @At("HEAD"))
    private void lads$speed$boot$shapeOnceEnd(CallbackInfo ci) {
        ShapeOnce.close();
    }
}
