# C1: world generation, read from the 26.4 source

Read-only pass over the decompiled 26.4 tree. **Nothing here was measured or run.** Every gain is reasoned or a guess unless it says otherwise.

Path shorthand: `LG` = `net/minecraft/world/level/levelgen`, `LV` = `net/minecraft/world/level`. All line numbers are from `C:\Users\Administrator\lads-qa-ab\mcsrc\26.4\`.

## What 26.4 worldgen looks like now
- One `TERRAIN` step does noise, carving and surface: `NoiseChunk` -> `generateCarvingMask` -> `ChunkTerrainBuilder.fillChunk` (LG/NoiseBasedChunkGenerator.java:250-287).
- Density functions are compiled to sampler objects that fill `float` volumes, not one call per block (LG/densityfunction/DensityFunctionCompiler.java:60-90).
- `SurfaceRules` is gone; `LG/material/*` replaces it. Many older community patches do not apply.

## Baseline and coverage
- Known cost: about 24.5 ms per chunk on an i3-7100, 1 thread, no C2ME (our earlier run: 75.3 s for 3072 chunks). Our three shipped caches saved only 1.5% there. No profile splits those 24.5 ms by stage, so **a JFR run per stage should come before building any of this**.
- C2ME 0.4.2-alpha.0.159 coverage was checked from its nested jar class names and selected mixins. It covers native Perlin/smeared noise, Voronoi biome lookup, Climate `findValueIndex`, an aquifer rewrite, the Beardifier per-cell method, buffer pooling, the material density map, and the chunk system/IO.
- "Nobody" below means: no C2ME or Lithium 0.27.1 mixin class name points at that code, and ours do not either. It was not confirmed at runtime.
- Lithium's only direct worldgen mixin is `gen.cached_generator_settings` (plus the biome temperature cache and general palette/locking work).
- Items marked "refines Wn" were first proposed in `perf-2026-12/04-world-generation.md`. They are not new ideas; this report adds exact lines and exactness arguments.

Gate for every item: `-Dlads.wg.hashTest=<out>` with the switch on and off, in overworld, nether and end, plus structure starts and references where structures are touched. The hash must match.

## Findings (ranked)

### C1-01 Material rule tree keeps branches that can never run
- Where: `ConditionRule#compile` (LG/material/rule/ConditionRule.java:24-28), `SequenceRule#compile` (LG/material/rule/SequenceRule.java:20-41), `NotCondition#compile` (LG/material/condition/NotCondition.java:18-21), `BiomeCondition#compile` (LG/material/condition/BiomeCondition.java:25-47); run per solid block from `ChunkTerrainBuilder#fillColumn` (LG/ChunkTerrainBuilder.java:183-184)
- Problem: the tree is compiled per chunk (ChunkTerrainBuilder.java:46). `BiomeCondition` already returns a constant `() -> false` or `() -> true` when the chunk's biome palette decides the answer, but nobody uses that constant. `ConditionRule` still compiles the child and still tests a lambda per block, `NotCondition` wraps the constant, and `SequenceRule` only unwraps lists of size 1. So most biome branches are walked and rejected again for every solid block, through megamorphic calls.
- Fix: return two shared constant evaluators from `BiomeCondition`. Fold them in `NotCondition`; in `ConditionRule`, false drops the rule before compiling the child and true returns the child directly; in `SequenceRule`, drop dead entries and inline nested sequences in order.
- Exact because: first non-null result wins and order is kept. Dropped branches could only return null. Conditions have no side effects besides lazy caches, and rule RNG is positional.
- Thread: worker; no thread change.
- Already covered by: nobody. C2ME only dedups the density map in `MaterialRuleContext`.
- Gain: probably the best CPU win in the surface part, larger with biome mods. Reasoned; share of the 24.5 ms unknown.
- Risk: low. A dropped child is never compiled, so its side effects at compile time disappear (`OreVeinRule` prefills two volumes at compile, :48-49). That only saves work. Third-party rules keep working if unknown evaluators are never treated as constant.
- Proof: hash gate; JFR self time under `fillColumn`; ms per chunk in a plains-only and a mixed-biome region.
- Ports: 26.4 as read. 1.21.x and 1.20.1 have the older `SurfaceRules` without the biome constant, so that needs a different patch.

### C1-02 One height query builds a whole noise chunk
- Where: `ChunkGenerator#getFirstFreeHeight` (LV/chunk/ChunkGenerator.java:622-635) -> `NoiseBasedChunkGenerator#getBaseColumn` (LG/NoiseBasedChunkGenerator.java:153-167) -> `NoiseChunk` constructor (LG/NoiseChunk.java:30-69) -> aquifer constructor (LG/Aquifer.java:142-175). Callers: LG/structure/pools/JigsawPlacement.java:121, 433, 488; LG/structure/Structure.java:145, 165-168; RuinedPortalStructure.java:111, 208; MineshaftStructure.java:55; NetherFossilStructure.java:34
- Problem: asking for one surface height takes a buffer pool, creates a sampler context, samples the full-height density column, then builds every block below the surface (`prepareColumn`, NoiseChunk.java:104-129) even though a `WORLD_SURFACE_WG` query needs only the top. The aquifer constructor also samples preliminary surface over a square about 25 blocks wide at 4-block steps (Aquifer.java:156-172, 189-194), roughly 49 columns, for a single column answer. Village layout asks this for each non-rigid jigsaw that gets as far as a placement test.
- Fix, two steps:
  1. For the `WORLD_SURFACE*` types, return `columnMaxYs[0]` and skip `prepareColumn`.
  2. Add a small memo of the final height keyed by (x, z, type, min/max Y), owned by one structure-generation task or by `RandomState`.
- Exact because: the result is a pure function of generator settings, seed, x, z and height range (`ContextMap.EMPTY`, no blender or beardifier fields). Step 1 returns the same index `prepareColumn` stores in `topIndexY` (:105, :109).
- Thread: worker (`createStructures`); also the server thread via `StructureCheck` and `/locate`.
- Already covered by: nobody.
- Gain: large per query, only in chunks that try a structure. Fewer stalls near villages, and in the Sunflower MC pack. Reasoned.
- Risk: mods that override `getBaseColumn`; only take the shortcut when the generator class is exactly `NoiseBasedChunkGenerator`. Bound the memo.
- Proof: count calls and ms per structure start; compare serialized structure starts for 500 villages.
- Ports: 1.21.x and 1.20.1 have the same idea (`iterateNoiseColumn`) with different code. UNVERIFIED.

### C1-03 Jigsaw layout uses VoxelShape boolean joins for box tests
- Where: `JigsawPlacement` (LG/structure/pools/JigsawPlacement.java:152, 453-455, 466-470); candidate loops :370-420
- Problem: every candidate piece runs `Shapes.joinIsNotEmpty` against the free-space shape, and every accepted piece makes that shape more complex with `joinUnoptimized`. Each later test walks merged coordinate lists on three axes, so cost grows with piece count. Candidates multiply: weighted pool entries, 4 rotations, then target jigsaws.
- Fix: represent free space as one region box plus a list of occupied boxes. A piece is allowed when it is inside the region and overlaps no occupied box. Add a coarse grid only if long lists show up in a profile.
- Exact because: all boxes have integer edges. The 0.25 deflate means "inside the region, touching faces allowed, no shared block", which is the integer test. No RNG is drawn in the shape test, so the draw order is unchanged.
- Thread: worker. Could not be split further: RNG order is sequential.
- Already covered by: nobody on 26.4. The separate mod Structure Layout Optimizer does it; we do not ship it.
- Gain: high for ancient cities, trial chambers, villages and modded structures; nothing in empty terrain. Reasoned.
- Risk: medium. Other mods mixin into `JigsawPlacement` heavily; stand down when one is present. Do not also skip duplicate pool entries: each retry draws RNG.
- Proof: a unit test comparing both tests on random integer boxes, then identical piece lists for 1000 starts per structure; ms per start.
- Ports: 1.21.x, 1.20.1 (same approach by the community mod). Best value on 1.21.1 Sunflower MC.

### C1-04 Stronghold ring search repeats on every world load
- Where: `ChunkGeneratorStructureState#generateRingPositions` (LV/chunk/ChunkGeneratorStructureState.java:118-178), called from the `ServerLevel` constructor (net/minecraft/server/level/ServerLevel.java:270); `BiomeSource#findBiomeHorizontal` (LV/biome/BiomeSource.java:93-151); blocking `join` :191-195; `ConcentricRingsStructurePlacement#isPlacementChunk` (LG/structure/placement/ConcentricRingsStructurePlacement.java:94-97)
- Problem: each ring position scans a full 57x57 grid, 3249 scalar biome samples. With the default 128 strongholds that is about 416,000 samples per load, competing with spawn chunk generation. The first chunk that needs the answer blocks until all are done. After that, each chunk does a linear search through 128 positions and allocates a `ChunkPos`.
- Fix:
  1. Save the finished positions in the world folder, keyed by ring seed, placement fields, and a hash of biome source, noise settings and preferred biomes. Load them instead of searching.
  2. Keep a `LongOpenHashSet` next to the list for the per-chunk test.
- Exact because: the result depends only on those inputs. The list order stays as is for `/locate`.
- Thread: background workers; file IO on the IO pool.
- Already covered by: nobody on 26.4 (ModernFix has a similar cache; not shipped).
- Gain: removes a CPU burst during world open, most on low-core PCs. Zero on the first creation of a world. Vanilla logs the time at debug level (:174), so it is easy to measure.
- Risk: a stale key gives wrong strongholds. If any part of the key cannot be encoded, do not cache. Batching the biome search instead is **not** safe: it keeps an RNG-based reservoir pick per match (BiomeSource.java:133), and scalar and volume noise paths may round differently.
- Proof: the debug line's seconds, cold vs warm; time to first frame in world; `/locate` equal for all strongholds.
- Ports: 1.21.x, 1.20.1.

### C1-05 Every chunk re-rolls the same carver start decisions for 289 neighbours
- Where: `NoiseBasedChunkGenerator#generateCarvingMask` (LG/NoiseBasedChunkGenerator.java:181-215); `CaveWorldCarver#isStartChunk` (LG/carver/CaveWorldCarver.java:50-52); `CanyonWorldCarver#isStartChunk` and `#initWidthFactors` (LG/carver/CanyonWorldCarver.java:28-30, 110-124)
- Problem: a 17x17 loop, times the carvers in each biome, reseeds a legacy RNG and draws one float. Neighbouring chunks repeat almost all of it: each (source, carver) decision is made up to 289 times. It also allocates a `ChunkPos` and a capturing lambda per source (:191-197). For a canyon that does start, a height-sized `float[]` with RNG draws per Y is rebuilt for every target chunk before the first reach test.
- Fix: cache a small start bitmask per source chunk (one bit per carver index) in the source `ProtoChunk` beside `carverBiome`, or in a bounded long-to-int map keyed also by seed and carver list. On a set bit, do the normal reseed, `isStartChunk` and `carve`.
- Exact because: the seed is reset for every (source, index) pair (:207), so skipping a non-start leaves no RNG trace. Start sources replay the original sequence.
- Thread: worker; racing writers store the same value.
- Already covered by: nobody by class name. C2ME swaps the RNG implementation only.
- Gain: small to medium per chunk: roughly 289 x carver count reseeds removed (reasoned). Real tunnel replay cost stays.
- Risk: modded carvers whose `isStartChunk` reads other state. Only cache vanilla cave and canyon classes.
- Proof: hash gate; JFR time in `generateCarvingMask`.
- Ports: 1.21.x and 1.20.1 have the same 17x17 carver loop.

### C1-06 Preliminary surface is found again and again, one point at a time
- Where: `FindTopSurfaceFunction.Sampler#findSurfaceFrom` (LG/densityfunction/op/FindTopSurfaceFunction.java:62-101); used by the aquifer (LG/Aquifer.java:177-211) and by surface rules (LG/material/MaterialRuleContext.java:128-148); definition LG/NoiseRouterData.java:558-571
- Problem: even in the volume path, each column walks down in 8-block steps with a scalar call into the density tree per step. The aquifer does it for its own padded area and surface rules do it again for the chunk. Aquifer areas of neighbouring chunks overlap.
- Fix, safe part: inside one `NoiseChunk`, serve the aquifer and surface rules from one per-(x,z) result where both use the **same** evaluation path. Optional second step: a bounded cross-chunk cache keyed by quart x/z.
- Exact because: only identical calls are shared. Caveat: `upperBound` is sampled by volume in one path (:66) and by scalar in the other (:84), and the two are not proven to round the same. Do not mix them unless a test shows equality for the vanilla router.
- Thread: worker.
- Already covered by: partly. C2ME rewrites aquifer internals and speeds up noise; no mixin for `FindTopSurfaceFunction` was found.
- Gain: medium guess, for overworld only.
- Risk: medium, because of the scalar/volume rounding question and the C2ME aquifer rewrite.
- Proof: counter of `findSurfaceFrom` calls per chunk and duplicates per (x,z); hash gate.
- Ports: 26.4 as read; older versions differ.

### C1-07 Min and Max always compute both sides of a volume
- Where: `BinaryFunction.MaxSampler#sampleVolume` and `MinSampler#sampleVolume` (LG/densityfunction/op/BinaryFunction.java:331-346, 355-370); scalar versions already stop early (:351, :375)
- Problem: the scalar path skips the right side when the left value already decides the result from the known range. The volume path always fills a second buffer.
- Fix: after sampling the left volume, scan it. If every value is `>= rightMaxValue` (Max) or `<= rightMinValue` (Min), return without sampling the right side.
- Exact because: the existing loop writes only when the right value is strictly greater (Max) or smaller (Min), so nothing would have been written. A NaN must disable the skip. Do not do this for `Mul`: signed zero and `0 * x` make it unsafe.
- Thread: worker.
- Already covered by: nobody.
- Gain: unknown until counted. It pays only if whole volumes are decided, which is likelier for small slices than full chunks.
- Risk: relies on `range()` bounds being correct, as the scalar path already does. A right side that is cheap makes the scan a small loss.
- Proof: first a counter of how often the skip would fire per function. Drop the idea under about 10%.
- Ports: 26.4 only as read.

### C1-08 Structure template: positions are allocated before the bounds check
- Where: `StructureTemplate#processBlockInfos` (LG/structure/templatesystem/StructureTemplate.java:448-492, allocation :469, test :470); `placeInWorld` (:257-415, `lockedFluids` list :275 with linear `contains` :344)
- Problem: large templates are placed once per chunk they touch. Each time, every block gets a transformed `BlockPos` before the code learns it is outside the current chunk. Waterlogged handling also searches an `ArrayList` linearly.
- Fix: compute transformed x/y/z as ints, test the box, then allocate. Keep a hash set beside `lockedFluids` for `contains`.
- Exact because: the same blocks reach processors in the same order. When a processor needs the entire piece (:457-464), keep the vanilla path.
- Thread: worker (features).
- Already covered by: nobody on 26.4.
- Gain: allocation cut near big structures; CPU gain modest. Reasoned.
- Risk: low to medium; common mixin target in structure mods.
- Proof: JFR allocation in a trial-chamber and ancient-city region; hash gate.
- Ports: 1.21.x and 1.20.1 have a similar method; line-level check needed.

### C1-09 Badlands bands sample noise per block, but the value is per column
- Where: `MaterialSystem#getBand` (LG/material/MaterialSystem.java:104-107), via LG/material/rule/BandlandsRule.java:17-19
- Problem: `clayBandsOffsetNoise.get(worldX, 0.0, worldZ)` does not depend on Y, but runs for each banded block in a column.
- Fix: cache the rounded offset in `MaterialRuleContext`, keyed on `lastUpdateXZ`.
- Exact because: same call, same arguments, same integer result.
- Thread: worker; the context belongs to one chunk task.
- Already covered by: nobody.
- Gain: clear in badlands, zero elsewhere. Reasoned.
- Risk: very low. Smallest patch in this list.
- Proof: ms per chunk in a badlands region; hash gate.
- Ports: 1.21.x and 1.20.1 have the same pattern in `SurfaceSystem#getBand`. UNVERIFIED line-level.

### C1-10 Beardifier tests every structure piece for every cell
- Where: `Beardifier#sampleVolume` and `#sampleValueUnchecked` (LG/Beardifier.java:112-136, 143-182)
- Problem: inside the affected box, each cell loops over all rigid pieces and all junctions. Most are out of range and add exactly 0.
- Fix: for each (x, z) column build the short list of pieces and junctions in horizontal reach, in the original order, and run the Y loop over it. Junction reach is the 24-wide kernel (:189-200); bury reach is where distance squared is at least 36 (:184-187).
- Exact because: skipped terms return `0.0F`, the sum starts at `+0.0F`, and the order of the remaining additions is unchanged.
- Thread: worker.
- Already covered by: partly. C2ME `MixinStructureWeightSampler` replaces the per-cell method; a per-column cull was not seen in it, but its full body was not studied.
- Gain: medium in villages and ancient cities, zero elsewhere.
- Risk: conflicts with the C2ME mixin. Hook `sampleVolume`, not the method C2ME replaces, and test both ways.
- Proof: ms per chunk over a village cluster; hash gate with C2ME on and off.
- Ports: 1.21.x and 1.20.1 have a Beardifier with a different per-point interface.

### C1-11 The same column is computed twice above and at the surface
- Where: `NoiseChunk#findColumnMaxY` (LG/NoiseChunk.java:71-86), `#prepareColumn` (:104-129), `Aquifer#computeSubstance` (LG/Aquifer.java:221-363)
- Problem: finding the top runs `computeSubstance` down through all air. `prepareColumn` then runs it again from the bottom up to the top, refilling the entire column array with air first (:107).
- Fix (refines W6): (a) once below, when the aquifer is disabled or the Y is above `skipSamplingAboveY`, test density and the global fluid directly rather than through the full call; (b) clear only up to the previous column's top.
- Exact because: (a) must mirror the early exit already in `computeSubstance`; (b) all cells above the previous top are still air. `SurfaceExtensions` can write above the top in eroded badlands, but `NoiseColumn#setNonEmptyBlock` raises `topIndexY` when it does (LG/NoiseColumn.java:61-69), so reading `topIndexY` before the reset gives the real highest write.
- Thread: worker.
- Already covered by: partly; C2ME rewrites the aquifer, so (a) may gain little with it.
- Gain: small to medium; tall air columns benefit. Guess.
- Risk: (b) is wrong if a mod writes `blocks` directly.
- Proof: hash gate including eroded badlands and frozen ocean.
- Ports: 26.4 as read.

### C1-12 Ore veins fill two full-chunk volumes even where veins cannot exist
- Where: `OreVeinRule#compile` (LG/material/rule/OreVeinRule.java:46-70); prefill in LG/material/MaterialRuleContext.java:206-217, 346-351
- Problem: density and richness are sampled for the whole chunk volume at compile time. Vein ranges are only Y 0..50 and -60..-8 (:78-79). Richness is needed only when density is above 0 and a random draw passes.
- Fix: make the richness prefill lazy: fill it on the first read. Many chunks have no vein and would then never fill it.
- Exact because: the same `sampleVolume` call runs later with the same arguments, so every value is identical. Do **not** switch to `sampleValue`: scalar and volume noise can round differently. For the same reason, shrinking the volume to the vein's Y range needs its own proof.
- Thread: worker.
- Already covered by: nobody; C2ME dedups the map only.
- Gain: up to one volume per vein type in chunks without that vein. Reasoned; depends on how costly the richness function is.
- Risk: low.
- Proof: count skipped fills per 1000 chunks; hash gate.
- Ports: 26.4 only as read.

### C1-13 Structure placement re-rolls the same grid cell for each chunk
- Where: `RandomSpreadStructurePlacement#getPotentialStructureChunk` (LG/structure/placement/RandomSpreadStructurePlacement.java:67-82), called through `ChunkGenerator#createStructures` (LV/chunk/ChunkGenerator.java:524-535)
- Problem: each new chunk asks every structure set, and each ask creates two RNG objects and a `ChunkPos`. The answer is the same for the whole grid cell (spacing x spacing chunks). An exclusion zone repeats this over a square of chunks (LV/chunk/ChunkGeneratorStructureState.java:206-218).
- Fix: a small per-placement cache from (seed, gridX, gridZ) to the packed chunk position. For exclusion zones, visit grid cells rather than chunks when the other placement is a random spread without extra reducers.
- Exact because: fresh RNG per call, pure function of the key.
- Thread: calling thread of `createStructures`; use a thread-safe cell such as an immutable record in a volatile field.
- Already covered by: nobody.
- Gain: tiny in vanilla; useful with 100+ structure sets (Sunflower MC). Reasoned.
- Risk: low. Datapack reload creates new placement objects, so the cache dies with them.
- Proof: ns per chunk in the filter with 20 and 200 sets.
- Ports: 1.21.x, 1.20.1.

### C1-14 Structure references: 289 chunk lookups, almost all empty
- Where: `ChunkGenerator#createReferences` (LV/chunk/ChunkGenerator.java:573-605); `WorldGenRegion#getChunk` (net/minecraft/server/level/WorldGenRegion.java:125-153)
- Problem: for each chunk, 289 neighbour lookups with distance and dependency checks, then a map view and iterator, for chunks that mostly hold no starts.
- Fix: check for an empty start map before creating the iterator, and read neighbours from the region's chunk cache directly. Refines W10.
- Exact because: empty maps add no references; order of the rest is unchanged.
- Thread: worker or the chunk system's calling thread.
- Already covered by: nobody for the loop; C2ME touches `WorldGenRegion` for other reasons.
- Gain: small. Reasoned.
- Risk: low, but keep the vanilla missing-chunk crash path.
- Proof: JFR time in the structure-references step.
- Ports: 1.21.x, 1.20.1.

### C1-15 StructureCheck grows without limit and can block the server thread
- Where: `StructureCheck` (LG/structure/StructureCheck.java:47-48, 86-88, 122-142, 160-164); `ChunkGenerator#getNearestGeneratedStructure` (LV/chunk/ChunkGenerator.java:295-354)
- Problem: `loadedChunks` and `featureChecks` are never trimmed, while the third set has a cap of 131072. Storing results walks every per-structure map. A lookup of an unknown chunk joins a disk scan (:125), and `/locate`, explorer maps and dolphins run this on the server thread.
- Fix: cap both maps the way the third is capped: they are caches and can be rebuilt. For the stall, start the disk scans for one search ring together, then read the results in the original order.
- Exact because: search order and answers are unchanged; only IO timing changes.
- Thread: server; only the reads go to the IO pool. The reply must stay in the same call, because loot and trades use it at once.
- Already covered by: C2ME makes the maps thread-safe; no perf or size fix found.
- Gain: avoids slow memory growth on long sessions; shorter `/locate` stalls. Reasoned.
- Risk: medium: C2ME redirects inside this class. Capping `loadedChunks` must not turn into reading stale disk data for a chunk that is loaded; check this case first.
- Proof: map sizes after a 10,000-chunk flight; `/locate` ms cold.
- Ports: 1.21.x, 1.20.1.

### C1-16 CarvingMask is allocated full size and filtered bit by bit
- Where: `CarvingMask` (LV/chunk/CarvingMask.java:12-17, 42-58, 60-85); created eagerly at LG/NoiseBasedChunkGenerator.java:187
- Problem: a bit set of 256 x height exists even if nothing is carved. 256 `Column` objects are made per carved chunk. `applyFilter` visits every bit.
- Fix: create the bit set on the first `carve`; walk with `nextSetBit` in `applyFilter`; reuse one column view. Refines W8.
- Exact because: same bits set and cleared. The filter only runs on set bits already.
- Thread: worker.
- Already covered by: nobody.
- Gain: about 12 KB per chunk plus small objects. Filter gain applies only to old worlds being blended.
- Risk: low.
- Proof: JFR allocation per 1000 chunks.
- Ports: older versions have a similar class; UNVERIFIED.

### C1-17 Columns look up the section for every block written
- Where: `ChunkTerrainBuilder#setBlock` (LG/ChunkTerrainBuilder.java:222-225), called from `fillColumn` (:132-220)
- Problem: writes go straight down a column, but each finds its section again.
- Fix: keep the current section and its base Y as locals and change them on a 16-block edge. Refines W4.
- Exact because: same state, same order, same section.
- Thread: worker; sections are already acquired in `fillChunk` (:55-57).
- Already covered by: nobody found.
- Gain: small per block, up to about 98,000 blocks per chunk. Reasoned.
- Risk: low; needs a mixin in the middle of a hot method.
- Proof: JMH-style microbench plus ms per chunk.
- Ports: 26.4 as read.

### C1-18 Lazy conditions store a boxed, nullable Boolean
- Where: `MaterialRuleContext.LazyXZCondition` and `.LazyYCondition` (LG/material/MaterialRuleContext.java:271-327)
- Problem: each cached test reads a `Boolean` reference, null-checks and unboxes it. `Boolean.valueOf` does not allocate, so this is pointer chasing, not garbage.
- Fix: a primitive `boolean`. The null check can never fire once `lastUpdate` matches.
- Exact because: same value.
- Thread: worker.
- Already covered by: nobody.
- Gain: very small; do it only together with C1-01.
- Risk: low.
- Proof: folded into the C1-01 run.
- Ports: older `SurfaceRules` uses the same pattern.

### C1-19 Double block read per position in tree height checks
- Where: `TreeFeature#getMaxFreeTreeHeight` (LG/feature/TreeFeature.java:130-147, line :139)
- Problem: `isFree` and `isVine` each read the same block through `WorldGenRegion`, whose `getChunk` does distance and dependency checks each time.
- Fix: read the state once and test both on it.
- Exact because: nothing writes between the two reads.
- Thread: worker.
- Already covered by: nobody by class name.
- Gain: small; dense forests only.
- Risk: low; skip if a mod overrides `isFree`. Do **not** replace the four `HashSet<BlockPos>` in `place` (:155-211): their iteration order feeds later steps.
- Proof: features ms per chunk in dark forest and jungle; hash gate.
- Ports: 1.21.x, 1.20.1 similar; UNVERIFIED.

### C1-20 WorldGenRegion resolves the chunk again on every block access
- Where: `WorldGenRegion#getChunk`, `#getBlockState`, `#setBlock` (net/minecraft/server/level/WorldGenRegion.java:125-153, 162-167, 313-352)
- Problem: feature code reads many blocks in the same chunk; every access repeats distance, dependency and cache lookups.
- Fix: remember the last chunk and its x/z for the default status request used by block reads.
- Exact because: a chunk reference inside one region should not change during a step. That is an assumption: confirm that `replaceProtoChunk` cannot swap it mid-step.
- Thread: region belongs to one worker task; with C2ME, check whether it can be shared.
- Already covered by: C2ME has mixins on this class; whether they include such a cache is UNVERIFIED.
- Gain: potentially the widest feature-step win, but unknown with C2ME.
- Risk: medium (C2ME overlap).
- Proof: read the C2ME mixin first; then features ms per chunk.
- Ports: 1.21.x, 1.20.1.

### C1-21 Old structure templates are data-fixed on every launch
- Where: `TemplateSource` (LG/structure/templatesystem/loader/TemplateSource.java:81); `StructureTemplateManager` (LG/structure/templatesystem/StructureTemplateManager.java:48, 87-89)
- Problem: each template load runs the data fixer, and does so with file IO inside `ConcurrentHashMap.computeIfAbsent`, so other workers can wait on the same map bin.
- Fix: cache upgraded NBT on disk by content hash and data version. Load outside the map, then `putIfAbsent`.
- Exact because: same fixer output for the same input bytes and version.
- Thread: worker or IO.
- Already covered by: nobody on 26.4.
- Gain: little for vanilla templates if they are already current (UNVERIFIED); more for modded packs.
- Risk: low; invalidate on version change. A mod that patches the fixer changes the output, so add the mod list to the key.
- Proof: count and ms of fixer calls during the first 5 minutes in the 1.21.1 pack.
- Ports: 1.21.1 is the main target.

## Looked at and not recommended
- **Skipping an extra save while joining singleplayer:** not a real cost. `paused` starts as `true` (net/minecraft/client/server/IntegratedServer.java:60), so the "Saving and pausing game" branch (:134-139) does not run before the first player joins.
- **Batched 2D surface noise (old W3b):** scalar `PerlinNoise.get` adds `(x + y) + z`, the volume path adds `(x + z) + y` (LG/synth/PerlinNoise.java:128, 153). Float results can differ, so it is not bit-exact.
- **Faster or batched stronghold biome search:** see C1-04; cache the result instead.
- **De-duplicating weighted jigsaw entries:** changes RNG draws.
- **`CountOnEveryLayerPlacement` count hoisting:** it samples the count in the loop condition (`i < count.sample(random)`, LG/placement/CountOnEveryLayerPlacement.java:37). That is an RNG draw per iteration and must stay.
- **Climate tree `lastResult`:** for exact distance ties the answer can depend on the previous lookup on that thread (LV/biome/Climate.java:285). This is a vanilla quirk; any reordering or batching of biome lookups must respect it.

## Check of `web-1-worldgen-chunks.md` against the source

| Claim | Verdict | Evidence |
|---|---|---|
| Preface: no decompiled tree exists | WRONG now | the tree is at `mcsrc\26.4` |
| W1-01 free-space test is a VoxelShape join that grows | CONFIRMED | JigsawPlacement.java:152, 453-455, 466-470 |
| W1-01 weighted entries are expanded and retried | CONFIRMED | StructureTemplatePool.java:50-58, 111-113; JigsawPlacement.java:370-383 |
| W1-01 whole template goes through processors per chunk | PARTLY | clipped before processors unless one needs the entire piece; positions are still built for all blocks (StructureTemplate.java:457-470) |
| W1-02 density tree is interpreted | PARTLY | compiled to sampler objects, still a tree of virtual calls (DensityFunctionCompiler.java:60-90) |
| W1-02 shipped C2ME jar has no DFC module | CONFIRMED | nested jar listing |
| W1-03 `SurfaceRules` replaced on 26.4 | CONFIRMED | `LG/material/*`. "N/A" is too strong: the same waste remains in a new form (C1-01) |
| W1-04 ring positions recomputed each load | CONFIRMED | ChunkGeneratorStructureState.java:98-178; ServerLevel.java:270 |
| W1-04 templates data-fixed each run | CONFIRMED that the fixer is called | TemplateSource.java:81; real cost for current templates unknown |
| W1-05 repeated sorting in the Climate tree build | CONFIRMED | Climate.java:311-372 |
| W1-05 `HolderHolder` overhead | PARTLY | inlined when compiled |
| W1-05 `mapAll` per `NoiseChunk` | WRONG for 26.4 | no `mapAll(` in the tree; NoiseChunk.java:30-69 |
| W1-06 singleplayer cannot choose LZ4 | CONFIRMED, wrong lines | RegionFileVersion.java:29-46, 77-88; only caller server/Main.java:114 |
| W1-07 longs copied one at a time | CONFIRMED, lines differ | FriendlyByteBuf.java:262-266, 286-292; PalettedContainer.java:206, 403 |
| W1-08 wait loop busy-spins | PARTLY | it yields and parks 0.1 ms (BlockableEventLoop.java:151-153), with frames at 60 Hz (Minecraft.java:2107-2118) |
| W1-08 server ticks compete with joining | PARTLY | paused while no player is in (IntegratedServer.java:132); the time after that was not traced |
| W1-09 holders keep the `ProtoChunk` | PARTLY | futures are swapped to an `ImposterProtoChunk` (GenerationChunkHolder.java:104-119; ChunkStatusTasks.java:226), which itself stays. Other holders and C2ME's own chunk system UNVERIFIED |
| W1-10 ScalableLux is behind | not checked | not a source claim |

## What was read
Opened for this report: `NoiseBasedChunkGenerator`, `ChunkTerrainBuilder`, `NoiseChunk`, `NoiseColumn`, `Aquifer`, `Beardifier`, `Heightmap`, `RandomState`, most of `material/*`, the density compiler, contexts and main ops, `NoiseFunction`, `PerlinNoise`, `NormalNoise`, `CarvingMask` and all carvers, `ChunkGenerator`, `ChunkGeneratorStructureState`, structure placements, `Structure`, `StructureStart`, `StructureCheck`, `StructureManager`, jigsaw code, `StructureTemplate` and its manager, `BiomeSource`, `MultiNoiseBiomeSource`, `Climate`, `BiomeManager`, `WorldGenRegion`, main placement modifiers, and `TreeFeature`, `OreFeature`, `SnowAndFreezeFeature`. Some were read in ranges, not end to end.

**Not read:** `BlendedNoise`, `NoiseStack` and `GradientNoise` in full, `DomainWarpFunction`, `CacheFunction`, `Blender`, `SurfaceExtensions` in full, `NoiseSpawnFinder`, `FeatureSorter`, `WorldgenRandom` and Xoroshiro internals, most other features (geode, lake, vegetation, dripstone), trunk and foliage placers, most template loaders, and the mansion, monument, stronghold and mineshaft piece builders. Older game versions were not opened, so "Ports" lines are from general knowledge and need a check before work starts.

## Top 10

Order weighs gain against risk, so it differs slightly from the finding numbers.

| # | ID | Gain | Risk | Effort |
|---|---|---|---|---|
| 1 | C1-01 fold the material rule tree | medium-high, all overworld chunks (reasoned) | low | M |
| 2 | C1-02 cheap height query plus memo | high per structure start | low-medium | S (step 1), M (memo) |
| 3 | C1-04 save stronghold rings | high at world open, warm loads only | low-medium (cache key) | M |
| 4 | C1-03 box test for jigsaw layout | high for big structures and modded packs | medium | M |
| 5 | C1-05 carver start cache | small-medium, all overworld chunks | low | M |
| 6 | C1-12 lazy ore richness volume | small-medium, all overworld chunks | low | S |
| 7 | C1-09 badlands offset per column | medium, badlands only | very low | S |
| 8 | C1-08 template bounds before allocation | small-medium near structures | low-medium | M |
| 9 | C1-10 Beardifier column cull | medium near structures | medium (C2ME) | M |
| 10 | C1-07 Min/Max early exit | unknown; count first | low | S |

C1-06 and C1-20 could rank higher, but each has an open question (rounding, C2ME overlap) to settle first.
