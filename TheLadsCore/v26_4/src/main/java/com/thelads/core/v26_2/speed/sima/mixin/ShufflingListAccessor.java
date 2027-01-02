package com.thelads.core.v26_2.speed.sima.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import java.util.List;
import net.minecraft.world.entity.ai.behavior.ShufflingList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The entries in their current order, for {@link GateBehaviorLoopMixin}. */
@SpeedMixin(feature = "sim.brain", rivals = {"lithium"})
@Mixin(ShufflingList.class)
public interface ShufflingListAccessor<U> {
    @Accessor("entries")
    List<ShufflingList.WeightedEntry<U>> lads$speed$sima$entries();
}
