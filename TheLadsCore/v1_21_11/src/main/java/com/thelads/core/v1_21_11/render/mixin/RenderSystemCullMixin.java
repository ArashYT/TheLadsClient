package com.thelads.core.v1_21_11.render.mixin;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.thelads.core.v1_21_11.render.ItemCull12111;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lads Flerovium (1.8.5): follows which projection is current, and its backup and restore (ItemCull12111). */
@Mixin(RenderSystem.class)
public abstract class RenderSystemCullMixin {
    @Inject(method = "setProjectionMatrix", at = @At("HEAD"))
    private static void lads$projection(GpuBufferSlice projectionMatrixBuffer, ProjectionType type, CallbackInfo ci) {
        ItemCull12111.projection(projectionMatrixBuffer);
    }

    @Inject(method = "backupProjectionMatrix", at = @At("HEAD"))
    private static void lads$backup(CallbackInfo ci) { ItemCull12111.backup(); }

    @Inject(method = "restoreProjectionMatrix", at = @At("HEAD"))
    private static void lads$restore(CallbackInfo ci) { ItemCull12111.restore(); }
}
