package com.thelads.core.v1_21_11.mixin;

import com.thelads.core.v1_21_11.feature.NativeHudInfo;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MultiPlayerGameMode.class)
public abstract class ReachAttackMixin {
    @Inject(method = "attack", at = @At("HEAD"), require = 1)
    private void ladsReach(Player player, Entity target, CallbackInfo ci) { NativeHudInfo.attacked(target); }
}
