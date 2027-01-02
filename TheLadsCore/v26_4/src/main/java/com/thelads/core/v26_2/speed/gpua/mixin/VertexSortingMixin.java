package com.thelads.core.v26_2.speed.gpua.mixin;

import com.mojang.blaze3d.vertex.VertexSorting;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.gpua.LinearSorting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** See {@link LinearSorting}. Sodium replaces this method with its own sorts. */
@SpeedMixin(feature = "render.sortRadix", rivals = {"sodium"})
@Mixin(VertexSorting.class)
public interface VertexSortingMixin {
    @Inject(
            method = "byDistance(Lcom/mojang/blaze3d/vertex/VertexSorting$DistanceFunction;)Lcom/mojang/blaze3d/vertex/VertexSorting;",
            at = @At("RETURN"), cancellable = true)
    private static void lads$speed$gpua$linear(VertexSorting.DistanceFunction function, CallbackInfoReturnable<VertexSorting> cir) {
        VertexSorting vanilla = cir.getReturnValue();
        if (function != null && vanilla != null) cir.setReturnValue(new LinearSorting(function, vanilla));
    }
}
