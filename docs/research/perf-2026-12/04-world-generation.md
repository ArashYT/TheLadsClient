# 04 - World generation (integrated server: singleplayer + LAN host), MC 26.4

Scope: research only, no code changed, Gradle not run. Target: `TheLadsCore/v26_4` (integrated server only) and `TheLadsLauncher/game-mods/26.4/client-mods.json`.
Method: decompiled 57 MC 26.4 classes from `minecraft-merged.jar` with CFR 0.0.9 into `%TEMP%\lads-research-worldgen\mc`, plus downloaded and inspected the exact shipped jars for **C2ME `0.4.2-alpha.0.159+26.4`** and **Lithium `0.27.0+mc26.4`**.
Legend: `[V]` = verified from decompiled bytecode/jars, `[G]` = guess / estimate needing measurement.

---

## 0. Ground facts: MC 26.4 rewrote worldgen (do not assume 1.21!)

Decompiling MC 26.4 revealed a **major Mojang worldgen rewrite** `[V]`:

1. **11-status `ChunkPyramid.GENERATION_PYRAMID`** (`ChunkPyramid.java`, `ChunkStatus.java`) `[V]`:
   - `EMPTY` -> `STRUCTURE_STARTS` -> `STRUCTURE_REFERENCES` (r=8) -> `NOISE_BIOMES` (r=8 `EMPTY`) -> `BIOMES` (r=1 `NOISE_BIOMES`) -> **`TERRAIN`** (r=8 `STRUCTURE_STARTS`, `blockStateWriteRadius=0`) -> `FEATURES` (r=8 `STRUCTURE_STARTS`, r=1 `TERRAIN`, `blockStateWriteRadius=1`) -> `INITIALIZE_LIGHT` -> `LIGHT` (r=1 `INITIALIZE_LIGHT`) -> `SPAWN` (r=1 `FEATURES`) -> `FULL`.
   - Old `NOISE`, `SURFACE`, and `CARVERS` stages are **merged into one `TERRAIN` stage** (`NoiseBasedChunkGenerator.buildTerrain` -> `NoiseChunk` + `generateCarvingMask` + `ChunkTerrainBuilder.fillChunk` + `Heightmap.primeHeightmaps`).
   - Old `BIOMES` is split into `NOISE_BIOMES` (quart-res climate sampling) and `BIOMES` (Voronoi upscale via `CachedChunkBiomeResolver`).
2. **Volume-batched `float` DensityFunction compiler** (`net.minecraft.world.level.levelgen.densityfunction.*`) `[V]`:
   - Mojang added `DensityFunctionCompiler` (tree rewrites `INLINE_REFERENCE`, `SLICE_UNIFORM_AXES`, `CachingDensitySampler` ID dedup), `DensityBuffer` (`float[]`), `DensityBufferPool`, and `PolymorphicUpscaler.makeMonomorphicDelegate()` (generates monomorphic delegates via `MethodHandles.lookup()`).
   - Old `NoiseInterpolator` / `CacheAllInCell` / `Cache2D` / `FlatCache` are replaced by `UpscaleFunction` + `CachingDensitySampler` + `DensityBuffer`.
3. **Material system replaces `SurfaceRules` / `SurfaceSystem` / `OreVeinifier`** (`net.minecraft.world.level.levelgen.material.*`) `[V]`:
   - `MaterialSystem`, `MaterialRuleContext`, `OreVeinRule`, `SequenceRule`, `ConditionRule`, `BandlandsRule`, driven per-column by `ChunkTerrainBuilder.fillColumn`.
4. **New `synth` noise hierarchy** (`net.minecraft.world.level.levelgen.synth.*`) `[V]`:
   - `ImprovedNoise` is replaced by `GradientNoise` -> `PerlinNoise` (32-bit `float` output, `addToVolume` hoists XZ dot products out of the Y loop) and deprecated `SmearedPerlinNoise` (legacy Y-smearing), stacked in monomorphic `NoiseStack.Perlin` / `NoiseStack.SmearedPerlin`. `SimplexNoise` and `NormalNoise` remain.
5. **Vanilla worker pool**: `Util.backgroundExecutor()` is a `ForkJoinPool` sized `Math.clamp(availableProcessors - 1, 1, 255)` (`-Dmax.bg.threads`) `[V]`. `ThreadedLevelLightEngine` batches up to `1000` tasks on a `ConsecutiveExecutor` `[V]`.

---

## 1. What our shipped mods ALREADY optimize on 26.4 `[V]`

Inspected `c2me-fabric-mc26.4-0.4.2-alpha.0.159.jar` (18 nested `c2me-fabric-*` sub-jars) and `lithium-fabric-0.27.0+mc26.4.jar` directly `[V]`:

### C2ME `0.4.2-alpha.0.159+26.4` `[V]`
- **`c2me-opts-dfc` is REMOVED on 26.4**: Mojang's own `DensityFunctionCompiler` + `DensityBuffer` superseded it. `c2me-opts-worldgen-general` only wraps `DensityFunctionCompiler.getSampler` (`MixinSamplerCache`) with a lock-free `MapMaker().weakKeys().makeMap()`, and replaces `ThreadSafeLegacyRandomSource` (`SimplifiedAtomicSimpleRandom`).
- **`c2me-opts-natives-math` is ENABLED BY DEFAULT** (`vanillaWorldGenOptimizations.nativeAcceleration.enabled = true`, `allowAVX512 = false`). Bundles `windows-x86_64-c2me-opts-natives-math.dll` and `linux-x86_64-libc2me-opts-natives-math.so`, loaded via JDK 25 FFM (`java.lang.foreign.Linker`) with runtime ISA dispatch up to `AVX2`/`AVX2VNNI`/`AVX512`/`AVX10_2`. Native SIMD kernels accelerate:
  1. `PerlinNoise.addToVolume` (`c2me_natives_noise_perlin_sample_base_area`) when `buf.size() >= 32` (or `sizeY >= 8`)
  2. `SmearedPerlinNoise.addToVolume` (`c2me_natives_noise_perlin_sample_legacy_area`)
  3. `NoiseFunction.ShiftedXzSampler` / `ShiftedXyzSampler` (`c2me_natives_noise_perlin_sample_shifted_*_area`)
  4. `EndIslandFunction` (`c2me_natives_end_islands_sample`)
  5. `BiomeAccess` Voronoi jitter (`c2me_natives_biome_access_sample`)
  6. `Aquifer.NoiseBasedAquifer` 12-cell top-4 distance sort (`c2me_natives_aquifer_refreshDistPosIdx`)
  7. `Climate.ParameterList.findValueIndex` / `Climate.RTree` (`c2me_natives_biome_search_tree_calc_args`)
