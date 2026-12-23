package com.thelads.core.v1_21_11.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.thelads.core.v1_21_11.feature.VerticalBobState;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.LevelRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class VerticalBobbingMixin {
    @Shadow @Final private LevelRenderState levelRenderState;

    @Inject(method = "bobView", at = @At("TAIL"), require = 1)
    private void lads$verticalMotion(PoseStack pose, float partialTick, CallbackInfo callback) {
        // Vanilla calls bobView only when View Bobbing is enabled. Both passes
        // read the same snapshot; drawing the hand cannot advance animation again.
        pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(((VerticalBobState) levelRenderState.cameraRenderState).lads$verticalBob()));
    }
}
