package com.thelads.core.v1_21_11.mixin.pvp;

import com.thelads.core.v1_21_11.feature.PredictionFx12111;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Pearl Optimizer: shows a client-only pearl on the client-side use. The use packet and cooldown are untouched. */
@Mixin(EnderpearlItem.class)
public class PearlPredictMixin12111 {
    @Inject(method = "use", at = @At("HEAD"))
    private void lads$predictPearl(Level level, Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        if (level.isClientSide()) PredictionFx12111.throwPearl(level, player);
    }
}
