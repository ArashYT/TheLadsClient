package com.thelads.core.v26_2.speed.light;

import com.thelads.core.perf.speed.SpeedFeature;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntSupplier;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.lighting.BlockLightEngine;
import net.minecraft.world.level.lighting.ChunkSkyLightSources;
import net.minecraft.world.level.lighting.DataLayerStorageMap;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import net.minecraft.world.level.lighting.LightEngine;
import net.minecraft.world.level.lighting.SkyLightEngine;
import net.minecraft.world.phys.shapes.Shapes;

/**
 * One {@code runLightUpdates} of a light engine: the game's steps in the game's order, on a {@link Part} per touched
 * section that knows its light, blocks and neighbours, instead of several map lookups per block and direction.
 *
 * <p>Nothing of the engine changes until the whole result is there. An error before that puts the queues back and the
 * game does the run itself. Now and then the result is thrown away after comparing it with what the game works out.
 * Publishing and telling the chunks stays with the game: its method goes on with empty queues.
 */
public abstract class LightRun {
    static final int ALL_DIRECTIONS = 1008, FROM_EMPTY_SHAPE = 1024, FROM_EMISSION = 2048; // LightEngine.QueueEntry
    private static final Direction[] DIRECTIONS = Direction.values();
    /** Per direction: the bits of the changing coordinate in a block index, their value at the section's edge, and the step. */
    private static final int[] BITS = {0xF00, 0xF00, 0xF0, 0xF0, 0xF, 0xF};
    private static final int[] EDGE = {0, 0xF00, 0, 0xF0, 0, 0xF};
    private static final int[] STEP = {-0x100, 0x100, -0x10, 0x10, -1, 1};
    private static final byte[][] FILLED = new byte[16][2048]; // never written to after this
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final Field VISIBLE = LightParts.field(LayerLightSectionStorage.class, "visibleSectionData");
    private static final int CHUNKS = 64;
    private static final int CHECK_EVERY = 1024, CHECK_LARGEST = 1 << 12;

    static {
        for (int level = 1; level < 16; level++) Arrays.fill(FILLED[level], (byte) (level << 4 | level));
    }

    /** A section as this run sees it. {@code light} is shared with the game until {@link #owned}. */
    static final class Part {
        final long key;
        final DataLayer layer;
        final boolean lit;
        final Part[] near = new Part[6];
        byte[] light; // null: the game stores no light here
        boolean owned;
        int marks;
        int emptyBelow = -1;
        private boolean opened;
        private LightChunk chunk;
        private LevelChunkSection blocks;

        Part(long key, DataLayer layer, boolean lit) {
            this.key = key;
            this.layer = layer;
            this.lit = lit;
            this.light = layer == null ? null : bytes(layer);
        }
    }

    final LayerLightSectionStorage<?> storage;
    private final SpeedFeature feature;
    private final LightEngine<?, ?> engine;
    private final LightChunkGetter chunkSource;
    private final LongOpenHashSet nodes;
    private final LongArrayFIFOQueue gameDecreases, gameIncreases;
    private final DataLayerStorageMap<?> layers;
    private final LongSet changed, affected, litColumns, leaving;
    private final Long2ObjectMap<DataLayer> waiting;
    /** Only the client uses the affected sections for rebuilding alone; the server sends them out. */
    boolean client;

    private Long2ObjectOpenHashMap<Part> parts = new Long2ObjectOpenHashMap<>();
    private final List<Part> written = new ArrayList<>();
    private final LongOpenHashSet planned = new LongOpenHashSet();
    private Part last;
    private final LongRing decreases = new LongRing(), increases = new LongRing();
    private long[] firstDecreases, firstIncreases;
    private final long[] chunkKeys = new long[CHUNKS];
    private final LightChunk[] chunks = new LightChunk[CHUNKS];
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private LightLog log;
    private int runs;
    private boolean checkDue;
    /** For the tests: runs compared with the game's, and runs taken over. */
    int checked, taken;

    LightRun(SpeedFeature feature, LightEngine<?, ?> engine) {
        this.feature = feature;
        this.engine = engine;
        chunkSource = LightParts.read(LightEngine.class, "chunkSource", engine);
        storage = LightParts.read(LightEngine.class, "storage", engine);
        nodes = LightParts.read(LightEngine.class, "blockNodesToCheck", engine);
        gameDecreases = LightParts.read(LightEngine.class, "decreaseQueue", engine);
        gameIncreases = LightParts.read(LightEngine.class, "increaseQueue", engine);
        layers = LightParts.read(LayerLightSectionStorage.class, "updatingSectionData", storage);
        changed = LightParts.read(LayerLightSectionStorage.class, "changedSections", storage);
        affected = LightParts.read(LayerLightSectionStorage.class, "sectionsAffectedByLightUpdates", storage);
        litColumns = LightParts.read(LayerLightSectionStorage.class, "columnsWithSources", storage);
        leaving = LightParts.read(LayerLightSectionStorage.class, "toRemove", storage);
        waiting = LightParts.read(LayerLightSectionStorage.class, "queuedSections", storage);
        client = chunkSource instanceof ClientChunkCache;
        Arrays.fill(chunkKeys, ChunkPos.INVALID_CHUNK_POS);
    }

