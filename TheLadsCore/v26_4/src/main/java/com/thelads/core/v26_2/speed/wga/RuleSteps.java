package com.thelads.core.v26_2.speed.wga;

import com.thelads.core.perf.speed.wga.Reach;
import com.thelads.core.v26_2.speed.wga.mixin.VeinDensityAccess;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.DoubleSupplier;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.MaterialRules;
import net.minecraft.world.level.levelgen.material.condition.AbovePreliminarySurfaceCondition;
import net.minecraft.world.level.levelgen.material.condition.BiomeCondition;
import net.minecraft.world.level.levelgen.material.condition.ConditionEvaluator;
import net.minecraft.world.level.levelgen.material.condition.HoleCondition;
import net.minecraft.world.level.levelgen.material.condition.MaterialCondition;
import net.minecraft.world.level.levelgen.material.condition.NoiseThresholdCondition;
import net.minecraft.world.level.levelgen.material.condition.NotCondition;
import net.minecraft.world.level.levelgen.material.condition.SteepCondition;
import net.minecraft.world.level.levelgen.material.condition.StoneDepthCondition;
import net.minecraft.world.level.levelgen.material.condition.VerticalGradientCondition;
import net.minecraft.world.level.levelgen.material.condition.WaterCondition;
import net.minecraft.world.level.levelgen.material.condition.YCondition;
import net.minecraft.world.level.levelgen.material.rule.BlockRule;
import net.minecraft.world.level.levelgen.material.rule.ConditionRule;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.material.rule.OreVeinRule;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import net.minecraft.world.level.levelgen.material.rule.SequenceRule;
import net.minecraft.world.level.levelgen.placement.CaveSurface;

/**
 * The terrain rules of one new chunk in a form that also tells how far down each answer holds ({@link Reach}) and whether it
 * leaned on the biome. A rule or condition this does not know (another mod's, a roll per block) stays the game's own and holds
 * for one block.
 */
final class RuleSteps {
    /** After {@link #ask}, its answer's reach; the answer holds as long as the biome stays the same if {@code biome} is set. */
    abstract static class Reaching {
        int low = Reach.ALL;
        boolean biome;
    }

    abstract static class Step extends Reaching {
        abstract BlockState ask();
    }

    abstract static class Test extends Reaching {
        abstract boolean ask();
    }

    private static final Step NOTHING = new Always(null);

    private final MaterialRuleContext context;
    private boolean knowsAny;

    RuleSteps(MaterialRuleContext context) { this.context = context; }

    /** Whether any condition was understood; without one there is no stretch to gain. */
    boolean knowsAny() { return knowsAny; }

    Step rule(MaterialRule rule) {
        if (rule instanceof MaterialRule.HolderHolder held) return rule(held.holder().value());
        if (rule instanceof BlockRule block) return new Always(block.resultState());
        if (rule instanceof SequenceRule sequence) {
            List<Step> steps = new ArrayList<>();
            for (MaterialRule part : sequence.sequence()) {
                Step step = rule(part);
                if (step != NOTHING) steps.add(step);
            }
            if (steps.isEmpty()) return NOTHING;
            return steps.size() == 1 ? steps.get(0) : new InTurn(steps.toArray(new Step[0]));
        }
        if (rule instanceof ConditionRule condition) {
            Test test = test(condition.ifTrue());
            if (test instanceof Known known) return known.is ? rule(condition.thenRun()) : NOTHING;
            Step then = rule(condition.thenRun());
            return then == NOTHING ? NOTHING : new When(test, then);
        }
        if (rule instanceof OreVeinRule vein
            && context.getDensitiesInChunk(vein.density(), true) instanceof VeinDensityAccess access) {
            knowsAny = true;
            return new Vein(context, access, rule.compile(context));
        }
        return new GamesRule(context, rule.compile(context));
    }

    private Test test(MaterialCondition condition) {
        if (condition instanceof MaterialCondition.HolderHolder held) return test(held.holder().value());
        if (condition instanceof NotCondition not) {
            Test target = test(not.target());
            return target instanceof Known known ? new Known(!known.is) : new Not(target);
        }
        Test known = known(condition);
        if (known == null) return new GamesTest(context, condition.compile(context));
        knowsAny = true;
        return known;
    }

