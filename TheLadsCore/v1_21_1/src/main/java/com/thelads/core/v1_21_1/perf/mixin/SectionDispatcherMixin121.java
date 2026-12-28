package com.thelads.core.v1_21_1.perf.mixin;

import com.thelads.core.v1_21_1.feature.ChunkPriority121;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Smart Chunk Priority (1.21.1): snapshots the look direction each time SectionRenderDispatcher gets the camera. */
@Mixin(SectionRenderDispatcher.class)
public abstract class SectionDispatcherMixin121 {
    @Inject(method = "setCamera", at = @At("HEAD"), require = 1)
    private void lads$camera(Vec3 position, CallbackInfo ci) {
        ChunkPriority121.meshCamera();
    }
}
