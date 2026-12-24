package com.thelads.core.v1_21_1.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.thelads.core.v1_21_1.compat.ItemRenderModels121;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

/** Tracks the item render depth for {@link ItemRenderModels121} and stops runaway recursion. */
@Mixin(ItemRenderer.class)
public abstract class StableModelRenderMixin121 {
    @WrapMethod(method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V")
    private void lads$stableModels(ItemStack stack, ItemDisplayContext context, boolean leftHanded, PoseStack pose,
            MultiBufferSource buffers, int light, int overlay, BakedModel model, Operation<Void> original) {
        if (!ItemRenderModels121.enter()) {
            original.call(stack, context, leftHanded, pose, buffers, light, overlay, model);
            return;
        }
        try {
            if (!ItemRenderModels121.tooDeep(stack)) {
                original.call(stack, context, leftHanded, pose, buffers, light, overlay, model);
            }
        } finally {
            ItemRenderModels121.exit();
        }
    }
}
