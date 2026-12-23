package com.thelads.core.v1_21_11.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.thelads.core.client.PvpVisuals;
import com.thelads.core.v1_21_11.feature.NativeOldAnimations;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.mojang.blaze3d.vertex.PoseStack;
import com.thelads.core.v1_21_11.feature.LegacySwing;
import com.thelads.core.v1_21_11.feature.NativeQualityOfLife;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Legacy Swing, as 26.x LegacySwingMixin: the Legacy Console Edition swing replaces swingArm (vanilla's swing translation and
 * turn) and using an item no longer pops the hand down. No attack-cooldown dip shares OldAnimationsHandMixin's tick hook. The
 * renderItem wrap is 26.x's submit wrap: cast rod as stick, 1.7 item lighting and NativeOldAnimations.firstPerson.
 */
@Mixin(ItemInHandRenderer.class)
public class LegacySwingMixin {
    @Inject(method = "swingArm", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$legacySwing(float progress, PoseStack pose, int side, HumanoidArm arm, CallbackInfo ci) {
        if (LegacySwing.apply(pose, progress, side)) ci.cancel();
    }

    @WrapOperation(method = "renderArmWithItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem("
        + "Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;"
        + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V"), require = 1)
    private void lads$oldAnimations(ItemInHandRenderer renderer, LivingEntity entity, ItemStack stack, ItemDisplayContext context, PoseStack pose,
                                    SubmitNodeCollector collector, int light, Operation<Void> original,
                                    @Local(argsOnly = true) AbstractClientPlayer player, @Local(argsOnly = true) InteractionHand hand,
                                    @Local(argsOnly = true, ordinal = 0) float partial, @Local(argsOnly = true, ordinal = 2) float swing,
                                    @Local(argsOnly = true, ordinal = 3) float equip) {
        if (PvpVisuals.rodAsStick && stack.is(Items.FISHING_ROD) && player.fishing != null) stack = new ItemStack(Items.STICK);
        if (PvpVisuals.itemLighting) light = 0xF000F0;
        ItemDisplayContext drawn = NativeOldAnimations.firstPerson(player, hand, stack, partial, swing, equip, pose, context);
        if (drawn == ItemDisplayContext.NONE)
            NativeOldAnimations.firstPersonIcon(hand).submit(pose, collector, light, OverlayTexture.NO_OVERLAY, 0);
        else if (drawn != null) original.call(renderer, entity, stack, context, pose, collector, light);
    }

    @Inject(method = "itemUsed", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$noUsePop(InteractionHand hand, CallbackInfo ci) {
        if (NativeQualityOfLife.enabled("LegacySwing")) ci.cancel();
    }
}