    /** Null, and the feature off, when the engine is not as expected. */
    public static LightRun of(LightEngine<?, ?> engine) {
        SpeedFeature feature = engine instanceof SkyLightEngine ? SpeedFeature.LIGHT_ENGINE_SKY : SpeedFeature.LIGHT_ENGINE_BLOCK;
        try {
            return engine instanceof SkyLightEngine sky ? new SkyRun(sky) : new BlockRun((BlockLightEngine) engine);
        } catch (Throwable t) {
            SpeedFeature.fail(feature, t);
            return null;
        }
    }

    /** {@code game} is the engine's own method; it always runs, with nothing left to do when this run was used. */
    public final int run(IntSupplier game) {
        if (nodes.isEmpty() && gameDecreases.isEmpty() && gameIncreases.isEmpty()) return game.getAsInt();
        int count = 0;
        GameCheck check = null;
        boolean done = false;
        try {
            if (++runs <= 4 || runs % CHECK_EVERY == 0) checkDue = true;
            firstDecreases = new long[gameDecreases.size()];
            firstIncreases = new long[gameIncreases.size()];
            boolean sampled = checkDue && firstDecreases.length + firstIncreases.length + nodes.size() <= CHECK_LARGEST;
            if (sampled) log = new LightLog(chunkSource);
            empty(gameDecreases, firstDecreases);
            empty(gameIncreases, firstIncreases);
            count = work();
            if (sampled) check = new GameCheck(count);
            else plan();
            done = true;
        } catch (Throwable t) {
            SpeedFeature.fail(feature, t);
        }
        try {
            if (!done || check != null) {
                refill(gameDecreases, firstDecreases);
                refill(gameIncreases, firstIncreases);
                return done ? check.run(game) : game.getAsInt();
            }
            commit();
            nodes.clear();
            taken++;
        } finally {
            reset();
        }
        return count + game.getAsInt();
    }

    private static void empty(LongArrayFIFOQueue queue, long[] into) {
        for (int i = 0; i < into.length; i++) into[i] = queue.dequeueLong();
    }

    /** Called with the queue as {@link #empty} left it: untouched or emptied, as nothing in between can fail. */
    private static void refill(LongArrayFIFOQueue queue, long[] from) {
        if (from == null || !queue.isEmpty()) return;
        for (long value : from) queue.enqueue(value);
    }

    private int work() {
        LongIterator each = nodes.iterator();
        while (each.hasNext()) checkNode(each.nextLong());
        int count = 0;
        // what was waiting comes first, then what the nodes and the passes add
        for (int i = 0; i < firstDecreases.length; i += 2, count++) decrease(firstDecreases[i], firstDecreases[i + 1]);
        for (; !decreases.isEmpty(); count++) decrease(decreases.take(), decreases.take());
        for (int i = 0; i < firstIncreases.length; i += 2, count++) increase(firstIncreases[i], firstIncreases[i + 1]);
        for (; !increases.isEmpty(); count++) increase(increases.take(), increases.take());
        return count;
    }

    abstract void checkNode(long block);

    abstract void decrease(long block, long entry);

    private void increase(long block, long entry) {
        Part part = part(SectionPos.blockToSection(block));
        int index = index(block), target = (int) (entry & 15L);
        int level = level(part, index); // fails like the game's when no light is stored here
        if ((entry & FROM_EMISSION) != 0 && level < target) {
            set(part, index, target);
            level = target;
        }
        if (level != target) return;
        int emptyBelow = emptyBelow(part, index);
        BlockState state = null;
        for (int d = 0; d < 6; d++) {
            if ((entry & 16L << d) == 0) continue;
            long toBlock = BlockPos.offset(block, DIRECTIONS[d]);
            Part to = beside(part, index, d, toBlock);
            if (to.light == null) continue;
            int toIndex = beside(index, d), toLevel = level(to, toIndex);
            if (level - 1 <= toLevel) continue;
            BlockState toState = state(to, toIndex, toBlock);
            int next = level - Math.max(1, toState.getLightDampening());
            if (next <= toLevel) continue;
            if (state == null) state = (entry & FROM_EMPTY_SHAPE) != 0 ? AIR : state(part, index, block);
            boolean toEmpty = emptyShape(toState);
            if (!(toEmpty && emptyShape(state)) && Shapes.faceShapeOccludes(LightEngine.getOcclusionShape(state, DIRECTIONS[d]),
                    LightEngine.getOcclusionShape(toState, DIRECTIONS[d ^ 1]))) continue;
            set(to, toIndex, next);
            if (next > 1) increases.add(toBlock, skip(next, d ^ 1) | (toEmpty ? FROM_EMPTY_SHAPE : 0));
            if (emptyBelow != 0) besideEmpty(part, index, to, toBlock, d, next, true, emptyBelow);
        }
    }

