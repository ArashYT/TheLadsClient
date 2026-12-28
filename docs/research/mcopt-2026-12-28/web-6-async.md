# W6: what can run off the main thread in Minecraft Java

Date 2026-12-28. Target 26.4 (Fabric, JDK 25, Mojang names).

How this was checked:
- The BRIEF's decompiled tree (`lads-qa-ab\mcsrc\26.4`) is not on this machine. Vanilla claims come from `javap -c -p` on the merged 26.4 jar, so there are no line numbers.
- Third-party claims come from READMEs, source files, issue pages and Modrinth metadata. "UNVERIFIED" means not read or not confirmed.
- No builds, no game runs. No gain below was measured by us. Published numbers are quoted with their source.

## 0. Read this first

1. We already ship many async features (section 1). Do not re-propose them.
2. **Our parallel entity ticking is off in the default 26.4 profile.** `v26_4/.../feature/async/AsyncMixinPlugin` applies no Async mixins next to C2ME, and C2ME (0.4.2-alpha) is shipped.
3. Vanilla already does more off-thread than most lists assume: chunk serialise/deserialise and region IO, mod/model/texture prepare stages, skins, screenshot PNG write, `SavedData` scheduled writes, packet codec decode on Netty.
4. The clearest uncovered gap is synchronous saving of player data, stats, advancements and `level.dat` on the integrated server thread.

### What "lag" looks like with the integrated server

Singleplayer runs the server in the same JVM on its own "Server thread".
- A slow server tick does **not** by itself lower FPS. The player sees world lag: late block breaks and container opens, mobs stuttering or snapping, slow chunk arrival, delayed redstone and crops.
- FPS drops when something is shared: GC pauses (one heap), CPU cores (worker pools compete with the render thread), memory bandwidth, or locks.
- So server-thread offloading improves smoothness of the world. It only improves FPS if it also lowers allocation or core contention.

### What cannot go async (vanilla-identical rule)

| Work | Why |
|---|---|
| Order of entity, block entity, scheduled and random ticks, redstone | Game results depend on order |
| Anything drawing from the level's shared RNG | Changes the sequence |
| Block and entity add/remove, POI, game events | Unsynchronised collections, listeners |
| GL/Vulkan submission and buffer upload | Belongs to the render thread |
| GLFW window and event calls | Main thread only (GLFW rule) |
| Mod event listeners, reload `apply` of unknown mods | Mods assume the main thread |

Safe patterns: (a) immutable snapshot on the owner thread, pure work on a worker, result queued back; (b) read-only data; (c) encode on the owner thread, only compress and write elsewhere; (d) one ordered writer, joined on quit and flush.

## 1. Already in our tree (not gaps)

All under `TheLadsCore` (`common` or `v26_4`, checked by file and grep):
`AsyncTicking` (region-grouped parallel entity tick, off next to C2ME), `AsyncLogging`, `ChatAsync`/`OrderedAsync`, `ChunkPriority26`, `FastQuit26`, `SmoothSingleplayer`, `MmcssBoost`, `ThreadPriorityModule`, `AsyncModScanner`, `FastPackScreen`, `ParallelPacks`, `ParallelMipmaps26`, `PackDiscoveryCache`, `LowLatencyTuner`, `FlushBatching`, `MemoryGuard`, `LightPollBudget`, `RawMouseBatch`, our own entity culling worker thread, screenshot thumbnail manager. Launcher: AboveNormal priority while loading.

## 2. History and server-side projects

### W6-01 MCMT / JMT-MCMT
- Where: https://github.com/jediminer543/JMT-MCMT (GitHub; Forge 1.15.2/1.16.x, last push 2022-08)
- Moved: world, entity, block entity and environment tick loops to a pool.
- Safety: replaced non-concurrent collections (fastutil and others) with concurrent ones, own chunk cache, "SerDes" locks and filters for unsafe classes (`etc/docs/SerDesArch.md`).
- Broke: the shared state is the lesson (collections, chunk cache, mod classes). The README warns heavily about mods and reports single player at a "nominal drop of 20-50% in tps enabled vs disabled".
- Covered: AxalotLDev Async descends from it. License: not checked.

