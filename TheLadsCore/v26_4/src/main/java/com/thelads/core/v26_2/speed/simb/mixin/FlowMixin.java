package com.thelads.core.v26_2.speed.simb.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.simb.FlowPlan;
import com.thelads.core.v26_2.speed.simb.FluidRules;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** See {@link FlowPlan}. The first spreads and a few later ones are compared with the game's. */
@SpeedMixin(feature = "sim.fluidSpread", rivals = {"lithium"})
@Mixin(FlowingFluid.class)
public abstract class FlowMixin implements FluidRules {
    @Shadow
    private boolean canMaybePassThrough(BlockGetter level, BlockPos sourcePos, BlockState sourceState, Direction direction,
            BlockPos testPos, BlockState testState, FluidState testFluidState) {
        throw new AssertionError();
    }

    @Shadow
    private boolean canPassThrough(BlockGetter level, BlockPos sourcePos, BlockState sourceState, Direction direction,
            BlockPos testPos, BlockState testState, FluidState testFluidState) {
        throw new AssertionError();
    }

    @Shadow
    private boolean isWaterHole(BlockGetter level, BlockPos topPos, BlockState topState, BlockPos bottomPos, BlockState bottomState) {
        throw new AssertionError();
    }

    @Shadow
    private static boolean canHoldSpecificFluid(BlockGetter level, BlockPos pos, BlockState state, FluidState newFluid) {
        throw new AssertionError();
    }

    @Shadow protected abstract FluidState getNewLiquid(ServerLevel level, BlockPos pos, BlockState state);

    @Shadow protected abstract int getSlopeFindDistance(LevelReader level);

    @Override
    public boolean lads$speed$simb$mayEnter(BlockGetter level, BlockPos from, BlockState fromState, Direction direction, BlockPos to, BlockState toState, FluidState toFluid) {
        return canMaybePassThrough(level, from, fromState, direction, to, toState, toFluid);
    }

    @Override
    public boolean lads$speed$simb$enters(BlockGetter level, BlockPos from, BlockState fromState, Direction direction, BlockPos to, BlockState toState, FluidState toFluid) {
        return canPassThrough(level, from, fromState, direction, to, toState, toFluid);
    }

    @Override
    public boolean lads$speed$simb$hole(BlockGetter level, BlockPos top, BlockState topState, BlockPos bottom, BlockState bottomState) {
        return isWaterHole(level, top, topState, bottom, bottomState);
    }

    @Override
    public boolean lads$speed$simb$holds(BlockGetter level, BlockPos pos, BlockState state, FluidState fluid) {
        return canHoldSpecificFluid(level, pos, state, fluid);
    }

    @Override
    public FluidState lads$speed$simb$newLiquid(ServerLevel level, BlockPos pos, BlockState state) {
        return getNewLiquid(level, pos, state);
    }

    @Override
    public int lads$speed$simb$slopeDistance(ServerLevel level) {
        return getSlopeFindDistance(level);
    }

    @WrapMethod(method = "getSpread")
    private Map<Direction, FluidState> lads$speed$simb$nearestFirst(ServerLevel level, BlockPos pos, BlockState state,
            Operation<Map<Direction, FluidState>> original) {
        if (!SpeedFeature.SIM_FLUID_SPREAD.on()) return original.call(level, pos, state);
        Map<Direction, FluidState> spread;
        try {
            spread = FlowPlan.spread(this, level, pos, state);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.SIM_FLUID_SPREAD, t);
            spread = null;
        }
        if (spread == null) return original.call(level, pos, state);
        if (FlowPlan.CHECK.next()) {
            Map<Direction, FluidState> vanilla = original.call(level, pos, state);
            if (!vanilla.equals(spread)) SpeedFeature.fail(SpeedFeature.SIM_FLUID_SPREAD, new IllegalStateException("flow differs at " + pos + ": " + spread + " / " + vanilla));
            return vanilla;
        }
        return spread;
    }
}
