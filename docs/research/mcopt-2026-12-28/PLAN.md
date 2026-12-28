# Merged plan preview: optimizing Minecraft 26.4 inside Lads Client (2026-12-28)

Research and plan only. No game code was changed. Full plans: `PLAN-claude.md`, `PLAN-gemini.md`. Fact check of Gemini's plan: `verify-gemini-plan.md`.

## 1. What was done

| Work | Who | Output |
|---|---|---|
| Decompiled 26.4 (7,536 classes) and read it by area | 9 Claude agents, 5 Gemini agents | `code-1..9` (163 findings), `gemini-1..5` (74 findings) |
| What other people found (mods, issue trackers, papers, driver docs) | 9 Claude web agents, 2 Gemini web agents | `web-1..9`, `gemini-6`, `gemini-7` |
| Our own performance code and shipped mods | 1 agent | `inv-1` |
| Every Gemini finding checked against the source | 6 Claude agents | `verify-gemini-*`: 43 confirmed, 64 partly right, 16 wrong, plus unsafe ones |
| Measured baseline, Legion (startup, world generation, rejoin) | recordings + 1 agent | `prof-1-legion-results.md` |
| Measured baseline, arash-pc (frame time, caps, entity stress) | recordings + 1 agent | `prof-2-arashpc-results.md` |

## 2. What the measurements say

| Where | Number | Cause |
|---|---|---|
| Startup (Legion) | 17.5-18.0 s | One thread: class loading + mixins 43.9 %. **1.3-1.5 s waiting for Xaero's Patreon web request**, 0.3-1.1 s forced disk flush by sodium-extra, about 3.5 s preparing mixin configs |
| World generation (Legion) | 425 fps, 1 % low 60.7; generation falls behind the flight | 5 C2ME workers full. Surface rules 21.0 %, noise 17.9 %, palettes 14.8 %, biome lookup 9.1 % |
| 1 % lows (Legion) | 56 of 58 frames over 33 ms hold a GC pause | 499-603 MB/s allocated. Without GC time 60.7 → 78.3 (ceiling) |
| Render thread (Legion) | 0.93 core | Xaero maps 26.0 %, Fabric events 16.7 %, Sodium 14.6 %, ours 10.1 % |
| Chunk meshing (both PCs) | 33-37 % of builder time | Sodium copies biome data for every section |
| Rejoin (Legion, HDD) | 3.45 s | `level.dat` + `session.lock` written on the render thread: 1.59 s |
| Uncapped (arash-pc) | 525 fps, 1 % low 172.5 | Render thread **waits 43-53 % of the time for a swapchain image, after input is read**. Java runs 17-24 %. Cause of the slow return unverified |
| Capped (arash-pc) | 144 cap gives 139.7 fps | `framepacer` mod spins: 47-69 % of render samples |
| Entity stress (arash-pc) | 525 fps | **Our particle hook boxes arguments: 59 MB/s**; entity visibility checks 34 % |
| GC (arash-pc) | 0.03-0.28 % paused | Healthy there |

Not a problem on either PC: locks, the light thread, disk reads, the server thread (largest tick 5.07 ms), math helpers.

Biggest surprise: most measured cost is in shipped mods and our own hooks, not in Mojang's code. Mojang's own bad code shows mainly in world generation, startup, and saves on the wrong thread.

## 3. Where the two plans agree

- Measure first; every change behind `-Dlads.<name>=false`; world generation byte-identical (hash test over 3,072+ chunks); nothing that changes packets.
- Fix the two anti-ban gaps first (handed to hub chat `tb9e9d4af` today).
- Startup: Xaero Patreon wait and sodium-extra flush off the main thread.
- Xaero map work capped per frame; our HUD and hooks slimmed.
- World generation: fold the surface rule tree (C1-01), biome lookup hoist (G1-02), C2ME density compiler A/B, cheap height query (C1-02), stronghold cache (C1-04).
- One ordered background writer for `level.dat`, player data, stats, advancements, options.
- Sodium biome copy.
- Reflex only on Vulkan through `VK_NV_low_latency2` + `VK_KHR_present_id`, pure LWJGL, no DLL. Default On, Boost opt-in. One sleeper per frame. `VK_AMD_anti_lag` for AMD. No driver profile edits, no injectors.
- FerriteCore now; ModernFix waits (the 26.4 fork is days old).
- Dropped: parallel entity ticking, async pathfinding, late chunk apply, sound join removal, fma / Vector API in noise, late mouse read, network changes.

