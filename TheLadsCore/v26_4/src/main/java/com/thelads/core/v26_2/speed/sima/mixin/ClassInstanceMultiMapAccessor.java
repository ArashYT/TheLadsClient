package com.thelads.core.v26_2.speed.sima.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import java.util.List;
import java.util.Map;
import net.minecraft.util.ClassInstanceMultiMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The lists behind an entity section, for {@link EntitySectionQueryMixin}. */
@SpeedMixin(feature = "sim.entityQuery", rivals = {"lithium", "moonrise"})
@Mixin(ClassInstanceMultiMap.class)
public interface ClassInstanceMultiMapAccessor<T> {
    @Accessor("byClass")
    Map<Class<?>, List<T>> lads$speed$sima$byClass();

    @Accessor("allInstances")
    List<T> lads$speed$sima$allInstances();
}
