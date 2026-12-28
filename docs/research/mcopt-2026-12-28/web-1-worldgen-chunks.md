# W1: what the community found about chunk generation, chunk system, light and chunk IO

Date 2026-12-28. Sources are shallow clones / web pages read on this day. No builds, no game runs.

Note: the decompiled tree named in BRIEF.md (`C:\Users\Administrator\lads-qa-ab\mcsrc\26.4\`) does not exist. Vanilla 26.4 line numbers below come from partial decompiles in `%LOCALAPPDATA%\Temp\lads-research-chunks` / `lads-research-worldgen\mc`, and `javap` on the loom `minecraft-merged-deobf-26.4.jar`.

Prior research already has (not repeated as findings): section heightmap, feature cache, material buffer pool (done); air-skip fillColumn, findColumnMaxY, biome column resolver, CarvingMask pool, upscaler scratch, startsForStructure, client light/palette/pre-parse items (proposed, not done).

## Findings (gaps: not covered by a mod we ship on 26.4)

### W1-01 Jigsaw structure layout and template placement (Structure Layout Optimizer)
- Where: `JigsawPlacement` / `JigsawPlacement.Placer`, `SinglePoolElement`, `StructureTemplate`, `StructureTemplate.Palette`. https://github.com/TelepathicGrunt/StructureLayoutOptimizer (branch 26.1, 7793bdb, 2026-12-19)
- Problem: (README) free-space test is a `VoxelShape` join that compares all vertices and grows with piece count; weighted pools are expanded into duplicate entries that are each retried; a whole NBT template is run through processors for every chunk it touches.
- Fix: box octree for piece intersection; skip blocked jigsaws and already-rejected pool elements; bounds-check before processors (off when a processor overrides `finalizeProcessing`); compact palette for cached templates.
- Thread: worker (STRUCTURE_STARTS, FEATURES). No render change.
- Already covered by: nobody. 1.1.8+26.4-fabric is on Modrinth (2026-12-22); it needs Fabric API and one other library (project id M1953qlQ).
- Gain: no numbers in README (UNVERIFIED). Matters most with many jigsaw structures: Sunflower MC pack (1.21.1) first.
- Risk: MIT, code reusable. Layout parity kept by default; `deduplicateShuffledTemplatePoolElementList` (default false) breaks it, keep off. Author says the priority-sort change "might" reorder jigsaws, none seen: needs a hash test. No network.
- Proof: same seed, pregen a village/ancient-city/trial-chamber set with and without; compare chunk hashes and ms in STRUCTURE_STARTS + FEATURES.
- Ports: mod has builds for 1.20.1, 1.21.x, 26.x. 1.8.9 n/a (no jigsaw).

### W1-02 Density function compiler (C2ME DFC) is off and missing from the build we ship
- Where: module `c2me-opts-dfc`, https://github.com/RelativityMC/C2ME-fabric (dev/26.4.1, f8ff377)
- Problem: the density tree is interpreted. The shipped `c2me-fabric-mc26.4-0.4.2-alpha.0.159.jar` has no `opts-dfc` module. Modrinth changelog "restore dfc in 26.3" appears in 0.134+26.3 and 0.169+26.4.1-rc-4.
- Fix: move to a build that contains it and A/B `vanillaWorldGenOptimizations.useDensityFunctionCompiler=true` (default false). Newest, 0.4.2-alpha.0.175, lists 26.4.1 only, so this waits for a 26.4.1 profile or a 26.4 backport.
- Thread: worker.
- Already covered by: C2ME (only as an opt-in in newer builds). This is not our own compiler (ruled out earlier).
- Gain: unmeasured here; no published 26.x number found.
- Risk: determinism must be proven by hash; C2ME is alpha.
- Proof: `WorldGenHashTest26`, 3072 chunks, on/off, per dimension.
- Ports: 26.3+ per changelog; older branches UNVERIFIED.

### W1-03 Surface-rule biome condition hoisting (Sunflower / 1.20.1 only)
- Where: `SurfaceRules$Context`, `SurfaceSystem`; ModernFix `perf/optimize_surface_rules/*` https://github.com/embeddedt/ModernFix
- Problem: biome conditions are re-tested per block inside the rule tree; datapack stacks (Terralith class) make the tree large.
- Fix: hoist biome conditions so branches that cannot match the column's biomes are pruned.
- Thread: worker.
- Already covered by: N/A on 26.4 (`SurfaceRules` replaced by `levelgen.material.*`). On 1.21.1 only if ModernFix is in that pack (UNVERIFIED).
- Gain: no number found.
- Risk: LGPL-3.0. Output meant to be identical; verify by hash with the pack's datapacks.
- Proof: pregen hash + time on the 1.21.1 pack.
- Ports: 1.21.1, 1.20.1.

### W1-04 World-load stalls: stronghold ring positions and structure template DFU
- Where: `ConcentricRingsStructurePlacement` / `ChunkGeneratorStructureState`; `StructureTemplateManager`. ModernFix `perf/cache_strongholds`, `perf/cache_upgraded_structures`.
- Problem: ring positions are recomputed with biome searches on every world load; templates saved in an old data version are data-fixed again each run.
- Fix: persist ring positions keyed by seed + generator; cache upgraded template NBT on disk. Related idea: Leaf 0096 runs ring futures earlier (GPL, idea only).
- Thread: worker; only the disk cache write is IO.
- Already covered by: nobody (ModernFix not shipped on 26.4).
- Gain: saves seconds of worker load right after join (reasoned, unmeasured); DFU part mainly helps modded packs.
- Risk: stale cache if datapacks change: key on their hash. LGPL-3.0. Identical output.
- Proof: time from "Start" to all ring futures done, cold vs warm; `/locate stronghold` identical.
- Ports: ModernFix has 26.1.2, 1.21.1, 1.20.1 versions of the structure cache family (per-version presence of each package UNVERIFIED).

### W1-05 Climate RTree build and `mapAll` allocations
- Where: `Climate$RTree` build, `DensityFunctions$HolderHolder`, spline coordinate, `NoiseChunk` mapAll. ModernFix `perf/worldgen_allocation/*`.
- Problem: repeated sorting while building the biome tree; new wrapper objects on every `mapAll` (one per `NoiseChunk`).
- Fix: same tree with less sorting; memoize identity remaps.
- Thread: worker / world load.
- Already covered by: partly C2ME `opts-allocs` (different sites); these sites: nobody on 26.4 (UNVERIFIED against every C2ME mixin). Same idea in Leaf "Reduce-worldgen-allocations" (that one targets the removed `SurfaceRules`).
- Gain: small (guess).
- Risk: tree order must be identical; LGPL-3.0.
- Proof: JFR allocation bytes per 1000 chunks; hash.
- Ports: 26.x, 1.21.1, 1.20.1.

### W1-06 Integrated server always writes deflate; LZ4 is in vanilla
- Where: `RegionFileVersion#configure` (RegionFileVersion.java:75, `VERSION_LZ4` :43, `DEFAULT` = deflate :105). In 26.4 only `net.minecraft.server.Main` references it among server classes, so singleplayer cannot choose.
- Problem: deflate costs far more CPU than LZ4 on every chunk save and load.
- Fix: option (default off) calling `RegionFileVersion.configure("lz4")` for the integrated server. Old chunks stay readable (version byte is per chunk).
- Thread: IO worker.
- Already covered by: nobody. C2ME's IO rewrite reads the region file's compression format (`C2MEStorageThread`), so it should honor it (UNVERIFIED in game).
- Gain: less save CPU, bigger files. Unmeasured; a user sample on Hacker News gives 998.9 MiB (lz4) vs 3583.0 MiB (none), https://news.ycombinator.com/item?id=44804406.
- Risk: bigger worlds; old third-party tools may not read LZ4. No change to world content.
- Proof: autosave + pregen CPU ms in compression (JFR), world size.
- Ports: versions that have `region-file-compression` (1.20.5+). Not 1.20.1 / 1.8.9.

### W1-07 Chunk section longs copied one at a time
- Where: `FriendlyByteBuf#readFixedSizeLongArray` / `#writeFixedSizeLongArray` (javap: loop of `ByteBuf.readLong/writeLong`); callers `PalettedContainer.java:220,405`. Idea: Leaf 0169 https://github.com/Winds-Studio/Leaf
- Problem: a bounds-checked call per long for every section sent and received. Section bytes are serialized even over the in-memory singleplayer connection.
- Fix: bulk copy through a `LongBuffer` view; wire bytes identical.
- Thread: read on main (chunk apply), write on server thread.
- Already covered by: nobody found (Lithium `chunk.serialization` covers palette packing, not this copy). C2ME UNVERIFIED.
- Gain: small; microseconds per chunk (reasoned). Cheap to do.
- Risk: bytes must be byte-identical (anti-ban: no packet change). Leaf is GPL: write our own. Keep fallback for composite buffers.
- Proof: microbench plus client chunk-apply time while flying.
- Ports: 1.20.1+; 1.8.9 differs.

### W1-08 Integrated server ticks and spins while the client is still joining
- Where: ModernFix `perf/suspend_integrated_server_during_load` (`MinecraftMixin`, `IntegratedServerMixin`, `PlayerListMixin`).
- Problem: server ticks compete with client join work; the world-load wait loop busy-spins.
- Fix: pause server ticking until the client is ready; park instead of spin.
- Thread: main + server.
- Already covered by: nobody on 26.4.
- Gain: faster join on low core counts (guess).
- Risk: changes when the first ticks happen relative to join (tick order per world is unchanged, but server-side mods may expect ticks). Integrated server only.
- Proof: time world click to first frame in world, 4-core limit.
- Ports: ModernFix versions above.

### W1-09 Proto chunks stay referenced after promotion (memory)
- Where: ModernFix `perf/release_protochunks`, `perf/compact_imposterprotochunks`.
- Problem: holders keep futures that retain `ProtoChunk` / `ImposterProtoChunk` data.
- Fix: drop them once the full chunk exists.
- Thread: server.
- Already covered by: unknown against C2ME's rewritten chunk system, which likely makes these mixins conflict or be unnecessary (UNVERIFIED).
- Gain: heap, not speed (unmeasured).
- Risk: late access crashes. Only after a heap dump shows retention.
- Proof: MAT retained size after a long flight.
- Ports: ModernFix versions above.

### W1-10 ScalableLux is nine builds behind
- Where: https://modrinth.com/mod/scalablelux (0.3.0-alpha.0.19+26.4, 2026-12-08; we ship 0.10).
- Problem / Fix: update and compare. Parallel lighting already on (`scalablelux.properties` `parallelism`, default cpus/3).
- Thread: worker. Already covered by: ScalableLux. Gain: unknown (changelogs not reviewed). Risk: alpha; light hash check. Proof: relight hash + pregen time. Ports: 26.x.

## Covered, rejected or idea-only

| Item | Verdict |
|---|---|
| C2ME 0.159 defaults | On: natives (AVX-512 off), aquifer / interpolation / structure-weight optimizations, IO rewrite, async serialization, allocs, threaded lighting, no-tick view distance, sync disk writes disabled. Off: DFC, GC-free serializer (EXPERIMENTAL and disabled by Architectury, which we ship), mid-tick tasks (-1). |
| C2ME parity | README "Vanilla parity": no intended behavior change by default, but vanilla itself varies run to run (MC-55596). `fluidPostProcessingToScheduledTick` / `filterFluidPostProcessing` are on by default and worth a fluid check. `delayFullChunkEvents` warns it breaks vanilla. License LGPL-3.0 except `opts-accel-opencl` (All Rights Reserved, GPU worldgen, not shipped). |
| C2ME and anti-ban | `ExtRenderDistance` payload is sent only when the server advertises the channel (`ClientExtNetworking` uses `canSend`). Vanilla servers get nothing. `enableExtRenderDistanceProtocol=false` is available for a strict profile. |
| Lithium 0.27 | Worldgen: only `gen.cached_generator_settings`; chunk: `no_locking`, `no_validation`, `palette`, `serialization`, `entity_class_groups`. |
| ModernFix `climate_column_cache` | Same idea as our proposed biome column resolver. LGPL-3.0, so its code is reusable. |
| ModernFix `flat_climate_search` / Moonrise `climate_rtree` | C2ME natives already hook `findValueIndex` on 26.4. |
| Moonrise / Starlight / Paper | GPL-3.0, conflicts with C2ME; ideas only. ScalableLux (LGPL-3.0) is the Starlight port we use. https://github.com/Tuinity/Moonrise |
| Folia, Canvas | Server region threading; GPL-3.0; changes threading contracts. Folia recommends 16+ cores. Not for a client. https://github.com/PaperMC/Folia |
| Leaf / Gale / Pufferfish | Chunk-access, noise and serialization patches overlap C2ME + Lithium. Gale patches GPL-3.0; Leaf inherits per patch. `ClientboundLightUpdatePacketData` rewrite (Leaf 0171, self-reported 333 to 19 us) is server packet build, little value for us. Leaf array-map structure maps change map iteration order: skip. |
| Noisium / Fast Noise | Noisium stops at 1.21.6. Fast Noise (MPL-2.0) replaces noise/biome/surface fill, self-reported 1.31x overworld, builds only up to 26.3 snapshots, overlaps C2ME. https://modrinth.com/mod/zfastnoise |
| "Faster Random" | No trustworthy source found (UNVERIFIED). Any RNG swap breaks seeds. |
| Linear region format | One zstd stream per region, about 50% smaller (author claim), whole region held in memory; vanilla and tools cannot read it. BSD-2 tools. Reject for player worlds. https://github.com/xymb-endcrystalme/LinearRegionFileFormatTools |
| Tectonic / Terralith | No authoritative benchmark. Third-party reports say these packs make noise fill the dominant cost (https://github.com/ObsidianMC/Obsidian/pull/692, a different server implementation) and that Y-only density functions get evaluated per block (PR #696). Treat as hints; profile the pack itself. |
| Chunk send/receive stutter | No root-cause analysis for current Sodium found. Sodium 0.7+ reworked meshing scheduling. Spreading mods (Driftload, LazyChunks) are workarounds. Client decode items are in the prior report (C4 to C7). |
| Mojang 26.3 / 26.4 | No changelog entry found that claims faster chunk generation. 26.3 changed density function data formats; 26.4 adds content. https://www.minecraft.net/en-us/article/minecraft-java-edition-26-4 |

## Ranked top 10

| Rank | ID | Gain | Risk | Effort |
|---|---|---|---|---|
| 1 | W1-01 Structure Layout Optimizer | Medium-high in structure-heavy packs (unmeasured) | Low-medium (hash test) | S |
| 2 | W1-02 C2ME DFC A/B | Possibly high | Medium (parity, alpha, 26.4.1 only) | S-M |
| 3 | W1-04 Stronghold + template cache | Medium, world load | Low-medium | M |
| 4 | W1-06 LZ4 option | Low-medium, save/load CPU | Low (bigger files) | S |
| 5 | W1-03 Surface-rule hoisting (pack) | Medium on 1.21.1 (unmeasured) | Medium | M |
| 6 | W1-10 ScalableLux update | Unknown | Low-medium | S |
| 7 | W1-07 Bulk long copy | Low | Low | S |
| 8 | W1-08 Hold server during join | Low-medium on weak CPUs | Medium | M |
| 9 | W1-05 Worldgen allocations | Low | Low-medium | S-M |
| 10 | W1-09 Release proto chunks | Memory only | Medium (C2ME conflict) | M |
