# PROF-2 results: Minecraft 26.4 (Lads Client) flight recordings on arash-pc

Run of 2026-12-28, setup in `prof-2-arashpc-setup.md`: i7-13700KF, RTX 4060 Ti, Vulkan, 1920x1080 windowed, VSync off, RD 16, simulation 12, 25 profile mods, core jar of 1.17.42. Segments: `stand`, `fly`, `stress` (uncapped), `stand60`/`fly60`, `stand144`/`fly144` (capped).

`fly` crosses chunks that were **already generated**. No world generation was seen on the workers, so this run says nothing about generation speed (see `prof-1-legion-results.md`).

## 1. Short version

1. **Uncapped, the game is not limited by the CPU.** The Render thread spends about 43 to 53 % of the time waiting in `VulkanGpuSurface.acquireNextTexture` for a free swapchain image. Java code runs for only about 17 to 24 % of the time.
2. Making Render thread Java code faster will therefore bring little fps in these scenes on this PC. It can still help slower CPUs, 1 % lows and power use.
3. That wait comes **after** input is read (code-9, C9-02), so it adds latency. This is the best supported latency finding of the run.
4. Capped, the separate `framepacer` mod spins: 47 to 50 % of Render thread Java samples at 60 fps, 69 % at 144 fps.
5. Biggest cost of our own: boxed arguments in the particle hook `ladsStyle`, about 59 MB/s in `stress`, half of what the Render thread allocates there.
6. GC is fine: no frame over 50 ms in any segment, 0.03 to 0.28 % of the time paused.

## 2. Headline numbers

Source: `C:\LadsQA\mcopt\p2\out\summary.txt` (PresentMon CSVs). Times in ms. Present mode is `Hardware: Independent Flip` in every segment.

| Segment | avg fps | 1% low | p99 | max | MsGPUBusy | MsCPUBusy | MsUntilDisplayed | Limited by |
|---|---|---|---|---|---|---|---|---|
| stand | 411.9 | 176.9 | 5.144 | 20.31 | 1.291 | 2.322 | 1.386 | swapchain wait, not CPU |
| fly | 525.5 | 172.5 | 4.858 | 16.23 | 0.960 | 1.795 | 1.225 | swapchain wait, not CPU |
| stress | 525.4 | 187.2 | 4.673 | 11.53 | 0.944 | 1.796 | 1.120 | swapchain wait, not CPU |
| stand60 | 60.0 | 52.4 | 18.437 | 25.21 | 2.126 | 16.508 | 2.350 | fps cap |
| fly60 | 59.9 | 42.9 | 20.064 | 36.90 | 2.151 | 16.523 | 2.405 | fps cap |
| stand144 | 139.8 | 101.1 | 8.990 | 43.58 | 1.619 | 7.009 | 1.751 | fps cap |
| fly144 | 139.7 | 90.5 | 8.761 | 32.03 | 1.458 | 7.012 | 1.577 | fps cap |

Frames over 50 ms: 0 everywhere. The 144 cap gave 139.7 to 139.8 fps.

### CPU-bound or GPU-bound?

MsCPUBusy is larger than MsGPUBusy, which normally reads as "CPU-bound". The recordings contradict that: PresentMon counts the acquire wait as CPU time.

| Render thread, share of wall time (estimate) | stand | fly | stress |
|---|---|---|---|
| Java code | 17 % | 20 % | 24 % |
| In native calls | 71 % | 66 % | 64 % |
| of which `acquireNextTexture` | 53 % | 43 % | 51 % |
| of which present | 13 % | 11 % | 8 % |
| CPU used (cores) | 0.31 | 0.31 | 0.35 |

How the native share is estimated: threads that are always in native code all receive the same number of native samples, so Render thread samples divided by that number gives its share (fly 413/629, stand 232/328, stress 212/331). This is an inference from the sample counts, not a direct timing.

It is not a plain GPU limit either. Our process keeps the GPU busy for only about half of each frame (fly: 0.960 ms of about 1.9 ms), and `nvidia-smi` shows about 57 to 62 % load for the whole PC. The limit is how fast images come back from presentation. **Why** they come back slowly (compositor, OBS, other screens, driver) is unverified.

### What this means for NVIDIA Reflex

