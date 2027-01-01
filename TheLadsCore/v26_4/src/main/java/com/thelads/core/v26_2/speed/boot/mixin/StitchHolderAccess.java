package com.thelads.core.v26_2.speed.boot.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@SpeedMixin(feature = "boot.stitchFast")
@Mixin(targets = "net.minecraft.client.renderer.texture.Stitcher$Holder")
public interface StitchHolderAccess {
    @Invoker("width") int lads$speed$boot$width();
    @Invoker("height") int lads$speed$boot$height();
}