    /** Sky light only: sections without light below this block that its light falls past, when it lies at a section's bottom edge. */
    int emptyBelow(Part part, int index) {
        return 0;
    }

    void besideEmpty(Part from, int fromIndex, Part to, long toBlock, int direction, int level, boolean increase, int emptyBelow) {}

    final void addDecrease(long block, long entry) {
        decreases.add(block, entry);
    }

    final void addIncrease(long block, long entry) {
        increases.add(block, entry);
    }

    /** All directions but one; opposite directions are neighbours in the enum, so {@code d ^ 1} is the way back. */
    static long skip(int level, int direction) {
        return ALL_DIRECTIONS & ~(16L << direction) | level;
    }

    static long only(int level, int direction) {
        return 16L << direction | level;
    }

    static boolean emptyShape(BlockState state) {
        return !state.canOcclude() || !state.useShapeForLightOcclusion();
    }

    static int index(long block) {
        return (int) (block & 15L) << 8 | (int) (block >>> 12 & 15L) << 4 | (int) (block >>> 38 & 15L);
    }

    static boolean crosses(int index, int direction) {
        return (index & BITS[direction]) == EDGE[direction];
    }

    static int beside(int index, int direction) {
        return crosses(index, direction) ? index ^ BITS[direction] : index + STEP[direction];
    }

    static long toward(long block, int direction) {
        return BlockPos.offset(block, DIRECTIONS[direction]);
    }

    final Part beside(Part part, int index, int direction, long toBlock) {
        if (!crosses(index, direction)) return part;
        Part to = part.near[direction];
        if (to == null) part.near[direction] = to = part(SectionPos.blockToSection(toBlock));
        return to;
    }

    final Part part(long section) {
        Part part = last;
        if (part != null && part.key == section) return part;
        part = parts.get(section);
        if (part == null) {
            part = new Part(section, layers.getLayer(section), litColumns.contains(SectionPos.getZeroNode(section)));
            parts.put(section, part);
        }
        last = part;
        return part;
    }

    static int level(Part part, int index) {
        return part.light[index >> 1] >> ((index & 1) << 2) & 15;
    }

    final void set(Part part, int index, int level) {
        if (!part.owned) {
            part.light = part.light.clone();
            part.owned = true;
            written.add(part);
        }
        int shift = (index & 1) << 2;
        part.light[index >> 1] = (byte) (part.light[index >> 1] & ~(15 << shift) | level << shift);
        part.marks |= LightMarks.around(index);
    }

    /** As the game's chunks answer: a section with only air is not asked. */
    final BlockState state(Part part, int index, long block) {
        if (!part.opened) open(part);
        BlockState state;
        if (part.blocks != null) state = part.blocks.hasOnlyAir() ? AIR : part.blocks.getBlockState(index & 15, index >> 8, index >> 4 & 15);
        else if (part.chunk != null) state = part.chunk.getBlockState(pos.set(block));
        else state = Blocks.BEDROCK.defaultBlockState();
        if (log != null) log.block(block, state);
        return state;
    }

    private void open(Part part) {
        LightChunk chunk = chunk(SectionPos.x(part.key), SectionPos.z(part.key));
        part.chunk = chunk;
        part.opened = true;
        if (chunk == null) return;
        ChunkAccess plain = null; // the two classes whose getBlockState is known; any other is asked itself
        if (chunk.getClass() == LevelChunk.class || chunk.getClass() == ProtoChunk.class) plain = (ChunkAccess) chunk;
        else if (chunk.getClass() == ImposterProtoChunk.class && ((ImposterProtoChunk) chunk).getWrapped().getClass() == LevelChunk.class) {
            plain = ((ImposterProtoChunk) chunk).getWrapped();
        }
        if (plain == null) return;
        LevelChunkSection[] sections = plain.getSections();
        int at = plain.getSectionIndexFromSectionY(SectionPos.y(part.key));
        if (at >= 0 && at < sections.length) part.blocks = sections[at];
    }

    private LightChunk chunk(int x, int z) {
        long key = ChunkPos.pack(x, z);
        int slot = (x & 7) << 3 | z & 7;
        if (chunkKeys[slot] != key) {
            chunks[slot] = chunkSource.getChunkForLighting(x, z);
            chunkKeys[slot] = key;
        }
        return chunks[slot];
    }

