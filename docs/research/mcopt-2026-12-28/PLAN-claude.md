# Claude plan: optimizing Minecraft 26.4 inside Lads Client (2026-12-28)

Research + plan only. No game code was changed. Sources: 9 Claude code reports (`code-1..9`, 163 findings), 5 Gemini code reports (`gemini-1..5`, 74 findings, each checked in `verify-gemini-*.md`), 11 web reports (`web-1..9`, `gemini-6`, `gemini-7`), our own code inventory (`inv-1`), and two measured baselines (`prof-1-legion-results.md`, `prof-2-arashpc-results.md`).

Rules for every item: worldgen bit-identical per seed, game logic vanilla-identical, nothing changes what or when the client sends to a server, coexists with Sodium / Lithium / C2ME / ScalableLux / Iris, own kill switch `-Dlads.<name>=false`, kept only if its A/B test passes.

## 1. What the profiles say

Measured, not guessed. This reordered the plan: several "obvious" ideas have no measurable share, and the biggest costs are not in Mojang's code.

| Scenario | Number | Real cause (share) |
|---|---|---|
| Startup, Legion | 17.5-18.0 s to title | One thread. Class loading + mixin 43.9 % of main; mixin config preparation alone about 3.5 s; **1.3-1.5 s waiting for Xaero's Patreon web request**; 0.3-1.1 s forced disk flush by sodium-extra; resource reload only about 2 s |
| Worldgen flight, Legion | 425 fps avg, **1 % low 60.7**; generation falls behind the flight | 5 C2ME workers saturated (4.3 cores). Surface rules 21.0 %, noise/density 17.9 %, palettes 14.8 %, biome lookup 9.1 % |
| 1 % lows, Legion | 56 of 58 frames over 33 ms contain a GC pause | Allocation 499-603 MB/s, G1 pauses about 26 ms. Without GC time 1 % low goes 60.7 → 78.3; without the first 15 s of warm-up too → 112.4 |
| Render thread, Legion | 0.93 core | **Xaero minimap + world map 26.0 %**, Fabric event dispatch 16.7 %, Sodium 14.6 %, our mod 10.1 % (HUD build 5.8 % inclusive), blaze3d 7.8 % |
| Chunk meshing, Legion | 1.9 cores | Sodium copies biome data per section: 32.8 % of builder time |
| Rejoin, Legion (HDD) | 3.45 s | `level.dat` write 0.90 s + `session.lock` flush 0.70 s **on the render thread** |
| Frame time, arash-pc | 525 fps avg, 1 % low 172.5, max 16.2 ms; no frame over 16.7 ms in flight | **Neither CPU- nor GPU-bound**: the render thread waits 43-53 % of the time for a free swapchain image (`acquireNextTexture`), after input is read. Java code runs 17-24 % of the time. Cause of the slow image return unverified (PC was in use, OBS open) |
| Caps, arash-pc | 60 cap: 59.9 fps, p99 20.1 ms. **144 cap gives 139.7 fps**, 1 % low 90.5 | The `framepacer` mod spins: 47-50 % of render-thread Java samples at 60 fps, 69 % at 144 fps; the render thread uses more CPU capped at 144 than uncapped |
| Entities, arash-pc | 350 entities + particles: 525 fps, 1 % low 187 | Entity visibility checks 34 % of render Java samples; **our particle hook boxes 15 arguments per particle: 59 MB/s**, half of render-thread allocation |
| Render thread, arash-pc | 0.31 core | Sodium terrain setup 42 % of Java samples in flight (section cache clean-up 9-11 %), own-player extraction 10-21 %, ours 6.9-16.4 % |
| GC, arash-pc | 0.03-0.28 % of time paused, longest 28.6 ms | Healthy: GC work is for weak PCs (Legion), not this one |

Not a problem in either profile: lock contention, the light thread, disk reads, the server thread (largest tick 5.07 ms), math helpers (flat profile, nothing over 4 %; `VoxelShape.clip` and `matchingSlot` have 0-1 samples).