    private Test known(MaterialCondition condition) {
        MaterialRuleContext at = context;
        if (condition instanceof StoneDepthCondition depth) return new Depth(at, depth);
        if (condition instanceof BiomeCondition biome) return inBiome(biome.biomes());
        if (condition instanceof WaterCondition water) {
            return new Test() {
                @Override
                boolean ask() {
                    low = Reach.ALL;
                    if (at.waterHeight() == Integer.MIN_VALUE) return true;
                    int limit = at.waterHeight() + water.offset() + at.surfaceDepth() * water.surfaceDepthMultiplier();
                    // with the blocks above added the sum stays the same on the way down
                    if (water.addStoneDepth()) return at.blockY() + at.stoneDepthAbove() >= limit;
                    low = Reach.atLeast(at.blockY(), limit);
                    return at.blockY() >= limit;
                }
            };
        }
        if (condition instanceof YCondition height) {
            int anchor = at.resolveAnchorY(height.anchor());
            return new Test() {
                @Override
                boolean ask() {
                    int limit = anchor + at.surfaceDepth() * height.surfaceDepthMultiplier();
                    low = Reach.ALL;
                    if (height.addStoneDepth()) return at.blockY() + at.stoneDepthAbove() >= limit;
                    low = Reach.atLeast(at.blockY(), limit);
                    return at.blockY() >= limit;
                }
            };
        }
        if (condition instanceof VerticalGradientCondition gradient) {
            int yes = at.resolveAnchorY(gradient.trueAtAndBelow());
            int no = at.resolveAnchorY(gradient.falseAtAndAbove());
            ConditionEvaluator roll = gradient.compile(at);
            return new Test() {
                @Override
                boolean ask() {
                    int y = at.blockY();
                    low = Reach.gradient(y, yes, no);
                    return y <= yes || y < no && roll.test();
                }
            };
        }
        if (condition == AbovePreliminarySurfaceCondition.INSTANCE) {
            return new Test() {
                @Override
                boolean ask() {
                    int level = at.getMinSurfaceLevel();
                    low = Reach.atLeast(at.blockY(), level);
                    return at.blockY() >= level;
                }
            };
        }
        if (condition instanceof NoiseThresholdCondition noise && !noise.is3d()) {
            DoubleSupplier value = at.getNoiseSampler(noise.noise(), false);
            return new Test() {
                @Override
                boolean ask() {
                    double now = value.getAsDouble();
                    return now >= noise.minThreshold() && now <= noise.maxThreshold();
                }
            };
        }
        if (condition == SteepCondition.INSTANCE) {
            return new Test() {
                @Override
                boolean ask() { return at.surfaceGradientX() <= -4 || at.surfaceGradientZ() >= 4; }
            };
        }
        if (condition == HoleCondition.INSTANCE) {
            return new Test() {
                @Override
                boolean ask() { return at.surfaceDepth() <= 0; }
            };
        }
        return null;
    }

    private Test inBiome(HolderSet<Biome> biomes) {
        Set<Holder<Biome>> possible = context.possibleBiomes();
        if (possible != null) {
            int in = 0;
            for (Holder<Biome> each : possible) if (biomes.contains(each)) in++;
            // the game's order: a set that matches nothing is false even where there is nothing to match
            if (in == 0) return new Known(false);
            if (in == possible.size()) return new Known(true);
        }
        return new InBiome(context, biomes);
    }

    private static final class Always extends Step {
        private final BlockState block;

        Always(BlockState block) { this.block = block; }

        @Override
        BlockState ask() { return block; }
    }

    private static final class InTurn extends Step {
        private final Step[] steps;

        InTurn(Step[] steps) { this.steps = steps; }

        @Override
        BlockState ask() {
            int low = Reach.ALL;
            boolean biome = false;
            BlockState block = null;
            for (Step step : steps) {
                block = step.ask();
                low = Math.max(low, step.low);
                biome |= step.biome;
                if (block != null) break;
            }
            this.low = low;
            this.biome = biome;
            return block;
        }
    }

    private static final class When extends Step {
        private final Test test;
        private final Step then;

        When(Test test, Step then) {
            this.test = test;
            this.then = then;
        }

        @Override
        BlockState ask() {
            boolean yes = test.ask();
            low = test.low;
            biome = test.biome;
            if (!yes) return null;
            BlockState block = then.ask();
            low = Math.max(low, then.low);
            biome |= then.biome;
            return block;
        }
    }

