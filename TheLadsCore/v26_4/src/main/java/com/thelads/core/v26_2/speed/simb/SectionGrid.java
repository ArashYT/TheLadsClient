package com.thelads.core.v26_2.speed.simb;

import java.util.Arrays;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** The few chunk sections around one box, fetched once and without loading anything. Sections of only air are left out. */
final class SectionGrid {
    private static final int SPAN = 4;

    private final LevelChunkSection[] sections = new LevelChunkSection[SPAN * SPAN * SPAN];
    private int firstX, firstY, firstZ;
    private boolean missing, anything;

    /** @return false when the box is too big for the grid or a chunk is of an unknown kind */
    boolean fetch(Level level, int x0, int y0, int z0, int x1, int y1, int z1) {
        firstX = x0 >> 4;
        firstY = y0 >> 4;
        firstZ = z0 >> 4;
        int lastX = x1 >> 4, lastY = y1 >> 4, lastZ = z1 >> 4;
        if (lastX - firstX >= SPAN || lastY - firstY >= SPAN || lastZ - firstZ >= SPAN) return false;
        missing = anything = false;
        for (int z = firstZ; z <= lastZ; z++) {
            for (int x = firstX; x <= lastX; x++) {
                Object got = level.getChunkForCollisions(x, z);
                if (got == null) {
                    missing = true;
                    continue;
                }
                if (got.getClass() != LevelChunk.class && got.getClass() != EmptyLevelChunk.class) return false;
                LevelChunk chunk = (LevelChunk) got;
                LevelChunkSection[] column = chunk.getSections();
                for (int y = firstY; y <= lastY; y++) {
                    int index = chunk.getSectionIndexFromSectionY(y);
                    if (index < 0 || index >= column.length || column[index].hasOnlyAir()) continue;
                    sections[slot(x, y, z)] = column[index];
                    anything = true;
                }
            }
        }
        return true;
    }

    void clear() { Arrays.fill(sections, null); }

    boolean missing() { return missing; }

    boolean onlyAir() { return !anything; }

    /** False only when every block here is known to keep its collision shape inside its own cell. */
    boolean mayReachOut() {
        for (LevelChunkSection section : sections) {
            if (section != null && (!((Object) section instanceof ReachMark mark) || mark.lads$speed$simb$mayReachOut())) return true;
        }
        return false;
    }

    /** @return null for air */
    BlockState at(int x, int y, int z) {
        LevelChunkSection section = sections[slot(x >> 4, y >> 4, z >> 4)];
        if (section == null) return null;
        BlockState state = section.getBlockState(x & 15, y & 15, z & 15);
        return state.isAir() ? null : state;
    }

    private int slot(int x, int y, int z) {
        return ((y - firstY) * SPAN + z - firstZ) * SPAN + x - firstX;
    }
}
