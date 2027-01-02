package com.thelads.core.v26_2.speed.sima.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** With no flag switched off, which is nearly always, no goal can have one that is. */
@SpeedMixin(feature = "sim.brain", rivals = {"lithium"})
@Mixin(GoalSelector.class)
public class GoalSelectorFlagsMixin {
    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ai/goal/GoalSelector;goalContainsAnyFlags(Lnet/minecraft/world/entity/ai/goal/WrappedGoal;Ljava/util/EnumSet;)Z"))
    private boolean lads$speed$sima$noneDisabled(WrappedGoal goal, EnumSet<Goal.Flag> disabled, Operation<Boolean> original) {
        if (SpeedFeature.SIM_BRAIN.on() && disabled.isEmpty()) {
            return false;
        }
        return original.call(goal, disabled);
    }
}
