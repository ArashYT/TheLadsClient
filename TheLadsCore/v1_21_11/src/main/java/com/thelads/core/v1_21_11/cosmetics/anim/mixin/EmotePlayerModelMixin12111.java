package com.thelads.core.v1_21_11.cosmetics.anim.mixin;

import com.thelads.core.v1_21_11.cosmetics.anim.EmoteAnim12111;
import com.thelads.core.v1_21_11.cosmetics.anim.EmoteState12111;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Emotes in third person (every player, the inventory preview and armour models too): the emote pose goes on last, after vanilla,
 * NotEnoughAnimations and 1.7 Animations (priority 1100) posed the model. Sleeves, pants, jacket and hat are children of their parts.
 */
@Mixin(value = PlayerModel.class, priority = 1200)
public class EmotePlayerModelMixin12111 {
    @Unique private boolean ladsHid;

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("RETURN"))
    private void lads$emote(AvatarRenderState state, CallbackInfo callback) {
        PlayerModel model = (PlayerModel) (Object) this;
        EmoteAnim12111.apply(model, ((EmoteState12111) state).lads$emote());
        // The model is shared by every player: hide the head for the first-person body only, and give it back after.
        boolean body = ((EmoteState12111) state).lads$body();
        if (body) model.head.visible = false;
        else if (ladsHid) model.head.visible = true;
        ladsHid = body;
    }
}
