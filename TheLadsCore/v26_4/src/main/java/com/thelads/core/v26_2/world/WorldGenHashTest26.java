package com.thelads.core.v26_2.world;

import com.thelads.core.perf.WorldGenPerfConfig;
import com.thelads.core.v26_2.world.mixin.LevelChunkSectionCountsAccessor;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.ShortTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkResult;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.lighting.LayerLightEventListener;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.ticks.SavedTick;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.locks.LockSupport;

/**
 * Differential SHA-256 worldgen bit-exactness test harness (B11, spec 04-world-generation.md §6).
 *
 * <p>Completely inert unless {@code -Dlads.wg.hashTest=<outputPath>} is set.
 * Optional properties:
 * <ul>
 *   <li>{@code -Dlads.wg.hashBaseline=<baselinePath>} — compare every chunk hash &amp; category hash against a baseline run</li>
 *   <li>{@code -Dlads.wg.hashSeeds=0,1234567890123456789,-4172144997902289642,8675309}</li>
 *   <li>{@code -Dlads.wg.hashGrid=16} — interior grid size (16 =&gt; 16x16 = 256 chunks per dimension, plus 1-chunk border)</li>
 * </ul>
 */
public final class WorldGenHashTest26 {
    private static final String DEFAULT_SEEDS = "0,1234567890123456789,-4172144997902289642,8675309";
    private static Logger logger;
    private static List<ResourceKey<Level>> dimensions;
    private static Heightmap.Types[] sortedFinalHeightmaps;

    private enum State { IDLE, RUNNING_SEED, DISCONNECTING, DONE }

    private static volatile boolean registered;
    private static volatile State state = State.IDLE;
    private static Path outputPath;
    private static Path baselinePath;
    private static long[] seeds;
    private static int gridSize;
    private static int currentSeedIndex;
    private static String currentWorldFolder;
    private static volatile boolean seedWorkCompleted;
    private static volatile Throwable seedFailure;
    private static final List<String> recordedLines = new ArrayList<>();
    private static final List<String> timingSummaries = new ArrayList<>();
    private static long totalGenMs;
    private static long totalChunksHashed;

    private WorldGenHashTest26() {}

    private static Logger log() {
        Logger l = logger;
        if (l == null) {
            l = LoggerFactory.getLogger("LadsWgHashTest");
            logger = l;
        }
        return l;
    }

    private static List<ResourceKey<Level>> dimensions() {
        List<ResourceKey<Level>> d = dimensions;
        if (d == null) {
            d = List.of(Level.OVERWORLD, Level.NETHER, Level.END);
            dimensions = d;
        }
        return d;
    }

    private static Heightmap.Types[] sortedFinalHeightmaps() {
        Heightmap.Types[] h = sortedFinalHeightmaps;
        if (h == null) {
            h = ChunkStatus.FINAL_HEIGHTMAPS.stream()
                    .sorted(Comparator.comparing(Enum::name))
                    .toArray(Heightmap.Types[]::new);
            sortedFinalHeightmaps = h;
        }
        return h;
    }

