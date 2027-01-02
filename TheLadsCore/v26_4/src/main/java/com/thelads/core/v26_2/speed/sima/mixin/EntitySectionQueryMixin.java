package com.thelads.core.v26_2.speed.sima.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.feature.async.AsyncTicking;
import com.thelads.core.v26_2.speed.SpeedMixin;
import java.util.Collection;
import java.util.Iterator;
import net.minecraft.util.ClassInstanceMultiMap;
import net.minecraft.world.level.entity.EntitySection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Entity lookups read the section's list itself instead of wrapping it in a read-only view and iterator per section.
 * Same lists, same order, and the same complaint if the list changes during the lookup.
 */
@SpeedMixin(feature = "sim.entityQuery", rivals = {"lithium", "moonrise"})
@Mixin(EntitySection.class)
public class EntitySectionQueryMixin {
    @WrapOperation(
            method = "getEntities(Lnet/minecraft/world/phys/AABB;Lnet/minecraft/util/AbortableIterationConsumer;)Lnet/minecraft/util/Continuation;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ClassInstanceMultiMap;iterator()Ljava/util/Iterator;"))
    private Iterator<?> lads$speed$sima$plainIterator(ClassInstanceMultiMap<?> storage, Operation<Iterator<?>> original) {
        if (!SpeedFeature.SIM_ENTITY_QUERY.on() || !(storage instanceof ClassInstanceMultiMapAccessor<?> lists)) {
            return original.call(storage);
        }
        return lists.lads$speed$sima$allInstances().iterator();
    }

    @WrapOperation(
            method = "getEntities(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Lnet/minecraft/util/AbortableIterationConsumer;)Lnet/minecraft/util/Continuation;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ClassInstanceMultiMap;find(Ljava/lang/Class;)Ljava/util/Collection;"))
    private Collection<?> lads$speed$sima$plainList(ClassInstanceMultiMap<?> storage, Class<?> type,
            Operation<Collection<?>> original) {
        if (SpeedFeature.SIM_ENTITY_QUERY.on() && storage instanceof ClassInstanceMultiMapAccessor<?> lists
                && !AsyncTicking.onWorker()) {
            Collection<?> known = lists.lads$speed$sima$byClass().get(type);
            if (known != null) {
                return known;
            }
        }
        return original.call(storage, type);
    }
}
