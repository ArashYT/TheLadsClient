package com.thelads.core.v26_2.speed.tick.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.tick.BlockEffects;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Passes over the places around the player that have no effect to show. */
@SpeedMixin(feature = "tick.blockEffects")
@Mixin(ClientLevel.class)
public abstract class BlockEffectsMixin {
    @Shadow protected abstract Block getMarkerParticleTarget();

    @Inject(method = "animateTick(III)V", at = @At("HEAD"), cancellable = true)
    private void lads$speed$tick$effects(int xt, int yt, int zt, CallbackInfo ci) {
        ClientLevel level = (ClientLevel) (Object) this;
        if (!BlockEffects.ready(level)) return;
        BlockEffects.run(level, xt, yt, zt, getMarkerParticleTarget());
        ci.cancel();
    }
}