## 4. Where they differ, and the decision

| Topic | Claude | Gemini | Decision |
|---|---|---|---|
| When to do pacing + Reflex | Phase 6 | Phase 3 | **Gemini's order.** The arash-pc recording shows the swapchain wait and the spinning pacer are the largest costs on a strong PC |
| Acquire the swapchain image before reading input (C9-02) | do it | only if measured | Now measured (43-53 % wait after input): A/B it together with Reflex |
| GC collector A/B | #4 | #1 | Keep the A/B, rank mid. It fixes Legion-class PCs; arash-pc is already healthy. 78.3 is a ceiling, not a promise |
| Mixin config preparation (3.5 s), AOT cache, Fabric event dispatch (16.7 %) | in plan | missing | Keep (measured) |
| Latency numbers through the driver's PCL events (`MsPCLatency` in PresentMon) | driver frame reports only | adds the ETW provider | Add Gemini's: gives a real latency number without a camera |
| Ixeris, Optimized Block Entities mods | not planned | A/B | A/B only, last. Both overlap code we already have (`RawMouseBatch`, our block-entity culling); gains are the authors' numbers |
| ScalableLux 0.3.0-alpha.0.10 → alpha.0.19 | not listed | bump | Add (small) |
| Tick-loop micro changes (about 20) | low priority | one bundle | Low priority, one switch each, with the conditions from `verify-gemini-4` (visit order, tie order, float order) |
| Parallel `Commands` construction on reload | not planned | planned | Dropped: mod command registration would run off its thread |
| Present id on submit | not needed | attach | Optional; only if markers attribute wrongly |

Errors found in Gemini's plan (not carried over): an invented "workers 82-99 %" figure; Sunflower MC gains labelled measured although two are guesses; particle random-source change credited with a 2.8 % site it cannot touch; two frame-time ranges found in no source; several conditions from the verify reports left out. No unsafe variant was scheduled, and about 90 of its 100 numbers match their source.

## 5. Order of work

| Phase | Content | Why here |
|---|---|---|
| 0 | Anti-ban fixes; parallel entity tick default off; bench harness (`lads bench`), world-generation identity checker, latency measuring; repeat the arash-pc run on an idle PC | Makes every later claim provable |
| 1 | Costs in shipped mods and our code: Patreon wait, config flushes, Xaero map slice, our particle boxing, HUD build, Sodium biome copy and cache clean-up, Fabric dispatch, join-time file writes | Largest measured gain per hour, low risk |
| 2 | Pacing and Reflex: one sleeper that does not spin → Reflex On / On + Boost → AMD Anti-Lag → VRR cap | Owner's request; largest measured cost on arash-pc |
| 3 | 1 % lows: GC A/B, allocation sites, AOT cache + Boost prewarm | Legion-class PCs |
| 4 | World generation, byte-identical | 61 % of CPU while exploring |
| 5 | Startup and world join | Mixin prep, registry re-parse, atlas upload, shader cache |
| 6 | Saves and other work off the main and server threads | Hitches and crash safety |
| 7 | Rendering, entities, text, tick loop; mod A/Bs | Each needs a counting scene first |
| 8 | Ports to 26.3, 1.21.11, 1.21.1, 1.20.1, 1.8.9; Sunflower MC join stalls (through the update gate) | After 26.4 proves each item |

## 6. Top 15

