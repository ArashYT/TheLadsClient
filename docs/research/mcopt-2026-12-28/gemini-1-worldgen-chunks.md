# G1 — World Generation, Chunk System, Lighting & Chunk IO (Minecraft 26.4)

Scope: independent code audit of `C:\Users\Administrator\lads-qa-ab\mcsrc\26.4\` covering `net.minecraft.world.level.levelgen`, `net.minecraft.world.level.chunk`, `net.minecraft.server.level`, `net.minecraft.world.level.lighting`, `net.minecraft.world.level.biome`, `net.minecraft.world.entity.ai.village.poi`, and `net.minecraft.server.network`.

## Already Covered by Shipped Mods / Prior Work (Not Re-Proposed)

- **Lighting engine (`ThreadedLevelLightEngine`, `LevelLightEngine`, `LightEngine`, `BlockLightEngine`, `SkyLightEngine`, `LayerLightSectionStorage`)**: replaced by shipped **ScalableLux 0.3.0** (`ScalableLux-fabric-mc26.4-0.3.0-alpha.0.10-all.jar`). Client light polling budget already shipped in `ClientLevelLightPollMixin` (`00-summary.md` #10).
- **Worldgen thread pool & `ThreadingDetector` locks (`ChunkTaskDispatcher`, `ConsecutiveExecutor`, `PalettedContainer#acquire`/`release`)**: parallelized by shipped **C2ME 0.4.2-alpha** (`c2me-fabric-mc26.4-0.4.2-alpha.0.159.jar`).
- **Chunk serialization & primary chunk IO (`SerializableChunkData`, chunk `RegionFile` IO)**: targeted by **C2ME 0.4.2-alpha** (`c2me-rewrites-chunk-serializer`, `c2me-rewrites-chunkio` — exact 26.4 coverage on `isExistingChunkFull` and `PoiManager`/`EntityStorage` `RegionFile` instances is **UNVERIFIED** without decompiling the mod jar).
- **POI spatial queries (`PoiManager#getInSquare`, `#findClosest`)**: optimized by shipped **Lithium 0.27.1** (`mixin.ai.poi`).
- **Already in `TheLadsCore` (`v26_4`)**: `ChunkGeneratorFeatureCacheMixin` (B11 W2), `NoiseBasedChunkGeneratorPoolMixin` / `MaterialBufferPool26` (B11 W3a), `HeightmapFastPrimeMixin` (B11 W5).

---

## Findings

### G1-01 Lazy & cached `EnvironmentAttributeSystem` + skipped `WorldGenRegion` in `generateNoiseBiomes`
- Where: `WorldGenRegion#<init>` & `#environmentAttributes` (`net/minecraft/server/level/WorldGenRegion.java:85-104, 547-549`), `EnvironmentAttributeSystem#addStaticLayers` & `#addBiomeLayer` (`net/minecraft/world/attribute/EnvironmentAttributeSystem.java:68-97`), `ChunkStatusTasks#generateNoiseBiomes` (`net/minecraft/world/level/chunk/status/ChunkStatusTasks.java:90-97`)
- Problem: Every `WorldGenRegion` construction (`STRUCTURE_REFERENCES`, `NOISE_BIOMES`, `TERRAIN`, `FEATURES`, `SPAWN` — 5 per generated chunk) eagerly executes `EnvironmentAttributeSystem.builder().addStaticLayers(this).build()` (`WorldGenRegion.java:103`). `addBiomeLayer` (`EnvironmentAttributeSystem.java:86-91`) streams every biome in `Registries.BIOME`, flattens attribute key sets with `.distinct()`, and builds `HashMap`/`ArrayList`/`BiomeLayer`/`Reference2ObjectOpenHashMap`/`ValueSampler` objects. Yet `STRUCTURE_REFERENCES`, `NOISE_BIOMES`, `TERRAIN`, and almost all `FEATURES` never call `environmentAttributes()`. Additionally, `WorldGenRegion.<init>` (`lines 87-91`) maps the entire `StaticCache2D<GenerationChunkHolder>` (up to 17x17 = 289 chunks) into a new `StaticCache2D<ChunkAccess>`, even in `ChunkStatusTasks#generateNoiseBiomes` (`ChunkStatusTasks.java:94-96`) where `region` is only passed to `Blender.of(region)` (which immediately returns `Blender.empty()` when `!region.isOldChunkAround(...)`).
- Fix: Mixin into `WorldGenRegion` to lazily initialize `environmentAttributes` on first `environmentAttributes()` call (publishing via a `volatile` field), and cache the immutable `DimensionType` + distinct `Biome` attribute keys per `ServerLevel` so `SPAWN` never re-streams `Registries.BIOME`. In `ChunkStatusTasks#generateNoiseBiomes`, fast-path `level.getChunkSource().chunkMap.isOldChunkAround(chunk.getPos(), ...)` to pass `Blender.empty()` without constructing `WorldGenRegion` when no old chunks are nearby.
- Thread: `worker` (`ChunkStatusTasks` under C2ME, or `worldgen` executor in vanilla). Lazy volatile init is safe even if a `WorldGenRegion` is shared.
- Already covered by: Nobody (`EnvironmentAttributeSystem` is new in 26.x; Lithium `mixin.gen.chunk_region` targets older `WorldGenRegion` indexing — 26.4 `EnvironmentAttributeSystem` coverage UNVERIFIED).
- Gain: Medium-High (cuts 4-5 full biome-registry stream passes + `ValueSampler` maps per chunk and 289-element `StaticCache2D` mapping in `NOISE_BIOMES`), reasoned.
- Risk: Low. Identical outputs; `-Dlads.wg.lazyEnvAttributes=false` kill switch. No network/anti-ban effect.
- Proof: 3,072-chunk `WorldGenHashTest26` A/B measuring `totalGenMs` and JFR allocations in `WorldGenRegion.<init>`.
- Ports: `EnvironmentAttributeSystem` is 26.4/26.x; the `generateNoiseBiomes` `WorldGenRegion` bypass applies to 1.21.11 / 1.21.1 / 1.20.1 (`generateBiomes`).

