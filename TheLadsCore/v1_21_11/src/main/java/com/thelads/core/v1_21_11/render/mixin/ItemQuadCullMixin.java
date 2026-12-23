package com.thelads.core.v1_21_11.render.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.thelads.core.v1_21_11.render.ItemCull12111;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.item.ItemDisplayContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lads Flerovium (1.8.5): an item quad the GPU would cull is not written at all (ItemCull12111). 1.21.11 writes item quads in
 * ItemRenderer.renderQuadList; Sodium replaces that method with its own writer, so with Sodium installed this does nothing.
 */
@Mixin(ItemRenderer.class)
public abstract class ItemQuadCullMixin {
    @Unique private static ItemDisplayContext lads$context;
    @Unique private static RenderType lads$type;

    @Inject(method = "renderItem", at = @At("HEAD"))
    private static void lads$item(ItemDisplayContext context, PoseStack poses, MultiBufferSource buffers, int light, int overlay, int[] tints,
                                  List<BakedQuad> quads, RenderType renderType, ItemStackRenderState.FoilType foil, CallbackInfo ci) {
        lads$context = context;
        lads$type = renderType;
        ItemCull12111.newGroup();
    }

    @WrapWithCondition(method = "renderQuadList", at = @At(value = "INVOKE",
        target = "Lcom/mojang/blaze3d/vertex/VertexConsumer;putBulkData(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lnet/minecraft/client/renderer/block/model/BakedQuad;FFFFII)V"))
    private static boolean lads$quad(VertexConsumer consumer, PoseStack.Pose pose, BakedQuad quad, float red, float green, float blue,
                                     float alpha, int light, int overlay) {
        return lads$type == null || ItemCull12111.keep(pose, pose, lads$context, lads$type, quad);
    }
}
