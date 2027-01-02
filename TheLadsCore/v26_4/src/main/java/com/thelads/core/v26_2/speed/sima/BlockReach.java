package com.thelads.core.v26_2.speed.sima;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Tells from the block lists of the chunk sections that a block is nowhere near, without looking at each position. */
public final class BlockReach {
    private BlockReach() {
    }

    /** True only if no loaded position within the given distances of center can hold the block. Loads no chunk. */
    public static boolean certainlyNone(Level level, BlockPos center, int sideways, int below, int above, Block block) {
        // Above and below the world every position is air.
        if (block.defaultBlockState().isAir()) {
            return false;
        }
        int xMax = SectionPos.blockToSectionCoord(center.getX() + sideways);
        int zMax = SectionPos.blockToSectionCoord(center.getZ() + sideways);
        int yMin = Math.max(SectionPos.blockToSectionCoord(center.getY() - below), level.getMinSectionY());
        int yMax = Math.min(SectionPos.blockToSectionCoord(center.getY() + above), level.getMaxSectionY());
        for (int x = SectionPos.blockToSectionCoord(center.getX() - sideways); x <= xMax; x++) {
            for (int z = SectionPos.blockToSectionCoord(center.getZ() - sideways); z <= zMax; z++) {
                ChunkAccess chunk = level.getChunk(x, z, ChunkStatus.FULL, false);
                if (chunk == null) {
                    continue;
                }
                if (!(chunk instanceof LevelChunk)) {
                    return false;
                }
                for (int y = yMin; y <= yMax; y++) {
                    LevelChunkSection section = chunk.getSection(chunk.getSectionIndexFromSectionY(y));
                    if (!section.hasOnlyAir() && section.maybeHas(state -> state.is(block))) {
                        return false;
                    }
                }
            }
        }
        return true;
    }
}
