package com.thelads.core.v1_21_11.cosmetics.anim.mixin;

import com.thelads.core.client.cosmetics.anim.EmotePose;
import com.thelads.core.v1_21_11.cosmetics.anim.EmoteState12111;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerCapeModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Emotes: the cape hangs and swings for the emote-posed body (EmoteCape), turned as vanilla turns it. */
@Mixin(PlayerCapeModel.class)
public class EmoteCapeMixin12111 {
    @Shadow @Final private ModelPart cape;

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
    private void lads$emoteCape(AvatarRenderState state, CallbackInfo callback) {
        EmotePose emote = ((EmoteState12111) state).lads$emote();
        if (emote == null || emote.weight <= 0) return;
        float lean = (float) Math.toRadians(emote.cape.angle(6 + state.capeLean / 2 + state.capeFlap));
        float roll = (float) Math.toRadians(emote.cape.roll(state.capeLean2 / 2)), turn = (float) Math.PI;
        cape.resetPose();
        cape.rotateBy(new Quaternionf().rotateY(-turn).rotateX(lean).rotateZ(roll).rotateY(turn - roll));
    }
}
