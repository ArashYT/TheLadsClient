package com.thelads.core.v26_2.speed.tick.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@SpeedMixin(feature = "tick.idleBlocks", rivals = {"lithium"})
@Mixin(ShulkerBoxBlockEntity.class)
public interface ShulkerLidAccessor {
    @Accessor("progress") float lads$speed$tick$progress();
    @Accessor("progressOld") float lads$speed$tick$progressOld();
}
