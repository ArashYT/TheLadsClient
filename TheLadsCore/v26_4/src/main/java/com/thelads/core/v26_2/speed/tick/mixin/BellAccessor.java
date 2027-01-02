package com.thelads.core.v26_2.speed.tick.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.world.level.block.entity.BellBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@SpeedMixin(feature = "tick.idleBlocks", rivals = {"lithium"})
@Mixin(BellBlockEntity.class)
public interface BellAccessor {
    @Accessor("resonating") boolean lads$speed$tick$resonating();
}
