# Check of gemini-1-worldgen-chunks.md

Checked against the decompiled 26.4 source, C2ME 0.4.2-alpha.0.159 and Lithium 0.27.1. By reading only: nothing was built, run or measured. C2ME defaults assumed: `asyncSerialization`, `optimizeAquifer` and native acceleration are all on by default; natives also need the native library to load.

Result: 5 CONFIRMED, 5 PARTLY, 2 WRONG. Paths are under `net/minecraft/`.

| ID | Claim | Verdict | Correct file:line | Fix safety | Duplicate of |
|---|---|---|---|---|---|
| G1-01 | WorldGenRegion eagerly builds an attribute system every step | CONFIRMED | `server/level/WorldGenRegion.java:85-104` (build :103, getter :547-549); `world/level/chunk/status/ChunkStatusTasks.java:85, 94, 129, 161, 204`; `world/attribute/EnvironmentAttributeSystem.java:68-97` | Lazy build SAFE; skipping the region in NOISE_BIOMES NEEDS-CARE | Gemini-only |
| G1-02 | Biome upscaling repeats corner lookups for every block | CONFIRMED | `CachedChunkBiomeResolver.java:27-56, 83-95, 140-203` | NEEDS-CARE (float order, palette order) | Gemini-only |
| G1-03 | Biome fill allocates targets, search arrays and buffers | PARTLY | `world/level/biome/MultiNoiseBiomeSource.java:67-97`; `Climate.java:29-40, 285, 425-430` | NEEDS-CARE (buffer lifetime, lookup order) | Gemini-only (buffer half) |
| G1-04 | Aquifer allocates a MutableDouble for each block | WRONG (moot with C2ME) | `world/level/levelgen/Aquifer.java:317, 375-437` | SAFE, but no use on 26.4 | Gemini-only |
| G1-05 | Region files do needless deletes and fsyncs | CONFIRMED | `world/level/chunk/storage/RegionFile.java:305, 312` (delete), `:311, 337-340` (header), `:355-365` (close) | Delete skip SAFE; fsync skip NEEDS-CARE | Delete: C2-03. Fsync: Gemini-only |
| G1-06 | Main thread joins reads and encodes POI data | PARTLY | `server/level/ChunkMap.java:779-801` (join :786); `SectionStorage.java:236-274`; `PoiManager.java:252-279` | NEEDS-CARE (write/read order, scan order) | Scan: C2-10. POI encode: Gemini-only |
| G1-07 | Carver tests every Y and allocates per neighbour | CONFIRMED | `WorldCarver.java:26-67`; `CaveWorldCarver.java:222-224`; `CarvingMask.java:37-85`; `NoiseBasedChunkGenerator.java:189-215` | NEEDS-CARE (exact bounds, caves only) | C1-05, C1-16, old W8. Range set: Gemini-only |
| G1-08 | Lazy surface conditions box Booleans, columns allocate | PARTLY | `MaterialRuleContext.java:271-327`; `ChunkTerrainBuilder.java:78-82, 100-129` | SAFE, tiny gain | C1-18 |
| G1-09 | Long boxing in structures, scratch arrays in ores | PARTLY | `world/level/StructureManager.java:76`; `OreFeature.java:80, 129-132, 210` | SAFE if scratch arrays are fully reset | Gemini-only |
| G1-10 | Chunk sender boxes Longs and uses streams | CONFIRMED (small) | `server/network/PlayerChunkSender.java:86-112`; `ClientboundLevelChunkPacketData.java:45-49` | SAFE (server to client only) | Old S2 (same method) |
| G1-11 | Throwaway biome containers and 4096-entry repacking | WRONG | `NoiseBiomeChunk.java:28`; `PalettedContainer.java:268-294` | SAFE, but almost no use | Gemini-only |
| G1-12 | Structure step builds sampler and stream always | PARTLY | `world/level/chunk/ChunkGenerator.java:524-541, 553`; `server/level/ChunkTaskDispatcher.java:90-95` | SAFE, tiny gain | Near C1-13 |

## What is off

**G1-01 (care on the second half).** `Blender.of` is the only use of the region in NOISE_BIOMES. But C2ME redirects the `isOldChunkAround` call inside `Blender.of` to a flag on the proto chunk (`MixinBlender`). Calling `chunkMap.isOldChunkAround` directly would bypass that, so keep the region and make only the attribute system lazy. The system itself cannot be cached per level, because its layers capture the region. Only the list of attribute keys can.

**G1-02 (care).** The gain is real and nothing shipped covers it: C2ME's `MixinBiomeAccess` targets `BiomeManager`, not this class. Conditions for identical output:
- Keep the sum order `(x*x + y*y) + z*z`. Do not precompute `x*x + z*z`.
- Keep the strict `>` and corner order 0 to 7.
- Call `idFor` lazily, in the original x, z, y visit order, so palette order and saved/sent bytes do not change.
- Clear pooled `Holder` arrays, or they keep an old world's registries alive.

