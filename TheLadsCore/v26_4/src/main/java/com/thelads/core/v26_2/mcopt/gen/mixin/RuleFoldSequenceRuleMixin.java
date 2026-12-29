package com.thelads.core.v26_2.mcopt.gen.mixin;

import com.thelads.core.v26_2.mcopt.gen.RuleFold;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import net.minecraft.world.level.levelgen.material.rule.SequenceRule;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SequenceRule.class)
public abstract class RuleFoldSequenceRuleMixin {
    @ModifyReturnValue(method = "compile", at = @At(value = "RETURN", ordinal = 1))
    private RuleEvaluator lads$foldSequence(RuleEvaluator original, @Local RuleEvaluator[] sequence) {
        return RuleFold.sequence(sequence);
    }
}