    /** Nothing where the vein number is not positive, which the game filled in for the whole chunk; else it rolls per block. */
    private static final class Vein extends Step {
        private final MaterialRuleContext at;
        private final VeinDensityAccess access;
        private final RuleEvaluator games;
        private int x, z, top, bottom;
        private boolean looked;

        Vein(MaterialRuleContext at, VeinDensityAccess access, RuleEvaluator games) {
            this.at = at;
            this.access = access;
            this.games = games;
        }

        @Override
        BlockState ask() {
            int y = at.blockY();
            if (looked && y <= top && y >= bottom && x == at.blockX() && z == at.blockZ()) {
                low = bottom;
                return null;
            }
            low = y;
            DensityBuffer numbers = access.lads$speed$wga$numbers();
            DensityVolume volume = access.lads$speed$wga$volume();
            if (numbers != null && volume.stepBlockY() == 1 && volume.sizeY() > 1) {
                int index = volume.indexOfBlock(at.blockX(), y, at.blockZ());
                if (index != -1 && numbers.get(index) <= 0.0F) {
                    int left = y - volume.minBlockY();
                    int down = 0;
                    while (down < left && numbers.get(index - down - 1) <= 0.0F) down++;
                    looked = true;
                    x = at.blockX();
                    z = at.blockZ();
                    top = y;
                    bottom = y - down;
                    low = bottom;
                    return null;
                }
            }
            return games.tryApply(at.blockX(), y, at.blockZ());
        }
    }

    private static final class GamesRule extends Step {
        private final MaterialRuleContext at;
        private final RuleEvaluator games;

        GamesRule(MaterialRuleContext at, RuleEvaluator games) {
            this.at = at;
            this.games = games;
        }

        @Override
        BlockState ask() {
            low = at.blockY();
            return games.tryApply(at.blockX(), at.blockY(), at.blockZ());
        }
    }

    private static final class GamesTest extends Test {
        private final MaterialRuleContext at;
        private final ConditionEvaluator games;

        GamesTest(MaterialRuleContext at, ConditionEvaluator games) {
            this.at = at;
            this.games = games;
        }

        @Override
        boolean ask() {
            low = at.blockY();
            return games.test();
        }
    }

    /** The same for the whole chunk; only used while building, never asked in a stretch. */
    private static final class Known extends Test {
        private final boolean is;

        Known(boolean is) { this.is = is; }

        @Override
        boolean ask() { return is; }
    }

    private static final class Not extends Test {
        private final Test target;

        Not(Test target) { this.target = target; }

        @Override
        boolean ask() {
            boolean yes = target.ask();
            low = target.low;
            biome = target.biome;
            return !yes;
        }
    }

    private static final class InBiome extends Test {
        private final MaterialRuleContext at;
        private final HolderSet<Biome> biomes;
        private Holder<Biome> last;
        private boolean lastIn;

        InBiome(MaterialRuleContext at, HolderSet<Biome> biomes) {
            this.at = at;
            this.biomes = biomes;
            biome = true;
        }

        @Override
        boolean ask() {
            Holder<Biome> here = at.getBiome();
            if (here != last) {
                lastIn = biomes.contains(here);
                last = here;
            }
            return lastIn;
        }
    }

    private static final class Depth extends Test {
        private final MaterialRuleContext at;
        private final StoneDepthCondition depth;
        private final boolean fromBelow;

        Depth(MaterialRuleContext at, StoneDepthCondition depth) {
            this.at = at;
            this.depth = depth;
            fromBelow = depth.surfaceType() == CaveSurface.CEILING;
        }

        @Override
        boolean ask() {
            int limit = 1 + depth.offset();
            if (depth.addSurfaceDepth()) limit += at.surfaceDepth();
            if (depth.secondaryDepthRange() != 0) {
                limit += (int) Mth.map(at.getSurfaceSecondary(), -1.0, 1.0, 0.0, (double) depth.secondaryDepthRange());
            }
            int value = fromBelow ? at.stoneDepthBelow() : at.stoneDepthAbove();
            low = fromBelow ? Reach.shrinking(at.blockY(), value, limit) : Reach.growing(at.blockY(), value, limit);
            return value <= limit;
        }
    }
}