    public static void register() {
        String outProp = System.getProperty("lads.wg.hashTest");
        if (outProp == null || outProp.isBlank() || registered) {
            return;
        }
        registered = true;
        outputPath = Path.of(outProp.trim());
        String baseProp = System.getProperty("lads.wg.hashBaseline");
        baselinePath = (baseProp != null && !baseProp.isBlank()) ? Path.of(baseProp.trim()) : null;
        seeds = parseSeeds(System.getProperty("lads.wg.hashSeeds", DEFAULT_SEEDS));
        gridSize = Math.max(2, Integer.getInteger("lads.wg.hashGrid", 16));

        log().info("[LadsWgHashTest] Armed: flags=[{}], seeds={}, grid={}x{}, out={}, baseline={}",
                WorldGenPerfConfig.summary(), Arrays.toString(seeds), gridSize, gridSize, outputPath, baselinePath);

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            if (state != State.RUNNING_SEED || server.isDedicatedServer()) {
                return;
            }
            try {
                runSeedOnServer(server, seeds[currentSeedIndex]);
            } catch (Throwable t) {
                seedFailure = t;
                log().error("[LadsWgHashTest] Failed during seed {}", seeds[currentSeedIndex], t);
            } finally {
                seedWorkCompleted = true;
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(WorldGenHashTest26::onClientTick);
    }

    private static void onClientTick(Minecraft client) {
        if (state == State.DONE) {
            return;
        }
        if (state == State.IDLE) {
            if (!client.isGameLoadFinished() || client.gui.overlay() != null) {
                return;
            }
            if (!(client.gui.screen() instanceof TitleScreen)) {
                return;
            }
            currentSeedIndex = 0;
            startCurrentSeed(client);
            return;
        }
        if (state == State.RUNNING_SEED) {
            if (!seedWorkCompleted) {
                return;
            }
            state = State.DISCONNECTING;
            client.disconnectFromWorld(Component.literal("WG hash test seed complete"));
            return;
        }
        if (state == State.DISCONNECTING) {
            if (client.level != null || client.getSingleplayerServer() != null) {
                return;
            }
            deleteWorldFolderQuietly(client, currentWorldFolder);
            if (seedFailure != null) {
                finishAndStop(client, true);
                return;
            }
            currentSeedIndex++;
            if (currentSeedIndex < seeds.length) {
                startCurrentSeed(client);
            } else {
                finishAndStop(client, false);
            }
        }
    }

    private static void startCurrentSeed(Minecraft client) {
        long seed = seeds[currentSeedIndex];
        currentWorldFolder = "lads_wghash_" + currentSeedIndex + "_" + System.currentTimeMillis();
        seedWorkCompleted = false;
        seedFailure = null;
        state = State.RUNNING_SEED;
        log().info("[LadsWgHashTest] Starting seed {}/{}: {} (folder={})",
                currentSeedIndex + 1, seeds.length, seed, currentWorldFolder);

        LevelSettings settings = new LevelSettings(
                currentWorldFolder,
                GameType.CREATIVE,
                LevelSettings.DifficultySettings.DEFAULT,
                true,
                WorldDataConfiguration.DEFAULT);
        WorldOptions options = new WorldOptions(seed, true, false);
        client.createWorldOpenFlows().createFreshLevel(
                currentWorldFolder,
                settings,
                options,
                WorldPresets::createNormalWorldDimensions,
                new TitleScreen());
    }

    private static void awaitFuture(
            MinecraftServer server,
            ServerChunkCache chunkSource,
            CompletableFuture<?> future) {
        server.managedBlock(() -> {
            while (chunkSource.pollTask()) {
                if (future.isDone()) return true;
            }
            return future.isDone();
        });
    }

    private static void runSeedOnServer(MinecraftServer server, long seed) throws Exception {
        int half = gridSize / 2;
        int minC = -half;
        int maxC = minC + gridSize - 1;
        int borderMin = minC - 1;
        int borderMax = maxC + 1;
        int borderSpan = borderMax - borderMin + 1;

        for (ResourceKey<Level> dimKey : dimensions()) {
            ServerLevel level = server.getLevel(dimKey);
            if (level == null) {
                throw new IllegalStateException("Missing dimension " + dimKey.identifier());
            }
            String dimName = dimKey.identifier().toString();
            ServerChunkCache chunkSource = level.getChunkSource();

            long genStartNs = System.nanoTime();
            boolean sequential = Boolean.getBoolean("lads.wg.hashSequential")
                    || "1".equals(System.getProperty("max.bg.threads"));
            @SuppressWarnings("unchecked")
            CompletableFuture<ChunkResult<ChunkAccess>>[] futures = new CompletableFuture[borderSpan * borderSpan];
            if (sequential) {
                for (int cx = borderMin - 1; cx <= borderMax + 1; cx++) {
                    for (int cz = borderMin - 1; cz <= borderMax + 1; cz++) {
                        awaitFuture(server, chunkSource, chunkSource.getChunkFuture(cx, cz, ChunkStatus.TERRAIN, true));
                    }
                }
                for (int cx = borderMin; cx <= borderMax; cx++) {
                    for (int cz = borderMin; cz <= borderMax; cz++) {
                        awaitFuture(server, chunkSource, chunkSource.getChunkFuture(cx, cz, ChunkStatus.FEATURES, true));
                    }
                }
                int fIdx = 0;
                for (int cx = borderMin; cx <= borderMax; cx++) {
                    for (int cz = borderMin; cz <= borderMax; cz++) {
                        CompletableFuture<ChunkResult<ChunkAccess>> f =
                                chunkSource.getChunkFuture(cx, cz, ChunkStatus.FULL, true);
                        awaitFuture(server, chunkSource, f);
                        futures[fIdx++] = f;
                    }
                }
            } else {
                int fIdx = 0;
                for (int cx = borderMin; cx <= borderMax; cx++) {
                    for (int cz = borderMin; cz <= borderMax; cz++) {
                        futures[fIdx++] = chunkSource.getChunkFuture(cx, cz, ChunkStatus.FULL, true);
                    }
                }
                CompletableFuture<Void> allDone = CompletableFuture.allOf(futures);
                awaitFuture(server, chunkSource, allDone);
            }

            // Ensure any trailing border lighting work is completely drained before hashing.
            LevelLightEngine lightEngine = level.getLightEngine();
            long lightDeadline = System.nanoTime() + 5_000_000_000L;
            while (lightEngine.hasLightWork() && System.nanoTime() < lightDeadline) {
                if (!chunkSource.pollTask()) {
                    LockSupport.parkNanos(250_000L);
                }
            }
            long genMs = (System.nanoTime() - genStartNs) / 1_000_000L;
            totalGenMs += genMs;

            ChunkAccess[][] chunkGrid = new ChunkAccess[gridSize][gridSize];
            for (int i = 0; i < futures.length; i++) {
                int cx = borderMin + (i / borderSpan);
                int cz = borderMin + (i % borderSpan);
                ChunkResult<ChunkAccess> res = futures[i].join();
                ChunkAccess chunk = res.orElse(null);
                if (chunk == null) {
                    throw new IllegalStateException("Chunk failed to generate: " + dimName + " (" + cx + "," + cz + "): " + res.getError());
                }
                if (cx >= minC && cx <= maxC && cz >= minC && cz <= maxC) {
                    chunkGrid[cx - minC][cz - minC] = chunk;
                }
            }

            long hashStartNs = System.nanoTime();
            Registry<Structure> structureRegistry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
            MessageDigest dimDigest = sha256();
            for (int ix = 0; ix < gridSize; ix++) {
                for (int iz = 0; iz < gridSize; iz++) {
                    int cx = minC + ix;
                    int cz = minC + iz;
                    ChunkAccess chunk = chunkGrid[ix][iz];
                    ChunkHashes h = hashChunk(level, structureRegistry, chunk, cx, cz);
                    String line = seed + "\t" + dimName + "\t" + cx + "\t" + cz + "\t"
                            + h.combined + "\t" + h.blocks + "\t" + h.biomes + "\t" + h.heightmaps
                            + "\t" + h.blockEntities + "\t" + h.structures + "\t" + h.light + "\t" + h.ticks;
                    recordedLines.add(line);
                    dimDigest.update(h.combined.getBytes(StandardCharsets.UTF_8));
                    totalChunksHashed++;
                }
            }
            long hashMs = (System.nanoTime() - hashStartNs) / 1_000_000L;
            String dimHex = toHex(dimDigest.digest());
            String summary = "seed=" + seed + " dim=" + dimName
                    + " chunks=" + (gridSize * gridSize)
                    + " genMs=" + genMs + " hashMs=" + hashMs + " dimSha256=" + dimHex;
            timingSummaries.add(summary);
            log().info("[LadsWgHashTest] {}", summary);
        }
    }

    private static ChunkHashes hashChunk(
            ServerLevel level,
            Registry<Structure> structureRegistry,
            ChunkAccess chunk,
            int cx,
            int cz) throws IOException {
        String blocks = hashBlocks(chunk);
        String biomes = hashBiomes(chunk);
        String heightmaps = hashHeightmaps(chunk);
        String blockEntities = hashBlockEntities(level, chunk);
        String structures = hashStructures(structureRegistry, chunk);
        String light = hashLight(level.getLightEngine(), cx, cz);
        String ticks = hashTicks(level, chunk);

        MessageDigest combined = sha256();
        combined.update(blocks.getBytes(StandardCharsets.UTF_8));
        combined.update(biomes.getBytes(StandardCharsets.UTF_8));
        combined.update(heightmaps.getBytes(StandardCharsets.UTF_8));
        combined.update(blockEntities.getBytes(StandardCharsets.UTF_8));
        combined.update(structures.getBytes(StandardCharsets.UTF_8));
        combined.update(light.getBytes(StandardCharsets.UTF_8));
        combined.update(ticks.getBytes(StandardCharsets.UTF_8));
        return new ChunkHashes(toHex(combined.digest()), blocks, biomes, heightmaps, blockEntities, structures, light, ticks);
    }

    private static String hashBlocks(ChunkAccess chunk) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream(8192);
        DataOutputStream out = new DataOutputStream(baos);
        LevelChunkSection[] sections = chunk.getSections();
        out.writeInt(sections.length);
        for (LevelChunkSection section : sections) {
            LevelChunkSectionCountsAccessor counts = (LevelChunkSectionCountsAccessor) section;
            out.writeShort(counts.lads$getNonEmptyBlockCount());
            out.writeShort(counts.lads$getTickingBlockCount());
            out.writeShort(counts.lads$getTickingFluidCount());
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        out.writeInt(Block.getId(section.getBlockState(x, y, z)));
                    }
                }
            }
        }
        out.flush();
        return sha256Hex(baos.toByteArray());
    }

    private static String hashBiomes(ChunkAccess chunk) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream(2048);
        DataOutputStream out = new DataOutputStream(baos);
        LevelChunkSection[] sections = chunk.getSections();
        out.writeInt(sections.length);
        for (LevelChunkSection section : sections) {
            for (int qy = 0; qy < 4; qy++) {
                for (int qz = 0; qz < 4; qz++) {
                    for (int qx = 0; qx < 4; qx++) {
                        String id = section.getBiome(qx, qy, qz)
                                .unwrapKey()
                                .map(k -> k.identifier().toString())
                                .orElse("unregistered");
                        out.writeUTF(id);
                    }
                }
            }
        }
        out.flush();
        return sha256Hex(baos.toByteArray());
    }

    private static String hashHeightmaps(ChunkAccess chunk) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream(2048);
        DataOutputStream out = new DataOutputStream(baos);
        for (Heightmap.Types type : sortedFinalHeightmaps()) {
            out.writeUTF(type.name());
            Heightmap hm = chunk.getOrCreateHeightmapUnprimed(type);
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    out.writeShort(hm.getFirstAvailable(x, z));
                }
            }
        }
        out.flush();
        return sha256Hex(baos.toByteArray());
    }

    private static String hashBlockEntities(ServerLevel level, ChunkAccess chunk) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream(512);
        DataOutputStream out = new DataOutputStream(baos);
        List<BlockPos> positions = new ArrayList<>();
        if (chunk instanceof LevelChunk levelChunk) {
            positions.addAll(levelChunk.getBlockEntities().keySet());
        } else {
            positions.addAll(chunk.getBlockEntitiesPos());
        }
        positions.sort(Comparator.comparingLong(BlockPos::asLong));
        out.writeInt(positions.size());
        for (BlockPos pos : positions) {
            out.writeLong(pos.asLong());
            BlockEntity be = chunk.getBlockEntity(pos);
            if (be != null) {
                CompoundTag tag = be.saveWithFullMetadata(level.registryAccess());
                writeCanonicalTag(out, tag);
            } else {
                out.writeByte(-1);
            }
        }
        out.flush();
        return sha256Hex(baos.toByteArray());
    }

    private static String hashStructures(Registry<Structure> structureRegistry, ChunkAccess chunk) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream(1024);
        DataOutputStream out = new DataOutputStream(baos);

        Map<Structure, StructureStart> starts = chunk.getAllStarts();
        List<Map.Entry<String, StructureStart>> sortedStarts = new ArrayList<>(starts.size());
        for (Map.Entry<Structure, StructureStart> e : starts.entrySet()) {
            String key = structureRegistry.getResourceKey(e.getKey())
                    .map(k -> k.identifier().toString())
                    .orElse(e.getKey().toString());
            sortedStarts.add(Map.entry(key, e.getValue()));
        }
        sortedStarts.sort(Map.Entry.comparingByKey());
        out.writeInt(sortedStarts.size());
        for (Map.Entry<String, StructureStart> e : sortedStarts) {
            out.writeUTF(e.getKey());
            StructureStart start = e.getValue();
            BoundingBox bb = start.getBoundingBox();
            writeBoundingBox(out, bb);
            List<StructurePiece> pieces = start.getPieces();
            out.writeInt(pieces.size());
            for (StructurePiece piece : pieces) {
                String pKey = BuiltInRegistries.STRUCTURE_PIECE.getResourceKey(piece.getType())
                        .map(k -> k.identifier().toString())
                        .orElse(piece.getType().toString());
                out.writeUTF(pKey);
                writeBoundingBox(out, piece.getBoundingBox());
            }
        }

        Map<Structure, LongSet> refs = chunk.getAllReferences();
        List<Map.Entry<String, LongSet>> sortedRefs = new ArrayList<>(refs.size());
        for (Map.Entry<Structure, LongSet> e : refs.entrySet()) {
            if (e.getValue() == null || e.getValue().isEmpty()) continue;
            String key = structureRegistry.getResourceKey(e.getKey())
                    .map(k -> k.identifier().toString())
                    .orElse(e.getKey().toString());
            sortedRefs.add(Map.entry(key, e.getValue()));
        }
        sortedRefs.sort(Map.Entry.comparingByKey());
        out.writeInt(sortedRefs.size());
        for (Map.Entry<String, LongSet> e : sortedRefs) {
            out.writeUTF(e.getKey());
            long[] arr = e.getValue().toLongArray();
            Arrays.sort(arr);
            out.writeInt(arr.length);
            for (long v : arr) {
                out.writeLong(v);
            }
        }

        out.flush();
        return sha256Hex(baos.toByteArray());
    }

    private static String hashLight(LevelLightEngine lightEngine, int cx, int cz) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream(8192);
        DataOutputStream out = new DataOutputStream(baos);
        int minSec = lightEngine.getMinLightSection();
        int maxSec = lightEngine.getMaxLightSection();
        LayerLightEventListener sky = lightEngine.getLayerListener(LightLayer.SKY);
        LayerLightEventListener block = lightEngine.getLayerListener(LightLayer.BLOCK);
        out.writeInt(minSec);
        out.writeInt(maxSec);
        for (int secY = minSec; secY < maxSec; secY++) {
            SectionPos sp = SectionPos.of(cx, secY, cz);
            writeDataLayer(out, sky.getDataLayerData(sp));
            writeDataLayer(out, block.getDataLayerData(sp));
        }
        out.flush();
        return sha256Hex(baos.toByteArray());
    }

    private static void writeDataLayer(DataOutputStream out, DataLayer layer) throws IOException {
        if (layer == null || layer.isEmpty()) {
            out.writeInt(0);
        } else {
            byte[] data = layer.getData();
            out.writeInt(data.length);
            out.write(data);
        }
    }

    private static String hashTicks(ServerLevel level, ChunkAccess chunk) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream(512);
        DataOutputStream out = new DataOutputStream(baos);
        ChunkAccess.PackedTicks packed = chunk.getTicksForSerialization(level.getGameTime());

        List<String> blockKeys = new ArrayList<>(packed.blocks().size());
        for (SavedTick<Block> t : packed.blocks()) {
            String typeId = BuiltInRegistries.BLOCK.getKey(t.type()).toString();
            blockKeys.add(t.pos().asLong() + "|" + typeId + "|" + t.delay() + "|" + t.priority().getValue());
        }
        blockKeys.sort(String::compareTo);
        out.writeInt(blockKeys.size());
        for (String s : blockKeys) {
            out.writeUTF(s);
        }

        List<String> fluidKeys = new ArrayList<>(packed.fluids().size());
        for (SavedTick<Fluid> t : packed.fluids()) {
            String typeId = BuiltInRegistries.FLUID.getKey(t.type()).toString();
            fluidKeys.add(t.pos().asLong() + "|" + typeId + "|" + t.delay() + "|" + t.priority().getValue());
        }
        fluidKeys.sort(String::compareTo);
        out.writeInt(fluidKeys.size());
        for (String s : fluidKeys) {
            out.writeUTF(s);
        }

        out.flush();
        return sha256Hex(baos.toByteArray());
    }

    private static void writeBoundingBox(DataOutputStream out, BoundingBox bb) throws IOException {
        out.writeInt(bb.minX());
        out.writeInt(bb.minY());
        out.writeInt(bb.minZ());
        out.writeInt(bb.maxX());
        out.writeInt(bb.maxY());
        out.writeInt(bb.maxZ());
    }

    private static void writeCanonicalTag(DataOutputStream out, Tag tag) throws IOException {
        if (tag == null) {
            out.writeByte(-1);
            return;
        }
        out.writeByte(tag.getId());
        if (tag instanceof CompoundTag c) {
            List<String> keys = new ArrayList<>(c.keySet());
            keys.sort(String::compareTo);
            out.writeInt(keys.size());
            for (String k : keys) {
                out.writeUTF(k);
                writeCanonicalTag(out, c.get(k));
            }
        } else if (tag instanceof ListTag list) {
            out.writeInt(list.size());
            for (int i = 0; i < list.size(); i++) {
                writeCanonicalTag(out, list.get(i));
            }
        } else if (tag instanceof ByteTag b) {
            out.writeByte(b.byteValue());
        } else if (tag instanceof ShortTag s) {
            out.writeShort(s.shortValue());
        } else if (tag instanceof IntTag i) {
            out.writeInt(i.intValue());
        } else if (tag instanceof LongTag l) {
            out.writeLong(l.longValue());
        } else if (tag instanceof FloatTag f) {
            out.writeInt(Float.floatToRawIntBits(f.floatValue()));
        } else if (tag instanceof DoubleTag d) {
            out.writeLong(Double.doubleToRawLongBits(d.doubleValue()));
        } else if (tag instanceof StringTag s) {
            out.writeUTF(s.value());
        } else if (tag instanceof ByteArrayTag ba) {
            byte[] arr = ba.getAsByteArray();
            out.writeInt(arr.length);
            out.write(arr);
        } else if (tag instanceof IntArrayTag ia) {
            int[] arr = ia.getAsIntArray();
            out.writeInt(arr.length);
            for (int v : arr) out.writeInt(v);
        } else if (tag instanceof LongArrayTag la) {
            long[] arr = la.getAsLongArray();
            out.writeInt(arr.length);
            for (long v : arr) out.writeLong(v);
        } else {
            out.writeUTF(tag.toString());
        }
    }

    private static void finishAndStop(Minecraft client, boolean failed) {
        state = State.DONE;
        try {
            if (outputPath.getParent() != null) {
                Files.createDirectories(outputPath.getParent());
            }
            try (BufferedWriter w = Files.newBufferedWriter(outputPath, StandardCharsets.UTF_8)) {
                w.write("# flags=" + WorldGenPerfConfig.summary()
                        + " grid=" + gridSize + "x" + gridSize
                        + " seeds=" + seeds.length
                        + " totalChunks=" + totalChunksHashed
                        + " totalGenMs=" + totalGenMs);
                w.newLine();
                for (String s : timingSummaries) {
                    w.write("# " + s);
                    w.newLine();
                }
                for (String line : recordedLines) {
                    w.write(line);
                    w.newLine();
                }
            }
            int mismatches = 0;
            if (!failed && baselinePath != null && Files.isRegularFile(baselinePath)) {
                mismatches = compareWithBaseline(baselinePath);
            }
            log().info("WG_HASH_TEST_DONE failed={} flags=[{}] chunks={} totalGenMs={} mismatches={} out={}",
                    failed, WorldGenPerfConfig.summary(), totalChunksHashed, totalGenMs, mismatches, outputPath);
        } catch (IOException e) {
            log().error("[LadsWgHashTest] Failed to write/compare output", e);
        } finally {
            client.stop();
        }
    }

    private static int compareWithBaseline(Path baseline) throws IOException {
        Map<String, String[]> baseMap = new LinkedHashMap<>();
        try (BufferedReader r = Files.newBufferedReader(baseline, StandardCharsets.UTF_8)) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] parts = line.split("\t");
                if (parts.length >= 12) {
                    String key = parts[0] + "\t" + parts[1] + "\t" + parts[2] + "\t" + parts[3];
                    baseMap.put(key, parts);
                }
            }
        }
        String[] catNames = {"combined", "blocks", "biomes", "heightmaps", "blockEntities", "structures", "light", "ticks"};
        int mismatches = 0;
        int checked = 0;
        for (String line : recordedLines) {
            String[] cand = line.split("\t");
            String key = cand[0] + "\t" + cand[1] + "\t" + cand[2] + "\t" + cand[3];
            String[] base = baseMap.get(key);
            if (base == null) {
                mismatches++;
                if (mismatches <= 10) {
                    log().error("[LadsWgHashTest] MISSING IN BASELINE: {}", key);
                }
                continue;
            }
            checked++;
            if (!cand[4].equals(base[4])) {
                mismatches++;
                if (mismatches <= 10) {
                    StringBuilder diffCats = new StringBuilder();
                    for (int c = 1; c < catNames.length; c++) {
                        if (!cand[4 + c].equals(base[4 + c])) {
                            if (diffCats.length() > 0) diffCats.append(',');
                            diffCats.append(catNames[c]);
                        }
                    }
                    log().error("[LadsWgHashTest] MISMATCH at seed={} dim={} cx={} cz={} categories=[{}] base={} cand={}",
                            cand[0], cand[1], cand[2], cand[3], diffCats, base[4], cand[4]);
                }
            }
        }
        if (checked != baseMap.size()) {
            int extra = Math.abs(baseMap.size() - checked);
            mismatches += extra;
            log().error("[LadsWgHashTest] Chunk count mismatch: baseline={}, candidate={}", baseMap.size(), checked);
        }
        log().info("[LadsWgHashTest] Baseline comparison complete: checked={} mismatches={}", checked, mismatches);
        return mismatches;
    }

    private static void deleteWorldFolderQuietly(Minecraft client, String folder) {
        if (folder == null || folder.isBlank()) return;
        try {
            Path saveDir = client.gameDirectory.toPath().resolve("saves").resolve(folder);
            if (Files.exists(saveDir)) {
                try (var walk = Files.walk(saveDir)) {
                    walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (IOException ignored) {}
                    });
                }
            }
        } catch (IOException ignored) {}
    }

    private static long[] parseSeeds(String csv) {
        String[] parts = csv.split(",");
        long[] out = new long[parts.length];
        for (int i = 0; i < parts.length; i++) {
            out[i] = Long.parseLong(parts[i].trim());
        }
        return out;
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String sha256Hex(byte[] bytes) {
        return toHex(sha256().digest(bytes));
    }

    private static String toHex(byte[] bytes) {
        char[] hex = new char[bytes.length * 2];
        final char[] digits = "0123456789abcdef".toCharArray();
        for (int i = 0; i < bytes.length; i++) {
            int v = bytes[i] & 0xFF;
            hex[i * 2] = digits[v >>> 4];
            hex[i * 2 + 1] = digits[v & 0x0F];
        }
        return new String(hex);
    }

    private record ChunkHashes(
            String combined,
            String blocks,
            String biomes,
            String heightmaps,
            String blockEntities,
            String structures,
            String light,
            String ticks) {}
}
