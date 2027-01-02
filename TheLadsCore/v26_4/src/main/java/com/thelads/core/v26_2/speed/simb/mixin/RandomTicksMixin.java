package com.thelads.core.v26_2.speed.simb.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.simb.SpotDice;
import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Picks the same random spots in the same order, but makes a position object only for a spot that really ticks; nearly
 * all picks hit stone or air. While the profiler runs, the game's own loop is used. The loop here answers "nothing to
 * tick" to the game's loop once it has done the section.
 */
@SpeedMixin(feature = "sim.chunkTick", rivals = {"lithium", "moonrise", "c2me", "servercore"})
@Mixin(ServerLevel.class)
public abstract class RandomTicksMixin {
    @WrapOperation(method = "tickChunk(Lnet/minecraft/world/level/chunk/LevelChunk;I)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;isRandomlyTicking()Z"))
    private boolean lads$speed$simb$tickSection(LevelChunkSection section, Operation<Boolean> original,
            @Local(argsOnly = true) LevelChunk chunk, @Local(argsOnly = true) int tickSpeed) {
        if (!original.call(section)) return false;
        if (!SpeedFeature.SIM_CHUNK_TICK.on() || Profiler.get() != InactiveProfiler.INSTANCE
                || !((Object) this instanceof SpotDiceAccessor dice)) {
            return true;
        }
        LevelChunkSection[] sections = chunk.getSections();
        int index = 0;
        while (index < sections.length && sections[index] != section) index++;
        if (index == sections.length) return true;

        ServerLevel level = (ServerLevel) (Object) this;
        RandomSource random = level.getRandom();
        ChunkPos chunkPos = chunk.getPos();
        int minX = chunkPos.getMinBlockX(), minZ = chunkPos.getMinBlockZ();
        int minY = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(index));
        for (int i = 0; i < tickSpeed; i++) {
            // A ticking block may use the level's number row itself, so it is read and written at every pick.
            int value = SpotDice.roll(dice.lads$speed$simb$randValue());
            dice.lads$speed$simb$randValue(value);
            int x = SpotDice.x(value), y = SpotDice.y(value), z = SpotDice.z(value);
            BlockState state = section.getBlockState(x, y, z);
            FluidState fluid = state.getFluidState();
            boolean block = state.isRandomlyTicking(), liquid = fluid.isRandomlyTicking();
            if (!block && !liquid) continue;
            BlockPos pos = new BlockPos(minX + x, minY + y, minZ + z);
            if (block) state.randomTick(level, pos, random);
            if (liquid) fluid.randomTick(level, pos, random);
        }
        return false;
    }
}
