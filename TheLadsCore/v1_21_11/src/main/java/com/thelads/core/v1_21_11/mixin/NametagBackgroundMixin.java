package com.thelads.core.v1_21_11.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.thelads.core.client.ladsapi.LadsBadge;
import com.thelads.core.v1_21_11.feature.NametagBadgeContext;
import net.minecraft.client.renderer.feature.NameTagFeatureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Nametags: background opacity and the Lads badge beside the name. Renames and Render Background are NametagMixin's, shadow NametagShadowMixin's. */
@Mixin(NameTagFeatureRenderer.Storage.class)
public class NametagBackgroundMixin {
    @Unique
    private static final Identifier LADS$BADGE_TEXTURE = Identifier.fromNamespaceAndPath(
        LadsBadge.TEXTURE_NAMESPACE,
        LadsBadge.TEXTURE_PATH
    );

    @Unique
    private static final SubmitNodeCollector.CustomGeometryRenderer BADGE_NORMAL_GEOMETRY = lads$badge(-1);

    @Unique
    private static final SubmitNodeCollector.CustomGeometryRenderer BADGE_SNEAKING_GEOMETRY = lads$badge(0x80FFFFFF);

    /** The badge quad in {@code color}; it draws after the submit, so a faded colour is captured here. */
    @Unique
    private static SubmitNodeCollector.CustomGeometryRenderer lads$badge(int color) {
        return (pose, consumer) -> {
            float s = (float) LadsBadge.NAMETAG_SIZE;
            consumer.addVertex(pose, 0.0F, 0.0F, 0.0F).setColor(color).setUv(0.0F, 0.0F).setLight(0xF000F0);
            consumer.addVertex(pose, 0.0F, s, 0.0F).setColor(color).setUv(0.0F, 1.0F).setLight(0xF000F0);
            consumer.addVertex(pose, s, s, 0.0F).setColor(color).setUv(1.0F, 1.0F).setLight(0xF000F0);
            consumer.addVertex(pose, s, 0.0F, 0.0F).setColor(color).setUv(1.0F, 0.0F).setLight(0xF000F0);
        };
    }

    /** The name's x, kept for the badge: the shipped game has no local variable table, so it cannot be captured at popPose. */
    @Unique
    private float lads$textX;

    @ModifyVariable(method = "add", at = @At(value = "STORE", ordinal = 0), ordinal = 0, require = 1)
    private float lads$shiftTextX(float vanillaX, @Local(argsOnly = true) Component name) {
        lads$textX = NametagBadgeContext.isBadgeActive(name) ? vanillaX + (LadsBadge.NAMETAG_SIZE + LadsBadge.GAP) / 2.0F : vanillaX;
        return lads$textX;
    }

    @ModifyArg(method = "add", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/SubmitNodeStorage$NameTagSubmit;<init>(Lorg/joml/Matrix4f;FFLnet/minecraft/network/chat/Component;IIID)V"), index = 6, require = 1)
    private int lads$background(int vanillaColor) {
        if (vanillaColor == 0) return 0; // Render Background off: NametagMixin
        return Math.round(com.thelads.core.client.PvpVisuals.background((vanillaColor >>> 24) / 255f) * 255) << 24; // Background Opacity, Distance Fade
    }

    @Inject(method = "add", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V"), require = 1)
    private void lads$submitBadge(PoseStack poseStack, Vec3 nameTagAttachment, int offset, Component name,
                                  boolean seeThrough, int lightCoords, double distance, CameraRenderState camera, CallbackInfo ci) {
        SubmitNodeCollector collector = NametagBadgeContext.COLLECTOR;
        if (collector == null || !NametagBadgeContext.isBadgeActive(name)) return;

        float badgeX = lads$textX - (LadsBadge.NAMETAG_SIZE + LadsBadge.GAP);
        float badgeY = (float) offset;

        poseStack.pushPose();
        poseStack.translate(badgeX, badgeY, 0.0F);

        // Distance Fade like the name's (tagAlpha is 1 for no fade)
        float fade = com.thelads.core.client.PvpVisuals.tagAlpha;
        var normal = fade >= 1 ? BADGE_NORMAL_GEOMETRY : lads$badge(com.thelads.core.client.PvpVisuals.alpha(-1, fade));
        var sneaking = fade >= 1 ? BADGE_SNEAKING_GEOMETRY : lads$badge(com.thelads.core.client.PvpVisuals.alpha(0x80FFFFFF, fade));

        if (seeThrough) {
            collector.submitCustomGeometry(poseStack, RenderTypes.text(LADS$BADGE_TEXTURE), normal);
            collector.submitCustomGeometry(poseStack, RenderTypes.textSeeThrough(LADS$BADGE_TEXTURE), sneaking);
        } else {
            collector.submitCustomGeometry(poseStack, RenderTypes.text(LADS$BADGE_TEXTURE), sneaking);
        }

        poseStack.popPose();
    }
}
