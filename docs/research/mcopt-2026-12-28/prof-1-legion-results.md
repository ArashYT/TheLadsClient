# PROF-1 results: Minecraft 26.4 (Lads Client) baseline profiles on arash-legion

Agent A1, 2026-12-28. Analysis only: no game launch, no code edit, no build, nothing deleted on Legion.
Input: `F:\LadsQA\work\mcopt\p1\out\` (`s1-1..3\startup.jfr`, `s23\s2.jfr`, `s23\s3.jfr`, logs, GC logs, frame CSVs). Setup: `prof-1-legion-setup.md`.

Machine: i7-9750H (6 cores / 12 threads), GTX 1660 Ti, Vulkan, 854x480, data on an HDD with a warm file cache, G1, heap 2-6 GB, render distance 16, simulation distance 8, 260 FPS limit setting, vsync off, spectator flight.

## 0. How far to trust the numbers

- ExecutionSample period is 10 ms, but JFR samples only a few Java threads each time. Shares **inside** one thread are good; shares between threads are approximate. CPU per thread comes from `jdk.ThreadCPULoad`.
- Sample counts (Java): worldgen flight 60223, saved-chunk flight 22979, startup 1000 + 1025 + 1027 = 3052, create 1223, rejoin **289**. Below about 30 samples a line is only a hint.
- "Leaf owner" = the mod that owns the first non-JDK frame. "On stack" = a frame of that mod is anywhere above. Our mod wraps `renderFrame`, so its "on stack" number (95 %) means nothing; leaf owner is the honest one.
- "Nearest subsystem = Fabric" on the render thread (and in startup) also collects Fabric loader/event dispatch frames, not only Fabric API work.
- The JFR clock ran 0.31 % slow against the GC log and the frame probe (fit over 79 GC pauses, max residual 0.5 ms). Frame/GC matching is corrected for this. The flight windows themselves can be off by up to 0.55 s (S2) and 0.26 s (S3) at the edges.
- One recording per flight, so no run-to-run spread for S2/S3. Startup has three runs.

## 1. Startup

| Run | Title ready | Machine CPU avg | JVM CPU | JIT compile time by the last reading | GC pauses | Allocated | Classes loaded |
|---|---|---|---|---|---|---|---|
| s1-1 | 17.89 s | 37.2 % | 36.5 % | 36.3 s | 306 ms (max 63.5) | 3384 MB | 40927 |
| s1-2 | 17.97 s | 43.1 % | 42.4 % | 39.0 s | 267 ms (max 59.2) | 3381 MB | 40994 |
| s1-3 | 17.49 s | 41.1 % | 35.8 % | 37.6 s | 325 ms (max 60.6) | 3356 MB | 41130 |

Other runs: warm-up 24.27 s, without JFR 18.70 s, s23 16.98 s. JFR therefore shows no visible slowdown, but one no-JFR run cannot prove that.

**Verdict: mostly limited by one thread.** The main thread uses about 0.83-0.85 core in the one 10-second CPU reading per run (taken at about 11 s). The game's worker pool is busy only in about 2 of the 17.5 seconds (resource reload), when the machine reaches 60-99 %. JIT threads use about 2 cores on average.

### Timeline (s1-1; the other two agree within about 1 s)

| Seconds | Phase | What the profile shows |
|---|---|---|
| 0-2.5 | JVM, Fabric loader, mod discovery (142 mods) | 0.9 s in one write to standard output; 0.13 s waiting for mod discovery |
| 2.5-6 | Mixin configs prepared | main busy, class count nearly flat (3.8k to 6.5k), machine 22-33 % |
| 6-7 | Class preloading by our boost agent | 10.5k to 23.3k classes in one second |
| 7-11 | Bootstrap: blocks, shapes, registries, class load | main busy alone, machine 24-40 % |
| 11-12.3 | Mod entrypoints | class count 33k to 37k |
| **12.3-14.1** | **Main thread waits** | voicechat config writes, then **1.31 s waiting for Xaero's Patreon web request**; machine 1-20 % |
| 14.1-15.3 | Vulkan instance, device, window | driver calls |
| 15-17 | Resource reload | workers busy (271 samples), machine up to 82 %; main blocked **0.65 s in a forced disk flush by sodium-extra** |
| 17-17.9 | Reload finish, title screen | main busy, machine 73 % |

### Main thread blocked, measured from event durations (ms)

| Cause | s1-1 | s1-2 | s1-3 | Owner |
|---|---|---|---|---|
| `Patreon.checkPatreon`, two web reads during mod init | 1310 | 1367 | 1472 | Xaero lib |
| `ConfigFileIO.writeBytesToTempFile`, forced flush | 653 | 307 | 1056 | sodium-extra |
| log4j to standard output, writes over 40 ms | 908 | 383 | 524 | log setup, see note |
| voicechat volume configs, writes over 40 ms | 306 | 121 | 136 | Simple Voice Chat |
| Mod discovery wait | 130 | 128 | 140 | Fabric loader |

- Together that is about 2.3-3.3 s of 17.5 s (13-19 %) in which more CPU would not help.
- The standard-output number may come from how the QA run redirects its output; check a normal launcher start before acting on it.
- The disk flushes ran on an HDD; an SSD should be faster. The Patreon wait depends on the network.

### Top 15 self time, all threads (3 runs, 3052 samples)

| % | n | Method |
|---|---|---|
| 3.96 | 121 | `TextureUtil.solidify` (workers) |
| 3.87 | 118 | ASM `ClassReader.readCode` (main) |
| 2.79 | 85 | `MessageDigest$Delegate.engineUpdate` |
| 1.77 | 54 | Lithium `VoxelShapeMatchesAnywhere.cuboidMatchesAnywhere` (main) |
| 1.64 | 50 | `NativeImage.computeTransparency` |
| 1.54 | 47 | `ZipFile$Source.getEntryPos` |
| 1.08 | 33 | `NativeImage.copyRect` |
| 0.98 | 30 | ASM `ClassReader.readUtf` |
| 0.82 | 25 | `MipmapGenerator.alphaTestCoverage` |
| 0.75 | 23 | `StringLatin1.replace` |
| 0.69 | 21 | `Objects.hashCode` |
| 0.62 | 19 | `HashMap.getNode` |
| 0.62 | 19 | `DiscreteVoxelShape.isFullWide` |
| 0.56 | 17 | `URLClassPath.getLoader` |
| 0.56 | 17 | `DigestBase.implCompressMultiBlock0` |

The profile is flat: no single method is worth more than 4 %.

### Inclusive groups (they overlap, do not add them up)

| Group | Main thread % (n of 1655) | All threads % (n of 3052) |
|---|---|---|
| Class loading through Fabric's Knot loader | **43.9** (727) | 28.2 (862) |
| `org.spongepowered` (mixin) | **40.1** (663) | 21.8 (666) |
| Mod entrypoints | 32.1 (531) | 17.4 (531) |
| `Bootstrap.bootStrap` | 29.2 (484) | 15.9 (484) |
| `org.objectweb.asm` | 19.5 (323) | 11.0 (335) |
| Mixin config preparation | 18.6 (308) | 10.1 (308) |
| Block state shape cache (`initCache`) | 14.0 (232) | 7.6 (232) |
| `Minecraft.<init>` | 13.4 (221) | 7.2 (221) |
| Mixin application | 11.1 (184) | 6.0 (184) |
| Datafixer / serialization | 9.5 (157) | 11.2 (343) |
| Resource reload | 6.6 (109) | **32.4** (988) |
| Lambda / class file generation | 5.6 (92) | 3.5 (106) |
| `java.util.zip` / zipfs | 4.2 (70) | 5.2 (158) |
| `com.mojang.blaze3d` | 3.1 (51) | 11.0 (335) |
| `net.minecraft.client.resources.model` | 2.7 (45) | 14.0 (427) |
| Atlas / stitcher / mipmaps | 2.4 (40) | 11.0 (336) |
| Fonts | 2.1 (35) | 4.0 (123) |
| `sun.nio` | 1.4 (23) | 2.2 (66) |
| Sounds | 0.2 (4) | 0.5 (16) |

Workers (883 samples): 99.5 % resource reload, of which models 43.3 %, atlas/mipmaps 33.5 %, fonts 10.0 %.

**Our mod:** leaf owner 4.4-5.3 % of all samples and 3.6-4.6 % of the main thread. It is on the stack in 24-34 % of all samples, mostly as a wrapper: `EnumValuesHook` sits around every mixin transform (15.3 % of main), and `ParallelMipmaps26` hosts vanilla mipmap work on workers (124 of 306 worker samples in s1-2, 42 of 306 in s1-3).

**JIT:** longest single method in s1-1 is `ClassReader.readCode`, 5.4 s of C2 time summed over its compilations. About 1200 deoptimizations per run.

**Not available for startup:** total class-load time (only counts and samples), and a full file-read list. JFR logged only reads over its threshold: 3.6 MB in total, nearly all from the game jar.

## 2. Worldgen flight (S2, 150 s)

63806 frames, avg 425.3 FPS, 1 % low 60.7, p50 1.72 ms, p99 9.90 ms, max 52.86 ms, 3 frames over 50 ms.

### Where the CPU goes

JVM 82.5 % of the machine, machine 86.5 %.

| Thread group | Cores used | Java samples | Share |
|---|---|---|---|
| 5 C2ME workers | 4.3 (about 0.86 each) | 36700 | 60.9 % |
| 6 Sodium builders | 1.9 | 12185 | 20.2 % |
| C2 JIT compiler | 1.65 | - | - |
| Render thread | 0.93 | 4692 | 7.8 % |
| Sodium async cull | 0.53 | 4363 | 7.2 % |
| Server thread | 0.26 | 1842 | 3.1 % |
| C2ME storage | 0.075 | - | - |
| Light thread | about 0 | - | - |

**Why generation lags the flight:** the 5 C2ME workers are nearly saturated on a machine that is itself 86 % busy. Nothing serial is the limit: the server thread uses 0.26 core and waited 52 s of the 150 s; lighting runs inside the C2ME workers (3.1 %). C2ME picked 5 workers by itself ("Global Executor Parallelism: 5"). Raising that number would mostly take CPU from the builders and the render thread, so cheaper generation is the better route.

### C2ME workers (36700 samples)

| Stage | % | | Nearest subsystem | % |
|---|---|---|---|---|
| Terrain (noise + aquifer + surface) | 55.6 | | Material / surface rules | 21.0 |
| Features | 11.7 | | Noise + density functions | 17.9 |
| C2ME scheduler | 8.9 | | Palette containers | 14.8 |
| Not assigned | 7.1 | | C2ME scheduling | 11.4 |
| Biomes | 6.3 | | Features | 6.5 |
| Chunk to NBT (saving) | 4.0 | | Aquifer | 6.2 |
| Light (ScalableLux) | 3.1 | | Biome lookup (Climate) | 5.8 |
| NBT IO | 1.7 | | Biome zoom | 3.3 |
| Structure starts + refs | 1.5 | | NBT / terrain fill | 2.1 / 2.0 |
| Chunk parse | 0.1 | | Structures / carvers / beardifier | 1.5 / 1.3 / 1.2 |

- `ChunkTerrainBuilder.fillChunk` 36.4 % inclusive, of which `SequenceRule` 24.5 % and `ConditionRule` 17.1 %. `NoiseChunk.<init>` 14.8 % (`sampleVolume` 9.7 %, `findColumnMaxY` 4.2 %).
- Top self time: `ConditionRule` lambda 8.2 %, `SequenceRule` lambda 5.5 %, Climate tree search 5.4 %, `PalettedContainer.get` 5.3 %, `LazyYCondition.test` 5.0 %, `getAndSet` 2.8 %, `DensityVolume.indexOfBlock` 2.7 %, `getFiddledDistance` 2.7 %, `Aquifer.computeSubstance` 2.6 %.
- Saving: 3.5 of the 4.0 % is the codec encode in `CompoundTag.store`. Compression shows up only in 224 native samples (mostly `Deflater`), so its share is not measured well.
- Owner: Minecraft 85.1 %, C2ME 10.5 %, Lithium 2.4 %, ScalableLux 0.7 %, our mod 0.12 %.

### Server thread (1842 samples)

Tick 48.2 %, tasks between ticks 46.7 %. Largest item: C2ME autosave (`c2me$runOneChunkAutoSave`) 27.8 %, with `getSaveSyncFuture` 16.5 % self. Ticket distance updates 16.1 %, entity ticks 14.7 %. Server tick length: 16.1 ms at the start, then about 4.5-9.8 ms.

### Render thread (4692 samples)

| Nearest subsystem | % | | Owner | % |
|---|---|---|---|---|
| Xaero minimap + world map | **26.0** | | Minecraft | 35.9 |
| Fabric event / hook dispatch | 16.7 | | Xaero | 20.1 |
| Sodium | 14.6 | | Sodium | 14.8 |
| Our mod | 8.6 | | Mojang libraries | 11.6 |
| blaze3d | 7.8 | | **Our mod** | **10.0** |
| Entities + entity rendering | 10.2 | | ScalableLux | 2.8 |
| Palettes | 4.1 | | Fabric API | 1.4 |
| ScalableLux | 3.5 | | C2ME | 1.3 |
| GUI | 3.4 | | Lithium | 0.8 |

- `GameRenderer.extract` 49.0 %: level extract 20.7 %, **Xaero world map `onRenderEnd` 17.7 %**, GUI 6.7 %. `GameRenderer.render` 30.8 %: level 17.8 %, GUI 9.9 %.
- The world map part is mostly `MapWriter` writing map tiles (14.3 %).
- Self time is flat: `HashMap.getNode` 3.3 %, `PalettedContainer.get` 2.8 %, Xaero `uploadTextures` 1.9 %.

**Our mod's share (leaf owner):**

| Thread | S2 | S3 |
|---|---|---|
| Render thread | **10.14 %** (476) | **8.54 %** (161) |
| Server thread | 0.27 % (5) | 0.45 % (3) |
| C2ME workers | 0.12 % (45) | 0.07 % (8) |
| Sodium builders | 0.07 % (8) | 0.02 % (1) |

Largest own items on the render thread (inclusive): HUD capture 6.3 %, our replay wrapper around `GuiRenderer` 3.9 % (includes the vanilla GUI work inside it), custom sky 0.7 %, crowd culling 0.7 %.

### Sodium threads

- Builders (12185): `LevelSlice.copyData` 37.9 %, of which **biome data 32.8 %** (`SimpleBitStorage.sodium$unpack` 20.2 % self, `Arrays.fill` 13.7 % self) and block data 5.1 %. `BlockRenderer.renderModel` 42.2 %, containing Fabric's `VanillaBlockModelPartEncoder.emitQuads` 35.0 %. `skipRendering` 11.2 % self.
- Async cull (4363): 100 % `OcclusionCuller`, with `intersectSlopes` 39.8 %.

### Allocation: 499 MB/s (74.8 GB in 150 s)

By thread: C2ME workers 58.3 %, **render thread 21.0 %**, builders 7.0 %, async cull 6.6 %, server 5.4 %.
By class: `long[]` 24.5 %, `Object[]` 9.2 %, `BlockPos` 4.8 %, `byte[]` 4.6 %, `ListItr` 3.2 %.

| Site | % of all |
|---|---|
| Xaero `ConsistentBitArray.<init>` (27.6 % of render-thread allocation) | 5.8 |
| `OreFeature.doPlace` | 5.5 |
| C2ME `ItemHolder.flushUnloadedStatus` | 5.1 |
| Sodium `Tree.<init>` | 4.6 |
| Lithium `CompoundTag` map creation | 3.4 |
| Sodium `renderModel` lambda | 3.2 |
| `SectionOcclusionGraph.scheduleFullUpdate` (15.2 % of render-thread allocation) | 3.2 |
| `XoroshiroRandomSource.<init>` | 2.8 |
| `Climate$TargetPoint.toParameterArray` | 2.2 |

### GC and the slow frames

113 pauses over 1 ms, 2966 ms in total (1.98 %), max 45.6 ms. 105 young/mixed pauses of about 26 ms each, 8 Remark pauses with 190 ms. 21 pauses had "Evacuation Failure: Pinned", but were not longer on average.

| Frames | Count | With a GC pause inside |
|---|---|---|
| over 50 ms | 3 | 2 |
| over 33 ms | 32 | 30 |
| over 25 ms | 101 | 96 |
| over 16.7 ms | 193 | 111 |

**The 3 frames over 50 ms:**

| Flight time | Frame | Cause |
|---|---|---|
| 0.33 s | 50.2 ms | No GC. Start of flight; one sample inside, so the cause is not proven |
| 0.97 s | 51.7 ms | 31.5 ms GC, rest warm-up |
| 31.62 s | 52.9 ms | 45.6 ms `Pause Remark` |

**Why the 1 % low is 60 against 425 average.** The worst 638 frames total 10.5 s:

| What if | 1 % low |
|---|---|
| As recorded | 60.7 |
| GC time removed | 78.3 |
| First 15 s skipped | 78.6 |
| Both | 112.4 |

So two causes of about equal weight: GC pauses (28 % of the time in those frames) and the first 10 s of flight, which hold 381 of the 638 frames. In that period the FPS climbs from 53 while the JIT is still compiling and the first chunks upload. I could not split that warm-up into JIT and upload.
In the worst frames (263 samples) the render thread does the usual mix: Xaero 28.5 %, Fabric dispatch 15.2 %, Sodium 14.5 %, our mod 11.4 % leaf owner. No lock, park or file wait was found inside them.

### Contention, safepoints, JIT

- Lock contention is negligible: about 30 events, about 500 ms in total, all in C2ME's scheduler. The server thread waited about 55 ms.
- Non-GC VM operations: about 17 ms in total.
- JIT used 215 s of compile time in 150 s, about 1.44 cores, **even in minute three**. Longest: `MonsterRoomFeature.place` 6.4 s, `ChunkBuilderMeshingTask.execute` 4.3 s, `Mob.serverAiStep` 3.6 s, our `applyBiomeDecorationCached` 3.05 s. 1563 deoptimizations.
- 29469 `WindowsException`s (87 % of all exceptions), one per chunk write, from `RegionFile.write` on the C2ME storage thread. That thread uses only 0.075 core, so the gain is small.

## 3. Saved-chunk flight, create, rejoin

### Saved-chunk flight (S3, 60 s)

28057 frames, avg 467.3 FPS, 1 % low 67.9, p99 7.77 ms, max 56.57 ms, 3 frames over 50 ms.

**This leg was not pure loading.** Terrain generation is still the largest worker stage, and the chunk count on disk rose from 28688 to 33087. My reading: S2 outran its generator (395 client chunks at the end), so many chunks along the path were missing or only partly generated.

| Thread group | Cores | Samples |
|---|---|---|
| C2ME workers | 4.0 | 11726 (51.0 %) |
| Sodium builders | 2.0 | 6049 (26.3 %) |
| C2 JIT | 1.3 | - |
| Render | 0.94 | 1886 (8.2 %) |
| Async cull | 0.74 | 2344 (10.2 %) |
| Server | 0.22 | 669 (2.9 %) |
| C2ME storage | 0.12 | - |

| C2ME worker stage (11726) | % |
|---|---|
| Terrain | 45.8 |
| Features | 10.5 |
| C2ME scheduler | 7.8 |
| Chunk to NBT (saving) | 7.8 |
| Light | 6.1 |
| NBT IO (read and write not separated) | 5.7 |
| Biomes | 4.7 |
| **Chunk parse** | **3.9** |
| Chunk read / region IO | 0.3 / 0.03 |

**What dominates loading from disk:** the parse step (3.9 %) is codec decode 1.9 % plus `LevelChunkSection.<init>` 1.3 %; raw NBT read is 0.3 %. Decompression appears in at least 26 of the 192 native worker samples (`Inflater`), which cannot be put on the same scale as the Java samples. POI does not appear in the top list. So decoding objects costs far more than raw NBT reading; decompression could not be ranked against it. The whole load path is small here.

- Render thread: Xaero 24.8 %, Sodium 20.4 %, Fabric dispatch 13.6 %, our mod 7.1 % nearest / 8.5 % leaf owner. World map 14.7 %, our HUD capture 4.7 %.
- Builders: `sodium$unpack` 16.2 %, `skipRendering` 12.8 %, `Arrays.fill` 11.0 % self.
- Server: `getSaveSyncFuture` 15.1 % self again.
- Allocation 603 MB/s: workers 60.1 %, render 19.2 %. Top site: `SectionOcclusionGraph.scheduleFullUpdate` 6.9 %.
- GC: 60 pauses, 1707 ms (2.84 %), max 46.9 ms, 27 with pinned evacuation failure. **All 3 frames over 50 ms and all 26 over 33 ms contain a GC pause.** Without GC time the 1 % low goes from 67.9 to 107.3.

### World create, 8.49 s (1223 samples)

Machine 54.9 %; JIT 18.7 s of compile time (about 2.2 cores); 8233 new classes; 4 GC pauses, 149 ms; about 2.6 GB allocated.

| Log time (whole seconds) | Step |
|---|---|
| about 0-2 s | Registries, data packs, advancements, recipes on the worker pool |
| about 2-6.5 s | Server start, spawn search, spawn area: 4463 ms by the server's own log line |
| about 6.5-8.5 s | Login, first chunks, first frame |

- C2ME workers 57.5 % of samples (703): terrain 52 %, features 13 %, structure starts 11 %.
- Game worker pool 25.7 % (314): registry loading 35 %, search tree (`SuffixArray`) at least 20 %, biome Climate setup 15 %.
- Render thread only 92 samples: class loading 34 %, login packet 27 %.
- Server thread only 58 samples: level creation 53 %, class loading 34 %, spawn search 19 %.
- **Dominant:** generating the spawn area with cold, still-compiling code.

### Rejoin, 3.45 s (289 samples, so hints only)

Machine only 21.8 %: this leg mostly waits or runs on few threads.

- Game worker pool 168 samples: codec / registry loading 28 %, biome Climate setup 25 %, noise setup 20 %. World data is rebuilt on every join.
- C2ME workers 79 samples: light 28, chunk parse 25, NBT write 10, NBT IO 8.
- Render thread 29 samples: 10 in `CreativeModeTabs` rebuild, started by the TCDCommons mod on login; 8 in the frame limiter.
- Render-thread disk waits: `level.dat` write 895 ms and `session.lock` forced flush 696 ms, together **1.59 s of 3.45 s** on this HDD.
- **Dominant:** those two disk waits, then registry and biome setup.

## 4. What the profile says to fix first

Order is my judgement: effect on what the player sees, then size.

| # | Hot spot | Measured | Thread | Whose code |
|---|---|---|---|---|
| 1 | GC pauses of about 26 ms, fed by 499-603 MB/s of allocation | 2-2.8 % of time, but in 30 of 32 frames over 33 ms (S2) and 26 of 26 (S3) | all stop | C2ME workers running vanilla worldgen 58 %, render thread 21 % |
| 2 | Xaero's Patreon web request during startup | 1.31-1.47 s of 17.5 s | main | shipped mod (Xaero lib) |
| 3 | Xaero minimap + world map | 26.0 % (1221 of 4692); 27.6 % of render-thread allocation from one site | render | shipped mod (Xaero) |
| 4 | Material / surface rules | 21.0 % (about 7700 of 36700) | C2ME workers | vanilla |
| 5 | Noise + density functions | 17.9 % (about 6560) | C2ME workers | vanilla |
| 6 | Class loading + mixin at startup | 43.9 % (727 of 1655) | main | Fabric loader / Mixin, wrapped by our agent |
| 7 | Biome data copy per section build | 32.8 % (about 4000 of 12185) | Sodium builders | shipped mod (Sodium) |
| 8 | Palette containers (get, set, count) | 14.8 % (about 5430) | C2ME workers | vanilla + Lithium |
| 9 | Our own mod, mainly HUD capture | 10.1 % leaf owner (476); HUD capture 6.3 % inclusive | render | **ours** |
| 10 | Forced flushes and slow writes | sodium-extra 0.31-1.06 s per start; rejoin 1.59 s | main / render | sodium-extra / vanilla |

Next in line: C2ME scheduling 11.4 % of worker samples; biome lookup (Climate + zoom) 9.1 %; C2ME autosave 27.8 % of the server thread (only about 0.07 core); JIT still using 1.3-1.65 cores during flight.

**Not worth work, by this profile:** lock contention, the light thread, disk reads, the server thread as a limit.

## 5. Could not extract

- Render-thread time per chunk upload, and the GPU side: there is no GPU timing in JFR.
- The cause of the first >50 ms frame, and the JIT/upload split of the first 10 s.
- Total class-load time, and a full startup file list by bytes (event thresholds hide short reads).
- Compression and decompression as a CPU share: they are native calls, sampled separately and thinly.
- A clean load-from-disk profile, since S3 also generated terrain. That needs a flight over fully generated chunks.
- Allocation rate for the rejoin leg: JFR's first allocation samples carry old weight and give an impossible 19 GB/s, so it is left out.

## 6. Commands and files

On Legion, in `F:\LadsQA\work\mcopt\p1\analysis\` (local copies in `C:\Users\Administrator\lads-qa-ab\mcopt\a1\`): `Agg.java` + `rules.txt` + `run.ps1`, `Start.java` + `start-run.ps1`, `Gap.java` + `gap-run.ps1`, and the text outputs. `align.py` and `align2.py` are local only.

```powershell
$pc = "$HOME\.ai-hub\bin-rust\pc.exe"
& $pc arash-legion write F:\LadsQA\work\mcopt\p1\analysis\<file> --from <local file>
& $pc arash-legion run "powershell -NoProfile -ExecutionPolicy Bypass -File F:\LadsQA\work\mcopt\p1\analysis\start-run.ps1"

