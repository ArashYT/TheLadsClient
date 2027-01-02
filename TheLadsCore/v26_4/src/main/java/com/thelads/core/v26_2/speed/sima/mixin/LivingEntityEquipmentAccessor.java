package com.thelads.core.v26_2.speed.sima.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** What a mob wears, for {@link EnchantmentTickMixin}. */
@SpeedMixin(feature = "sim.brain", rivals = {"lithium"})
@Mixin(LivingEntity.class)
public interface LivingEntityEquipmentAccessor {
    @Accessor("equipment")
    EntityEquipment lads$speed$sima$equipment();
}
