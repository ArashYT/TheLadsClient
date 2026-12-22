package com.thelads.core.v1_21_11.render.mixin;

import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** QA timing of the item pass (the quad culling itself is ItemQuadCullMixin). */
@Mixin(ItemFeatureRenderer.class)
public abstract class ItemFeatureRendererCullMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void lads$group(CallbackInfo ci) { com.thelads.core.perf.RenderQa.itemStart(); }

    @Inject(method = "render", at = @At("RETURN"))
    private void lads$groupEnd(CallbackInfo ci) { com.thelads.core.perf.RenderQa.itemEnd(); }
}
