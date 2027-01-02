package com.thelads.core.v26_2.speed.wga;

import com.thelads.core.perf.speed.SpeedFeature;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads. The game asks the terrain rules for every solid block, though most of a
 * column gets the same answer for a long way down. {@link RuleSteps} tells with each answer how far down it holds, and this
 * hands the answer out again for the blocks below as long as the column really goes on as expected: one more block above, one
 * fewer below, the same water. Anything else, like a cave, a carved top or another column, asks anew.
 *
 * <p>One per new chunk, used by one thread at a time like the game's own context.
 */
public final class StretchRule implements RuleEvaluator {
    /** One answer in this many is compared with the game's. */
    private static final int CHECK_EVERY = 2048;

    private final MaterialRuleContext context;
    private final RuleSteps.Step rule;
    private final RuleEvaluator games;

    private boolean asked;
    private int x, y, z, above, below, water, gradientX, gradientZ;
    private int low;
    private BlockState answer;
    /** The biome the answer leaned on, or null when it did not ask for one. */
    private Holder<Biome> biome;
    private int answers;

    private StretchRule(MaterialRuleContext context, RuleSteps.Step rule, RuleEvaluator games) {
        this.context = context;
        this.rule = rule;
        this.games = games;
    }

    /** {@code games} itself when nothing in the rule is known here. */
    public static RuleEvaluator over(MaterialRule rule, MaterialRuleContext context, RuleEvaluator games) {
        RuleSteps steps = new RuleSteps(context);
        RuleSteps.Step mine = steps.rule(rule);
        return steps.knowsAny() ? new StretchRule(context, mine, games) : games;
    }

    @Override
    public BlockState tryApply(int blockX, int blockY, int blockZ) {
        MaterialRuleContext at = context;
        if (!SpeedFeature.WORLDGEN_SURFACE.on() || at.blockY() != blockY || at.blockX() != blockX || at.blockZ() != blockZ) {
            return games.tryApply(blockX, blockY, blockZ);
        }
        try {
            if (!goesOn(at)) ask(at);
            BlockState mine = answer;
            if (answers++ % CHECK_EVERY == 0) {
                BlockState theirs = games.tryApply(blockX, blockY, blockZ);
                if (theirs != mine) {
                    SpeedFeature.fail(SpeedFeature.WORLDGEN_SURFACE, new IllegalStateException(
                        "at " + blockX + " " + blockY + " " + blockZ + " got " + mine + ", the game " + theirs));
                    return theirs;
                }
            }
            return mine;
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.WORLDGEN_SURFACE, t);
            return games.tryApply(blockX, blockY, blockZ);
        }
    }

    private boolean goesOn(MaterialRuleContext at) {
        int down = y - at.blockY();
        return asked && down >= 0 && at.blockY() >= low
            && at.stoneDepthAbove() - above == down && below - at.stoneDepthBelow() == down && at.waterHeight() == water
            && at.blockX() == x && at.blockZ() == z
            && at.surfaceGradientX() == gradientX && at.surfaceGradientZ() == gradientZ
            && (biome == null || at.getBiome() == biome);
    }

    private void ask(MaterialRuleContext at) {
        asked = false;
        RuleSteps.Step step = rule;
        answer = step.ask();
        low = step.low;
        biome = step.biome ? at.getBiome() : null;
        x = at.blockX();
        y = at.blockY();
        z = at.blockZ();
        above = at.stoneDepthAbove();
        below = at.stoneDepthBelow();
        water = at.waterHeight();
        gradientX = at.surfaceGradientX();
        gradientZ = at.surfaceGradientZ();
        asked = true;
    }
}
