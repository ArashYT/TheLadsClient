package com.thelads.core.v26_2.mcopt.gen;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.material.condition.ConditionEvaluator;
import net.minecraft.world.level.levelgen.material.rule.BlockRule;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;

/**
 * Material rules are compiled once per chunk, and biome conditions the chunk can never (or always) meet compile to constants
 * there. This drops the branches behind those constants from the compiled tree instead of walking them for every block.
 * Stateless apart from the constants; runs on the thread that compiles the chunk's rules.
 */
public final class RuleFold {
    public static final ConditionEvaluator TRUE = () -> true;
    public static final ConditionEvaluator FALSE = () -> false;
    public static final RuleEvaluator NEVER = (x, y, z) -> null;

    private RuleFold() {}

    public static ConditionEvaluator not(ConditionEvaluator target, ConditionEvaluator original) {
        return target == TRUE ? FALSE : target == FALSE ? TRUE : original;
    }

    public static RuleEvaluator condition(ConditionEvaluator ifTrue, RuleEvaluator thenRun, RuleEvaluator original) {
        if (ifTrue == FALSE || thenRun == NEVER) return NEVER;
        return ifTrue == TRUE ? thenRun : original;
    }

    public static RuleEvaluator sequence(RuleEvaluator[] rules) {
        List<RuleEvaluator> kept = new ArrayList<>(rules.length);
        for (RuleEvaluator rule : rules) {
            if (rule == NEVER) continue;
            if (rule instanceof Sequence nested) {
                kept.addAll(List.of(nested.rules));
            } else {
                kept.add(rule);
            }
            // A block rule always answers, nothing after it can run.
            if (kept.getLast() instanceof BlockRule) break;
        }
        if (kept.isEmpty()) return NEVER;
        return kept.size() == 1 ? kept.getFirst() : new Sequence(kept.toArray(new RuleEvaluator[0]));
    }

    private record Sequence(RuleEvaluator[] rules) implements RuleEvaluator {
        @Override
        public BlockState tryApply(int blockX, int blockY, int blockZ) {
            for (RuleEvaluator rule : rules) {
                BlockState state = rule.tryApply(blockX, blockY, blockZ);
                if (state != null) return state;
            }
            return null;
        }
    }
}