### G1-02 Hoist cell-invariant corner lookups & write palette IDs directly in `CachedChunkBiomeResolver`
- Where: `CachedChunkBiomeResolver#fillSection`, `#countPossibleBiomesInSection`, `#fillUpscaledBiomes`, `#fillWithQuery`, `#getBiome` (`net/minecraft/world/level/biome/CachedChunkBiomeResolver.java:27-56, 70-203`)
- Problem: New in 26.4, `LevelChunkSection.biomes` is 16x16x16 block resolution (`Strategy#createForBiomes`, `Strategy.java:65-83`). During `BIOMES`:
  1. `CachedChunkBiomeResolver.<init>` (`lines 32-34`) allocates `Holder[6 * ySize * 6]` (3,528 refs for 24 sections) + `double[6 * ySize * 6 * 3]` (10,584 doubles = ~85 KB) per chunk and performs 3,528 virtual `getNoiseBiome` palette lookups through `StaticCache2D` + `NoiseBiomeChunk`.
  2. `countPossibleBiomesInSection` (`lines 83-95`) allocates `new ObjectArraySet(1)` per section (24/chunk) across 216 quarts.
  3. In every non-uniform 4x4x4 interpolation cell, `fillWithQuery` (`lines 140-159`) calls `getBiome` and `newBiomes.setUnchecked(x, y, z, ...)` up to 64 times. Because `fromX..toX`, `fromY..toY`, `fromZ..toZ` fall inside one quart cell, `(parentX, parentY, parentZ)` is constant for the entire cell, yet `getBiome` (`lines 162-196`) recomputes all 8 corner indices, loads 24 `double` fiddle offsets per block, and `setUnchecked` scans `LinearPalette`/`HashMapPalette` for the `Holder<Biome>` on every block.
- Fix: Mixin into `CachedChunkBiomeResolver`:
  - In `fillWithQuery`, hoist the 8 corner `Holder<Biome>`s, their 24 fiddle `double`s, and their resolved palette IDs (`int[8]`, lazily looked up via `palette.idFor`) outside the `(x, z, y)` loops; precompute `(distanceX + fx)^2` and `(distanceZ + fz)^2` across the <=4 X/Z offsets per cell; write palette IDs directly via `BitStorage.set` once bit-width is fixed (or direct `setUnchecked` fallback on resize).
  - Replace `new ObjectArraySet(1)` in `countPossibleBiomesInSection` with a reusable scratch array, and pool `noiseBiomes` / `fiddle` arrays per worker thread when `ySize` matches.
- Thread: `worker` (`ChunkGenerator#createBiomes` on `Util.backgroundExecutor().forName("createBiomes")`, `ChunkGenerator.java:168-173`).
- Already covered by: Nobody (`CachedChunkBiomeResolver` is new in 26.4; Lithium `biome_noise_cache` targets older 4x4x4 biome storage — UNVERIFIED on 26.4).
- Gain: High on the `BIOMES` step (eliminates ~85 KB/chunk fiddle array churn, 24 `ObjectArraySet`s/chunk, and up to 4,096 palette searches + redundant index math per non-uniform section), reasoned.
- Risk: Low-Medium. Must keep exact IEEE-754 `double` arithmetic `(distanceX + fx)^2 + (distanceY + fy)^2 + (distanceZ + fz)^2` and strict `>` (`minFiddledDistance > next`, `i = 0..7`) tie-breaking for bit-identical biome boundaries. No anti-ban impact.
- Proof: `WorldGenHashTest26` (0 SHA-256 diffs across 3,072 chunks) + JFR `BIOMES` step duration (`jdk.ChunkGenerate`).
- Ports: 26.4 only (`CachedChunkBiomeResolver` 16x16x16 biome upscaling is new in 26.4).

