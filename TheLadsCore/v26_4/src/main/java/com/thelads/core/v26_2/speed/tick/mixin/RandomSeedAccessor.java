package com.thelads.core.v26_2.speed.tick.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@SpeedMixin(feature = "tick.blockEffects")
@Mixin(LegacyRandomSource.class)
public interface RandomSeedAccessor {
    @Accessor("seed") AtomicLong lads$speed$tick$seed();
}
