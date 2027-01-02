package com.thelads.core.v26_2.speed.tick.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ChestLidController;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@SpeedMixin(feature = "tick.idleBlocks", rivals = {"lithium"})
@Mixin(ChestBlockEntity.class)
public interface ChestLidAccessor {
    @Accessor("chestLidController") ChestLidController lads$speed$tick$lid();
}