### W6-02 DimensionalThreading
- Where: https://github.com/WearBlackAllDay/DimensionalThreading (MIT, up to 1.19.2, stale)
- Moved: one thread per dimension, all joined every tick, so MSPT equals the slowest dimension.
- README claims no known vanilla deviations. Little use in singleplayer, where usually one dimension is loaded.

### W6-03 Folia and Canvas
- Where: https://docs.papermc.io/folia/reference/region-logic/ , https://github.com/CraftCanvasMC/Canvas (GPL-3.0)
- Moved: independent regions, each with its own 20 TPS loop. "There is no main thread anymore."
- Safety: a ticking region has no adjacent ticking neighbour, ticking regions cannot grow, merges are deferred.
- Cost: plugins must be rewritten. Aimed at spread-out players on 16+ cores. Canvas describes 80+ further region-threading fixes on top of Folia.
- For us: no. Single player, one region (reasoned).

### W6-04 SparklyPaper parallel world ticking
- Where: https://github.com/SparklyPower/SparklyPaper (`docs/PARALLEL_WORLD_TICKING.md`)
- Same idea as W6-02 on Paper. Leaf offers it with STRICT/DISABLED unsafe-read policies. Not for us.

### W6-05 Moonrise / Tuinity
- Where: https://github.com/Tuinity/Moonrise (GPL-3.0-only, Fabric/NeoForge)
- Moved: Paper's rewritten chunk system plus the Starlight successor. Also handles packets while waiting for the next tick and uses fewer workers on low-core CPUs.
- Goal: unchanged vanilla behaviour.
- Incompatible with C2ME and ScalableLux, so it cannot ship beside our set. It would replace them.

