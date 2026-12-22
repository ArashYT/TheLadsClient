package com.thelads.core.v1_21_1.game.survival.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;

/**
 * SurvivalTweaks: No Soul Speed damage. 1.21.1 enchantments are data driven (there is no LivingEntity.tryAddSoulSpeed), so Soul
 * Speed wear is stopped with the other enchantment durability loss in SurvivalEnchantmentDurabilityMixin121 (DamageItem.apply).
 */
@Mixin(LivingEntity.class)
public abstract class SurvivalSoulSpeedDurabilityMixin121 {
}
