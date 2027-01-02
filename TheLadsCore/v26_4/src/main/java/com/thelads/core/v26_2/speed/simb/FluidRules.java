package com.thelads.core.v26_2.speed.simb;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/** The game's own flow rules, opened up on the fluid itself. */
public interface FluidRules {
    boolean lads$speed$simb$mayEnter(BlockGetter level, BlockPos from, BlockState fromState, Direction direction, BlockPos to, BlockState toState, FluidState toFluid);

    boolean lads$speed$simb$enters(BlockGetter level, BlockPos from, BlockState fromState, Direction direction, BlockPos to, BlockState toState, FluidState toFluid);

    boolean lads$speed$simb$hole(BlockGetter level, BlockPos top, BlockState topState, BlockPos bottom, BlockState bottomState);

    boolean lads$speed$simb$holds(BlockGetter level, BlockPos pos, BlockState state, FluidState fluid);

    FluidState lads$speed$simb$newLiquid(ServerLevel level, BlockPos pos, BlockState state);

    int lads$speed$simb$slopeDistance(ServerLevel level);
}
