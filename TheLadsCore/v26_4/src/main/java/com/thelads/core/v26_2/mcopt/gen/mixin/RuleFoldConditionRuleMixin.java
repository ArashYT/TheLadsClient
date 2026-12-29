package com.thelads.core.v26_2.mcopt.gen.mixin;

import com.thelads.core.v26_2.mcopt.gen.RuleFold;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.levelgen.material.condition.ConditionEvaluator;
import net.minecraft.world.level.levelgen.material.rule.ConditionRule;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ConditionRule.class)
public abstract class RuleFoldConditionRuleMixin {
    @ModifyReturnValue(method = "compile", at = @At("RETURN"))
    private RuleEvaluator lads$foldCondition(RuleEvaluator original, @Local ConditionEvaluator ifTrue, @Local RuleEvaluator thenRun) {
        return RuleFold.condition(ifTrue, thenRun, original);
    }
}