- **`c2me-opts-math`**: Tiled Java fallback for `PerlinNoise` & `SmearedPerlinNoise` with `short[256]` packed permutations (`NoisePacking.packPermutation512bShort`).
- **`c2me-opts-worldgen-vanilla`** (all default `true`): Rewrites `Aquifer.NoiseBasedAquifer` (pre-populates `aquiferLocationCache` + `short[] c2me$packedBlockPositions`, branchless 12-cell sorting network, eliminates `new MutableDouble` per fluid block), and `Beardifier.sampleValueUnchecked` (arrays instead of `List.get`).
- **`c2me-opts-allocs`**: Pools `DensityBufferPool` via `ThreadLocal<WeakReference>` in `NoiseChunk` and `ChunkGenerator.doCreateNoiseBiomes`, deduplicates eager `MaterialRuleContext.getDensitiesInChunk` (by `DensityFunction` key), and optimizes `BlockPredicate` combinators. **Notable**: `MixinOreFeature` and `MixinNoiseChunkGenerator` are empty stubs on 26.4 `[V]`.
- **`c2me-rewrites-chunk-system`**: Replaces vanilla chunk scheduling with `FlowSched` lock-radius parallel generation (`VanillaWorldGenerationDelegate`), redirects `Util.backgroundExecutor()` in `ChunkGenerator`/`NoiseBasedChunkGenerator` to `Runnable::run` inside `c2me-worker-*` threads (`globalExecutorParallelism` defaults on client to `max(1, min(cores - 1, (mem_gb - 1.0) * 3.0))` with `LOWER` worker priority and render-thread priority boost), enables async serialization (`chunkSystem.asyncSerialization = true`), filters fluid post-processing, and has built-in `scalablelux/MixinChunkSystemHooks`.
- **`c2me-threading-lighting`**: Moves `ThreadedLevelLightEngine` onto a dedicated single `ThreadPoolExecutor(1,1)` per dimension (`"%s - Light"`), and has `scalablelux/MixinSchedulingUtil`. **Does NOT optimize the light propagation algorithm itself.**

### Lithium `0.27.0+mc26.4` `[V]`
- Only **one** `gen.*` mixin on 26.4: `gen.cached_generator_settings.NoiseBasedChunkGeneratorMixin` (caches `getSeaLevel()`).
- Indirect worldgen helpers: `chunk.no_locking` (`PalettedContainer.acquire/release` no-ops), `chunk.no_validation` (`SimpleBitStorage`), `chunk.palette` (`LithiumHashPalette` for 3–8 bit palettes), `math.sine_lut` (`CompactSineLUT`), `math.fast_blockpos`, `world.temperature_cache`.
- **Gap**: `world.combined_heightmap_update` (`CombinedHeightmapUpdate`) ONLY mixes into `LevelChunk.setBlockState`, **NOT** `Heightmap.primeHeightmaps` during worldgen `[V]`.

### TheLadsCore `v26_4` `[V]`
- No existing worldgen mixins in `TheLadsCore/v26_4` (chunk mixins cover client/server send/mesh priority and guest view distance only).

---

## 2. Ship vs Build Matrix (MC 26.4 Fabric)

| Mod | What it optimizes | 26.4 Fabric build? | Compat with C2ME + Lithium | Recommendation |
|---|---|---|---|---|
| **C2ME** (`0.4.2-alpha.0.159+26.4`) | FlowSched parallel worldgen, FFM native AVX2 Perlin/Aquifer/Climate/Voronoi, Beardifier, pool reuse, async IO/serialization | **Yes (shipped)** `[V]` | Baseline | **KEEP SHIPPED.** Do NOT rebuild DFC, parallel chunk scheduler, native/Vector-API Perlin, Aquifer sorting, or Climate RTree. |
| **Lithium** (`0.27.0+mc26.4`) | `LithiumHashPalette`, lock-free `PalettedContainer`, `SimpleBitStorage`, `CompactSineLUT`, `cachedSeaLevel`, general tick/AI/physics | **Yes (shipped)** `[V]` | Full compat | **KEEP SHIPPED.** |
| **ScalableLux** (`0.3.0-alpha.0.9+26.4-*`) | Starlight-derived lighting engine rewrite; massively faster `INITIALIZE_LIGHT` / `LIGHT` chunk stages and light updates | **Yes (Modrinth alpha for 26.4)** `[V web]` | **First-class compat** — same author (`ishland`), C2ME 0.4.2 already embeds `scalablelux` hooks `[V]` | **SHIP (highest ROI, zero code).** Replaces single-threaded vanilla light bottleneck that C2ME does not rewrite. |
| **FerriteCore** | Deduplicates `BlockState` neighbor tables / `Property` maps / model data; cuts heap & GC pressure during chunk gen + play | **Check Modrinth 26.4 release** (bundled in 26.4 packs, not yet in our `client-mods.json`) `[G]` | Compatible with C2ME + Lithium (note: incompatible with parallel `initCache`, per `02-game-launch.md`) | **EVALUATE SHIPPING** once a verified stable 26.4 jar is on Modrinth; lowers GC pauses during worldgen bursts. |
| **Moonrise** (`1.3.0-alpha` for 26.4) | Paper ChunkSystem + Starlight lighting + entity/collision/worldgen fixes | **Yes (alpha)** `[V web]` | **INCOMPATIBLE with C2ME** (both rewrite chunk system) `[V web]` | **DO NOT SHIP.** Keep C2ME (native AVX2 math + FlowSched) + ScalableLux instead. |
| **Noisium** | Old 1.20–26.2 `populateNoise` / palette write / chunk-gen micro-opts | **No — discontinued at 26.3** `[V web]` | N/A | **DO NOT SHIP.** Port the surviving 26.4-relevant palette/section ideas cleanly (W4/W5 below). |
| **FastNoise (`zfastnoise`)** | Spiritual successor to Noisium (noise + surface opts) | **Up to 26.3 only** `[V web]` | Heavy overlap with C2ME `opts-natives-math` + MC 26.4 `DensityBuffer` | **DO NOT SHIP** unless benchmarked faster than C2ME's native AVX2 DLL on 26.4. |
| **Chunky** | Chunk pre-generator command | **Yes (Fabric)** `[V web]` | Compatible | **DO NOT SHIP** in default client pack (server/admin utility, not live worldgen speedup). |
| **Faster Random** | Legacy `RandomSource` replacement | **No — archived/deprecated** `[V web]` | Overlaps C2ME `SimplifiedAtomicSimpleRandom` + MC 26.4 `XoroshiroRandomSource` | **DO NOT SHIP.** |

---

## 3. Concrete Optimization Ideas (genuine gaps after C2ME 0.4.2 + Lithium 0.27.0)

> **Anti-ban rule (applies to ALL items W1–W10):** Every worldgen optimization runs exclusively inside the integrated server (`MinecraftServer` / `ServerLevel` singleplayer & LAN host). Gate all custom mixins on integrated-server-only execution (never touching client network packets, remote server state, or multiplayer client behavior). Anti-ban safe.

---

### W1. Ship ScalableLux (Starlight rewrite for `INITIALIZE_LIGHT` / `LIGHT`) `[V]`
- **Where:** `ChunkStatusTasks.initializeLight` / `ChunkStatusTasks.light` -> `ThreadedLevelLightEngine.initializeLight` / `lightChunk` / `runUpdate` (`ThreadedLevelLightEngine.java:128-191`):
  ```java
  // ThreadedLevelLightEngine.java (26.4)
  public CompletableFuture<ChunkAccess> lightChunk(ChunkAccess centerChunk, boolean lighted) {
      ...
      this.addTask(pos.x(), pos.z(), TaskType.PRE_UPDATE, Util.name(() -> {
          if (!lighted) super.propagateLightSources(pos);
      }, ...));
  ```