### W6-06 Async (AxalotLDev)
- Where: https://github.com/AxalotLDev/Async (GPL-3.0-or-later, alpha, 26.1+, up to 26.3, server-side)
- Moved: entity ticking; optional async spawning and random ticks (both off by default).
- Excluded by default (`synchronizedEntities`): `minecraft:tnt`, `item`, `experience_orb`.
- Safety: fixed pool at NORM-1 with an adaptive cost model; the main thread helps drain it and keeps pumping `ServerChunkCache.pollTask()` so chunk requests cannot deadlock.
- Broke: hopper/minecart interaction (#10, closed), NPE with Lithium's cached block state at 1500+ villagers (#197, open), a mod's HashMap hit concurrently (#133, open), discarded entities still ticking and giving infinite XP (#200, closed). https://github.com/AxalotLDev/Async/issues
- Published gain: 9000 villagers, 7950X3D, 1.21.4: 225.4 MSPT (Lithium) to 41.8 MSPT (Lithium + Async).
- Covered: our remake (inactive next to C2ME). Tick order changes, so it is not strictly vanilla-identical.

### W6-07 Leaf
- Where: https://github.com/Winds-Studio/Leaf (Paper fork)
| Feature | How it stays safe | Note |
|---|---|---|
| Async pathfinding (from Petal) | pool with reject policy, falls back to the server thread | path arrives later: behaviour changes |
| Multithreaded entity tracker | snapshot of tracker input and entity array, packets collected per player, sent at end of tick | velocity events stay on main |
| Async mob spawning | offloads part of the calculation only | |
| Async playerdata save | single IO thread, lower priority | the one worth copying (W6-30) |
| Parallel world ticking | see W6-04 | |
| Async Bukkit JSON list save, virtual-thread scheduler option, async connection state switch | | server admin only |

Removed or archived in Leaf: async chunk sender (26.2), async target finding (after 1.21.8), async locate (only in an archived folder), async explosions.

### W6-08 Pufferfish, Petal, Purpur
- https://github.com/pufferfish-gg/Pufferfish . Petal is the origin of the async pathfinding patch.
- DAB (dynamic activation of brain) is throttling of far mobs' AI, not threading, and changes behaviour (general knowledge, UNVERIFIED here).
- Pufferfish+ has a paid async entity tracker; its docs say plugins cannot listen to the velocity event and entity state may briefly desync.
- Purpur's README mentions no async features.

### W6-09 C2ME, VMP, ServerCore, Lithium, Krypton
- C2ME (LGPL-3.0, shipped): parallel chunk generation, IO and load. Aims for vanilla parity; notes vanilla worldgen is already non-deterministic in places (MC-55596). `CheckedThreadLocalRandom` catches off-thread use of world RNG. https://github.com/RelativityMC/C2ME-fabric
- VMP (MIT, 26.4): area maps, async initial chunk load on login, some async commands, own chunk sending and packet priority. Aimed at high player counts; low value for singleplayer (reasoned). https://github.com/RelativityMC/VMP-fabric
- ServerCore (MIT, 26.4.x): mostly tick-work limits and optimisations; async internals UNVERIFIED. https://github.com/Wesley1808/ServerCore
- Lithium (LGPL-3.0, shipped): algorithmic, not threading (general knowledge).
- Krypton (LGPL-3.0, 26.4): network stack (native compression/encryption, flush consolidation). Details UNVERIFIED. We already batch flushes. https://github.com/astei/krypton

### W6-10 Async Locator
- Where: https://github.com/thebrightspark/AsyncLocator (MIT, stale at 1.20.2)
- Moves `/locate`-style structure searches off the server thread and applies the result back.
- Covered by: nobody we ship. See W6-37.

### W6-11 Save mods
- Smooth Chunk Save (https://www.curseforge.com/minecraft/mc-mods/smooth-chunk-save): spreads chunk saves over time. Its listing does not say it uses a background thread.
- Fast Async World Save (https://www.curseforge.com/projects/951499): only a tagline found. What it moves is UNVERIFIED.
- Shinoyuki-BetterAutoSave (AGPL-3.0+, 1.20.1 Forge / 1.21.1 NeoForge, server): snapshot on main, serialise and write in the background. Lists a conflict with Smooth Chunk Save. https://modrinth.com/mod/shinoyuki-betterautosave
- Vanilla 26.4 already does `SerializableChunkData.copyOf` on the server thread and encodes on `Util.backgroundExecutor()`, with `IOWorker` for disk. So these matter much less on modern versions; they could matter on 1.20.1 and 1.8.9 (UNVERIFIED for 1.20.1).

## 3. Client side

### W6-12 AsyncParticles
- Where: https://github.com/Harveykang/AsyncParticles (LGPL-3.0, 26.4.x)
- Moved: particle ticking, light cache, culling; GPU vertex transform. Async vertex extraction is now off by default.
- Safety: per-class locks or main-thread lists for unsafe particle classes; default render mode `SYNCHRONOUSLY` since vX.4.0 to stop `ConcurrentModificationException`; particle texture tick delayed one frame.
- Broke: BadOptimizations particle option (fixed in 20.1.1.0 / 21.1.1.0, the newer versions not checked), C2ME `enforceSafeWorldRandomAccess`; incompatible with OptiFine and MadParticle.
- Vanilla `ParticleEngine#tick` is single-threaded. Covered: nobody we ship.
- Anti-ban: visual only, no packets (reasoned).

### W6-13 Sodium chunk rebuild and sorting
- Where: https://github.com/CaffeineMC/sodium (shipped 0.9.4)
- Off-thread: section meshing (`ChunkBuilder`, `ChunkJobQueue`), async culling tasks (`AsyncRenderTask`, `CullTask`).
- Still on the render thread: GPU upload (reasoned), translucency sort trigger evaluation (`SortTriggering`, `GFNITriggers`, `DirectTriggers`), world snapshotting for jobs (reasoned).
- Nothing to add. Vanilla's section dirty scan is replaced by Sodium, so async `LevelRenderer` scans are moot with Sodium.

### W6-14 Ixeris
- Where: https://github.com/decce6/Ixeris (LGPL-3.0, 26.4.x)
- Moved: rendering goes to a new thread; event polling stays on the real main thread. GLFW callbacks are re-dispatched to the render thread, main-thread-only calls are dispatched back (may block), GLFW state is cached, raw input is buffered on Windows, FPS limiter rewritten.
- Why latency/FPS improve: high-rate mouse messages are no longer drained inside the frame.
- Published in-world FPS: 8000 Hz mouse 12 to 121, 2000 Hz 76 to 135, 500 Hz 134 to 151.
- Broke: alt-tab frozen frame (#117, 26.2), Wayland crashes (#106), macOS (#40).
- Overlaps our `RawMouseBatch`, FramePacer and `LowLatencyTuner`: conflict risk, UNVERIFIED.
- Anti-ban: input stays the player's own; no automation, no new packets (reasoned).

### W6-15 ThreadTweak, Threadery
- ThreadTweak (MIT, only to 1.21.9): worker counts and priorities. Its README says the main Smooth Boot problem was fixed in vanilla 1.19.4. https://github.com/getchoo/threadtweak
- Threadery: no project found. UNVERIFIED.
- Covered by our `ThreadPriorityModule` and `-Dmax.bg.threads`.

### W6-16 Exordium
- https://github.com/tr7zw/Exordium (GPL-3.0, to 26.1.2). Renders GUI/HUD at a lower rate. **Not threading.** Known flicker and invisible-hotbar issues (#165, #66). We have a hidden `ExordiumModule`.

### W6-17 Entity Culling (async raycast)
- https://github.com/tr7zw/EntityCulling (`CullTask.java`; "tr7zw Protective License")
- A worker sleeps, wakes on a volatile `requestCull`, works on a defensive copy of the needed client data; the main thread only reads the visibility result.
- Covered: our own `EntityCulling`.
- Anti-ban: hides only occluded things, so it shows nothing extra.

### W6-18 Sound Physics Remastered
- https://github.com/henkelmax/sound-physics-remastered (GPL-3.0, 26.4)
- `world/ClonedClientLevel.java`: a read-only sparse snapshot of chunk sections around the origin, safe to raytrace from any thread once built (published through an `AtomicReference`). The best small snapshot pattern to copy.
- Covered: not shipped. It is a feature (audio), not a performance win.

### W6-19 MoreCulling
- GPL-3.0, 26.4. Extra culling, not threading. Out of scope.

### W6-20 Skins, textures, screenshots, world list, profiles
- `SkinTextureDownloader`: already async (`nonCriticalIoPool`, register on main).
- `Screenshot`: PNG already written on `Util.ioPool()`.
- `LevelStorageSource` world list: already on the background executor.
- `GameProfile` lookups: vanilla async since about 1.20.2 (UNVERIFIED). 1.8.9 differs; our 1.8.9 async skin work exists.
- Nothing to do on 26.4.

### W6-21 Resource reload: prepare vs apply
- `ModelManager`, `TextureManager` and `FontManager` do heavy work in prepare or async stages; their apply steps are light.
- `LanguageManager#onResourceManagerReload` calls `ClientLanguage.loadFrom` synchronously in the apply stage (javap): every language JSON of every pack is read and parsed on the render thread. See W6-31.
- `SoundManager#apply` does registration on the main thread; sound engine restart cost UNVERIFIED.
- Unknown mod listeners cannot be moved safely.

### W6-22 Saves, pause, autosave
- `IntegratedServer` autosave and pause call `saveEverything` on the **server** thread, not the render thread.
- `SavedDataStorage#scheduleSave` writes async; `saveAndJoin` (flush) blocks.
- `PlayerList#save` is synchronous: `PlayerDataStorage.save` (`saveWithoutId`, `NbtIo.writeCompressed`, `safeReplaceFile`), `ServerStatsCounter.save`, `PlayerAdvancements.save` (encode, Gson, write). `saveDataTag` (level.dat) is synchronous.
- A report of about 3 s spikes from this on a dedicated server is MC-279194 (seen in a search result only, UNVERIFIED): https://bugs-legacy.mojang.com/browse/MC-279194
- Save-and-quit stall: covered by our `FastQuit26`.
- Side note: `Options.syncWrites` defaults to true on Windows. It costs on the IO thread, not the server thread, except when a flush waits. Turning it off trades crash safety: not recommended.

### W6-23 Chat text layout
- Covered: our `ChatAsync26`.

### W6-24 Client light
- `ClientLevel#queueLightUpdate` / `pollLightUpdates` and `runLightUpdates` run on the main thread. ScalableLux (shipped) replaces the engine; our `LightPollBudget` spreads the work. Moving client light off-thread would race block reads: not worth it (reasoned).

### W6-25 Chunk packet decode
- The codec already decodes on Netty. `ClientPacketListener#handleLevelChunkWithLight` hops to main, then `ClientChunkCache.replaceWithPacketData` parses the sections there.
- Pre-parsing sections on a worker is perf-2026-12 item C7: possible, high risk. See W6-35.

### W6-26 Minimaps (Xaero)
- Closed source; its threading is UNVERIFIED. Third-party mod, leave it.

## 4. JVM and OS tools

### W6-27 Virtual threads and structured concurrency
- Virtual threads suit blocking IO (HTTP, social, cosmetics downloads). JDK 24 (JEP 491, https://openjdk.org/jeps/491) removed carrier pinning in `synchronized`; 26.4 runs JDK 25. Gain for frame time: none expected (guess). Not for CPU work, not for region IO without a redesign. JDK 21 targets (1.21.1) still pin.
- Structured concurrency is still preview (JEP 505 in JDK 25, then 525, 533). Do not use.

### W6-28 Worker pool size
- `Util#makeExecutor`: `clamp(availableProcessors - 1, 1, getMaxThreads())`, `-Dmax.bg.threads` (1..255), a FIFO `ForkJoinPool`. So 23 workers on an i7-13700KF (reasoned). C2ME has its own pool settings (UNVERIFIED). See W6-34.

### W6-29 Windows QoS, affinity, Game Mode
- Microsoft: a focused or audible window already gets High QoS; minimised or hidden processes can be pushed to Medium, Low or Eco, which on hybrid CPUs may mean efficiency cores. `SetProcessInformation` / `SetThreadInformation` can opt out. https://learn.microsoft.com/en-us/windows/win32/procthread/quality-of-service
- We set no QoS, affinity or power throttling anywhere (grep).
- P-core affinity pinning: no evidence gathered. Not recommended.
- Game Mode: a Windows setting, not something to change from the client.
- Thread priority: we already use MMCSS for the render thread.

## 5. Shortlist: safe async wins that nothing we ship covers

### W6-30 Write player data, stats and advancements off the server thread
- Where: `PlayerList#save` -> `PlayerDataStorage#save`, `ServerStatsCounter#save`, `PlayerAdvancements#save`; `LevelStorageAccess#saveDataTag`
- Problem: compression and several file writes block the server tick at every autosave and pause.
- Fix: build the tag / JSON on the server thread, hand compress + `safeReplaceFile` to one ordered writer. Join it on quit, flush, backup, and before any read of the same file. Kill switch `-Dlads.asyncplayersave=false`.
- Thread: server; only the write goes to a worker.
- Already covered by: nobody (our grep found no mixin on these classes; no shipped mod advertises it). Leaf does it on Paper.
- Gain: a few to tens of ms per save; more on slow disks or with antivirus (guess).
- Risk: medium. Data loss if the join is missed.
- Proof: time `saveEverything` A/B with large stats and advancements; kill-and-reload test.
- Ports: all versions; names and classes differ on 1.8.9.

### W6-31 Load languages in the reload prepare stage
- Where: `LanguageManager#onResourceManagerReload` -> `ClientLanguage#loadFrom`
- Problem: JSON from every pack parsed on the render thread during apply.
- Fix: parse in prepare, swap the map in apply. Kill switch `-Dlads.asynclang=false`.
- Thread: render to worker.
- Already covered by: nobody found.
- Gain: tens of ms on vanilla, possibly hundreds on the 1.21.1 pack (guess). Measure first; drop if under 50 ms.
- Risk: low to medium (mods hooking the reload listener or `loadFrom`).
- Proof: timer around `loadFrom` on the pack, then A/B reload time and longest frame.
- Ports: 1.20.1 to 26.4 likely (UNVERIFIED per version).

### W6-32 Trial Ixeris
- Where: W6-14
- Problem: event polling shares the render thread; high-rate mice cost frames.
- Fix: A/B the mod as shipped (LGPL) before writing anything.
- Thread: render moves off the main thread.
- Already covered by: nobody (`RawMouseBatch` handles only part of it).
- Gain: large on 2000+ Hz mice by its own benchmarks, small at 500 Hz.
- Risk: medium-high (alt-tab, overlays, our pacing mixins).
- Proof: frame times with 1000/8000 Hz input, alt-tab and fullscreen loop.
- Ports: 26.4; other versions UNVERIFIED. Anti-ban: safe (reasoned).

### W6-33 Particle tick off-thread
- Where: `ParticleEngine#tick`; W6-12
- Fix: A/B AsyncParticles rather than rewrite.
- Already covered by: nobody.
- Gain: only in particle-heavy scenes (guess).
- Risk: medium-high (mod particles, BadOptimizations, C2ME random check).
- Proof: TNT / farm scene, frame times. Ports: 1.20.1 to 26.4 per the mod's builds (check each).

### W6-34 Cap the background pool on hybrid CPUs
- Where: `Util#makeExecutor`
- Fix: test `-Dmax.bg.threads=8/12/16` against default. JVM flag only, output identical.
- Already covered by: nobody (default).
- Gain: fewer frame spikes during chunk load, or nothing (guess); may slow generation.
- Risk: low. Proof: fixed-seed fly-through, 1% lows and chunks/s. Ports: versions with the property (UNVERIFIED for 1.8.9).

### W6-35 Pre-parse chunk sections off the main thread
- Where: `ClientChunkCache#replaceWithPacketData`
- Fix: parse into detached sections on a worker, swap on main in packet order.
- Already covered by: nobody.
- Gain: less main-thread time per chunk; size unknown.
- Risk: high (ordering with block updates, mod mixins).
- Proof: profile first. Ports: version-specific.

### W6-36 Opt the game out of power throttling when minimised or hosting LAN
- Where: launcher, `ProcessPriority.cs` area
- Fix: `SetProcessInformation(ProcessPowerThrottling)` off for the game process, mainly for LAN hosts who alt-tab.
- Already covered by: nobody.
- Gain: steadier host TPS when minimised on hybrid CPUs (guess). No gain when focused.
- Risk: low (more power on laptops). Proof: MSPT minimised A/B. Ports: all.

### W6-37 Off-thread structure locate
- Where: `ServerLevel` / chunk generator structure search (`/locate`, eyes of ender, treasure maps)
- Fix: compute on a worker from read-only generator data, apply on the server thread. Result must match vanilla exactly.
- Already covered by: nobody (Async Locator is stale).
- Gain: removes rare multi-second world freezes (guess).
- Risk: medium-high (structure check storage is shared; C2ME interaction).
- Proof: same seed, same result, tick time. Ports: version-specific.

### W6-38 Make our parallel entity tick coexist with C2ME
- Where: `AsyncMixinPlugin`
- Problem: inactive in the default 26.4 profile.
- Fix: audit what C2ME's thread checks reject, then allow it, or state clearly that it is off.
- Gain: large only in entity-heavy worlds. Risk: high, and tick order differs from vanilla, which conflicts with the vanilla-identical rule. Owner decision.

Not recommended: async pathfinding, async entity tracker, async spawning or random ticks, DAB, region or dimension threading. They change timing or behaviour, or give nothing with one player.

## 6. Ranked top 10

| Rank | ID | Gain | Risk | Effort |
|---|---|---|---|---|
| 1 | W6-30 async player/stat/advancement writes | low-medium, every autosave (guess) | medium | M |
| 2 | W6-31 off-thread language load | medium on big pack (guess) | low-medium | S |
| 3 | W6-32 Ixeris trial | high on high-Hz mice (published) | medium-high | S to test |
| 4 | W6-34 background pool cap | unknown, maybe none | low | S |
| 5 | W6-33 AsyncParticles trial | situational | medium-high | S to test |
| 6 | W6-36 power-throttling opt-out | low, minimised only | low | S |
| 7 | W6-37 async locate | rare but big freezes | medium-high | M |
| 8 | W6-35 chunk section pre-parse | unknown | high | L |
| 9 | W6-38 entity tick next to C2ME | high in heavy worlds | high | L |
| 10 | W6-27 virtual threads for our HTTP | negligible | low | S |
