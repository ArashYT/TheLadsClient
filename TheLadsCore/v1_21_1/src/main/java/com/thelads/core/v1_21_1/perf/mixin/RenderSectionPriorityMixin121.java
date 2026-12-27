package com.thelads.core.v1_21_1.perf.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.v1_21_1.feature.ChunkPriority121;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Smart Chunk Priority (1.21.1): biases vanilla section CompileTask priority toward sections in front
 * of the camera. Nearest sections are never outranked; automatically inactive when Sodium/Embeddium is loaded.
 */
@Mixin(SectionRenderDispatcher.RenderSection.class)
public abstract class RenderSectionPriorityMixin121 {
    @Shadow @Final BlockPos.MutableBlockPos origin;

    @WrapOperation(
        method = "createCompileTask",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;getDistToPlayerSqr()D"
        ),
        require = 1
    )
    private double lads$biasedCompileDist(SectionRenderDispatcher.RenderSection instance, Operation<Double> original) {
        double dist = original.call(instance);
        if (!ChunkPriority121.isMeshActive()) return dist;
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        return ChunkPriority121.meshDistance(dist, origin.getX() + 8.0 - cam.x, origin.getZ() + 8.0 - cam.z);
    }
}