### G1-03 Avoid per-quart `Climate.TargetPoint` + `long[7]` and unpooled buffers in `MultiNoiseBiomeSource`
- Where: `MultiNoiseBiomeSource#createResolverForChunk` (`net/minecraft/world/level/biome/MultiNoiseBiomeSource.java:67-97`), `Climate#target` (`net/minecraft/world/level/biome/Climate.java:29-40`), `Climate.RTree#search` (`Climate.java:425-430`)
- Problem: During `NOISE_BIOMES` (`16 * 24 * 4 = 1,536` quarts per Overworld chunk), `MultiNoiseBiomeSource#createResolverForChunk` (`lines 91-96`) calls `Climate.target(...)`, allocating a `Climate.TargetPoint` (6 longs), and `Climate.RTree#search` (`line 426`) calls `target.toParameterArray()`, allocating a `long[7]` on every query (~3,072 heap allocations per chunk). Simultaneously, `createResolverForChunk` (`lines 79-84`) allocates 6 unpooled `DensityBuffer.createUnpooled(volume.size())` (`float[1536]` x 6 = 36 KB/chunk) even though `ChunkGenerator#doCreateNoiseBiomes` (`ChunkGenerator.java:141-142`) already acquired a `DensityBufferPool` and bound it to `SamplerContext`.
- Fix: Mixin into `Climate.RTree` and `MultiNoiseBiomeSource`:
  1. Add a `ThreadLocal<long[]>` (size 7) scratch buffer in `Climate.RTree` and a primitive `search(long temp, long hum, long cont, long ero, long depth, long weird, ...)` path used by `MultiNoiseBiomeSource#createResolverForChunk`, bypassing `TargetPoint` and `toParameterArray()`.
  2. Acquire the 6 climate `DensityBuffer`s via `SamplerContext` / `DensityBufferPool` and release them once `fillSections` completes (or add a `Climate.Sampler` volume method).
