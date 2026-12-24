package com.thelads.core.v1_21_11.cosmetics.anim.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.thelads.core.client.cosmetics.anim.EmoteBody;
import com.thelads.core.client.cosmetics.anim.EmotePose;
import com.thelads.core.v1_21_11.cosmetics.anim.EmoteAnim12111;
import com.thelads.core.v1_21_11.cosmetics.anim.EmoteState12111;
import com.thelads.core.v1_21_11.cosmetics.wearables.CosmeticsWearablesLayer12111;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Emotes: each player's pose is sampled once per extraction into its render state; wearables layer registered. */
@Mixin(AvatarRenderer.class)
public abstract class EmoteAvatarRendererMixin12111 {
    @Inject(method = "<init>", at = @At("RETURN"))
    private void lads$addWearablesLayer(EntityRendererProvider.Context context, boolean useSlimModel, CallbackInfo callback) {
        ((LivingEntityRendererInvoker12111) (Object) this).lads$addLayer(new CosmeticsWearablesLayer12111((AvatarRenderer) (Object) this));
    }

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
        at = @At("TAIL"))
    private void lads$emotePose(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo callback) {
        EmoteState12111 es = (EmoteState12111) state;
        es.lads$setEmote(EmoteAnim12111.pose(entity));
        es.lads$setEmoteUuid(entity.getUUID());
        es.lads$setBody(false); // only the world's first-person extraction sets it (EmoteBodyMixin12111)
    }

    @Inject(method = "scale(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V", at = @At("TAIL"))
    private void lads$emoteRoot(AvatarRenderState state, PoseStack pose, CallbackInfo callback) {
        EmotePose emote = ((EmoteState12111) state).lads$emote();
        if (emote != null) pose.translate(emote.root(0) / 16f, emote.root(1) / 16f, emote.root(2) / 16f);
        if (emote != null && ((EmoteState12111) state).lads$body()) pose.translate(0, 0, EmoteBody.shift(emote) / 16f);
    }
}