- **Uncapped:** frames queue at the swapchain, which is the kind of wait a Reflex sleep, or acquiring before reading input, is meant to move ahead of the input read. A gain is plausible but **not proven**: no input was sent, so there is no click-to-photon number. MsUntilDisplayed is already only 1.1 to 1.4 ms.
- `InputLatency26` steps aside below a frame interval of 0.8 ms and returns above 1.0 ms (code read). These frames average about 1.9 to 2.4 ms, so it should be active. The acquire wait is still there, so it does not remove it.
- **Capped:** neither CPU nor GPU is the limit. The limiter already sleeps just before the input read, so expect little from Reflex beyond steadier timing.

## 3. Hot spots per thread

Commands (local copies of the recordings, analysis folder `C:\Users\Administrator\lads-qa-ab\mcopt\p2\analysis`, JDK `C:\Program Files\Eclipse Adoptium\jdk-25.0.4.101-hotspot\bin`):

```
java -Xmx2g -cp cls P2 <seg>.jfr <10 s periods: 12 for fly, else 6> > <seg>.txt     tables in 3, 4, 5
java -Xmx2g Q.java stand.jfr fly.jfr stand60.jfr fly60.jfr stand144.jfr fly144.jfr stress.jfr     lookups by method name, allocation counters
```

Shares are of that thread's Java samples (10 ms sampling). `(n)` = samples. **(!) = fewer than 30 samples, treat as a hint.**

### CPU by thread

| Thread | fly, cores | fly, Java samples | stand, Java samples | stress, Java samples |
|---|---|---|---|---|
| Sodium Async Cull | 0.49 | 5040 (46.6 %) | 100 | few |
| JIT compiler | 0.48 | not sampled | not sampled | not sampled |
| Render | 0.31 | 2490 (23.0 %) | 1135 | 1566 |
| Chunk builders | 0.25 | 2038 (18.9 %) | 98 | 9 |
| C2ME workers | 0.20 | 446 (4.1 %) | 24 | 13 |
| Server | 0.07 | 621 (5.7 %) | 371 | 353 |

### Render thread: who owns the time

"Owner" is the first frame that is not JDK or a library.

| Owner | stand | fly | stress | stand60 | fly60 | stand144 | fly144 |
|---|---|---|---|---|---|---|---|
| Vanilla | 40.6 | 33.8 | 45.7 | 22.8 | 17.0 | 13.8 | 11.8 |
| Sodium | 37.3 | 44.2 | 26.8 | 4.1 | 7.1 | 2.6 | 5.5 |
| **Ours** (incl. ETF/EMF/IF) | 9.3 | 6.9 | 16.4 | 11.6 | 6.3 | 5.3 | 3.7 |
| Xaero maps | 7.4 | 8.8 | 4.2 | 8.7 | 13.7 | 6.4 | 7.6 |
| `framepacer` mod (spinning) | 0 | 0 | 0 | 47.2 | 50.3 | 69.3 | 68.7 |

### Render thread, fly: top 25 by self time (2490 samples)

| Group | Frames (share %, samples) |
|---|---|
| Sodium | `RenderRegion.update` 3.61 (90); `ClonedChunkSectionCache` lambda 0.96 (!); `RenderSectionManager.tickVisibleRenders` 0.72 (!); `TraversableTree.traverse` 0.72 (!) |
| Vanilla | `PalettedContainer.get` 1.33 (33); `ClientChunkCache.isValidChunk` 1.08 (!); `PalettedContainer$Data.copy` 0.72 (!) |
| Xaero | `RegionTexture.setBiome` 0.92 (!); `LeafRegionTexture.postUpload` 0.84 (!); `isShort` 0.76 (!) |
| Other mods | `AvatarRenderer`, Flashback wrapper 0.88 (!) |
| JDK and libraries | `Collection.removeIf` 8.51 (212); `SimpleFrustum.testAab` 3.29 (82); `HashMap.getNode` 2.93 (73); `Long2ReferenceOpenHashMap.get` 1.41 (35); `ConcurrentHashMap.get` 1.16 (!); `TreeMap.getFirstEntry` 1.00 (!); `FrustumIntersection.testAab` 0.76 (!); `Object2IntOpenHashMap.getOrDefault` 0.72 (!); `Arrays.fill` 0.72 (!); `RegularImmutableMap.get` 0.68 (!); a fastutil `nextEntry` 0.68 (!) |
| Tied at 0.64 (!) | `Reference2Object` map `get`, `ItemStack.isEmpty`, `FrustumIntersection.intersectAab` |
| Ours | none in the top 25; first is `Module.isEnabled` 0.60 (15 !) |