    final int lowestSource(int x, int z, int otherwise) {
        LightChunk chunk = chunk(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
        ChunkSkyLightSources sources = chunk == null ? null : chunk.getSkyLightSources();
        int lowest = sources == null ? LightLog.NO_SOURCES : sources.getLowestSourceY(x & 15, z & 15);
        if (log != null) log.source(x, z, lowest);
        return lowest == LightLog.NO_SOURCES ? otherwise : lowest;
    }

    /** Everything of the hand-over that can fail, while the game's own queues can still be given back. */
    private void plan() {
        planned.clear();
        DataLayerStorageMap<?> shown = client && SpeedFeature.LIGHT_ENGINE_REMESH.on() ? visible() : null;
        for (Part part : written) LightMarks.forEach(part.key, shown == null ? part.marks : seen(part, shown), planned::add);
    }

    private void commit() {
        affected.addAll(planned);
        for (Part part : written) {
            if (changed.add(part.key)) layers.setLayer(part.key, new DataLayer(part.light));
            else System.arraycopy(part.light, 0, part.layer.getData(), 0, 2048); // the game knows this copy by identity
        }
        layers.clearCache();
    }

    private DataLayerStorageMap<?> visible() {
        try {
            return (DataLayerStorageMap<?>) VISIBLE.get(storage);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.LIGHT_ENGINE_REMESH, t);
            return null;
        }
    }

    /**
     * Of the sections the game would rebuild, those next to a block whose light is not what was last published. Light that
     * went away and came back within the run changes nothing. All of them when the layer itself is about to be swapped.
     */
    private int seen(Part part, DataLayerStorageMap<?> shown) {
        DataLayer before = shown.getLayer(part.key);
        if (before == null || leaving.contains(part.key) || waiting.containsKey(part.key)) return part.marks;
        return part.marks & LightMarks.changed(bytes(before), part.light);
    }

    /** Never allocates in the layer: whether it is still one value is something the game asks about. */
    static byte[] bytes(DataLayer layer) {
        return layer.isDefinitelyHomogenous() ? FILLED[layer.get(0, 0, 0) & 15] : layer.getData();
    }

    private void reset() {
        if (parts.size() > 1024) parts = new Long2ObjectOpenHashMap<>();
        else parts.clear();
        written.clear();
        last = null;
        log = null;
        firstDecreases = firstIncreases = null;
        decreases.clear();
        increases.clear();
        Arrays.fill(chunkKeys, ChunkPos.INVALID_CHUNK_POS);
        Arrays.fill(chunks, null);
    }

    /** Lets the game do the run on the untouched engine and compares; what the game made stays. */
    private final class GameCheck {
        private final int count;
        private final LongOpenHashSet changedExpected = new LongOpenHashSet(changed), affectedExpected = new LongOpenHashSet(affected);
        private final Long2ObjectOpenHashMap<byte[]> expected = new Long2ObjectOpenHashMap<>();

        GameCheck(int count) {
            this.count = count;
            LongIterator each = changed.iterator();
            while (each.hasNext()) { // these the game writes in place
                long section = each.nextLong();
                DataLayer layer = layers.getLayer(section);
                if (layer != null) expected.put(section, bytes(layer).clone());
            }
            for (Part part : written) {
                expected.put(part.key, part.light);
                changedExpected.add(part.key);
                LightMarks.forEach(part.key, part.marks, affectedExpected::add);
            }
        }

        int run(IntSupplier game) {
            LongIterator each = nodes.iterator();
            while (each.hasNext()) LightParts.checkNode(engine, each.nextLong());
            nodes.clear();
            int real = LightParts.propagate(engine);
            try {
                String difference = difference(real);
                if (difference == null) {
                    checkDue = false;
                    checked++;
                } else if (!log.moved()) { // a block placed on another thread meanwhile proves nothing
                    throw new IllegalStateException("other light than the game's: " + difference);
                }
            } catch (Throwable t) {
                SpeedFeature.fail(feature, t);
            }
            return real + game.getAsInt();
        }

        private String difference(int real) {
            for (Long2ObjectMap.Entry<byte[]> entry : expected.long2ObjectEntrySet()) {
                DataLayer layer = layers.getLayer(entry.getLongKey());
                if (layer == null || !Arrays.equals(bytes(layer), entry.getValue())) return "levels in " + SectionPos.of(entry.getLongKey());
            }
            if (!changedExpected.equals(changed)) return "changed sections";
            if (!affectedExpected.equals(affected)) return "affected sections";
            return real == count ? null : "steps " + real + ", not " + count;
        }
    }
}
