package com.thelads.core.v26_2.speed.sima.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.world.entity.ai.goal.RemoveBlockGoal;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The block a mob wants to trample (turtle eggs), for {@link MoveToBlockGoalReachMixin}. */
@SpeedMixin(feature = "sim.brain", rivals = {"lithium"})
@Mixin(RemoveBlockGoal.class)
public interface RemoveBlockGoalAccessor {
    @Accessor("blockToRemove")
    Block lads$speed$sima$block();
}
