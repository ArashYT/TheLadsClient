package com.thelads.core.v26_2.speed.frame.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.frame.CloudLists;
import java.nio.ByteBuffer;
import net.minecraft.client.renderer.CloudRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/** Method by vancevoj (Antimatter), rebuilt for Lads. See {@link CloudLists}. */
@SpeedMixin(feature = "render.clouds", rivals = {"sodium", "embeddium", "rubidium", "iris", "oculus", "vulkanmod",
    "immersive_portals", "immersive_portals_core", "imm_ptl", "brokenportals"})
@Mixin(CloudRenderer.class)
abstract class CloudListMixin {
    @Shadow private CloudRenderer.TextureData texture;

    @WrapOperation(method = "prepare(ILnet/minecraft/client/CloudStatus;FILnet/minecraft/world/phys/Vec3;JF)V", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/CloudRenderer;buildMesh(Lnet/minecraft/client/renderer/CloudRenderer$RelativeCameraPos;Ljava/nio/ByteBuffer;IIZI)V"))
    private void lads$speed$frame$preparedList(CloudRenderer self, @Coerce Object height, ByteBuffer to, int x, int z, boolean fancy, int radius, Operation<Void> game) {
        CloudLists.fill(to, () -> texture, height, x, z, fancy, radius,
            (buffer, cellX, cellZ) -> game.call(self, height, buffer, cellX, cellZ, fancy, radius));
    }
}
