package com.thelads.core.v26_2.speed.tick.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.world.level.block.entity.ChestLidController;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@SpeedMixin(feature = "tick.idleBlocks", rivals = {"lithium"})
@Mixin(EnderChestBlockEntity.class)
public interface EnderChestLidAccessor {
    @Accessor("chestLidController") ChestLidController lads$speed$tick$lid();
}
