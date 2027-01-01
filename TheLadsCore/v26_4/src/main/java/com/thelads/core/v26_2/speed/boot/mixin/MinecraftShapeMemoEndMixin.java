package com.thelads.core.v26_2.speed.boot.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.boot.ShapeMemo;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Loading has ended: lets go of the kept shapes. */
@SpeedMixin(feature = "boot.shapeMemo")
@Mixin(Minecraft.class)
abstract class MinecraftShapeMemoEndMixin {
    @Inject(method = "onGameLoadFinished", at = @At("HEAD"))
    private void lads$speed$boot$shapeMemoEnd(CallbackInfo ci) {
        ShapeMemo.close();
    }
}
