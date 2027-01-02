package com.thelads.core.v26_2.speed.wga.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.wga.StretchRule;
import net.minecraft.world.level.levelgen.ChunkTerrainBuilder;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Puts {@link StretchRule} in front of the terrain rules of a new chunk. How a column is filled stays the game's. */
@SpeedMixin(feature = "worldgen.surface", rivals = {"c2me", "noisium", "lithium"})
@Mixin(ChunkTerrainBuilder.class)
abstract class TerrainStretchMixin {
    @WrapOperation(
        method = "<init>",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/material/rule/MaterialRule;compile(Lnet/minecraft/world/level/levelgen/material/MaterialRuleContext;)Lnet/minecraft/world/level/levelgen/material/rule/RuleEvaluator;"
        )
    )
    private RuleEvaluator lads$speed$wga$stretch(MaterialRule rule, MaterialRuleContext context, Operation<RuleEvaluator> original) {
        RuleEvaluator games = original.call(rule, context);
        if (!SpeedFeature.WORLDGEN_SURFACE.on()) return games;
        try {
            return StretchRule.over(rule, context, games);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.WORLDGEN_SURFACE, t);
            return games;
        }
    }
}
