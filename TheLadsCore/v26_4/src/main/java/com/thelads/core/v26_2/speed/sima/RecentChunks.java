package com.thelads.core.v26_2.speed.sima;

import net.minecraft.world.level.chunk.LevelChunk;

/** A chunk source that can hand out a chunk it was just asked for, without going through the whole lookup. */
public interface RecentChunks {
    /** The full chunk at x, z if it is among the last few asked for and this is the owning thread, else null. */
    LevelChunk lads$speed$sima$recent(int x, int z);
}