### Render thread: what the time is spent on (inclusive, overlapping, do not add up)

| Work | stand | fly | stress |
|---|---|---|---|
| `GameRenderer.extract` (collect scene data) | 82.7 | 80.4 | 83.6 |
| `GameRenderer.render` (record draws) | 9.9 | 11.0 | 9.8 |
| Sodium `setupTerrain` | 29.5 | 42.3 | 14.7 |
| of which `cleanupAndFlip` | 20.2 | 16.9 | 8.1 |
| of which `ClonedChunkSectionCache.cleanup` | 11.5 (130) | 9.2 (230) | not listed |
| `extractPlayerState` (own player) | 20.7 (235) | 16.7 (415) | 10.1 (158) |
| `isEntityVisible` | 13.4 (152) | 3.3 (81) | 34.4 (538) |
| Particles extract | not listed | not listed | 7.7 (120) |
| World map `MapProcessor.onRenderProcess` | 3.9 (44) | 6.8 (169) | 2.2 (35) |
| `FogRenderer.setupFog` | 3.1 (35) | 4.7 (117) | 1.9 (!) |

### Render thread, stress: top self time (1566 samples)

| Frame | Share (samples) | Owner |
|---|---|---|
| `cullPitCrowdPlayer` in `EntityRenderDispatcher` | 8.11 (127) | **ours** |
| `SectionTree.isBoxVisible` | 5.94 (93) | Sodium |
| `LevelExtractor.extractVisibleEntities` | 4.98 (78) | vanilla |
| `RenderRegion$DeviceResources.shouldDelete` | 4.66 (73) | Sodium |
| `LivingEntity.isCurrentlyGlowing` | 4.21 (66) | vanilla |
| `Entity.getInterpolatedBoundingBox` | 3.13 (49) | vanilla |
| `FrustumIntersection.testPoint` | 2.36 (37) | library |

`cullPitCrowdPlayer` is only a type check for non-players. Its cost may be the first memory access to each entity, which would just move elsewhere if the hook went away. Unverified: test before optimising.

### Server thread

It is mostly idle: tick average 2.48 (fly) to 3.04 ms (stress), maximum 5.07 ms. In fly it waited 114.8 of 125.8 s.

| Work (inclusive) | fly (621) | stress (353) |
|---|---|---|
| Entity ticking (`EntityTickList.forEach`) | 32.4 (201) | 36.5 (129) |
| `ServerChunkCache.tickChunks` | 20.6 (128) | 33.1 (117) |
| Handling the player's movement packets | 18.5 (115) | not listed |
| of which `ChunkMap.move` | 14.3 (89) | 0 |
| `TrackedEntity.updatePlayer` | 13.0 (81), top self frame at 10.8 (67) | 0.8 (!) |
| `NaturalSpawner` | not listed | 16.1 (57) |

Other top self frames in fly: `isRandomlyTickingFluids` 6.60 (41), `CompletableFuture.reportJoin` 4.99 (31).

### Workers, fly

| Thread | Top work |
|---|---|
| Sodium Async Cull (5040) | `OcclusionCuller.findVisible` 99.3. Self: `parallel_unsigned_max_min` 26.4, `visitNeighbors` 20.0, tree `add` 11.9, queue `enqueue` 10.7, `isRayBlockedStepped` 9.7. 99.4 % Sodium code. |
| Chunk builders (2038) | `LevelSlice.copyData` 37.0, nearly all of it `copyBiomeData` 34.5 (702); `renderModel` 39.0. Self: `Arrays.fill` 22.7 (462), `SimpleBitStorage.sodium$unpack` 13.8 (282), `skipRendering` 8.9, visibility graph search 7.4. |
| C2ME workers (446) | Light updates (ScalableLux) 35.7 (159), mostly chunk edge checks 27.8 (124). Chunk **saving** `SerializableChunkData.write` 33.9 (151). Chunk loading `parse` 13.2 (59). Self: `PalettedContainer.get` 19.1 (85). |

Region compression runs in native code: 15 (!) of 20 (!) native worker samples in fly.

### Capped segments: pacing vs working

All pacing is in the `framepacer` mod (`HybridLimitFPS`): sleep first, then spin.

