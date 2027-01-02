package com.thelads.core.v26_2.speed.light;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thelads.core.perf.speed.SpeedFeature;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Random;
import java.util.function.BiConsumer;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.BlockLightEngine;
import net.minecraft.world.level.lighting.ChunkSkyLightSources;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import net.minecraft.world.level.lighting.LightEngine;
import net.minecraft.world.level.lighting.SkyLightEngine;
import net.minecraft.world.level.material.FluidState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

/** Two of the game's engines on one random world: one runs alone, the other through {@link LightRun}. */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class LightRunTest {
    private static final int CHUNKS = 3, SECTIONS = 5;
    private static BlockState[] palette;

    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        palette = new BlockState[] {Blocks.STONE.defaultBlockState(), Blocks.GLOWSTONE.defaultBlockState(), Blocks.TORCH.defaultBlockState(),
                Blocks.REDSTONE_TORCH.defaultBlockState(), Blocks.STONE_SLAB.defaultBlockState(), Blocks.OAK_STAIRS.defaultBlockState(),
                Blocks.WATER.defaultBlockState(), Blocks.OAK_LEAVES.defaultBlockState(), Blocks.GLASS.defaultBlockState(), Blocks.TINTED_GLASS.defaultBlockState()};
    }

    @Test
    @Order(1)
    void blocksHaveTheGamesIndex() {
        for (int i = 0; i < 4096; i++) {
            long block = BlockPos.asLong(-32 + (i & 15), -48 + (i >> 8), 16 + (i >> 4 & 15));
            assertEquals(i, LightRun.index(block));
            for (int d = 0; d < 6; d++) assertEquals(LightRun.index(LightRun.toward(block, d)), LightRun.beside(i, d));
        }
    }

    @Test
    @Order(2)
    void blockLightIsTheGames() {
        for (int seed = 0; seed < 12; seed++) play(seed, false, false, false);
    }

    @Test
    @Order(3)
    void skyLightIsTheGames() {
        for (int seed = 0; seed < 12; seed++) play(seed, true, false, false);
    }

    @Test
    @Order(4)
    void clientMarksWhatChangedAndNothingElse() {
        for (int seed = 20; seed < 26; seed++) play(seed, seed % 2 == 0, true, false);
    }

    /** Last: an error switches the features off for the rest of this process. */
    @Test
    @Order(5)
    void anErrorLeavesTheRunToTheGame() {
        for (int seed = 30; seed < 34; seed++) play(seed, seed % 2 == 0, false, true);
        assertFalse(SpeedFeature.LIGHT_ENGINE_BLOCK.on());
        assertFalse(SpeedFeature.LIGHT_ENGINE_SKY.on());
    }

    private static void play(int seed, boolean sky, boolean client, boolean errors) {
        Random random = new Random(seed);
        World world = new World();
        Chunks gameChunks = new Chunks(world), ourChunks = new Chunks(world);
        LightEngine<?, ?> game = sky ? new SkyLightEngine(gameChunks) : new BlockLightEngine(gameChunks);
        LightEngine<?, ?> ours = sky ? new SkyLightEngine(ourChunks) : new BlockLightEngine(ourChunks);
        LightRun run = LightRun.of(ours);
        run.client = client;
        LightEngine<?, ?>[] both = {game, ours};
        LongOpenHashSet packets = new LongOpenHashSet();
        boolean[][] lit = new boolean[CHUNKS][CHUNKS];
        for (int round = 0; round < 120; round++) {
            for (int n = random.nextInt(round < 10 ? 60 : 12); n > 0; n--) {
                int x = random.nextInt(CHUNKS * 16), z = random.nextInt(CHUNKS * 16), y = random.nextInt(SECTIONS * 16);
                BlockState state = random.nextInt(3) == 0 ? Blocks.AIR.defaultBlockState() : palette[random.nextInt(palette.length)];
                if (random.nextInt(8) == 0) { // a roof, a wall or a pool
                    int w = random.nextInt(12), d = random.nextInt(12), h = random.nextInt(4);
                    for (int i = 0; i <= w; i++) for (int j = 0; j <= d; j++) for (int k = 0; k <= h; k++) world.set(x + i, y + k, z + j, state, both);
                } else {
                    world.set(x, y, z, state, both);
                }
            }
            if (random.nextInt(4) == 0) world.clear(random.nextInt(CHUNKS), random.nextInt(SECTIONS), random.nextInt(CHUNKS), both);
            int cx = random.nextInt(CHUNKS), cz = random.nextInt(CHUNKS);
            boolean plain = true;
            if (!lit[cx][cz] || random.nextInt(10) == 0) {
                plain = false;
                boolean light = lit[cx][cz] = !lit[cx][cz] || random.nextBoolean();
                for (LightEngine<?, ?> engine : both) {
                    engine.setLightEnabled(new ChunkPos(cx, cz), light);
                    if (light) engine.propagateLightSources(new ChunkPos(cx, cz));
                }
            }
            if (random.nextInt(6) == 0) { // as from a packet
                SectionPos at = SectionPos.of(random.nextInt(CHUNKS), random.nextInt(SECTIONS), random.nextInt(CHUNKS));
                packets.add(at.asLong());
                byte[] data = new byte[2048];
                random.nextBytes(data);
                for (LightEngine<?, ?> engine : both) engine.queueSectionData(at.asLong(), new DataLayer(data.clone()));
            }
            byte[][] before = client ? layers(ours) : null;
            LongOpenHashSet waiting = new LongOpenHashSet(packets);
            if (errors && round % 9 == 8) ourChunks.failNext = true; // only the run's first question fails
            String where = "seed " + seed + " round " + round;
            assertEquals(game.runLightUpdates(), run.run(ours::runLightUpdates), where);
            ourChunks.failNext = false;
            byte[][] expected = layers(game), actual = layers(ours);
            for (int i = 0; i < expected.length; i++) assertArrayEquals(expected[i], actual[i], where + " layer " + i);
            if (!client) assertEquals(gameChunks.updated, ourChunks.updated, where);
            else assertTrue(gameChunks.updated.containsAll(ourChunks.updated), where);
            // light the engine was given between two runs is not the run's to mark
            if (client && plain) marks(before, actual, waiting, gameChunks.updated, ourChunks.updated, where);
            for (long section : packets.toLongArray()) if (!waits(game, section)) packets.remove(section);
            gameChunks.updated.clear();
            ourChunks.updated.clear();
        }
        if (!errors) assertTrue((sky ? SpeedFeature.LIGHT_ENGINE_SKY : SpeedFeature.LIGHT_ENGINE_BLOCK).on(), "the run found a difference or an error");
        if (client) assertTrue(SpeedFeature.LIGHT_ENGINE_REMESH.on());
        assertTrue(run.checked > 0, "never compared");
        assertTrue(run.taken > 60, "runs taken over: " + run.taken);
    }

    private static boolean waits(LightEngine<?, ?> engine, long section) {
        LayerLightSectionStorage<?> storage = LightParts.read(LightEngine.class, "storage", engine);
        Long2ObjectMap<DataLayer> queued = LightParts.read(LayerLightSectionStorage.class, "queuedSections", storage);
        return queued.containsKey(section);
    }

    /** Every mark the game sets beside a block whose light changed. */
    private static void marks(byte[][] before, byte[][] after, LongOpenHashSet waiting, LongOpenHashSet game, LongOpenHashSet ours, String where) {
        LongOpenHashSet needed = new LongOpenHashSet();
        for (int i = 0; i < after.length; i++) {
            if (before[i] == null || after[i] == null || waiting.contains(section(i))) continue;
            LightMarks.forEach(section(i), LightMarks.changed(before[i], after[i]), needed::add);
        }
        needed.retainAll(game);
        assertTrue(ours.containsAll(needed), where);
    }

    private static final int WIDE = CHUNKS + 2, HIGH = SECTIONS + 2;

    private static long section(int i) {
        return SectionPos.asLong(i / HIGH / WIDE - 1, i % HIGH - 1, i / HIGH % WIDE - 1);
    }

    /** As published; null where no light is stored. */
    private static byte[][] layers(LightEngine<?, ?> engine) {
        byte[][] all = new byte[WIDE * WIDE * HIGH][];
        for (int i = 0; i < all.length; i++) {
            DataLayer layer = engine.getDataLayerData(SectionPos.of(section(i)));
            if (layer != null) all[i] = LightRun.bytes(layer).clone();
        }
        return all;
    }

    private static final class World {
        final Chunk[][] chunks = new Chunk[CHUNKS][CHUNKS];

        World() {
            for (int i = 0; i < CHUNKS * CHUNKS; i++) chunks[i / CHUNKS][i % CHUNKS] = new Chunk(i / CHUNKS, i % CHUNKS);
        }

        /** In the order of LevelChunk.setBlockState. */
        void set(int x, int y, int z, BlockState state, LightEngine<?, ?>[] engines) {
            if (x >= CHUNKS * 16 || y >= SECTIONS * 16 || z >= CHUNKS * 16) return;
            Chunk chunk = chunks[x >> 4][z >> 4];
            int at = y << 8 | (z & 15) << 4 | x & 15;
            BlockState old = chunk.blocks[at];
            if (old == state) return;
            chunk.blocks[at] = state;
            int count = chunk.filled[y >> 4], now = chunk.filled[y >> 4] = count + (old.isAir() ? 1 : 0) - (state.isAir() ? 1 : 0);
            BlockPos pos = new BlockPos(x, y, z);
            if ((count == 0) != (now == 0)) for (LightEngine<?, ?> engine : engines) engine.updateSectionStatus(SectionPos.of(pos), now == 0);
            if (!LightEngine.hasDifferentLightProperties(old, state)) return;
            chunk.sources.update(chunk, x & 15, y, z & 15);
            for (LightEngine<?, ?> engine : engines) engine.checkBlock(pos);
        }

        void clear(int cx, int cy, int cz, LightEngine<?, ?>[] engines) {
            for (int i = 0; i < 4096; i++) set(cx << 4 | i & 15, cy << 4 | i >> 8, cz << 4 | i >> 4 & 15, Blocks.AIR.defaultBlockState(), engines);
        }
    }

    private static final class Chunk implements LightChunk {
        final BlockState[] blocks = new BlockState[SECTIONS * 4096];
        final int[] filled = new int[SECTIONS];
        final ChunkSkyLightSources sources = new ChunkSkyLightSources(this);

        final int x, z;

        Chunk(int x, int z) {
            this.x = x;
            this.z = z;
            java.util.Arrays.fill(blocks, Blocks.AIR.defaultBlockState());
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            if (pos.getY() < 0 || pos.getY() >= SECTIONS * 16) return Blocks.VOID_AIR.defaultBlockState();
            return blocks[pos.getY() << 8 | (pos.getZ() & 15) << 4 | pos.getX() & 15];
        }

        @Override
        public void findBlockLightSources(BiConsumer<BlockPos, BlockState> consumer) {
            for (int i = 0; i < blocks.length; i++) {
                if (blocks[i].getLightEmission() > 0) consumer.accept(new BlockPos(x << 4 | i & 15, i >> 8, z << 4 | i >> 4 & 15), blocks[i]);
            }
        }

        @Override public ChunkSkyLightSources getSkyLightSources() { return sources; }
        @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        @Override public int getHeight() { return SECTIONS * 16; }
        @Override public int getMinY() { return 0; }
    }

    private static final class Chunks implements LightChunkGetter {
        final World world;
        final LongOpenHashSet updated = new LongOpenHashSet();
        boolean failNext;

        Chunks(World world) {
            this.world = world;
        }

        @Override
        public LightChunk getChunkForLighting(int x, int z) {
            if (failNext) {
                failNext = false;
                throw new IllegalStateException("on purpose");
            }
            return x < 0 || z < 0 || x >= CHUNKS || z >= CHUNKS ? null : world.chunks[x][z];
        }

        @Override
        public void onLightUpdate(LightLayer layer, SectionPos pos) {
            updated.add(pos.asLong());
        }

        @Override
        public BlockGetter getLevel() {
            return world.chunks[0][0];
        }
    }
}
