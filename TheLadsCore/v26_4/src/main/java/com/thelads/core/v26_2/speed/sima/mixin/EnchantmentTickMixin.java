package com.thelads.core.v26_2.speed.sima.mixin;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.sima.PlainOverrides;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A mob that holds and wears nothing has no enchantments to tick in its slots. */
@SpeedMixin(feature = "sim.brain", rivals = {"lithium"})
@Mixin(EnchantmentHelper.class)
public class EnchantmentTickMixin {
    @Inject(method = "tickEffects", at = @At("HEAD"), cancellable = true)
    private static void lads$speed$sima$nothingWorn(ServerLevel level, LivingEntity entity, CallbackInfo ci) {
        if (!SpeedFeature.SIM_BRAIN.on() || !(entity instanceof LivingEntityEquipmentAccessor worn)) {
            return;
        }
        // A player's equipment also looks into the inventory: only the plain kind, read the plain way.
        EntityEquipment equipment = worn.lads$speed$sima$equipment();
        if (equipment != null && equipment.getClass() == EntityEquipment.class && PlainOverrides.itemBySlot(entity)
                && equipment.isEmpty()) {
            ci.cancel();
        }
    }
}