| | stand60 | fly60 | stand144 | fly144 |
|---|---|---|---|---|
| Spinning, share of Java samples | 47.2 (482) | 50.3 (585) | 69.3 (1452) | 68.7 (1486) |
| Working, share of Java samples | 52.8 | 49.7 | 30.7 | 31.3 |
| Asleep, share of wall time | 76 % | 73 % | unknown | unknown |
| Render thread CPU (cores) | 0.27 | 0.25 | 0.41 | 0.40 |

At 144 fps the sleeps are shorter than JFR's 10 ms threshold, so they are not recorded. The Render thread uses **more** CPU at 144 fps than uncapped (0.31).

### Waits on the Render thread

- Uncapped: no Java lock, park or sleep of 10 ms or more.
- Capped: only the limiter's own sleeps (stand60 3903, fly60 3732, stand144 1, fly144 3).
- The requested 5 ms limit could not be met: the recording only stores waits from 10 ms.

## 4. Allocation

Per-thread rates (`Q.java` command from section 3) come from JFR's allocation counters (last minus first value, divided by recording length; threads that ended are missed).

| MB/s | stand | fly | stand60 | fly60 | stand144 | fly144 | stress |
|---|---|---|---|---|---|---|---|
| **Total** | 68 | 216 | 38 | 146 | 44 | 153 | 139 |
| Render | 40 | 57 | 15 | 32 | 19 | 33 | 113 |
| Server | 20 | 25 | 17 | 25 | 19 | 25 | 23 |
| C2ME workers | 4 | 60 | 3 | 61 | 2 | 58 | 3 |
| Async Cull | 2 | 50 | 1 | 7 | 1 | 17 | 0 |
| Chunk builders | 1 | 17 | 1 | 11 | 1 | 11 | 0 |

Top sites, from allocation samples (n = samples):

| Segment | Thread | Site | MB/s |
|---|---|---|---|
| fly | Async Cull | Sodium `Tree.<init>`, two callers | 39.4 (1123) + 12.1 (311) |
| fly | Builders | Sodium `BlockRenderer.renderModel` lambda | 15.2 (4335) |
| fly | Builders | Fabric `FluidRenderingImpl.render` | 10.1 (1303) |
| fly | C2ME | Lithium NBT maps in `CompoundTag`, two callers | 7.2 (975) + 7.1 (812) |
| fly | Render | `PalettedContainer$Data.copy` storage | 6.2 (108) |
| fly | Render | ScalableLux `toVanillaNibble`, two callers | 2.5 (34) + 2.4 (37) |
| stress | Render | **ours:** `SingleQuadParticle` `ladsStyle` | **59.3 (495)** |
| stress | Render | **ours:** `Particle` `ladsLightCached` | **4.9 (39)** |
| stand | Render | **ours:** `QuadParticleGroup` `ladsCull` | **4.7 (49)** |

The sampled totals are higher than the counters for fly (253 against 216 MB/s), stress (218 against 139) and above all stand (412 against 68). In stand almost all of the excess is on the C2ME workers, from few samples with very large weights. Trust the counters for totals. For the Render thread both methods agree (stress 119 against 113, fly 60 against 57).

## 5. Garbage collection

Commands: the `P2` command from section 3 (`GC:` block of `<seg>.txt`) for the first table. For the second, a sum over the pause lines of the log: `grep -E "Pause .*ms$" <leg>-gc.log`.

Inside the recordings (total pause = young plus Remark pauses):

| Segment | Length s | Young | Concurrent cycles | Total pause ms | Time paused | Longest young | Longest Remark |
|---|---|---|---|---|---|---|---|
| stand | 65.5 | 5 | 1 | 26.6 | 0.04 % | 7.1 | 5.5 |
| fly | 125.8 | 34 | 8 | 312.3 | 0.25 % | 12.8 | 6.7 |
| stand60 | 65.4 | 3 | 0 | 17.7 | 0.03 % | 8.0 | none |
| fly60 | 65.8 | 13 | 4 | 166.9 | 0.25 % | 13.0 | 20.3 |
| stand144 | 65.4 | 4 | 1 | 42.1 | 0.06 % | 7.6 | 20.7 |
| fly144 | 65.8 | 14 | 5 | 184.1 | 0.28 % | 11.7 | 28.6 |
| stress | 65.5 | 12 | 4 | 86.6 | 0.13 % | 6.0 | 13.8 |

Whole process, including startup and world load (`<leg>-gc.log`):