Limits of the arash-pc run (`prof-2-arashpc-results.md`): one run per segment on a PC in use; no world generation, rain, signs, other players or input latency.

## 2. Phases

### Phase 0: safety and measuring (first, small)

| Item | From | What | Proof |
|---|---|---|---|
| Anti-ban: fast-close sends "player loaded" early; IP_TOS set on the socket | C5 anti-ban section, C9-12 (both confirmed in our code) | Handed to hub chat `tb9e9d4af` today: gate or make visual-only, remove IP_TOS, check the `mod_list` payload | Packet capture equals vanilla order and timing |
| Our parallel entity tick changes tick and RNG order, on by default without C2ME | C8-20 | Default off; singleplayer opt-in only | Same-seed mob behaviour run |
| Light budget floor bug | C8-14 | One-line fix | Light queue drains under load |
| `EnumValuesHook` has no kill switch | inv-1 | Add `-Dlads.enumValues=false` | Starts with it off |
| Benchmark harness in the mod | inv-1 (none exists) | `lads bench`: fixed seed, fixed flight path, writes frame CSV, chunks/s, GC pauses, startup phases. Reuses today's rig (`prof-1/2-*-setup.md`) | Two runs within 3 % of each other |
| Worldgen identity checker | hard rule 1 | Generate 32x32 chunks for 3 seeds with switch on and off; compare blocks, biomes, heightmaps, structure starts and references, block entities, scheduled ticks per chunk | 100 % equal or the change is dropped |
| Latency measuring | W4, C9 | Driver frame reports (`vkGetLatencyTimingsNV`), PresentMon `MsUntilDisplayed` / `MsGPULatency`, a GPU-bound scene (render distance 32, high resolution) | Baseline table for Off / our pacer |

### Phase 1: the costs the profile found in shipped mods and our own code (largest gain per hour)

| Item | Measured | What changes | Thread | Switch | Effort |
|---|---|---|---|---|---|
| P1-1 Xaero Patreon check blocks startup | 1.31-1.47 s of 17.5 s | Run `Patreon.checkPatreon` off the main thread (mixin into the Xaero lib) or serve it from a daily cache. It is Xaero's own web site, not a game server | main → worker | `lads.xaeroAsyncPatreon` | S |
| P1-2 sodium-extra forced flush at startup | 0.31-1.06 s (HDD) | Skip the write when the config is unchanged; otherwise write without the forced flush | main | `lads.configFlush` | S |
| P1-3 Voice chat config writes, log to standard output | 0.12-0.31 s, 0.38-0.91 s | Same idea; check a normal launcher start first (QA redirect may cause the log part) | main | same | S |
| P1-4 Xaero world map writes on the render thread | 14.3 % of render thread (`MapWriter.onRender`), plus 27.6 % of render-thread allocation (`ConsistentBitArray`) | We already pace it (`lads$pace`). Give it a hard time slice per frame, and reuse the bit arrays | render | `lads.xaeroPace` | M |
| P1-5 Xaero minimap | rest of the 26.0 % | Measure by part first (chunk scan, radar, texture upload), then cap its update rate like the HUD | render | `lads.minimapCap` | M |
| P1-6 Our HUD build | 5.8 % inclusive of render thread at 425 fps | Look inside `HudCapture.build`: which HUD element costs it, then cache it | render | exists | S-M |
| P1-7 Fabric event dispatch | 16.7 % of render thread | Find which listeners (per mod) eat it; fix ours, cap or patch others | render | per fix | M |
| P1-8 `level.dat` + `session.lock` on the render thread at join | 1.59 s of 3.45 s (HDD) | Ordered background writer (C8-01, C8-17); file content and order unchanged | render → writer | `lads.asyncSaves` | M |
| P1-9 Sodium biome copy per section | 32.8 % of builder time (`LevelSlice.copyData`) | Copy biome data lazily (only when a block in the section asks for a biome colour), or cache the unpacked section. Offer upstream | builders | `lads.sodiumBiomeCopy` | M |
| P1-10 Creative tabs rebuilt on login by TCDCommons | 10 of 29 samples (hint only) | Measure; defer to first inventory open | render | later | S |
| P1-11 Our particle hooks box their arguments (`ladsStyle`, `ladsCull`, `ladsLightCached`) | 59.3 + 4.9 + 4.7 MB/s (arash-pc); 67.7 MB/s of ours in the stress scene | Hooks that do not box (no 15-argument `@WrapOperation`); skip early when the particle has no style | render | exists | S |
| P1-12 Our `cullPitCrowdPlayer` hook on every entity | 8.1 % of render Java samples in the stress scene | Test first: the cost may be the first memory touch of each entity and would only move | render | exists | S |
| P1-13 Sodium section cache clean-up every frame | 9.2-11.5 % of render Java samples (`ClonedChunkSectionCache.cleanup`, a `removeIf` over the whole cache) | Clean on a timer or only when over size; offer upstream | render | `lads.sodiumCacheCleanup` | S |
| P1-14 Own-player extraction | 10-21 % of render Java samples | Find what inside `extractPlayerState` costs it (which mod hooks it) | render | per fix | M |
| P1-15 `RegionFile.write` throws about 90 exceptions per second while flying | 11,263 in 125.8 s on the C2ME storage thread | Find the cause (C2ME or vanilla path); exceptions as control flow | storage | - | S |