# run.ps1, on Legion ($o = analysis folder, $w = p1 folder, $bin = F:\LadsQA\jdks\jdk-25.0.5.1+2\bin)
& "$bin\javac.exe" -d "$o\cls" "$o\Agg.java"
# java -Xmx3g -cp $o\cls Agg <jfr> <from s> <to s> <out> rules.txt 25 [frames.csv base k c]
#  s23\s2.jfr      45.80  195.8   fly2.txt    s23\s2-frames.csv 45.852 0.003085 -0.0532
#  s23\s3.jfr      227.30 287.34  fly3.txt    s23\s3-frames.csv 227.330 0.003093 -0.6321
#  s23\s2.jfr      27.24  35.73   create.txt
#  s23\s3.jfr      213.77 217.23  join.txt
#  s1-1\startup.jfr 0 17.89 | s1-2\startup.jfr 0 17.97 | s1-3\startup.jfr 0 17.49

# start-run.ps1: three startups combined, per second (startup-combined.txt)
java -Xmx2g -cp $o\cls Start <s1-1 jfr> 17.89 <s1-2 jfr> 17.97 <s1-3 jfr> 17.49
# gap-run.ps1: main-thread waits with stacks (startup-gap.txt)
java -Xmx2g -cp $o\cls Gap <s1-1 jfr> <s1-2 jfr> <s1-3 jfr>
```

Times in the windows are seconds since JVM start. Thread groups replace digits with `#`.

Final check on Legion after the last run: `pc.exe arash-legion windows` lists only the Windows desktop and the text input host, and no `java` / `javaw` process is running.
