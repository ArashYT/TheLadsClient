package com.thelads.core.v1_21_11.mixin.pvp;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.thelads.core.client.PvpVisuals;
import com.thelads.core.v1_21_11.feature.pvp.PvpVisuals12111;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Render Tweaks' Entity Shadows: extractShadow reads vanilla's Entity Shadows video option first; off here, it extracts none.
 * Nametags on players: submit's name tag call sets the tag's Scale and Distance Fade for SubmitNodeCollectionTagMixin12111 and adds Show
 * Ping and Nametag Health after the name.
 */
@Mixin(EntityRenderer.class)
public class EntityRendererPvpMixin12111 {
    private static final String STATE_ARGS = "(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;"
        + "Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/CameraRenderState;)V";
    private static final String NAME_TAG = "Lnet/minecraft/client/renderer/entity/EntityRenderer;submitNameTag" + STATE_ARGS;

    @ModifyExpressionValue(method = "extractShadow", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;"))
    private Object lads$shadows(Object shown) {
        return PvpVisuals.hideShadows ? Boolean.FALSE : shown;
    }

    /**
     * Around submit's name tag call, so AvatarRenderer's override (score line, then name; it never calls this base method) is covered.
     * Ping and Health go in after the name: under the score line the override moved the name up by one line and popped that again.
     */
    @WrapOperation(method = "submit" + STATE_ARGS, at = @At(value = "INVOKE", target = NAME_TAG))
    private void lads$tag(EntityRenderer<?, ?> renderer, EntityRenderState state, PoseStack pose, SubmitNodeCollector collector,
                          CameraRenderState camera, Operation<Void> original) {
        PvpVisuals.tagStart(state instanceof AvatarRenderState, state.distanceToCameraSq);
        try {
            original.call(renderer, state, pose, collector, camera);
            if (state instanceof AvatarRenderState avatar && state.nameTag != null) {
                pose.pushPose();
                if (avatar.scoreText != null) pose.translate(0.0F, 9.0F * 1.15F * 0.025F, 0.0F);
                PvpVisuals12111.tagExtras(state, pose, collector, camera, avatar.showExtraEars ? -10 : 0);
                pose.popPose();
            }
        } finally {
            PvpVisuals.tagStart(false, 0);
        }
    }
}
