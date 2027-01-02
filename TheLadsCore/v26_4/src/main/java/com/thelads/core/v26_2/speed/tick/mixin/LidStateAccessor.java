package com.thelads.core.v26_2.speed.tick.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.world.level.block.entity.ChestLidController;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@SpeedMixin(feature = "tick.idleBlocks", rivals = {"lithium"})
@Mixin(ChestLidController.class)
public interface LidStateAccessor {
    @Accessor("shouldBeOpen") boolean lads$speed$tick$shouldBeOpen();
    @Accessor("openness") float lads$speed$tick$openness();
    @Accessor("oOpenness") float lads$speed$tick$oldOpenness();
}
