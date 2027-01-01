package com.thelads.core.v26_2.speed.mema.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.mema.SharedQuads;
import net.minecraft.client.resources.model.cuboid.FaceBakery;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Every baked face of block and item models passes through this method. */
@SpeedMixin(feature = "mem.models", rivals = {"ferritecore", "modernfix"})
@Mixin(FaceBakery.class)
abstract class QuadShareMixin {
    @ModifyReturnValue(method = "bakeQuad(Lnet/minecraft/client/resources/model/ModelBaker$Interner;Lorg/joml/Vector3fc;Lorg/joml/Vector3fc;"
        + "Lnet/minecraft/client/resources/model/cuboid/CuboidFace$UVs;Lcom/mojang/math/Quadrant;"
        + "Lnet/minecraft/client/resources/model/geometry/BakedQuad$MaterialInfo;Lnet/minecraft/core/Direction;"
        + "Lnet/minecraft/client/renderer/block/dispatch/ModelState;Lnet/minecraft/client/resources/model/cuboid/CuboidRotation;)"
        + "Lnet/minecraft/client/resources/model/geometry/BakedQuad;", at = @At("RETURN"))
    private static BakedQuad lads$speed$mema$quad(BakedQuad quad) {
        return SharedQuads.share(quad);
    }
}
