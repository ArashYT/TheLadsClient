package com.thelads.core.v26_2.mcopt.gen.mixin;

import com.thelads.core.v26_2.mcopt.gen.RuleFold;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.level.levelgen.material.condition.BiomeCondition;
import net.minecraft.world.level.levelgen.material.condition.ConditionEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BiomeCondition.class)
public abstract class RuleFoldBiomeConditionMixin {
    @ModifyReturnValue(method = "compile", at = @At(value = "RETURN", ordinal = 0))
    private ConditionEvaluator lads$foldNeverMatches(ConditionEvaluator original) {
        return RuleFold.FALSE;
    }

    @ModifyReturnValue(method = "compile", at = @At(value = "RETURN", ordinal = 1))
    private ConditionEvaluator lads$foldAlwaysMatches(ConditionEvaluator original) {
        return RuleFold.TRUE;
    }
}
