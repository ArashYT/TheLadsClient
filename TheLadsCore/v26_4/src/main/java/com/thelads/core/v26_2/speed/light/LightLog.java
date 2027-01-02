package com.thelads.core.v26_2.speed.light;

import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.ChunkSkyLightSources;

/** What a checked run read from the world. The server's blocks change while its light thread works; then a comparison says nothing. */
final class LightLog {
    /** Not a height: {@link ChunkSkyLightSources} answers MIN_VALUE or one in the world. */
    static final int NO_SOURCES = Integer.MAX_VALUE - 1;
    private final LightChunkGetter chunks;
    private final Long2ObjectOpenHashMap<BlockState> blocks = new Long2ObjectOpenHashMap<>();
    private final Long2IntOpenHashMap sources = new Long2IntOpenHashMap();
    private boolean moved;

    LightLog(LightChunkGetter chunks) {
        this.chunks = chunks;
    }

    void block(long block, BlockState state) {
        BlockState before = blocks.putIfAbsent(block, state);
        if (before != null && before != state) moved = true;
    }

    void source(int x, int z, int lowest) {
        long column = ChunkPos.pack(x, z);
        if (!sources.containsKey(column)) sources.put(column, lowest);
        else if (sources.get(column) != lowest) moved = true;
    }

    /** Whether the world now answers anything differently. */
    boolean moved() {
        if (moved) return true;
        for (Long2ObjectMap.Entry<BlockState> entry : blocks.long2ObjectEntrySet()) {
            BlockPos pos = BlockPos.of(entry.getLongKey());
            LightChunk chunk = chunks.getChunkForLighting(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
            BlockState now = chunk == null ? Blocks.BEDROCK.defaultBlockState() : chunk.getBlockState(pos);
            if (now != entry.getValue()) return true;
        }
        for (Long2IntMap.Entry entry : sources.long2IntEntrySet()) {
            int x = (int) entry.getLongKey(), z = (int) (entry.getLongKey() >> 32);
            LightChunk chunk = chunks.getChunkForLighting(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
            ChunkSkyLightSources found = chunk == null ? null : chunk.getSkyLightSources();
            if ((found == null ? NO_SOURCES : found.getLowestSourceY(x & 15, z & 15)) != entry.getIntValue()) return true;
        }
        return false;
    }
}