**G1-03.** The six unpooled buffers (about 36 KB per chunk) are real. The tree-search half, including `long[7]`, is moot with C2ME natives: `MixinMultiNoiseUtilEntries` wraps `findValueIndex` and calls native code. Whether the JIT already removes `TargetPoint` is UNVERIFIED. The returned lambda captures the buffers, so they may only be released after the section fill, and reused buffers must be fully overwritten. Keep the lookup order: without natives, ties depend on the thread's last result.

**G1-04.** The allocation is in the vanilla code. C2ME's `MixinAquiferSamplerImpl` overwrites `computeSubstance` completely and uses a field instead. Only useful on a version or setup without C2ME.

**G1-05 (care on the fsync half).** Skipping the delete when the old entry is not exactly one sector is correct, because external stubs always take one sector. The gain is overstated: most POI and entity entries are one sector and would still do the system call. For the fsync skip, set the dirty flag inside `write` and `clear` (C2ME calls `write` through an invoker), make it thread-safe, and count a newly created file as dirty. The cost of flushing a clean file on Windows is UNVERIFIED.

**G1-06.** Three separate claims:
- The `join()` is real in vanilla, but moot with C2ME (per code-2, C2ME always takes the full-chunk path).
- The POI encode on the server thread is real and still there with C2ME, whose `SectionStorage` mixins only change `tryRead` and add unloading. `PoiSection.pack()` gives an immutable snapshot, so encoding elsewhere can work. A read that follows must still see the pending write.
- The POI scan does not run on every load. It needs a POI state in the palette and a missing or invalid POI section. Gemini's loop order is wrong: vanilla goes x fastest, then y, then z. POI record order can affect villagers, so that must be kept.

**G1-07 (care).** Three parts repeat Claude findings. The new part is computing the Y range once and calling `BitSet.set(from, to)`. It works for caves only, since canyons change width per Y. The lower bound is exclusive (`worldY > minY`). Check both ends with the exact original expression, and use the old loop for zero, negative or NaN radii and for outputs that are not a `CarvingMask`.

**G1-08.** `Boolean.valueOf` returns shared objects and never allocates, so there is no garbage to remove, only a null check and a pointer load. The `BlockColumn` allocation is real but only for frozen ocean columns.

**G1-09.** The boxing call is real, but the JIT may already remove it (UNVERIFIED). The ore arrays are real and not covered: C2ME's `MixinOreFeature` is an empty class in this build.

**G1-10 (overstated).** The `Stream<Long>` is only on the non-memory branch, and the code runs only when chunks are waiting to be sent. The EnumMap idea changes nothing that matters.

**G1-11.** Both halves fail.
- `Arrays.fill(result, containerFactory.createForNoiseBiomes())` evaluates its argument once. It is one shared container per chunk, not one per section.
- Vanilla `pack` does repack 4096 entries for a single value, but Lithium's `chunk.serialization.PalettedContainerMixin` overwrites `pack` and returns early when the palette has one entry.

**G1-12.** The stream is real. The sampler is not built every time: only when the chunk has possible structure sets (:536-541). C2ME replaces the chunk scheduling, so the dispatcher part is moot.

## "Safe to Make Async" list

| # | Item | Verdict | Safety |
|---|---|---|---|
| 1 | POI encode in `SectionStorage` | CONFIRMED (G1-06) | NEEDS-CARE: write/read order |
| 2 | Structure unpacking (`SerializableChunkData.java:328-329, 572-622`) | Moot: C2ME's `ReadFromDiskAsync` runs `read` off the main thread | NEEDS-CARE without C2ME: template manager access |
| 3 | `isExistingChunkFull` status check | Moot with C2ME (G1-06) | NEEDS-CARE without C2ME: must see pending writes |
| 4 | `generateStructureReferences` | WRONG: vanilla already runs it on the worldgen executor (`ChunkMap.java:182-183, 656-661`) | Nothing to do |
| 5 | Chunk packet building | CONFIRMED on the server thread (see C2-06) | UNSAFE without a snapshot: blocks and light can change during the read |

## Gemini-only findings worth keeping

1. **G1-02**, the best one. 3,528 holders plus 10,584 doubles (about 85 KB) are handled per chunk, and parent coordinates are constant within each cell. Test: compare biome sections byte for byte on fixed seeds.
2. **G1-01, lazy attribute system only.** Small, low risk, on every region-building step. Use a volatile field.
3. **G1-07, Y range set for caves.** Test: identical carving masks against the old loop, including odd datapack radii.
4. **G1-06, POI encode off the server thread.** Helps autosave in worlds with many villages. Needs the most thread checking.
5. **G1-03, buffer reuse only.** About 36 KB less garbage per chunk.
6. **G1-05, no fsync on a clean close.** Measure the cost first.
7. **G1-09, ore scratch arrays and `nextLong()`.** Low risk, small gain.

Drop G1-04 and G1-11 for 26.4. G1-08, G1-10 and G1-12 are too small to do alone.