| Leg | Pauses | Total ms | Longest ms | Pauses with `Evacuation Failure: Pinned` |
|---|---|---|---|---|
| gen260 | 172 | 1234.2 | 28.4 (pinned) | 27 |
| cap60 | 58 | 475.5 | 26.8 (pinned) | 14 |
| cap144 | 60 | 471.9 | 28.6 (Remark) | 9 |
| stress | 60 | 388.4 | 26.5 (pinned) | 9 |

- Triggers inside the recordings: all "G1 Evacuation Pause" (young space full), except one "CodeCache GC Threshold" cycle in stand144. The full logs also have 5 to 6 "Metadata GC Threshold" pauses per leg.
- The longest pinned pauses in the table above came about 10 s after launch, during startup, not during play.
- **Verdict:** healthy, and within the 50 ms target everywhere. G1 flags are not worth much work on this PC.
- Two things stand out. The longest pauses inside three of the four capped recordings are **Remark** pauses (20 to 29 ms), not young collections. And some collections hit **pinned regions**, meaning native code held a Java array at that moment. Who pins was not traced.
- 20 to 29 ms is longer than a frame at 60 or 144 fps. Whether these pauses are the 32 to 44 ms worst frames was not matched in time.

## 6. Our own code (`com.thelads` and our mixins)

| Segment | Share of Render Java samples | Estimated share of wall time |
|---|---|---|
| stand | 9.3 % (106) | about 1.6 % |
| fly | 6.9 % (171) | about 1.4 % |
| stress | 16.4 % (256) | about 3.9 % |

These count samples whose first non-library frame is ours. In fly, ours had 1 sample on the builders and 4 on the Server thread.

| Our code | Where seen | Cost |
|---|---|---|
| `cullPitCrowdPlayer` | stress / stand, top 50 | 8.11 % (127) / 2.38 % (27 !) |
| Particle hooks `ladsStyle` + `ladsExtract`, **including** the vanilla work they wrap | stress | 5.2 % (81); own part about 2.3 % (36) |
| `ladsCull` on particles, **including** the vanilla test it wraps | stress | 2.4 % (37) |
| HUD replay `HudTexture.beforeGui`, including the wrapped GUI and Xaero minimap | stand / fly / stress | 2.9 % (33) / 2.4 % (59) / 1.7 % (!) |
| `NativeQualityOfLife.tick` | fly | 1.1 % (28 !) |
| `ModuleManager.getModule` + `Module.isEnabled` | fly | 0.8 % (20 !) + 0.6 % (15 !) |
| `Module.isEnabled` | stand, top 50 | 1.06 % (12 !) |

Allocation of ours: **67.7 MB/s in stress**, 7.5 in stand, 4.4 in fly, 2.4 in fly60 (sampled).

**Likely fix for the largest one:** `ladsStyle` is a `@WrapOperation` around a call with 15 arguments. The recording shows `Float`, `Integer` and `Object[]` allocated there, which fits boxing of every argument for every particle, also when the particle has no style. `ladsCull` (`Double` and `Object[]`) and `ladsLightCached` (`Integer`) look the same. Hooks that do not box would remove this. File: `TheLadsCore/v26_4/src/main/java/com/thelads/core/v26_2/mixin/particlecore/SingleQuadParticleStyleMixin.java`.

QA artefact, not a player cost: `QaProbe26.tick` checks for a missing file about 3.6 times per second and throws two exceptions each time.

## 7. stand vs fly vs stress

- **stand:** the Render thread is the main Java consumer. Own-player extraction (20.7 %) and Sodium's per-frame clean-up (20.2 %) lead.
- **fly:** the work moves to other threads. Async culling alone uses 0.49 core. Allocation triples to 216 MB/s, and terrain setup rises to 42.3 % of Render Java time.
- **stress:** entity visibility checks lead (34.4 %), and our share more than doubles to 16.4 %. Render thread allocation reaches 113 MB/s, about half of it our particle hook.
- fly is **faster** than stand (525 against 412 fps). Its GPU time is also lower (0.960 against 1.291 ms). The cause was not investigated.

## 8. Maps to findings