| # | Item | Gain | Basis | Risk | Effort |
|---|---|---|---|---|---|
| 1 | Anti-ban fixes; parallel entity tick default off | safety | confirmed in code | - | S |
| 2 | Bench harness + identity checker + latency measuring | proof for the rest | - | - | M |
| 3 | Xaero Patreon wait + config flushes off the main thread | up to 1.6-2.5 s of startup (HDD, network dependent) | measured waits | Low | S |
| 4 | One sleeper per frame, no spinning | 144 cap reaches 144; 47-69 % of render samples freed when capped | measured | Low | S |
| 5 | Reflex On / On + Boost on Vulkan, acquire before input | moves a 43-53 % wait in front of the input read; size unproven | measured wait | Medium | M |
| 6 | Our particle hooks without boxing | 59 MB/s less on the render thread in particle-heavy scenes | measured | Low | S |
| 7 | Xaero world map + minimap time slice | up to 26 % of the render thread (Legion) | measured share | Low | M |
| 8 | Surface rule folding (C1-01) | up to 21 % of world generation | measured share | Low | M |
| 9 | Sodium biome copy | up to 33-37 % of meshing | measured share, both PCs | Medium | M |
| 10 | Ordered background writer (`level.dat`, `session.lock`, player, stats, advancements) | 1.6 s of rejoin on an HDD; no autosave hitch; no torn files | measured | Medium | M |
| 11 | GC A/B (G1 20 ms, generational ZGC, Shenandoah) | Legion 1 % low 60.7 → at most 78.3 | measured ceiling | Low | S |
| 12 | Height query + biome lookup in world generation (C1-02, G1-02) | up to 15 % + 9 % of world generation | measured share | Medium | M |
| 13 | AOT cache + Boost prewarm after updates | first 15 s of play, world create, cold start | earlier test + reasoning | Medium | M |
| 14 | Mixin config preparation | up to 3.5 s of startup | measured share, fix unproven | High | L |
| 15 | Sodium section cache clean-up; own-player extraction; ore / occlusion graph allocation | 9-21 % of render Java samples; fewer GC pauses | measured share | Low-Medium | M |

## 7. Reflex, short

- Works only on Vulkan, which 26.4 uses whenever shaders are off (the default). OpenGL (shaders on, older versions) keeps our pacer.
- Per frame: sleep (`vkLatencySleepNV`) just before input is read → six markers → present with a present id. The fps cap is passed to the driver; every other sleeper is off while Reflex is on.
- Setting: Off / On / On + Boost. On by default on NVIDIA; Boost opt-in (it only stops the GPU clocking down: more heat, off on battery).
- Ships only if a four-way A/B (Off, our pacer, On, On + Boost) on both PCs shows lower latency than our pacer, fps loss under 2 %, and resize / alt-tab / minimize stay clean with validation layers on.
- Anti-ban: changes when a frame starts, nothing else. Same class as an fps cap.

## 8. What can run async, and what cannot

Can move off the main or server thread (result identical, order kept):
web checks and config writes at startup; world, player, stats, advancement, options and server-list file writes (snapshot on thread, write on one ordered writer, temp file then rename); screenshot encoding; language, font and DataFixer setup; Mojang auth calls before the title screen; atlas assembly; music decode-ahead; point-of-interest encoding; structure scan prefetch; mixin class pre-reading.

Cannot (checked, breaks behaviour or crashes): parallel entity ticking, async pathfinding, applying chunks late or out of order, dropping the wait on sound start, sound engine reload off thread, narrator off thread, mod command registration off thread.

## 9. Open points

- Input-to-photon latency was not measured; phase 0 adds it.
- Why swapchain images return slowly on arash-pc is unknown (PC was in use, OBS open). Repeat idle before sizing the Reflex gain.
- Legion ran at 854x480 on an HDD: disk numbers are worse than on an SSD.
- Not covered by any recording: rain, signs, many players, loading already-saved chunks on Legion.
