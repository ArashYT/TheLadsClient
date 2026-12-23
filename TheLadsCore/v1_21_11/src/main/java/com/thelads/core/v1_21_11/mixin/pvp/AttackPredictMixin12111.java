package com.thelads.core.v1_21_11.mixin.pvp;

import com.thelads.core.v1_21_11.feature.PredictionFx12111;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Mace / Sword Optimizer: predicts the attack sound, smash effects and hurt flash. Visual/audio only; the attack packet is untouched. */
@Mixin(MultiPlayerGameMode.class)
public class AttackPredictMixin12111 {
    @Inject(method = "attack", at = @At("HEAD"))
    private void lads$predictAttack(Player player, Entity target, CallbackInfo ci) {
        PredictionFx12111.attack(player, target);
    }
}
