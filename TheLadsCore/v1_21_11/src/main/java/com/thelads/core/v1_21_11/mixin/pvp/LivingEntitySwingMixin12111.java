package com.thelads.core.v1_21_11.mixin.pvp;

import com.thelads.core.client.PvpVisuals;
import com.thelads.core.perf.HasteAnimFix;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;
import org.spongepowered.asm.mixin.Mixin;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 1.7 Animations, Constant swing speed & haste slider: a swing takes its item's own duration or haste slider duration. Client world only. */
@Mixin(LivingEntity.class)
public class LivingEntitySwingMixin12111 {
    @Inject(method = "getCurrentSwingDuration", at = @At("HEAD"), cancellable = true)
    private void lads$constantSwing(CallbackInfoReturnable<Integer> cir) {
        LivingEntity living = (LivingEntity) (Object) this;
        if (living.level().isClientSide()) {
            SwingAnimation animation = living.getItemInHand(InteractionHand.MAIN_HAND).getSwingAnimation(); // vanilla reads the same
            if (PvpVisuals.constantSwing) {
                cir.setReturnValue(animation.duration());
            } else if (PvpVisuals.swingHasteInfluence < 100) {
                int haste = living.hasEffect(MobEffects.HASTE) ? 1 + living.getEffect(MobEffects.HASTE).getAmplifier() : 0;
                int fatigue = living.hasEffect(MobEffects.MINING_FATIGUE) ? 1 + living.getEffect(MobEffects.MINING_FATIGUE).getAmplifier() : 0;
                cir.setReturnValue(HasteAnimFix.clamp(PvpVisuals.getSwingDuration(haste, fatigue, animation.duration())));
            }
        }
    }

    /** Haste V and up: vanilla's 1 tick or less draws no swing; the client shows at least 2 (HasteAnimFix). Reached when the head did not answer. */
    @Inject(method = "getCurrentSwingDuration", at = @At("RETURN"), cancellable = true)
    private void lads$hasteAnimFix(CallbackInfoReturnable<Integer> cir) {
        LivingEntity living = (LivingEntity) (Object) this;
        if (living.level().isClientSide() && cir.getReturnValueI() < HasteAnimFix.MIN_TICKS) {
            cir.setReturnValue(HasteAnimFix.clamp(cir.getReturnValueI()));
        }
    }
}
