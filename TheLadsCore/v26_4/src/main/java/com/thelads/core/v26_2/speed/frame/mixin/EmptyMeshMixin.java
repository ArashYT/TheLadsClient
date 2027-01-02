package com.thelads.core.v26_2.speed.frame.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.client.renderer.chunk.CompiledSectionMesh;
import net.minecraft.client.renderer.chunk.SectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads. The two shared "nothing here" meshes never own room in the chunk buffers,
 * so there is nothing to look up in six tables when one is replaced (every section that comes into view, every empty one).
 */
@SpeedMixin(feature = "frame.lessGarbage", rivals = {"sodium", "embeddium", "rubidium", "vulkanmod", "nvidium",
    "immersive_portals", "immersive_portals_core", "imm_ptl", "brokenportals"})
@Mixin(SectionRenderDispatcher.RenderSection.class)
abstract class EmptyMeshMixin {
    @WrapMethod(method = "releaseSectionMesh(Lnet/minecraft/client/renderer/chunk/SectionMesh;)V")
    private void lads$speed$frame$nothingToFree(SectionMesh mesh, Operation<Void> game) {
        if ((mesh == CompiledSectionMesh.UNCOMPILED || mesh == CompiledSectionMesh.EMPTY) && SpeedFeature.FRAME_LESS_GARBAGE.on()) return;
        game.call(mesh);
    }
}
