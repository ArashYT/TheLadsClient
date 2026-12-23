package com.thelads.core.v1_21_1.game.survival.mixin;

import com.thelads.core.modules.SurvivalTweaksModule;
import com.thelads.core.v1_21_1.game.survival.NativeSurvivalTweaks121;
import net.minecraft.world.item.enchantment.effects.DamageItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** SurvivalTweaks: No Thorns / Soul Speed wear. Enchantments are data here; in vanilla only those two use damage_item. */
@Mixin(DamageItem.class)
public abstract class SurvivalEnchantmentDurabilityMixin121 {
    @Inject(method = "apply", at = @At("HEAD"), cancellable = true)
    private void lads$noEnchantWear(CallbackInfo callback) {
        SurvivalTweaksModule mod = SurvivalTweaksModule.get();
        if (NativeSurvivalTweaks121.active() && mod != null && mod.isNoEnchantDurabilityLossEnabled()) callback.cancel();
    }
}
