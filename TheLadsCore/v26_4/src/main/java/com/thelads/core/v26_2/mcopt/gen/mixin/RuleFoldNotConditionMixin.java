package com.thelads.core.v26_2.mcopt.gen.mixin;

import com.thelads.core.v26_2.mcopt.gen.RuleFold;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.levelgen.material.condition.ConditionEvaluator;
import net.minecraft.world.level.levelgen.material.condition.NotCondition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(NotCondition.class)
public abstract class RuleFoldNotConditionMixin {
    @ModifyReturnValue(method = "compile", at = @At("RETURN"))
    private ConditionEvaluator lads$foldNot(ConditionEvaluator original, @Local ConditionEvaluator target) {
        return RuleFold.not(target, original);
    }
}