### Phase 2: 1 % lows: GC and allocation

| Item | From | What | Proof (both PCs, bench flight) |
|---|---|---|---|
| GC A/B | W5, prof-1 | Shipped G1 50 ms vs G1 20 ms / smaller young vs generational ZGC (Mojang's default on Java 25) vs generational Shenandoah. The 2026-12 "GC tuning ruled out" note predates this measurement | 1 % low, frames over 16.7 / 33 ms, avg fps loss under 3 %, memory |
| Cut the measured allocation sites | prof-1 §2 | Xaero bit arrays 5.8 %, `OreFeature.doPlace` 5.5 % (G1-09 scratch buffers, identity-checked), `SectionOcclusionGraph.scheduleFullUpdate` 3.2 %, `XoroshiroRandomSource.<init>` 2.8 %, `Climate.TargetPoint.toParameterArray` 2.2 % (G1), C2ME `flushUnloadedStatus` 5.1 % and Sodium `Tree.<init>` 4.6 % (report upstream) | MB/s per thread before / after |
| Warm-up | prof-1: first 15 s hold 381 of the 638 worst frames; JIT still uses 1.4 cores in minute three | Ship a JDK 25 AOT cache with method profiles through TheLadsBoost (earlier test: -3.7 s start on cyrax). Prewarm the Boost class cache after every update (W3: cold cache costs about 8 s) | fps in seconds 0-15 of the flight, world create time (8.49 s now) |
| String dedup, pre-touch | W5 | A/B only | same |

### Phase 3: world generation (bit-identical)

Measured shares are of C2ME worker time (prof-1 §2). Every item goes through the identity checker.

| Item | From | Measured share it attacks | Effort | Risk |
|---|---|---|---|---|
| Fold the surface rule tree per chunk (dead biome branches removed before the per-block loop) | C1-01 | 21.0 % (`SequenceRule` 24.5 % + `ConditionRule` 17.1 % of `fillChunk`) | M | Low: same rules, fewer calls |
| Cheap height query + memo in `NoiseChunk` setup | C1-02 | 14.8 % (`sampleVolume` 9.7 %, `findColumnMaxY` 4.2 %) | M | Low |
| Biome lookup: primitive Climate search without `TargetPoint` arrays; hoist biome zoom corner lookups | G1 (verified), G1-02 | 5.8 % + 3.3 % | M | Medium: float order must not change |
| C2ME density-function compiler A/B | W1 | 17.9 % noise + density | S (config) | Must pass identity check |
| Palette `get` / `getAndSet` in terrain fill | prof-1 | 14.8 % | M | Lithium overlap: check first |
| Save stronghold ring positions in the world | C1-04 | about 416k biome samples per world load | S | Low |
| Carver start cache; jigsaw box test; lazy ore richness; template bounds; badlands offset; Beardifier cull | C1-05, C1-03, C1-12, C1-08, C1-09, C1-10, G1-07 | 1-3 % each | S each | Low |
| Structure Layout Optimizer mod | W1 | structure starts 1.5 % in flight, 11 % in world create | S | Check identity |
| Lazy attribute system in `WorldGenRegion` | G1-01 (verified) | not measured | S | Low |

Not done: more C2ME workers (they would take CPU from meshing and the render thread; cheaper generation is the fix).

### Phase 4: startup and world join

| Item | From | Measured | Effort |
|---|---|---|---|
| Mixin config preparation, 142 mods | prof-1 timeline 2.5-6 s | about 3.5 s, class count flat: pure ASM parsing on one thread. Pre-read mixin classes on workers, or cache the prepared result in the Boost cache | L (research first) |
| Singleplayer registry parse thrown away and redone; world data rebuilt on every join | C5-03, prof-1 rejoin (registry 28 %, Climate 25 %, noise setup 20 % of pool samples) | part of 3.45 s rejoin and 8.49 s create | M |
| Atlas upload: one texture + draw per sprite per mip | C5-01 | atlas / mipmaps 11 % of startup samples | M |
| Shader and pipeline cache on disk (Vulkan pipeline cache) | C5-02, C3-08 | 1.2 s Vulkan init + first-use hitches | M |
| DataFixers, language files, audio device, fonts off the render thread | C5-09, C5-06, C5-08, C5-07, C8-11, G3-02 | DFU 9.5 % of main | S-M each |
| Mojang auth calls joined before the window shows | G3-01 (verified) | not measured: time it first | S |
| Tags in parallel; reload tasks drained more than once per frame; jar index | C5-04, C5-12, C5-11 | small | S each |
| FerriteCore on 26.4 (26.4 build exists) | W8 | memory, not time | S |
| ModernFix on 26.4 | W8 | third-party fork 3 days old: wait | - |

### Phase 5: saves and other work off the main and server threads

What can go async, and what cannot. The server thread is not a limit today (0.26 core), so these are about hitches and crash safety, not fps.

| Item | From | Why | Stays on thread |
|---|---|---|---|
| Stats and advancements overwrite real files on the server thread | C8-02, T02 | Hitch every 300 s and on each pause; a crash mid-write corrupts them | Snapshot is taken on thread; only the write moves; write to temp then rename |
| Player data + `level.dat`, ordered writer | C8-01, C8-17 (same writer as P1-8) | Same | Same |
| Spread entity autosave over ticks | C8-03, C2-01, T03 | C2ME autosave is 27.8 % of the server thread | Order per chunk |
| `options.txt`, `servers.dat`, `usercache.json` writer | C8-04, G5-11 | Render-thread disk waits | Last write wins |
| Sound start waits for the sound thread (music decode) | T01, C8-06 | Main-thread stall when music starts | Source bookkeeping |
| Advancement inventory scan, lazy loot context; goal flags as bitmask; menu sync; recipe reuse | T04, T05, T07, T09, T20, G4-16 | Tick cost with many mobs / containers | All of it (logic), only made cheaper |
| Structure scan prefetch | C8-07 | Locate / eye of ender stalls | Result applied on thread |

Demoted by the profile: chunk parse off the main thread (C2-08, C8-05): with C2ME it already runs on workers and is 3.9 % there. Region compression change (C2-02): compression barely shows. Async pathfinding, late chunk apply, dropping the sound join: unsafe (verify-gemini-4, -5).

### Phase 6: frame pacing and NVIDIA Reflex

Order matters: pacing first, then Reflex on top.

1. **One sleeper per frame (C9-05), and it must not spin.** Today the vanilla limiter, the FramePacer mod, our `InputLatency26` and Dynamic FPS can each sleep. Measured: all capped pacing is in the `framepacer` mod, which spins for 47-69 % of render Java samples, and a 144 cap gives 139.7 fps. One owner decides; the others step aside; the wait uses a high-resolution waitable timer (C9-06, G7-03) with a spin of at most 250 us.
2. **Reflex On / On + Boost on Vulkan (C9-01, W4, G7-01a).** 26.4 uses Vulkan whenever shaders are off, which is the default. LWJGL already ships `NVLowLatency2`: no DLL, no JNI.
   - Device: enable `VK_NV_low_latency2` + `VK_KHR_present_id` (Gemini's report missed the second; verify-gemini-6-7).
   - Per frame: `vkLatencySleepNV` just before `pollEvents` → markers `SIMULATION_START/END`, `RENDERSUBMIT_START/END`, `PRESENT_START/END` → present with a present id. The fps cap goes into `minimumIntervalUs`; the other sleepers are off while Reflex is on.
   - Setting in Lads options: Off / On / On + Boost. Default **On** on NVIDIA + Vulkan; Boost is opt-in (it only stops the GPU clocking down: heat and battery on laptops; off on battery).
   - AMD: `VK_AMD_anti_lag` through the same hook. Intel and OpenGL (shaders on, 1.21.x, 1.20.1, 1.8.9): our pacer stays; real Reflex is not possible on OpenGL.
3. Small ones: cap just under refresh for VRR (C9-03), wait for the swapchain image before reading input (C9-02), pacer blocks instead of spinning (C9-06), nanosecond partial tick (C9-07), borderless flip check (C9-09), GL error queries off (C9-04), adaptive vsync (C9-10).

Honest expectation, corrected by the arash-pc recordings: uncapped, the render thread sits 43-53 % of the time in `acquireNextTexture`, and that wait is **after** the input read. That is exactly the wait Reflex (or acquiring before input, C9-02) moves in front of the input read, so a gain is plausible there even though the GPU is only half busy. It is not proven: no input was injected, `MsUntilDisplayed` is already 1.1-1.4 ms, and the cause of the slow image return is unknown. Capped, the limiter already sleeps before input: expect steadier timing, little latency. First step is therefore a repeat on an idle PC with present mode, swapchain image count and click-to-photon recorded. Reflex ships only if the A/B (Off, our pacer, On, On + Boost; GPU-bound, swapchain-bound and capped scene; both PCs) shows lower latency than our pacer with no fps loss over 2 %.

Anti-ban: Reflex changes when a frame starts, nothing else. Clicks and movement stay per tick, no packet changes. Late mouse read (C9-13) is not done.

### Phase 7: rendering, entities, text

The stress leg shows entity rendering is cheap on a fast CPU, so these come after phases 1-3 and each needs a counting run on Legion first.

| Item | From | Note |
|---|---|---|
| Redundant pipeline / descriptor work per draw; cached mapped pointer for Vulkan uniform buffers | C3-02 = G2-01, G2-02 | blaze3d is 7.8 % of the render thread |
| Section occlusion graph full updates | prof-1 | 15.2 % of render-thread allocation |
| Weather biome cache; render types prepared once per group; quadratic group loop; particle removal in one pass | C3-01, C3-09 = C4-06, C3-05, C3-07 | weather only in rain |
| Signs: skip far-side and blank lines; text layout cache; name tag cache; text width without rasterizing; glyph `TextureSetup` cache | C4-01, C4-02, C4-05, G2-10, G2-04 | needs a sign / name-tag scene |
| Layered mobs animated twice; item bbox cache; one-pass glowing outline | C4-03, C4-07, C4-04 | |
| Our own: `FarBlockEntities` two string lookups per block entity per frame; embedded ETF/EMF hook on every `ModelPart.render` | inv-1 | count first |
| Uncached friends list and scoreboard sidebar (ours too) | gemini-6 (verified) | |

### Phase 8: other versions and the Sunflower MC pack

- Ports: each kept item is ported to 26.3, 1.21.11, 1.21.1, 1.20.1 where the same code exists (every code report lists ports per finding). 1.8.9 only gets pacing and startup items.
- ScalableLux on 26.3 and 1.20.1 (C2-12). Redundant light copies dropped where ScalableLux runs (C2-04).
- Sunflower MC (web-9): no big performance mod is missing. Join stalls to fix: furnace fuel list rebuild (up to 1.5 s), a glass mod 0.3-0.5 s, JEI + Regions Unexplored (about 15 s of lower fps), Carryon list matching. Server changes only through the update gate.

## 3. Dropped, with reasons

- Math helper rewrites (C6): profile is flat; nothing over 4 %.
- Own density-function compiler, Vector API, fma: breaks same-seed-same-world.
- Parallel block shape cache: shape race (ruled out before).
- Multiplayer join replies sent sooner (C5-10), Krypton-style network changes, IP_TOS, late mouse read: packet timing (Anti-Ban rule).
- Entity tick throttling: changes behaviour.
- NvAPI driver profile edits, DLL injectors, Special K style hooks: lasting driver changes or ban risk.
- Gemini items marked WRONG or UNSAFE by verification: G1-04, G1-08, G1-11, G2-03, G2-06, G2-07, G2-09, G3-08, G3-09, G3-12, G4-02, G4-07, G4-11, G4-12, G5-02, G5-05, G5-06, G5-07, G5-08, G5-09, G5-12.

## 4. Top 15, in order

| # | Item | Phase | Gain | Confidence | Risk | Effort |
|---|---|---|---|---|---|---|
| 1 | Anti-ban fixes + parallel entity tick default off | 0 | safety | confirmed in code | - | S |
| 2 | Benchmark harness + worldgen identity checker | 0 | makes the rest provable | - | - | M |
| 3 | Xaero Patreon check off the main thread | 1 | -1.3 to -1.5 s startup | measured | Low | S |
| 4 | GC A/B (ZGC / G1 20 ms) | 2 | Legion 1 % low 60 → up to 78 | measured ceiling | Low | S |
| 5 | Xaero world map + minimap time slice | 1 | up to 26 % of render thread | measured | Low | M |
| 6 | Surface rule folding | 3 | up to 21 % of worldgen | measured share | Low | M |
| 7 | `level.dat` / `session.lock` / stats / player data writer | 1, 5 | -1.6 s rejoin on HDD, no autosave hitch | measured | Medium | M |
| 8 | Sodium biome copy | 1 | up to 33 % of meshing | measured share | Medium | M |
| 9 | Config flushes at startup | 1 | -0.3 to -1.4 s | measured | Low | S |
| 10 | One sleeper per frame, no spinning | 6 | 144 cap reaches 144; capped play stops burning 47-69 % of render samples | measured | Low | S |
| 11 | `NoiseChunk` height query + biome lookup | 3 | up to 15 % + 9 % of worldgen | measured share | Medium | M |
| 12 | AOT cache + Boost prewarm | 2 | first 15 s of play, world create, cold start after updates | reasoned + earlier test | Medium | M |
| 13 | Reflex On / On + Boost on Vulkan (+ acquire before input) | 6 | moves the measured 43-53 % swapchain wait in front of the input read; size unproven | measured wait, gain reasoned | Medium | M |
| 14 | Mixin config preparation | 4 | up to 3.5 s startup | measured share, fix unproven | High | L |
| 15 | Allocation sites (our particle hooks 59 MB/s, ore, occlusion graph, random source, Climate) | 1, 2, 3 | fewer GC pauses | measured share | Low-Medium | M |

## 5. Open points

- Input-to-photon latency was not measured (needs real mouse input on a PC in use). Phase 0 adds the driver's own frame reports instead.
- G-SYNC and NVCP Low Latency state on arash-pc are unknown. Why swapchain images return slowly there is unknown too (compositor, OBS, second screen, driver): repeat on an idle PC.
- arash-pc ran one segment each while the PC was in use; shares are approximate.
- Legion ran at 854x480 on an HDD; disk numbers are worse than on an SSD, GPU numbers better than at 1080p.
- No clean "load saved chunks" profile yet: the second flight still generated terrain.