| Hot spot here | Finding | Measured share |
|---|---|---|
| `acquireNextTexture` after input is read | **C9-02**, C9-01 | 43 to 53 % of wall time, uncapped |
| `framepacer` spinning | **C9-05**; C9-06 is the same problem but in our own pacer | 47 to 69 % of Render Java samples, capped |
| `TrackedEntity.updatePlayer` / `ChunkMap.move` | **T11** | 13.0 % (81) / 14.3 % (89) of the Server thread in fly, which is itself only 0.07 core |
| Region compression | C2-02 | 15 (!) native samples; a hint only |
| `ScalableLux.toVanillaNibble` | C2-04, if it covers these copies (unverified) | about 4.9 MB/s in fly |
| `EnvironmentAttribute*` on Render | T25 | 1.5 % (37) fly, 1.5 % (17 !) stand |
| `GoalSelector` | T07 | 4.2 % (26 !) of the Server thread in fly |
| `FrontendRenderPass` | C3-02, upper limit only | 2.0 % (51) of Render Java samples in fly |
| `FeatureRenderDispatcher` | C3-09, upper limit only | 3.2 % (50) of Render Java samples in stress |
| `isInWall` | C6-01 | 1.4 % (9 !) of the Server thread in fly |
| `handleLevelChunk` | C2-08, C8-05 | 0.4 % (11 !) of Render Java samples in fly; its effect on single slow frames was not measured |

Hot spots I could not match to a code report finding:

- Sodium `ClonedChunkSectionCache.cleanup`: 9.2 to 11.5 % of Render Java samples.
- Sodium async culling: 0.49 core, 50 MB/s in fly.
- Sodium `copyBiomeData`: 34.5 % of chunk building.
- Own-player extraction: 10 to 21 % of Render Java samples.
- Our `ladsStyle` boxing: about 59 MB/s in stress.
- `RegionFile.write` throws a file exception about 90 times per second in fly (11263 in 125.8 s), on the C2ME storage thread.

### Top-3 findings with no measurable share here

"Not covered" means the scene never exercised it, so this run is no evidence against it.

| Report | Finding | Result | Advice |
|---|---|---|---|
| code-1 | C1-01, C1-02, C1-04 | no samples, not covered (no generation) | judge with PROF-1 |
| code-2 | C2-01 entity autosave | no `autoSave` samples; `PersistentEntitySectionManager` 6 (!) in fly | demote for normal worlds |
| code-3 | C3-01 weather biome cache | not covered (clear weather) | needs a rain test |
| code-4 | C4-01, C4-02, C4-05 | no sign or name tag samples; `Font` at most 5 (!) | not covered; needs a sign and player scene |
| code-5 | C5-03, C5-01, C5-02 | not covered (startup and join) | judge with PROF-1 |
| code-6 | C6-02 `VoxelShape.clip` | at most 1 (!) sample per segment | **demote** |
| code-6 | C6-03 `matchingSlot` | 0 samples of the method itself | **demote** |
| code-7 | T01 music decode | no Render thread wait of 10 ms or more, uncapped | not reproduced; shorter stalls are invisible |
| code-7 | T02, code-8 C8-01, C8-02 | 1 (!) sample at most per segment | not seen; pause and autosave were not triggered on purpose |
| code-7 | T04 + T05 | at most 1 (!) advancement sample | not covered (no item pickups) |
| code-8 | C8-03 | same as C2-01 | demote for normal worlds |
| code-9 | C9-03 cap under refresh | not covered (VSync off) | needs a VSync and VRR test |

The largest tick was 5.07 ms, so no server-side finding had a visible spike to fix in this run.

## 9. Caveats

- **The PC was in use:** 30 % CPU and 36 % GPU load before the start, with OBS open. This affects GPU numbers, percentiles and possibly the swapchain wait. Repeat on an idle PC before building on the exact shares.
- PresentMon, JFR (`settings=profile`) and `nvidia-smi` ran together, so fps includes their overhead. There is no run without them to compare.
- One run per segment. There is no spread, so small differences mean nothing.
- JFR samples Java code only at certain points, so self time can land on a neighbouring method. Inclusive numbers are safer.
- `fly` is spectator flight at y 160 at about 20 blocks/s, with no hand drawn. No players, signs, rain, combat or world generation were tested.
- The present mode was `Composed: Flip` in the small 854x480 probe, but `Hardware: Independent Flip` in all segments here.
- Input latency was not measured.

## 10. Files

- Report input on arash-pc, untouched: `C:\LadsQA\mcopt\p2\out\` and `C:\LadsQA\mcopt\p2\data\profiles\26.4\lads-qa\*.jfr`
- Local copies, scripts and full tables: `C:\Users\Administrator\lads-qa-ab\mcopt\p2\analysis\` (`P2.java`, `S.java`, `Q.java`, `<seg>.txt`)
- No analysis folder was created on arash-pc, so there was nothing to delete.