- Thread: `worker` (`Util.backgroundExecutor().forName("createNoiseBiomes")`). `ThreadLocal<long[]>` is safe across parallel C2ME workers.
- Already covered by: Lithium (`mixin.gen.fast_multi_source_biomes` / `biome_noise_cache` — UNVERIFIED whether Lithium 0.27.1 patches 26.4's new `MultiNoiseBiomeSource#createResolverForChunk`).
- Gain: Medium (eliminates ~3,072 object/array allocations + 36 KB of unpooled float buffers per chunk in `NOISE_BIOMES`), reasoned.
- Risk: Very low. Identical quantized longs and RTree search order. No anti-ban impact.
- Proof: JFR allocation profile on `createNoiseBiomes` + `WorldGenHashTest26` parity check.
- Ports: `TargetPoint`/`RTree.search` applies to 1.21.11, 1.21.1, 1.20.1; the 6 unpooled `DensityBuffer`s are 26.4-specific.

### G1-04 Eliminate per-block `MutableDouble` heap allocation in `Aquifer.NoiseBasedAquifer#computeSubstance`
- Where: `Aquifer.NoiseBasedAquifer#computeSubstance` (`net/minecraft/world/level/levelgen/Aquifer.java:221-363`, line `317`)
- Problem: `NoiseChunk` calls `aquifer.computeSubstance` for every block in `findColumnMaxYs` (`NoiseChunk.java:76-83`) and every block `0..maxY` in `prepareColumn` (`NoiseChunk.java:116-126`). Whenever `density <= 0.0`, `blockY <= skipSamplingAboveY`, not global lava, and `similarity12 > 0.0` (aquifer cell boundaries in caves/oceans), `Aquifer.java:317` allocates `new MutableDouble(0.0 / 0.0)` on the heap purely as an out-parameter across up to 3 `calculatePressure` calls.
- Fix: Mixin into `Aquifer.NoiseBasedAquifer` to store `private double barrierNoiseValue;` as a primitive field (alongside the existing mutable `private boolean shouldScheduleFluidUpdate;` field at line 129), resetting it to `Double.NaN` before the first `calculatePressure` call and passing/reading it without `MutableDouble`.
- Thread: `worker` (`buildTerrain`). Each `NoiseBasedAquifer` instance is owned by a single `NoiseChunk` on one worker thread.
- Already covered by: Nobody (vanilla 26.4 still allocates `new MutableDouble` at `Aquifer.java:317`).
- Gain: Medium (removes thousands of `MutableDouble` allocations + dereferences per cave/ocean chunk in `TERRAIN`), reasoned.
- Risk: Very low. Identical math and branching. No anti-ban impact.
- Proof: JFR allocation flamegraph on `buildTerrain` + `WorldGenHashTest26` SHA-256 check.
- Ports: 1.21.11, 1.21.1, 1.20.1 have the same `new MutableDouble` in `NoiseBasedAquifer#computeSubstance`.

### G1-05 Skip redundant `Files.deleteIfExists` syscalls & unnecessary `fsync` on eviction in `RegionFile`
- Where: `RegionFile#write`, `#writeHeader`, `#close` (`net/minecraft/world/level/chunk/storage/RegionFile.java:286-340, 355-365`, specifically lines `305, 311, 360`)
- Problem: On every chunk write under 1 MiB (`sectorsNeeded < 256`), `RegionFile#write` creates `commitOp = () -> Files.deleteIfExists(this.getExternalChunkPath(pos));` (`line 305`) and executes it (`line 312`). On Windows NTFS, `Files.deleteIfExists` triggers a synchronous filesystem metadata/delete syscall for `c.x.z.mcc` even when the chunk was never oversized (`sectorNumber == 0` or `currentSectorCount != 1`, whereas external stubs always allocate 1 sector at `lines 298-299`). Additionally, `RegionFile#close` (`line 360`) unconditionally calls `this.file.force(true)` even for regions evicted from the 256-entry `RegionFileStorage` LRU cache after read-only access.
- Fix: Mixin into `RegionFile`:
  - Skip `Files.deleteIfExists` whenever `sectorNumber == 0 || currentSectorCount != 1` (and optionally track an in-memory `BitSet externalChunks` initialized for `currentSectorCount == 1` slots on first check so even 1-sector normal chunks skip repeat syscalls).
  - Track a `boolean modified` flag set on `write`/`clear` so `close()` skips `padToFullSector()` and `file.force(true)` on read-only regions.
- Thread: `worker` (`Util.ioPool()` via `IOWorker`).
- Already covered by: Partly **C2ME** (`c2me-rewrites-chunkio` replaces chunk region IO when enabled; `PoiManager` and `EntityStorage` `RegionFile` usage and C2ME fallback mode are **UNVERIFIED**).
- Gain: Medium during rapid exploration/autosave/region cache eviction (eliminates 1 NTFS syscall per saved chunk/POI/entity section and read-only `fsync` stalls), reasoned.
- Risk: Low. Only skips `.mcc` delete when `currentSectorCount != 1` (impossible for an external stub per `RegionFile.java:298`).
- Proof: Windows file-IO trace (syscall count) + autosave/world-close timing across 1,000 chunks.
- Ports: 1.21.11, 1.21.1, 1.20.1 share the exact same `RegionFile#write` and `#close` code.

### G1-06 Remove main-thread `readChunk().join()` in `ChunkMap#isExistingChunkFull` & offload `SectionStorage#writeChunk` Codec work
- Where: `ChunkMap#isExistingChunkFull` (`net/minecraft/server/level/ChunkMap.java:779-801`), `SectionStorage#writeChunk` (`net/minecraft/world/level/chunk/storage/SectionStorage.java:236-248`), `PoiManager#updateFromSection` (`net/minecraft/world/entity/ai/village/poi/PoiManager.java:269-279`)
- Problem:
  1. When saving an uncached `PROTOCHUNK`, `ChunkMap#isExistingChunkFull` (`ChunkMap.java:786`) calls `this.readChunk(pos).join()` synchronously on the **main thread**, blocking on disk read, decompression, full NBT parse, and DataFixer `upgradeChunkTag` just to inspect `"status"`.
  2. `SectionStorage#writeChunk` (`SectionStorage.java:236-248`), invoked on the **main thread** from `PoiManager#tick`, `#flush`, and `#flushAll`, creates `RegistryOps<Tag>` and encodes every `PoiSection` with `PoiSection.Packed.CODEC.encodeStart` on the main thread before calling `simpleRegionStorage.write`.
  3. `PoiManager#updateFromSection` (`PoiManager.java:269-279`), invoked on the **main thread** via `SerializableChunkData#read`, streams `pos.blocksInside().forEach(...)` over 4,096 blocks calling `blockSection.getBlockState` and `PoiTypes.forState(state)` per block.
- Fix:
  1. Replace `this.readChunk(pos).join()` in `isExistingChunkFull` with `this.chunkScanner().scanChunk(pos, new CollectFields(new FieldSelector(StringTag.TYPE, "status"), ...))` (or cache status on scan) to skip reading/parsing blocks, biomes, and entities.
  2. In `SectionStorage#writeChunk`, snapshot `(sectionY, packer.apply(r))` on the main thread and run `Codec.encodeStart` inside `this.simpleRegionStorage.write(chunkPos, () -> buildTag(...))` so `IOWorker`'s `ioPool` thread performs Codec/NBT encoding.
  3. Replace `pos.blocksInside().forEach(...)` in `PoiManager#updateFromSection` with direct nested `y/z/x` loops and fast `PoiTypes.hasPoi(state)` check (skipping `PalettedContainer` coordinate math by iterating `BlockScanUtils` or direct indices).
- Thread: Moves `SectionStorage` Codec serialization from `main` to `worker` (`ioPool`); `PoiSection` map mutation stays on `main`.
- Already covered by: **C2ME** (`c2me-rewrites-chunkio` / `c2me-rewrites-chunk-serializer`) covers `ChunkMap` chunk load/save, though `isExistingChunkFull` fallback and `SectionStorage` (POI) are **UNVERIFIED**; **Lithium** (`mixin.ai.poi`) optimizes POI queries, while `PoiManager#updateFromSection` coverage is **UNVERIFIED**.
- Gain: Medium on autosave/POI flush ticks near villages and chunk unloads, reasoned.
- Risk: Low. `PoiSection.Packed` is an immutable record snapshot of `PoiRecord.Packed` entries, safe to encode on `ioPool`. No anti-ban impact.
- Proof: Spark server-thread profile during autosave/exploration near villages (`PoiManager.tick` / `ChunkMap.saveChunkIfNeeded` time).
- Ports: 1.21.11, 1.21.1, 1.20.1 have the same `isExistingChunkFull`, `SectionStorage#writeChunk`, and `PoiManager#updateFromSection`.

### G1-07 Analytic Y-bounds & range-set in `WorldCarver#carveEllipsoid` + zero-alloc `generateCarvingMask`
- Where: `WorldCarver#carveEllipsoid` (`net/minecraft/world/level/levelgen/carver/WorldCarver.java:26-67`), `CarvingMask` (`net/minecraft/world/level/chunk/CarvingMask.java:37-85`), `NoiseBasedChunkGenerator#generateCarvingMask` (`net/minecraft/world/level/levelgen/NoiseBasedChunkGenerator.java:189-215`), `ChunkTerrainBuilder#fillChunk` (`net/minecraft/world/level/levelgen/ChunkTerrainBuilder.java:76`)
- Problem:
  1. `WorldCarver#carveEllipsoid` (`WorldCarver.java:49-65`) iterates `for (int worldY = maxY; worldY > minY; worldY--)` for every column inside the horizontal ellipse, calling `skipChecker.shouldSkip` and `CarvingMask#carve` -> `BitSet#set(int)` one bit at a time. For `CaveWorldCarver`, `horizSq = xd*xd + zd*zd` is constant per column, so the carved `yd` span is analytically bounded by `sqrt(1.0 - horizSq)` and `floorLevel`.
  2. `NoiseBasedChunkGenerator#generateCarvingMask` (`lines 189-215`) iterates 17x17 = 289 neighbor chunks allocating `new ChunkPos(...)` and `() -> this.getBiomeGenerationSettingsForCarver(...)` lambda 289 times per chunk.
  3. `CarvingMask#getColumn` (`CarvingMask.java:60-66`) allocates 256 `CarvingMask.Column` wrapper objects per carved chunk in `ChunkTerrainBuilder#fillChunk` (`line 76`).
- Fix:
  1. Add `CarvingMask#carveRange(int x, int minYInclusive, int maxYInclusive)` using `BitSet.set(from, to + 1)`. For `CaveWorldCarver`, compute exact `[yLow, yHigh]` per column from `1.0 - (xd*xd + zd*zd)` and `floorLevel` (verifying boundary `y`s with exact `double` check) and call `carveRange` once per column.
  2. Avoid `ChunkPos`/`Supplier` allocations in `generateCarvingMask` by passing `sourceX, sourceZ` and checking `ProtoChunk`'s cached `carverBiomeSettings` before building a lambda; pass primitive `carvingBaseIndex` or reuse one `CarvingMask.Column` cursor in `ChunkTerrainBuilder`.
- Thread: `worker` (`buildTerrain`).
- Already covered by: Nobody (C2ME `c2me-opts-worldgen-vanilla` coverage on 26.4 `CarvingMask` / `WorldCarver` is UNVERIFIED).
- Gain: Medium on `TERRAIN` (`generateCarvingMask` zone CPU + per-chunk `ChunkPos`/lambda/`Column` GC), reasoned.
- Risk: Low, provided boundary `worldY`s are checked with identical `double` arithmetic (`xd*xd + yd*yd + zd*zd >= 1.0`) so `CarvingMask` bits stay 100% identical.
- Proof: `WorldGenHashTest26` (0 SHA-256 diffs across 3,072 chunks) + JFR `generateCarvingMask` zone duration.
- Ports: 1.21.11, 1.21.1, 1.20.1 share `CaveWorldCarver`/`WorldCarver#carveEllipsoid` and `CarvingMask`.

### G1-08 Remove `Boolean` boxing in `MaterialRuleContext.LazyXZCondition`/`LazyYCondition` & `BlockColumn` alloc in `ChunkTerrainBuilder`
- Where: `MaterialRuleContext.LazyXZCondition` & `LazyYCondition` (`net/minecraft/world/level/levelgen/material/MaterialRuleContext.java:271-327`), `ChunkTerrainBuilder#fillChunk` & `#createBlockColumn` (`net/minecraft/world/level/levelgen/ChunkTerrainBuilder.java:78-82, 100-129`)
- Problem: Every surface-rule condition extending `LazyXZCondition` or `LazyYCondition` (`StoneDepthCondition`, `BiomeCondition`, etc.) stores `private @Nullable Boolean result;` (`MaterialRuleContext.java:274, 303`) and boxes/unboxes `boolean <-> Boolean` on every `compute()` and `test()` across ~16,000+ solid surface-range blocks per chunk. In addition, `ChunkTerrainBuilder#fillChunk` (`line 79`) allocates a fresh anonymous `BlockColumn` + `BlockPos.MutableBlockPos` for every Frozen Ocean column (`256`/chunk).
- Fix: Mixin into `MaterialRuleContext.LazyXZCondition` and `LazyYCondition` to replace `@Nullable Boolean result` with primitive `private boolean result;` (validity is already tracked by `this.lastUpdate == this.context.lastUpdateXZ` / `lastUpdateY`). Hoist a reusable `BlockColumn` cursor on `ChunkTerrainBuilder`.
- Thread: `worker` (`buildTerrain`). Per-chunk instance, no sharing.
- Already covered by: Nobody (`MaterialRuleContext` is new in 26.4; `TheLadsCore`'s `MaterialBufferPool26` covers `DensityBuffer.createUnpooled`, not `Boolean` boxing).
- Gain: Small-Medium (eliminates per-block `Boolean` boxing/unboxing in `fillChunk`), reasoned.
- Risk: Very low. Identical boolean logic; no anti-ban impact.
- Proof: `WorldGenHashTest26` parity + JFR `fillChunk` duration.
- Ports: `LazyCondition` `Boolean` boxing also exists in `SurfaceRules` in 1.21.11, 1.21.1, 1.20.1.

### G1-09 Eliminate `Long` boxing in `StructureManager#fillStartsForStructure` & scratch allocs in `OreFeature#doPlace`
- Where: `StructureManager#fillStartsForStructure` (`net/minecraft/world/level/StructureManager.java:72-83`, line `76`), `OreFeature#doPlace` (`net/minecraft/world/level/levelgen/feature/OreFeature.java:78-80, 129-132, 204-211`)
- Problem:
  1. `StructureManager#fillStartsForStructure` (`line 76`) iterates a fastutil `LongIterator` via `long key = (Long)var4.next();`, boxing every chunk key into `java.lang.Long` during `Beardifier`, structure feature placement, and mob spawning (`getMobsAt`).
  2. `OreFeature#doPlace` (rewritten in 26.4) allocates `new double[this.size * 4]` (`line 80`), two `new int[sizeXZ * sizeXZ]` arrays (`lines 129-130`), and a `SectionPos.of(...)` object (`line 210`) whenever `sectionY` changes across dozens of ore veins per chunk.
- Fix: Mixin/redirect `StructureManager#fillStartsForStructure` to call `var4.nextLong()`. In `OreFeature#doPlace`, use `ThreadLocal` scratch `double[]`/`int[]` buffers when `size <= 64 && sizeXZ <= 16` and track `lastSectionX/Y/Z` as primitive `int`s instead of allocating `SectionPos`.
- Thread: `worker` (`FEATURES` / `TERRAIN`) and `main` (mob spawning `getMobsAt`). `ThreadLocal` buffers are thread-safe.
- Already covered by: Nobody (`OreFeature#doPlace` `columnMinY`/`columnMaxY` is new in 26.4; `StructureManager` `next()` boxing is present in vanilla 26.4).
- Gain: Small-Medium (removes hundreds of `int[]`/`double[]`/`SectionPos`/`Long` allocations per chunk), reasoned.
- Risk: Very low. Exact same RNG and block placement order.
- Proof: JFR allocation profile on `FEATURES` + `WorldGenHashTest26` parity check.
- Ports: `OreFeature` column arrays are 26.4-only; `StructureManager` should be checked in 1.21.11/1.21.1.

### G1-10 Remove `Long` boxing & stream churn in `PlayerChunkSender` and `ClientboundLevelChunkPacketData`
- Where: `PlayerChunkSender#collectChunksToSend` (`net/minecraft/server/network/PlayerChunkSender.java:86-112`), `ClientboundLevelChunkPacketData#<init>` (`net/minecraft/network/protocol/game/ClientboundLevelChunkPacketData.java:45-57`)
- Problem:
  1. `PlayerChunkSender#collectChunksToSend` (`lines 89-105`) runs on the **main thread** each tick and boxes every pending chunk key (`LongOpenHashSet`) into `Stream<Long>` (`Comparators.least(...)` + `mapToLong(Long::longValue)`), or sorts `Stream<LevelChunk>` into a `List` on every batch.
  2. `ClientboundLevelChunkPacketData.<init>` (`lines 46-50`) streams `levelChunk.getHeightmaps().stream().filter(...).collect(Collectors.toMap(...))`, allocating a `HashMap` instead of an `EnumMap` for the 3 client heightmaps on every chunk sent.
- Fix:
  1. Replace `PlayerChunkSender#collectChunksToSend` streams with primitive `long[]` / `LongArrayList` partial selection by `playerPos.distanceSquared(ChunkPos.getX(k), ChunkPos.getZ(k))` — zero `Long` boxing.
  2. Replace `ClientboundLevelChunkPacketData` heightmap stream + `Collectors.toMap` with a direct loop populating `EnumMap<>(Heightmap.Types.class)` for `sendToClient()` heightmaps.
- Thread: `main` (server tick). Note: building `ClientboundLevelChunkPacketData` (section serialization) could also be snapshot-offloaded to a worker if chunk sections/light are immutable at send time.
- Already covered by: Nobody (C2ME `smoothChunkSendingRate` regulates send rate, not `PlayerChunkSender` `Long` boxing or `ClientboundLevelChunkPacketData` `EnumMap` — UNVERIFIED for C2ME 0.4.2-alpha).
- Gain: Small-Medium (lower main-thread GC pressure when flying/teleporting in singleplayer/LAN host), reasoned.
- Risk: Very low. **Anti-ban**: server-to-client chunk packet creation only; never touches client-to-server packets.
- Proof: Integrated-server teleport/flight MSPT + JFR allocation count on `PlayerChunkSender` / `ClientboundLevelChunkPacketData`.
- Ports: 1.21.11, 1.21.1, 1.20.1 share both methods.

### G1-11 Eliminate throwaway `PalettedContainer`s in `NoiseBiomeChunk` & O(4096) re-encoding in single-value `PalettedContainer#pack`
- Where: `NoiseBiomeChunk#<init>` & `#fillSections` (`net/minecraft/world/level/biome/NoiseBiomeChunk.java:22-51`), `PalettedContainer#pack` (`net/minecraft/world/level/chunk/PalettedContainer.java:268-294`)
- Problem:
  1. `ProtoChunk#fillNoiseBiomesFromNoise` (`ProtoChunk.java:337-339`) calls `new NoiseBiomeChunk(...)`, which calls `makeEmptySections` (`NoiseBiomeChunk.java:26-30`) to fill 24 slots with `containerFactory.createForNoiseBiomes()` — and `fillSections` (`lines 45-50`) immediately overwrites all 24 slots with newly built `PalettedContainer`s, discarding all 24 initial containers (`ZeroBitStorage` + `SingleValuePalette`).
  2. `PalettedContainer#pack` (`PalettedContainer.java:268-294`) unconditionally allocates a `new HashMapPalette<>(...)`, calls `reencodeContents` (allocating `new int[entryCount]`, unpacking 4,096 ints, and looping 4,096 times) even when `currentPalette.getSize() == 1` (single-value air/stone/single-biome sections), only to discard `values` because `bitsOnDisc == 0`.
- Fix:
  1. Add a `NoiseBiomeChunk` constructor or lazy `makeEmptySections` path for `fillNoiseBiomesFromNoise` that skips allocating 24 dummy `PalettedContainer`s before `fillSections`.
  2. In `PalettedContainer#pack`, fast-path `if (currentPalette.getSize() == 1)` to return `new PalettedContainerRO.PackedData<>(List.of(currentPalette.valueFor(0)), Optional.empty(), 0)`.
- Thread: `worker` (`NOISE_BIOMES` and chunk serialization).
- Already covered by: `NoiseBiomeChunk` is 26.4-only (nobody covers it); C2ME `c2me-rewrites-chunk-serializer` may bypass `PalettedContainer#pack` for chunk saves (UNVERIFIED for 26.4 alpha).
- Gain: Small-Medium (24 fewer `PalettedContainer` allocations per chunk in `NOISE_BIOMES`; O(4096) -> O(1) for >60% of sections on vanilla `PalettedContainer#pack`), reasoned.
- Risk: Very low. Exact packed output.
- Proof: JFR allocation count on `NoiseBiomeChunk` + NBT round-trip test for single-value `PalettedContainer#pack`.
- Ports: `PalettedContainer#pack` fast-path applies to 1.21.11, 1.21.1, 1.20.1; `NoiseBiomeChunk` is 26.4-only.

### G1-12 Lazy `Climate.Sampler` & no-stream filter in `ChunkGenerator#createStructures` + `ChunkTaskDispatcher` single-task fast-path
- Where: `ChunkGenerator#createStructures` & `#createStructuresForSets` (`net/minecraft/world/level/chunk/ChunkGenerator.java:515-566`), `ChunkTaskDispatcher#scheduleForExecution` (`net/minecraft/server/level/ChunkTaskDispatcher.java:90-95`)
- Problem:
  1. `ChunkGenerator#createStructures` (`lines 524-535`) allocates a `Stream` + `.toList()` on every chunk's `STRUCTURE_STARTS`, and `createStructuresForSets` (`line 553`) unconditionally constructs `SamplerContext.builder().enableCaches().build()` + `Climate.Sampler` even if none of the candidate placements/structures sample climate.
  2. `ChunkTaskDispatcher#scheduleForExecution` (`lines 90-95`) allocates a `Stream`, `CompletableFuture[]`, and `CompletableFuture.allOf` even when `tasksForChunk.tasks().size() == 1`.
- Fix:
  1. Replace the `Stream` in `ChunkGenerator#createStructures` with a direct loop allocating a list only when a placement matches `isStructureChunk(...)`, and lazily create `SamplerContext` / `Climate.Sampler` on first access inside `createStructuresForSets`.
  2. Fast-path `tasks.size() == 1` in `ChunkTaskDispatcher#scheduleForExecution` without `Stream`/`CompletableFuture.allOf`.
- Thread: `worker` (`createStructures` on `Util.backgroundExecutor()`) / `dispatcher` (`ChunkTaskDispatcher`).
- Already covered by: **C2ME** replaces `ChunkTaskDispatcher` in `c2me-rewrites-chunk-system` (only helps when C2ME is disabled); `ChunkGenerator#createStructures` stream/sampler is **UNVERIFIED** in C2ME.
- Gain: Small (reduces per-chunk allocations in `STRUCTURE_STARTS`), reasoned.
- Risk: Very low.
- Proof: JFR allocation profile on `STRUCTURE_STARTS` + `WorldGenHashTest26` parity.
- Ports: 1.21.11, 1.21.1, 1.20.1.

---

## Ranked Top-10 Table

| Rank | ID | Gain | Risk | Effort |
|---:|---|---|---|---|
| 1 | **G1-02** (`CachedChunkBiomeResolver` hoisting + direct palette writes) | High (`BIOMES` step) | Low-Med | M |
| 2 | **G1-01** (`WorldGenRegion` lazy `EnvironmentAttributeSystem` + `NOISE_BIOMES` bypass) | Med-High | Low | S |
| 3 | **G1-03** (`MultiNoiseBiomeSource` / `Climate.RTree` zero-alloc target + pooled climate buffers) | Medium | Low | S |
| 4 | **G1-04** (`Aquifer.NoiseBasedAquifer` primitive `barrierNoiseValue`) | Medium | Low | S |
| 5 | **G1-05** (`RegionFile` skip spurious `.mcc` delete & read-only `fsync`) | Medium | Low | S |
| 6 | **G1-06** (`ChunkMap#isExistingChunkFull` header scan + `SectionStorage` off-thread Codec) | Medium | Low | M |
| 7 | **G1-07** (`WorldCarver#carveEllipsoid` analytic Y-bounds + `CarvingMask#carveRange`) | Medium | Low-Med | M |
| 8 | **G1-11** (`NoiseBiomeChunk` dummy container skip + `PalettedContainer#pack` single-value fast-path) | Small-Med | Low | S |
| 9 | **G1-08** (`MaterialRuleContext` primitive `LazyCondition` result + `ChunkTerrainBuilder` cursor) | Small-Med | Low | S |
| 10 | **G1-09** (`StructureManager` `nextLong()` + `OreFeature` scratch buffers) | Small-Med | Low | S |

*(Also notable: **G1-10** `PlayerChunkSender`/`ClientboundLevelChunkPacketData` zero-boxing for multiplayer/host chunk sending, Small-Med gain, Low risk, S effort.)*

---

## Safe to Make Async (Currently Main-Thread in Vanilla 26.4)

1. **`SectionStorage#writeChunk` Codec/NBT encoding (`PoiManager` saves)** (`SectionStorage.java:236-248`): snapshot `(sectionY, PoiSection.Packed)` on main thread, run `PoiSection.Packed.CODEC.encodeStart` inside `IOWorker#store` supplier on `Util.ioPool()`.
2. **`SerializableChunkData` structure unpacking (`unpackStructureStart`, `unpackStructureReferences`)** (`SerializableChunkData.java:328-329, 572-622`): move from `SerializableChunkData#read` (`ChunkMap.java:565`, main thread) into `SerializableChunkData#parse` (`ChunkMap.java:547`, `Util.backgroundExecutor().forName("parseChunk")`), after verifying `StructureTemplateManager` lookup concurrency.
3. **`ChunkMap#isExistingChunkFull` disk status check** (`ChunkMap.java:779-801`): replace synchronous `readChunk(pos).join()` with `CollectFields("status")` scanner (or background pre-populate `chunkTypeCache` when loading/scanning regions).
4. **`ChunkStatusTasks#generateStructureReferences`** (`ChunkStatusTasks.java:81-88`): reads immutable neighbor `STRUCTURE_STARTS` and mutates only `centerChunk`; safe on `Util.backgroundExecutor()` (already parallelized when C2ME is active).
5. **`ClientboundLevelChunkPacketData` section buffer packing** (`ClientboundLevelChunkPacketData.java:50-51`, `PlayerChunkSender.java:77`): can be built on a background worker from a read-locked/snapshotted chunk before `connection.send(...)`, provided `ClientboundLevelChunkWithLightPacket` light snapshot stays consistent with `ScalableLux`.