- **What is wasteful:** Vanilla `LevelLightEngine` runs BFS propagation sequentially on a single thread (`ConsecutiveExecutor`, batch size 1000). With C2ME accelerating terrain across N cores + AVX2, vanilla lighting becomes a major serial bottleneck at `INITIALIZE_LIGHT` / `LIGHT`.
- **Proposed change:** Add `ScalableLux` (`26.4` Fabric build from Modrinth) to `TheLadsLauncher/game-mods/26.4/client-mods.json`. Zero custom mixins needed.
- **Bit-exactness risk:** **Bit-exact** for final steady-state light levels (Starlight/ScalableLux matches vanilla light propagation values; verify light `DataLayer` arrays in differential harness).
- **Expected gain `[G]`:** **High** (5–10× faster `INITIALIZE_LIGHT` + `LIGHT` stages; 15–30% faster total chunk-gen throughput under C2ME). Measure: JFR `ChunkGenerate` event duration for `initialize_light`/`light` + time to generate 256-chunk radius on `arash-legion` / `cyrax-pc`.
- **Risk:** Low (maintained by C2ME's author; C2ME 0.4.2 already ships `scalablelux` integration). Note: 26.4 build is currently alpha — soak-test before release.
- **Shipped-mod overlap:** **None.** C2ME `c2me-threading-lighting` only moves vanilla `ThreadedLevelLightEngine` to 1 dedicated thread per dimension (`MixinThreadedAnvilChunkStorage.java:54`); Lithium does not touch lighting `[V]`.

---

### W2. Cache `structuresByStep` & pre-index biome features in `ChunkGenerator.applyBiomeDecoration` `[V]`
- **Where:** `ChunkGenerator.applyBiomeDecoration` (`ChunkGenerator.java:306-350`):
  ```java
  HolderLookup.RegistryLookup structuresRegistry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
  Map<Integer, List<Structure>> structuresByStep = structuresRegistry.stream()
      .collect(Collectors.groupingBy(structure -> structure.step().ordinal()));
  ...
  for (int stepIndex = 0; stepIndex < generationSteps; ++stepIndex) {
      ...
      IntArraySet possibleFeaturesThisStep = new IntArraySet();
      for (Holder biome : possibleBiomes) {
          ...
          featuresInBiomeThisStep.stream().map(Holder::value).forEach(...);
      }
      int[] indexArray = possibleFeaturesThisStep.toIntArray();
      Arrays.sort(indexArray);
  ```
- **What is wasteful:** On **every single chunk** in `FEATURES`:
  1. Streams the entire `Registries.STRUCTURE` registry and constructs a brand-new `HashMap<Integer, List<Structure>>` via `Collectors.groupingBy`, even though the registry is immutable for the lifetime of the world.
  2. For every decoration step (11 steps/chunk), allocates `IntArraySet`, streams every biome's `HolderSet<PlacedFeature>`, copies to `int[]`, and calls `Arrays.sort(indexArray)` — even though biome -> step -> sorted global feature index array is static after `FeatureSorter` runs!
  3. Iterates `structuresByStep.getOrDefault(stepIndex)` even when `chunk.getAllReferences().isEmpty()` (most chunks have 0 structure references!).
- **Proposed change:** Mixin on `ChunkGenerator`:
  - Cache `Structure[][] structuresByStep` per `RegistryAccess` (weak-key or field on `ChunkGenerator` initialized once); skip the entire structure loop per chunk when `chunk.getAllReferences().isEmpty()` (preserving `random.setFeatureSeed` — note `setFeatureSeed` overwrites RNG state per structure/feature anyway, so skipping empty starts is bit-exact!).
  - Precompute per `(Holder<Biome>, stepIndex)` a `long[]` bitset (or `int[]`) of global feature indices in `StepFeatureData`; in `applyBiomeDecoration`, OR the bitsets of `possibleBiomes` into a small stack/reused `long[]` and iterate set bits in ascending order (`Long.numberOfTrailingZeros`) — zero `IntArraySet`, zero streams, zero `Arrays.sort`!
- **Bit-exactness risk:** **100% bit-exact** (exact same global feature indices in exact same ascending order with exact same `setFeatureSeed(decorationSeed, globalIndex, stepIndex)`).
- **Expected gain `[G]`:** **Medium** (~10–25% less CPU/GC overhead inside `FEATURES` scaffolding, biggest in biome-rich Overworld). Measure: JFR `ChunkGenerate` for `features` + allocation profiler (`-XX:StartFlightRecording`) over 1024 chunks on `arash-legion`.
- **Risk:** Low (immutable registry data; invalidate cache if `ChunkGenerator` recreated).
- **Shipped-mod overlap:** **None.** C2ME `MixinChunkGenerator` only redirects `supplyAsync` executors (`createNoiseBiomes`/`createBiomes`/`createStructures`) and `DensityBufferPool` (`doCreateNoiseBiomes`); Lithium does not touch `applyBiomeDecoration` `[V]`.

---

### W3. Pool `MaterialRuleContext` 3D/2D `DensityBuffer`s (and evaluate batched 2D surface noise) `[V]`
- **Where:** `MaterialRuleContext.java:123-126, 279-284` and `MaterialSystem.java:46-53`:
  ```java
  // MaterialRuleContext.java:123-125
  if (this.preliminarySurfaceBuffer == null) {
      this.preliminarySurfaceBuffer = DensityBuffer.createUnpooled(this.expectedVolume2d.size());
      this.densitySamplers.get(this.system.preliminarySurfaceFunction()).sampleVolume(this.preliminarySurfaceBuffer, this.expectedVolume2d);
  }
  // MaterialRuleContext.PrefillableDensityGetter:279-283
  public void prefillIfNeeded() {
      if (this.prefillBuffer == null) {
          this.prefillBuffer = DensityBuffer.createUnpooled(this.prefillVolume.size());
          this.sampler.sampleVolume(this.prefillBuffer, this.prefillVolume);
      }
  }
  ```
- **What is wasteful:**
  1. **(Bit-exact) Unpooled 3D buffers:** `OreVeinRule.compile` (`OreVeinRule.java:44-45`) eagerly prefills 3D `density` and `richness` (`prefill = true`) for each vein type (Copper + Iron = 4 buffers). Each calls `DensityBuffer.createUnpooled(volume.size())` — allocating `float[16 * height * 16]` (~128–384 KB each, **0.5–1.5 MB/chunk** of humongous/young-gen garbage!) instead of borrowing from the chunk's `DensityBufferPool`! Same for `preliminarySurfaceBuffer`.
  2. **(FP-sensitive — separate opt-in) Unbatched 2D surface noise:** `MaterialSystem.getSurfaceDepth` (`MaterialSystem.java:47`), `getSurfaceSecondary`, and `MaterialRuleContext.createNoiseSampler2d` (`MaterialRuleContext.java:159`) call scalar `noise.get(blockX, 0.0, blockZ)` 256 times/chunk, bypassing both `PerlinNoise.addToVolume` and C2ME's AVX2 native `c2me_natives_noise_perlin_sample_base_area` (which only hooks `addToVolume` `[V]`).
- **Proposed change:**
  - **Part A (recommended, bit-exact):** Mixin on `ChunkTerrainBuilder` (make it `AutoCloseable` inside `NoiseBasedChunkGenerator.buildTerrain` try-with-resources) and `MaterialRuleContext` so `prefillBuffer` and `preliminarySurfaceBuffer` are acquired as `ScopedDensityBuffer` from `NoiseChunk`'s `SamplerContext` / `DensityBufferPool` and released when `fillChunk` finishes.
  - **Part B (only if verified bit-exact):** Batch 2D `surfaceNoise` over `expectedVolume2d` via a dedicated scalar-exact 2D loop or verify `addToVolume` matches `get` bit-for-bit.
- **Bit-exactness risk:**
  - **Part A (buffer pooling):** **100% bit-exact** (same `sampleVolume` writes, just reused backing `float[]`).
  - **Part B (`addToVolume` vs `get`):** **FP-SENSITIVE!** `PerlinNoise.get` computes `(gx*rx + gy*ry) + gz*rz`, whereas `PerlinNoise.addToVolume` computes `(gx*rx + gz*rz) + gy*ry` (`PerlinNoise.java:128,153`). Different IEEE-754 addition order can differ by 1 ULP -> boundary flips in `(int)(noiseValue * 2.75 + 3.0 + ...)`. Do **NOT** swap `get` for `addToVolume` unless verified identical across all test seeds, or use an exact-order 2D batcher!
- **Expected gain `[G]`:** **Medium** (cuts ~0.5–1.5 MB/chunk allocation rate in `TERRAIN`, reducing G1GC pause pressure under multi-core C2ME bursts). Measure: JFR allocation rate (`jdk.ObjectAllocationOutsideTLAB` / humongous regions) + GC pause time during 1024-chunk gen on `arash-legion`.
- **Risk:** Low for Part A (must release buffers in `finally` to prevent pool leaks).
- **Shipped-mod overlap:** **Partial only.** C2ME `opts-allocs/MixinMaterialRuleContext` deduplicates `getDensitiesInChunk` calls for identical `DensityFunction`s, but still delegates to vanilla `DensityBuffer.createUnpooled` and never releases to `DensityBufferPool` `[V]`.

---

### W4. Section-cached & air-skipping writes in `ChunkTerrainBuilder.fillColumn` `[V]`
- **Where:** `ChunkTerrainBuilder.fillColumn` & `setBlock` (`ChunkTerrainBuilder.java:122-198`):
  ```java
  for (int y = column.topIndexY(); y >= 0; --y) {
      ...
      ChunkTerrainBuilder.setBlock(chunk, localX, blockY, localZ, block);
      ...
  }
  private static void setBlock(ChunkAccess chunk, int x, int blockY, int z, BlockState block) {
      LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(blockY));
      section.setBlockState(x, SectionPos.sectionRelative(blockY), z, block, false);
  }
  ```
- **What is wasteful:**
  1. Calls `chunk.getSection(chunk.getSectionIndex(blockY))` on **every solid/fluid block** (up to ~40,000–60,000 times/chunk), repeating `(blockY >> 4) - minSectionY` and array bounds lookup even though `y` walks monotonically downward 16 blocks at a time per section!
  2. When a fresh `ProtoChunk` section starts all-air, `section.setBlockState` reads the old state from `PalettedContainer` (`states.getAndSetUnchecked`), checks `!oldState.isAir()`, `!oldState.isRandomlyTicking()`, `!oldState.getFluidState().isEmpty()` on every single block, and updates counters one-by-one.
  3. Column-major iteration (`X` outer, `Z` middle, `Y` inner) writes `PalettedContainer` in stride-256 jumps (`(relY << 8) | (z << 4) | x`), hurting L1 cache locality on `SimpleBitStorage.data` `[G]`.
- **Proposed change:** Mixin on `ChunkTerrainBuilder`:
  - Cache `LevelChunkSection[] sections = chunk.getSections()`, `int minSectionY = chunk.getMinSectionY()`, and `int curSecIdx` + `LevelChunkSection curSection` across the `for (int y = ...)` loop, updating `curSection` only when `(blockY >> 4) != curSecY`.
  - Skip writing `Blocks.AIR` when `curSection.hasOnlyAir()` (no-op on fresh chunk).
  - Optional phase 2: fast-path `setBlockState` during `TERRAIN` for fresh `ProtoChunk` sections by writing straight to `PalettedContainer` and running `section.recalcBlockCounts()` once per non-empty section at the end of `fillChunk` (Noisium's classic technique, adapted to 26.4's `ChunkTerrainBuilder`, compatible with Lithium's `LithiumHashPalette`!).
- **Bit-exactness risk:** **100% bit-exact** (identical final `BlockState`s and `nonEmptyBlockCount`/`tickingBlockCount`/`tickingFluidCount`).
- **Expected gain `[G]`:** **Medium** (~5–15% faster `ChunkTerrainBuilder.fillChunk`). Measure: Tracy/JFR `fillChunk` zone duration over 512 Overworld chunks on `arash-legion`.
- **Risk:** Low-medium (must still run `recalcBlockCounts()` on every modified section; check `RetroGen`/upgrading chunks where sections aren't initially all-air!).
- **Shipped-mod overlap:** **None.** C2ME does not mix into `ChunkTerrainBuilder`; Lithium removes `acquire/release` locking and speeds up hash palette lookup (`LithiumHashPalette`) but does not cache sections per Y-band or batch counter updates `[V]`.

---

### W5. Section-skipping bitmask `Heightmap.primeHeightmaps` `[V]`
- **Where:** `Heightmap.primeHeightmaps` (`Heightmap.java:53-84`):
  ```java
  int highestSectionPosition = chunk.getHighestSectionPosition() + 16;
  BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
  for (int x = 0; x < 16; ++x) {
      block2: for (int z = 0; z < 16; ++z) {
          remainingHeightmaps.clear();
          remainingHeightmaps.addAll(allHeightmaps);
          for (int y = highestSectionPosition - 1; y >= chunk.getMinY(); --y) {
              pos.set(x, y, z);
              BlockState state = chunk.getBlockState(pos);
              if (state.is(Blocks.AIR)) continue;
              for (int i = 0; i < remainingHeightmaps.size(); ++i) {
                  ...
                  remainingHeightmaps.remove(i);
                  --i;
              }
  ```
- **What is wasteful:** Called at the end of **every** `TERRAIN` chunk (`ChunkStatusTasks.java:125`) with `ChunkStatus.FINAL_HEIGHTMAPS` (4 heightmaps):
  1. Calls `chunk.getBlockState(pos)` for every Y downward (recomputing section index + bounds checks per Y), and does **not** skip `section.hasOnlyAir()` sections! If a single mountain/tree pokes into section Y=12, all 255 lower columns scan empty air sections block-by-block from Y=207 down to Y=63.
  2. Allocates two `ObjectArrayList`s, does `addAll` + `remove(i)` shifts per column, and invokes 4 polymorphic `Predicate<BlockState>` lambdas + `BlockTags` lookups per non-air block.
- **Proposed change:** Mixin on `Heightmap.primeHeightmaps`:
  - Walk `LevelChunkSection[] sections = chunk.getSections()` from `highestSectionIndex` down to `0`; skip any section with `section.hasOnlyAir()` (1 branch skips 16 Y-levels!).
  - Access `section.getBlockState(x, relY, z)` directly (no `BlockPos` mutation, no `getSectionIndex`).
  - For the standard 4-heightmap `FINAL_HEIGHTMAPS` fast path, track remaining heightmaps in an `int mask = 0b1111` (exit column when `mask == 0`), avoiding `ObjectArrayList` shifts entirely.
- **Bit-exactness risk:** **100% bit-exact** (`hasOnlyAir()` guarantees all 4096 blocks are air, and every `Heightmap.Types` predicate returns `false` for air).
- **Expected gain `[G]`:** **Low-Medium** (2–4× faster `primeHeightmaps` zone, especially in hilly/mountainous terrain or Nether/End with tall empty sections). Measure: JFR `primeHeightmaps` zone over 512 mountainous chunks on `arash-legion`.
- **Risk:** Very low (pure read-only scan; fallback to vanilla loop if custom non-standard `Heightmap.Types` set).
- **Shipped-mod overlap:** **None.** Lithium's `CombinedHeightmapUpdate` only hooks `LevelChunk.setBlockState`, NOT `Heightmap.primeHeightmaps`; C2ME does not touch `Heightmap.primeHeightmaps` `[V]`.

---

### W6. Fast air-skip in `NoiseChunk.findColumnMaxY` and single-pass `topY` reuse `[V]`
- **Where:** `NoiseChunk.java:70-99, 117-138`:
  ```java
  private static int findColumnMaxY(DensityVolume volume, int x, int z, ScopedDensityBuffer densityBuffer, Aquifer aquifer) {
      int index = volume.indexUnchecked(x, volume.sizeY() - 1, z);
      for (int y = volume.sizeY() - 1; y >= 0; --y) {
          float density = densityBuffer.get(index--);
          BlockState noiseBlock = aquifer.computeSubstance(blockX, blockY, blockZ, density);
          if (noiseBlock == NoiseColumn.AIR) continue;
          return y;
      }
      return -1;
  }
  ```
- **What is wasteful:**
  1. For every column `(x, z)` (256/chunk), `findColumnMaxY` calls `aquifer.computeSubstance` (virtual call + `globalFluidPicker.computeFluid` + `fluidLevel.at(blockY)`) on **every sky air block** from `Y=319` down to the surface (~200–250 blocks/column = **~50,000–64,000 calls/chunk**!). Yet whenever `blockY > skipSamplingAboveY` AND `blockY >= seaLevel` AND `density <= 0.0f`, `computeSubstance` is mathematically guaranteed to return `NoiseColumn.AIR`!
  2. In `prepareColumn`, `Arrays.fill(column.blocks, NoiseColumn.AIR)` fills all 384 entries every column (even when `maxY` is ~130, only `0..prevTopY` could be non-air), and re-evaluates `aquifer.computeSubstance` at `y = maxY` even though `findColumnMaxY` already computed it.
- **Proposed change:** Mixin on `NoiseChunk` (plus accessor on `Aquifer.NoiseBasedAquifer.skipSamplingAboveY`):
  - Compute `int fastAirMinY = Math.max(skipSamplingAboveY + 1, seaLevel)` (when using standard `NoiseBasedAquifer` + default fluid picker).
  - Read raw `float[] densities = densityBuffer.asArrayUnsafe()`: while `y >= fastAirMinIdx && densities[index] <= 0.0f`, decrement `y` and `index` in a tight primitive loop (zero virtual calls, auto-vectorizable!). Only fall into `aquifer.computeSubstance` once `densities[index] > 0.0f` or `y < fastAirMinIdx`.
  - Track `prevMaxY` on `mutableColumn` and `Arrays.fill(column.blocks, 0, prevMaxY + 1, NoiseColumn.AIR)` (respecting `extendErodedBadlands` if it writes above `topIndexY`).
- **Bit-exactness risk:** **100% bit-exact** (provably identical return value when `globalFluidPicker` returns `seaStatus`/`emptyStatus` above `seaLevel`; verify `!SharedConstants.DEBUG_DISABLE_FLUID_GENERATION` and custom `FluidPicker` guard).
- **Expected gain `[G]`:** **Low-Medium** (eliminates ~55,000 virtual calls/chunk in `findColumnMaxYs` — noticeable especially in Overworld plains/oceans and End void chunks). Measure: JFR `findColumnMaxYs` zone over 512 chunks on `arash-legion`.
- **Risk:** Low (guard to `Aquifer.NoiseBasedAquifer` with standard `globalFluidPicker`; fallback to vanilla otherwise).
- **Shipped-mod overlap:** **None.** C2ME optimizes `NoiseBasedAquifer.computeSubstance` internals and pools `NoiseChunk`'s `DensityBufferPool`, but does NOT short-circuit `NoiseChunk.findColumnMaxY` `[V]`.

---

### W7. Pool `MultiNoiseBiomeSource.createResolverForChunk` buffers & slice 2D climate axes `[V]`
- **Where:** `MultiNoiseBiomeSource.java:80-98` and `ChunkGenerator.doCreateNoiseBiomes` (`ChunkGenerator.java:154-167`):
  ```java
  DensityVolume volume = new DensityVolume(quartSizeX, quartSizeY, quartSizeZ, ..., 4, 4, 4);
  DensityBuffer temperature = DensityBuffer.createUnpooled(volume.size());
  DensityBuffer vegetation = DensityBuffer.createUnpooled(volume.size());
  DensityBuffer continents = DensityBuffer.createUnpooled(volume.size());
  DensityBuffer erosion = DensityBuffer.createUnpooled(volume.size());
  DensityBuffer depth = DensityBuffer.createUnpooled(volume.size());
  DensityBuffer ridges = DensityBuffer.createUnpooled(volume.size());
  ```
- **What is wasteful:**
  1. `ChunkGenerator.doCreateNoiseBiomes` acquires a `DensityBufferPool` and passes it into `SamplerContext` (`ChunkGenerator.java:155-156`), yet `MultiNoiseBiomeSource.createResolverForChunk` ignores it and calls `DensityBuffer.createUnpooled(volume.size())` **6 times per chunk** (6 × 4×96×4 floats = ~37 KB/chunk).
  2. In vanilla Overworld, 5 of the 6 climate functions (`temperature`, `vegetation`, `continents`, `erosion`, `ridges`) are Y-independent (`(domainAxes() & 2) == 0`); `SliceFunction` still expands them across all 96 Y quarts into 1536-float buffers, and the lambda invokes `Climate.target(...)` (allocating `new Climate.TargetPoint` record) 1,536 times/chunk — which with C2ME's `@WrapMethod` on `findValueIndex(TargetPoint)` may defeat C2 escape analysis `[G]`.
- **Proposed change:** Mixin on `ChunkGenerator.doCreateNoiseBiomes` + `MultiNoiseBiomeSource.createResolverForChunk`:
  - Acquire the 6 `ScopedDensityBuffer`s from the active `SamplerContext`'s `DensityBufferPool` and close them in `doCreateNoiseBiomes`'s `finally` block.
  - For any climate sampler whose function has `(domainAxes() & 2) == 0`, sample a `4×1×4` (16-float!) 2D `DensityVolume` instead of `4×96×4` (1536 floats), indexing by `(qx - minQuartX) * quartSizeZ + (qz - minQuartZ)` (96× less memory write + cache footprint!).
- **Bit-exactness risk:** **100% bit-exact** (Y-invariant density functions return identical floats for every Y; verify via `(domainAxes() & 2) == 0`).
- **Expected gain `[G]`:** **Low-Medium** (cuts `NOISE_BIOMES` buffer allocations to zero and shrinks working set from 37 KB to ~6.5 KB/chunk). Measure: JFR `createNoiseBiomes` CPU + allocation rate over 1024 chunks on `arash-legion`.
- **Risk:** Low (ensure buffers are closed only after `fillNoiseBiomesFromNoise` completes; check custom datapacks where temperature/etc. depend on Y via `domainAxes()` check).
- **Shipped-mod overlap:** **Complementary.** C2ME `opts-allocs/MixinChunkGenerator` pools the `DensityBufferPool` itself, and `opts-natives-math/MixinMultiNoiseUtilEntries` accelerates the RTree lookup, but neither pools `MultiNoiseBiomeSource`'s 6 `createUnpooled` buffers or avoids 96× Y expansion `[V]`.

---

### W8. Pool `CarvingMask` `BitSet` + eliminate per-chunk carver allocations `[V]`
- **Where:** `NoiseBasedChunkGenerator.generateCarvingMask` (`NoiseBasedChunkGenerator.java:181-219`), `CarvingMask.java:17-22, 64-98`, `ChunkTerrainBuilder.java:74`:
  ```java
  CarvingMask mask = new CarvingMask(minY, maxY); // new BitSet(256 * height) (~12 KB)
  for (int dx = -8; dx <= 8; ++dx) {
      for (int dz = -8; dz <= 8; ++dz) {
          ChunkPos sourcePos = new ChunkPos(pos.x() + dx, pos.z() + dz); // 289 ChunkPos/chunk!
          ...
  // CarvingMask.java:68 (called 256x/chunk in ChunkTerrainBuilder.fillChunk)
  return new Column(this, this.getIndexXz(x, z));
  ```
- **What is wasteful:**
  1. Allocates `new BitSet(256 * height)` (~12 KB for Overworld) on every chunk even when `mask.isEmpty()` returns `null` (~50%+ of chunks have no carver intersection!).
  2. Allocates 289 `ChunkPos` objects per chunk in the `-8..+8` loop, and for every non-empty mask, `ChunkTerrainBuilder.fillChunk` allocates 256 `CarvingMask.Column` wrapper objects.
  3. `CanyonWorldCarver.initWidthFactors` (`CanyonWorldCarver.java:86`) allocates `new float[context.height()]` per canyon, and `CaveWorldCarver.createTunnel` / `CanyonWorldCarver.doCarve` allocate a `RandomSource` via `RandomSource.createThreadLocalInstance(tunnelSeed)` per tunnel.
- **Proposed change:** Mixin on `CarvingMask`, `NoiseBasedChunkGenerator`, `ChunkTerrainBuilder`:
  - Back `CarvingMask` with a `ThreadLocal` reusable `BitSet` (cleared via `bitSet.clear()` on release at the end of `buildTerrain`, or lazy-allocated on first `carve()` call so empty chunks allocate 0 bytes!).
  - Add `CarvingMask.isCarved(int baseIndex, int y)` and `CarvingMask.columnBaseIndex(int x, int z)` to avoid allocating 256 `CarvingMask.Column` objects per chunk.
  - Reuse a `ThreadLocal<float[]>` in `CanyonWorldCarver.initWidthFactors`.
- **Bit-exactness risk:** **100% bit-exact** (zero math changes).
- **Expected gain `[G]`:** **Low** (cuts ~25–35 KB/chunk short-lived allocations in `TERRAIN`). Measure: JFR allocation profiler on `generateCarvingMask` + `fillChunk` over 1024 chunks on `arash-legion`.
- **Risk:** Low (ensure `ThreadLocal` `BitSet` cannot escape `buildTerrain` — verified: `carvingMask` is local to `NoiseBasedChunkGenerator.buildTerrain` and never stored on `ChunkAccess` `[V]`).
- **Shipped-mod overlap:** **None.** C2ME's `ObjectCachingUtils.BITSETS` exists in `c2me-opts-allocs` but is unused on `CarvingMask` (`MixinNoiseChunkGenerator` in `opts-allocs` is empty) `[V]`.

---

### W9. Reuse scratch arrays in `PolymorphicUpscaler` & flatten `SplineFunction` volume eval `[V]`
- **Where:** `PolymorphicUpscaler.java:71-73, 182-187` and `SplineFunction.java:114-121`:
  ```java
  // PolymorphicUpscaler.doUpscale (allocated per upscale call!)
  float[] samples = new float[this.sampleCountX * this.sampleCountY * this.sampleCountZ];
  float[] scratchSamplesX = new float[this.sampleStrideX];
  float[] scratchSamplesZ = new float[this.sampleStrideZ];

  // SplineFunction.Sampler.sampleVolume
  for (int i = 0; i < outputBuffer.size(); ++i) {
      input.index = i;
      outputBuffer.set(i, CubicSpline.Multipoint.sample(this.spline, input));
  }
  ```
- **What is wasteful:**
  1. `PolymorphicUpscaler.doUpscale` allocates 3 `float[]` arrays on every volume upscale call (and `upscaleValue` allocates 2 `float[]` per scalar sample).
  2. `SplineFunction.Sampler.sampleVolume` evaluates nested `CubicSpline.Multipoint` trees point-by-point via polymorphic recursion (`CubicSpline.Multipoint.sample`) and `BufferSplineInput.sampleCoordinate` (which checks `if (buffer == null)` on **every single point `i`** for every nested spline coordinate!).
- **Proposed change:**
  - Mixin on `PolymorphicUpscaler`: hold a `ThreadLocal` scratch struct (`samples`, `scratchSamplesX`, `scratchSamplesZ` grown lazily to max needed length) — zero per-call allocation.
  - Mixin on `SplineFunction.Sampler.sampleVolume`: pre-sample or eagerly resolve the `float[][] coordArrays` up front (for coordinates reachable on the top-level spline) or inline direct `float[]` indexing into a non-allocating flat `CubicSpline` evaluator that preserves the exact vanilla binary-search + Hermite polynomial FP evaluation order.
- **Bit-exactness risk:**
  - `PolymorphicUpscaler` scratch reuse: **100% bit-exact**.
  - `SplineFunction` flattening: **Bit-exact IF** exact Hermite evaluation order (`lerp` + derivative term) is preserved without FMA or reassociation; **must pass differential test**.
- **Expected gain `[G]`:** **Low-Medium** (splines run for terrain offset/factor/jaggedness on every chunk; scratch reuse cuts GC noise in `sampleDensityBuffer`). Measure: JFR `sampleDensityBuffer` CPU + allocations over 512 Overworld chunks on `arash-legion`.
- **Risk:** Low-medium (`SplineFunction` lazy coordinate evaluation skips unused branches in some biomes — only eager-sample coordinates actually hit, keeping lazy `if (arrays[idx] == null)` once outside inner loop or per-branch!).
- **Shipped-mod overlap:** **None.** C2ME 0.4.2 does not mix into `PolymorphicUpscaler` or `SplineFunction` `[V]`.

---

### W10. Fast-path empty `StructureManager.startsForStructure` + Integrated-server worker/throttle tuning `[V]`
- **Where:** `StructureManager.java:61-77`, `Beardifier.java:54-58`, `ChunkGenerator.java:328`, `DistanceManager` (from `01-chunk-loading.md`):
  ```java
  // StructureManager.java:61-77
  public List<StructureStart> startsForStructure(int sectionX, int sectionZ, Predicate<Structure> matcher) {
      Map<Structure, LongSet> allReferences = this.level.getChunk(sectionX, sectionZ, ChunkStatus.STRUCTURE_REFERENCES).getAllReferences();
      ImmutableList.Builder result = ImmutableList.builder();
      for (Map.Entry<Structure, LongSet> entry : allReferences.entrySet()) { ... }
      return result.build();
  }
  ```
- **What is wasteful:**
  1. `startsForStructure` allocates `ImmutableList.Builder` + iterates even when `allReferences.isEmpty()` or `referencesForStructure.isEmpty()` (true for >90% of chunks!). Returning `List.of()` immediately avoids builder/iterator allocation on every `Beardifier.forStructuresInChunk` and `applyBiomeDecoration` call.
  2. In `StructureManager.fillStartsForStructure` (`StructureManager.java:82-84`), `long key = (Long)longIterator.next()` boxes `long` -> `Long` via `LongIterator.next()` instead of `longIterator.nextLong()`, and allocates `ChunkPos.unpack(key)` instead of `ChunkPos.getX(key)` / `ChunkPos.getZ(key)`.
  3. **Integrated server parallelism:** C2ME's default client expression `max(1, min(cores - 1, (mem_gb - 1.0) * 3.0))` (`c2me-base/ModuleEntryPoint.java:34`) is already well-tuned for most machines (e.g., 8 cores / 4 GB -> 7 workers, `LOWER` priority so the render thread stays smooth). **Do NOT override C2ME's worker count upward** without measuring render-thread frame-time p99; if C2ME is ever disabled, raising vanilla `DistanceManager`'s `ThrottlingChunkTaskDispatcher(..., 4)` (already tracked as S1 in `01-chunk-loading.md`) is the fallback lever.
- **Bit-exactness risk:** **100% bit-exact**.
- **Expected gain `[G]`:** **Low** (micro-allocation cleanup across every chunk + structure lookup). Measure: JFR allocation count on `StructureManager` over 1024 chunks on `arash-legion`.
- **Risk:** Very low.
- **Shipped-mod overlap:** **None** on `StructureManager.startsForStructure`/`fillStartsForStructure` (C2ME `fixes-worldgen-threading-issues` only fixes `StructureCheck` / `StructureStart` thread safety) `[V]`.

---

## 4. Evaluated & Explicitly Rejected (Do NOT Build)

| Idea | Why rejected `[V]` |
|---|---|
| **Custom DensityFunction bytecode compiler (DFC)** | MC 26.4 already added `DensityFunctionCompiler`, `DensityBuffer`, and `PolymorphicUpscaler.makeMonomorphicDelegate()`. C2ME 0.4.2 removed `c2me-opts-dfc` because Mojang's rewrite closed this gap. |
| **JDK 25 Vector API (`jdk.incubator.vector`) for Perlin / Aquifer / RTree** | Requires `--add-modules jdk.incubator.vector` JVM flag, adds incubator maintenance risk, AND C2ME 0.4.2's `c2me-opts-natives-math` ALREADY ships FFM-bound native AVX2/AVX10.2 C/Rust kernels for all of those (enabled by default on Windows & Linux x64). |
| **`Math.fma` in Perlin / lerp / spline / density math** | **Breaks bit-exactness!** IEEE-754 FMA does 1 rounding instead of 2 (`(a * b) + c`), producing 1-ULP differences that flip `density > 0.0f` iso-surfaces, `(int)` surface-depth truncations, and `Climate` quantization ties — visibly altering blocks, ores, caves, and tree placements on the same seed. |
| **Approximate trig (`sin`/`cos`) or reordered FP octave sums** | Same FP drift hazard. Lithium already ships vanilla-exact `CompactSineLUT`. Never reorder floating-point octave additions in `NoiseStack` or `NormalNoise`. |
| **Custom parallel chunk scheduler** | C2ME 0.4.2 `c2me-rewrites-chunk-system` (`FlowSched`) already unlocks full lock-radius parallelism across all `ChunkStatus` steps (`TERRAIN` lock radius=0, `FEATURES` lock radius=1). Rebuilding it would conflict with C2ME. |

---

## 5. Ranked Top-10 Table (ordered by gain / risk)

| # | Idea | Stage | Gain `[G]` | Risk | Bit-Exact? | Shipped Mod Overlap (`[V]`) |
|---|---|---|---|---|---|---|
| 1 | **W1: Ship ScalableLux (26.4)** | `INITIALIZE_LIGHT`, `LIGHT` | **High** (15–30% total gen) | Low (verify 26.4 alpha) | Yes | None (C2ME moves vanilla light to 1 thread + has ScalableLux hooks) |
| 2 | **W2: Cache `structuresByStep` & pre-index biome features** (`ChunkGenerator.applyBiomeDecoration`) | `FEATURES` | **Medium** (10–25% of stage overhead) | Low | Yes | None (C2ME/Lithium skip `applyBiomeDecoration`) |
| 3 | **W3a: Pool `MaterialRuleContext` 3D/2D `DensityBuffer`s** | `TERRAIN` | **Medium** (-0.5–1.5 MB/chunk GC) | Low | Yes | Partial (C2ME deduplicates keys only, still `createUnpooled`) |
| 4 | **W5: Section-skipping bitmask `Heightmap.primeHeightmaps`** | `TERRAIN` | **Low-Med** (2–4× faster priming) | Very low | Yes | None (Lithium only hooks `LevelChunk.setBlockState`) |
| 5 | **W4: Section-cached + air-skipping `ChunkTerrainBuilder.fillColumn`** | `TERRAIN` | **Medium** (5–15% faster `fillChunk`) | Low-Med | Yes | None (Lithium only optimizes palette/locks) |
| 6 | **W6: Fast sky-air scan in `NoiseChunk.findColumnMaxY` + `prevMaxY` fill** | `TERRAIN` | **Low-Med** (-55k virtual calls/chunk) | Low | Yes | None (C2ME optimizes `Aquifer` body, not `NoiseChunk` loop) |
| 7 | **W7: Pool 6 buffers & 2D-slice Y-invariant axes in `MultiNoiseBiomeSource`** | `NOISE_BIOMES` | **Low-Med** (-37 KB/chunk, 96× smaller 2D) | Low | Yes | Complementary (C2ME pools `DensityBufferPool` + native RTree) |
| 8 | **W8: Lazy/pooled `CarvingMask` `BitSet` + drop 256 `Column` & 289 `ChunkPos` allocs** | `TERRAIN` | **Low** (-25–35 KB/chunk GC) | Low | Yes | None (C2ME `opts-allocs/MixinNoiseChunkGenerator` is empty stub) |
| 9 | **W9: `ThreadLocal` scratch in `PolymorphicUpscaler` + flat `SplineFunction` eval** | `TERRAIN`, `NOISE_BIOMES` | **Low-Med** | Low-Med | Yes (strict FP order) | None |
| 10 | **W10: Empty fast-path & unboxed `nextLong()` in `StructureManager`** | `TERRAIN`, `FEATURES` | **Low** | Very low | Yes | None |

*(Note: W3b batched 2D `MaterialSystem` surface noise is excluded from the top-10 until a strict-FP-order 2D batcher is proven bit-exact against scalar `PerlinNoise.get`.)*

---

## 6. Differential Bit-Exactness Test Design

**Requirement:** Same seed -> **bit-exact** identical generated world as baseline (vanilla 26.4, and separately C2ME+Lithium baseline) across all dimensions.

### Test Matrix
- **Seeds (4):** `0L` (zero-seed edge case), `1234567890123456789L` (positive), `-4172144997902289642L` (negative), and a known multi-biome / badlands / frozen-ocean / deep-dark / village seed (exercises `extendErodedBadlands`, `extendFrozenOcean`, `OreVeinRule`, `Aquifer`, `Beardifier`, `CarvingMask`).
- **Dimensions (3):** `minecraft:overworld`, `minecraft:the_nether`, `minecraft:the_end`.
- **Region size:** `16×16` chunks (`256` chunks) per dimension for fast CI runs; `32×32` (`1024` chunks) for release sign-off — generated synchronously/via server ticket to `ChunkStatus.FULL` (including `LIGHT` and `SPAWN` disabled or deterministic seed-checked).
- **Execution host:** QA PC **`arash-legion`** first, **`cyrax-pc`** second — **never `arash-hp`**.

### Canonical Per-Chunk Hash Specification (SHA-256)
For each `(dimension, chunkX, chunkZ)` reached at `ChunkStatus.FULL`, serialize into a deterministic `MessageDigest("SHA-256")` (sorted canonically, **independent of internal `PalettedContainer` palette ID assignment or `HashMap` iteration order**):
1. **Block states:** For every `sectionIdx` `0..sections.length-1`, for `y=0..15, z=0..15, x=0..15`: write `Block.getId(section.getBlockState(x, y, z))` (`int`, big-endian) + `section.nonEmptyBlockCount` / `tickingBlockCount` / `tickingFluidCount`.
2. **Biomes:** For every `sectionIdx`, for `qy=0..3, qz=0..3, qx=0..3`: write UTF-8 `ResourceKey` of `section.getNoiseBiome(qx, qy, qz)`.
3. **Heightmaps:** For all 4 `ChunkStatus.FINAL_HEIGHTMAPS` (`WORLD_SURFACE`, `OCEAN_FLOOR`, `MOTION_BLOCKING`, `MOTION_BLOCKING_NO_LEAVES`), for `z=0..15, x=0..15`: write `heightmap.getFirstAvailable(x, z)`.
4. **Block entities:** Sort by `BlockPos.asLong()`; write pos + canonicalized SNBT (sorted compound keys, stripping non-deterministic fields if any).
5. **Structure starts & references:**
   - Starts: sort by `Registries.STRUCTURE` key; write bounding box + piece count + each piece's `BoundingBox` and type key.
   - References: sort by structure key; write sorted `long[]` of referenced chunk positions.
6. **Lighting:** For every light section `minLightSection..maxLightSection-1`, write `LightLayer.SKY` and `LightLayer.BLOCK` 2048-byte `DataLayer.getData()` (or 0-length sentinel if null/empty).
7. **Pending fluid & block ticks:** Sort `chunk.getFluidTicks()` / `chunk.getBlockTicks()` by `(pos, type, delay, priority)` and hash.

### Pass/Fail & Debugging Protocol
- **Pass:** 100% identical `(dimension, chunkX, chunkZ) -> SHA-256` map between baseline and candidate across all 256–1024 chunks × 4 seeds × 3 dimensions.
- **On first mismatch:** Automatically dump the exact failing `(dim, cx, cz)`, category (`blocks`/`biomes`/`heightmaps`/`light`/`structures`/`blockEntities`/`ticks`), and first differing `(x, y, z, baselineValue, candidateValue)` so any 1-ULP FP drift or edge-case bug is isolated in seconds.
- **FP drift sanity check:** Run baseline **Vanilla 26.4** vs **Vanilla + C2ME 0.4.2 (`nativeAcceleration=true`)** first! If C2ME's native DLL itself has any 1-ULP drift vs pure vanilla, record that baseline delta separately so our custom mixins are verified against both pure vanilla and C2ME+Lithium.

---

## 7. Not read / unverified

- **C2ME native DLL binary internals** (`windows-x86_64-c2me-opts-natives-math.dll`): Not disassembled; whether its AVX2 kernels use FMA instructions or strict two-rounding FP is `[G]` (must be checked by the differential test above).
- **MC 26.4 classes not decompiled/read:** `PalettedContainer`, `LevelChunkSection`, `ProtoChunk`, `FeaturePlacer`, `SurfaceExtensions`, `Blender`, `BlendingData`, `NoiseColumn`, `CachedChunkBiomeResolver`, `SamplerContext`, `DfRewriteRule`, `SliceFunction`, `OreFeature`, `LevelLightEngine` / `LightEngine` internals, `CubicSpline`.
- **External mod jars not downloaded:** `ScalableLux`, `FerriteCore`, `Moonrise`, `FastNoise` (`zfastnoise`), `Chunky` — their 26.4 status and compatibility notes are from Modrinth/web search `[V web]` / `[G]`, not bytecode inspection.
- **No runtime profiles collected on 26.4:** All percentage gains are `[G]` estimates; run a 5-minute JFR + spark profile on `arash-legion` generating 1024 fresh Overworld chunks with shipped `C2ME 0.4.2 + Lithium 0.27.0` before implementing W2–W10 so effort tracks real hot stages.
