package com.thelads.core.v1_21_11.mixin.pvp;

import com.mojang.blaze3d.vertex.PoseStack;
import com.thelads.core.client.PvpVisuals;
import net.minecraft.client.renderer.feature.NameTagFeatureRenderer;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Nametags' Scale and Distance Fade on the tag EntityRendererPvpMixin12111 marked (1 and no fade for other tags). */
@Mixin(NameTagFeatureRenderer.Storage.class)
public class SubmitNodeCollectionTagMixin12111 {
    private static final String NAME_TAG = "Lnet/minecraft/client/renderer/SubmitNodeStorage$NameTagSubmit;<init>(Lorg/joml/Matrix4f;FF"
        + "Lnet/minecraft/network/chat/Component;IIID)V";

    @Inject(method = "add", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;scale(FFF)V", shift = At.Shift.AFTER))
    private void lads$tagScale(PoseStack pose, Vec3 attachment, int offset, Component name, boolean seeThrough, int light, double distanceSq,
                               CameraRenderState camera, CallbackInfo ci) {
        float scale = PvpVisuals.tagScale;
        if (scale != 1) pose.scale(scale, scale, scale);
    }

    @ModifyArg(method = "add", at = @At(value = "INVOKE", target = NAME_TAG), index = 5)
    private int lads$fade(int color) {
        return PvpVisuals.alpha(color, PvpVisuals.tagAlpha);
    }
}
