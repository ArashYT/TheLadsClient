package com.thelads.core.v1_21_1.ladsapi.minigame.world.mixin;

import net.minecraft.util.FastColor;
import com.thelads.core.v1_21_1.ladsapi.minigame.world.GhostRender121;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A minigame ghost is drawn with the see-through render type and a half-transparent bluish tint, and without a vanilla name tag (the
 * flag is set only around its draw).
 */
@Mixin(LivingEntityRenderer.class)
public abstract class MgGhostOpacityMixin121 {
    private static final String TO_BUFFER = "Lnet/minecraft/client/model/EntityModel;renderToBuffer("
        + "Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V";

    @ModifyArg(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;getRenderType(Lnet/minecraft/world/entity/LivingEntity;ZZZ)Lnet/minecraft/client/renderer/RenderType;"), index = 2)
    private boolean lads$ghostSeeThrough(boolean translucent) {
        return translucent || GhostRender121.rendering;
    }

    // 1.21.1 passes one ARGB colour: the bluish tint and half alpha, vanilla's blue kept.
    @ModifyArg(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
        at = @At(value = "INVOKE", target = TO_BUFFER), index = 4)
    private int lads$ghostTint(int color) {
        return GhostRender121.rendering ? FastColor.ARGB32.color(127, 168, 199, FastColor.ARGB32.blue(color)) : color;
    }

    @Inject(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
    private void lads$ghostNoTag(LivingEntity entity, CallbackInfoReturnable<Boolean> cir) {
        if (GhostRender121.rendering) cir.setReturnValue(false);
    }
}