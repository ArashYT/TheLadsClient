package com.thelads.core.v26_2.speed.simb;

import com.thelads.core.perf.speed.simb.Sample;
import com.thelads.core.perf.speed.simb.SlopeSearch;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.LavaFluid;
import net.minecraft.world.level.material.WaterFluid;

/**
 * Where a fluid flows to. The nearest hole is found first, and never searched farther than the nearest one known; what
 * the fluid would become is worked out only for the sides that win. One object per thread.
 */
public final class FlowPlan implements SlopeSearch.Field {
    public static final Sample CHECK = new Sample(64, 1024);
    private static final ThreadLocal<FlowPlan> PLANS = ThreadLocal.withInitial(FlowPlan::new);
    /** In the order of {@link SlopeSearch#step}; also the game's order for the four sides. */
    private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    private final SlopeSearch search = new SlopeSearch();
    private final BlockState[] states = new BlockState[SlopeSearch.CELLS];
    private final byte[] holes = new byte[SlopeSearch.CELLS];
    private final BlockPos.MutableBlockPos first = new BlockPos.MutableBlockPos(), second = new BlockPos.MutableBlockPos();
    private boolean busy;
    private ServerLevel level;
    private FluidRules rules;
    private int originX, originY, originZ;

    private FlowPlan() {}

    /** @return the sides and what flows there, or null when the game has to do it */
    public static Map<Direction, FluidState> spread(Object fluid, ServerLevel level, BlockPos pos, BlockState state) {
        if (!(fluid instanceof FluidRules rules) || fluid.getClass() != WaterFluid.class && fluid.getClass() != LavaFluid.class) return null;
        int reach = rules.lads$speed$simb$slopeDistance(level);
        if (reach < 1 || reach > SlopeSearch.MAX_STEPS) return null;
        FlowPlan plan = PLANS.get();
        if (plan.busy) return null;
        plan.busy = true;
        try {
            plan.level = level;
            plan.rules = rules;
            plan.originX = pos.getX();
            plan.originY = pos.getY();
            plan.originZ = pos.getZ();
            return plan.sides(pos, state, reach);
        } finally {
            plan.level = null;
            plan.rules = null;
            Arrays.fill(plan.states, null);
            Arrays.fill(plan.holes, (byte) 0);
            plan.busy = false;
        }
    }

    private Map<Direction, FluidState> sides(BlockPos pos, BlockState state, int reach) {
        FluidState[] known = new FluidState[4];
        int[] distances = {-1, -1, -1, -1};
        int lowest = SlopeSearch.NONE;
        for (int side = 0; side < 4; side++) {
            int cell = SlopeSearch.step(SlopeSearch.ORIGIN, side);
            BlockState target = state(cell);
            BlockPos at = place(first, cell);
            if (!rules.lads$speed$simb$mayEnter(level, pos, state, SIDES[side], at, target, target.getFluidState())) continue;
            if (target.getBlock() instanceof LiquidBlockContainer) {
                // Only these blocks care which fluid comes, so only here it must be known before the search.
                known[side] = rules.lads$speed$simb$newLiquid(level, at, target);
                if (!rules.lads$speed$simb$holds(level, at, target, known[side])) continue;
            }
            int distance = hole(cell) ? 0 : lowest == 0 ? SlopeSearch.NONE : search.steps(this, side, Math.min(reach, lowest));
            distances[side] = distance;
            if (distance < lowest) lowest = distance;
        }
        Map<Direction, FluidState> result = new EnumMap<>(Direction.class);
        for (int side = 0; side < 4; side++) {
            if (distances[side] != lowest) continue;
            BlockPos at = pos.relative(SIDES[side]);
            BlockState target = state(SlopeSearch.step(SlopeSearch.ORIGIN, side));
            FluidState fluid = known[side] != null ? known[side] : rules.lads$speed$simb$newLiquid(level, at, target);
            if (target.getFluidState().canBeReplacedWith(level, at, fluid, SIDES[side])) result.put(SIDES[side], fluid);
        }
        return result;
    }

    private BlockPos.MutableBlockPos place(BlockPos.MutableBlockPos pos, int cell) {
        return pos.set(originX + SlopeSearch.x(cell), originY, originZ + SlopeSearch.z(cell));
    }

    private BlockState state(int cell) {
        BlockState state = states[cell];
        if (state == null) states[cell] = state = level.getBlockState(place(second, cell));
        return state;
    }

    @Override
    public boolean passes(int from, int direction, int to) {
        BlockState fromState = state(from), toState = state(to);
        return rules.lads$speed$simb$enters(level, place(first, from), fromState, SIDES[direction], place(second, to), toState, toState.getFluidState());
    }

    @Override
    public boolean hole(int cell) {
        byte known = holes[cell];
        if (known == 0) {
            BlockState top = state(cell);
            BlockPos topPos = place(first, cell);
            BlockPos bottomPos = place(second, cell).move(Direction.DOWN);
            BlockState bottom = level.getBlockState(bottomPos);
            holes[cell] = known = (byte) (rules.lads$speed$simb$hole(level, topPos, top, bottomPos, bottom) ? 1 : 2);
        }
        return known == 1;
    }
}
