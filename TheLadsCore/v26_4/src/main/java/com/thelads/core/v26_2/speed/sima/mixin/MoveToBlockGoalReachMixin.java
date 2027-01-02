package com.thelads.core.v26_2.speed.sima.mixin;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.sima.BlockReach;
import com.thelads.core.v26_2.speed.sima.PlainOverrides;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.MoveToBlockGoal;
import net.minecraft.world.entity.ai.goal.RemoveBlockGoal;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A zombie looking for turtle eggs reads every block around it, thousands each time. If no chunk section in reach lists
 * the block at all, the search finds nothing, and it changes nothing when it finds nothing.
 */
@SpeedMixin(feature = "sim.brain", rivals = {"lithium"})
@Mixin(MoveToBlockGoal.class)
public class MoveToBlockGoalReachMixin {
    @Shadow
    @Final
    protected PathfinderMob mob;

    @Shadow
    @Final
    private int searchRange;

    @Shadow
    @Final
    private int verticalSearchRange;

    @Shadow
    protected int verticalSearchStart;

    @Inject(method = "findNearestBlock", at = @At("HEAD"), cancellable = true)
    private void lads$speed$sima$noneInReach(CallbackInfoReturnable<Boolean> cir) {
        if (!SpeedFeature.SIM_BRAIN.on() || !((Object) this instanceof RemoveBlockGoal goal)
                || !(goal instanceof RemoveBlockGoalAccessor wanted) || !PlainOverrides.removableBlock(goal)) {
            return;
        }
        try {
            int up = Math.max(this.verticalSearchRange, Math.abs(this.verticalSearchStart));
            // The search is centred one block below the mob.
            if (BlockReach.certainlyNone(this.mob.level(), this.mob.blockPosition(), this.searchRange, up + 1, up,
                    wanted.lads$speed$sima$block())) {
                cir.setReturnValue(false);
            }
        } catch (RuntimeException e) {
            SpeedFeature.fail(SpeedFeature.SIM_BRAIN, e);
        }
    }
}
