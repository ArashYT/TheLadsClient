package com.thelads.core.v26_2.speed.join.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.join.ReadyKeyPair;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The game is up: the pair for the first world can be made. */
@SpeedMixin(feature = "join.keyPair")
@Mixin(Minecraft.class)
abstract class FirstKeyPairMixin {
    @Inject(method = "run()V", at = @At("HEAD"))
    private void lads$speed$join$firstPair(CallbackInfo ci) {
        ReadyKeyPair.prepare();
    }
}
