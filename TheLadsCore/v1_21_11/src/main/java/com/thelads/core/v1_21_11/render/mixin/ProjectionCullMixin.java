package com.thelads.core.v1_21_11.render.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.thelads.core.v1_21_11.render.ItemCull12111;
import net.minecraft.client.renderer.CachedOrthoProjectionMatrixBuffer;
import net.minecraft.client.renderer.CachedPerspectiveProjectionMatrixBuffer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Lads Flerovium (1.8.5): remembers the CPU copy of every projection matrix the game uploads (ItemCull12111). */
@Mixin({CachedPerspectiveProjectionMatrixBuffer.class, CachedOrthoProjectionMatrixBuffer.class})
public abstract class ProjectionCullMixin {
    @Shadow @Final private GpuBuffer buffer;

    @ModifyReturnValue(method = "createProjectionMatrix", at = @At("RETURN"))
    private Matrix4f lads$remember(Matrix4f projectionMatrix) {
        ItemCull12111.uploaded(buffer, projectionMatrix);
        return projectionMatrix;
    }
}
