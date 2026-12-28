# Verification of gemini-6-web-finds.md and gemini-7-reflex.md (2026-12-28)

Verdicts: CONFIRMED / PARTLY / WRONG / UNCHECKED. Source = game source under `lads-qa-ab/mcsrc/26.4`. Tree = TheLadsCore in this worktree. Nothing was built or run, so no performance number below was reproduced. "CONFIRMED" for a number means the author really published it.

Gemini-7 says the game source is not present. It is, so its source claims were never checked against source files.

## Gemini-6

| ID | Claim | Verdict | Evidence | Duplicate / Gemini-only |
|---|---|---|---|---|
| S1-a | Java moves OpenGL to Vulkan, SDL3 | CONFIRMED | https://www.minecraft.net/en-us/article/another-step-towards-vibrant-visuals-for-java-edition | web-4 |
| S1-b | Vanilla Vulkan lacks Reflex and Anti-Lag extensions | CONFIRMED | `VulkanFeatureSets` (source) | W4-01, W4-14 |
| S1-c | MC-307938 AMD slow on Vulkan | PARTLY (title real, Resolved; "halved, shader stalls" not checked) | https://mojira.dev/MC-307938 | Gemini-only |
| S1-d | MC-308102 is same AMD performance bug | WRONG (friends-only world joinable on LAN) | https://mojira.dev/MC-308102 | - |
| S1-e | MC-307384 Vulkan fullscreen VSync tearing, fixed | CONFIRMED | https://mojira.dev/MC-307384 | Gemini-only |
| S1-f | MC-307830 window misdetected unfocused, FPS capped | PARTLY (20 FPS cap on Vulkan, fixed; stated cause not seen) | https://mojira.dev/MC-307830 | Gemini-only |
| S1-g | MC-313588 memory spikes, freezes, 26.3/26.4 | PARTLY ("extreme FPS drops", 26.3; heap figures not seen) | https://mojira.dev/MC-313588 | Gemini-only |
| S1-h | MC-295893 buffer upload regression | CONFIRMED (fixed, 1.21.5) | https://mojira.dev/MC-295893 | - |
| S1-i | MC-273262 GC stutters under G1 | CONFIRMED (reopened) | https://mojira.dev/MC-273262 | web-7 |
| S1-j | Compact headers: 10-22% heap, fewer GCs | PARTLY (JEP: 22% heap, 8% CPU in one SPECjbb setting; cited page is a bare homepage). Already set in `LaunchService.cs:621` | https://openjdk.org/jeps/519 | W5-03, in tree |
| S1-k | ZGC helps servers, can hurt weak clients | UNCHECKED | none given | W5-01 |
| S1-l | VectorX needs incubator vector module flag | CONFIRMED | https://github.com/etil2jz/VectorX | W5-07 |
| G6-01 | Build Reflex; reflex-antilag is ARR precedent | CONFIRMED (the "1-3 frames, 15-50 ms" is unsupported) | https://modrinth.com/mod/reflex-antilag | W4, C9-01 |
| G6-02 | Sodium 3554/3555: VarHandle slow, moved to Unsafe | PARTLY (issue and merged PR real, one tester; "needs --add-opens" wrong; "2x-18x prevented" overstated) | https://github.com/CaffeineMC/sodium/pull/3555 | Gemini-only |
| G6-03 | Ixeris threaded polling, buffered raw input numbers | CONFIRMED. Buffered raw input already remade (`RawMouseBatch`) | https://modrinth.com/mod/ixeris | W6-14, W6-32 |
| G6-03b | Ixeris 4.7.1 fixed raw-input compatibility with Flashback | WRONG (PR 162 replaces a colliding mouse-grab accessor, a mixin conflict) | https://github.com/decce6/Ixeris/pull/162 (repo as cited by Gemini) | - |
| G6-04a | Blindspot exists, LGPL, 26.4; FPS numbers | CONFIRMED (author's numbers) | https://modrinth.com/mod/blindspot, https://github.com/Cheter0410/blindspot | Gemini-only |
| G6-04b | Sidebar 1.3 ms to 0.04 ms | PARTLY (string not found; 455 to 1188 FPS implies about 1.36 ms) | same | Gemini-only |
| G6-04c | Sidebar scans all scores every frame | CONFIRMED (`Scoreboard.java:170-179`; filter and sort are in Hud) | source | Gemini-only |
| G6-04d | getFriends rebuilt every rendered frame | CONFIRMED (`Minecraft.java:1213` calls `tick()`, which calls `getFriends()`; `PresenceHandler.java:91`) when friend list is on | source | Gemini-only |
| G6-04e | Map-wall linear scan, boat status rescans | PARTLY (`getStatus` call site confirmed; costs not checked) | source | Gemini-only |
| G6-05 | DFU map decode is O(N^2); fastmapcodec | PARTLY (commit e0b245e adds `Object2ObjectArrayMap.putIfAbsent`; fix PR 110 is open, not merged, and says "several seconds"; "10-15 s" unsupported; 26.4 DFU version not proven) | DFU PR 110 on github.com/Mojang/DataFixerUpper | Gemini-only |
| G6-06 | EntityCollisionOptimizer, big MSPT cuts | CONFIRMED (MIT; 672.4/394.1/34.5 ms; single run each, 26.3 GameTest) | https://modrinth.com/mod/entity-collision-optimizer (slug checked via API) | Gemini-only |
| G6-07 | OBE/BBE mesh block entities, 50 to 470 | CONFIRMED (author's numbers). Tree already has its own chest/pot path (`feature/ebe`) | Modrinth OBE page | BBE/EBE: web-2, web-9. OBE: Gemini-only |
| G6-08 | ImmediatelyFast batching, Tekst text caching | CONFIRMED (IF numbers are from 1.19.3; IF mixins already embedded) | https://api.modrinth.com/v2/project/tekst | IF: web-2. Tekst: Gemini-only |
| G6-09 | Jasione/Redirected remove values() clones | CONFIRMED licences; already remade (`EnumValuesRewriter`) | Modrinth | W5-09, in tree |
| G6-10 | NotEnoughPalette replaces SimpleBitStorage unpacking | CONFIRMED (MIT, 26.2 numbers; `PalettedContainer.java:25`) | Modrinth NotEnoughPalette | Gemini-only |
| G6-11a | Leaf: skip player check when fire off | PARTLY (commit 178dd0cd real; no `doFireTick` in 26.4, it is `FIRE_SPREAD_RADIUS_AROUND_PLAYER`; radius 0 still checks; 0.5 mspt unchecked) | `ServerLevel.java:1946-1949` | W6-07 covers Leaf; item Gemini-only |
| G6-11b | Leaf/Lithium/C2ME commits as listed | CONFIRMED (hashes and dates; ea927859 is spawn-check throttle) | github.com commit pages | partly W6-07 |
| G6-11c | Lithium 743 sleeping hoppers, deferred container decode | UNCHECKED | - | Gemini-only |
| G6-12a | Vanilla builds a Table per BlockState, ~600 MB | WRONG for 26.4 (`StateHolder.java:21-23` uses arrays) | source | - |
| G6-12b | FerriteCore saves 10-15% / 40-50% RAM | UNCHECKED (no source found); FerriteCore commits real. "Skip ModernFix mVUS" conflicts with W8-02 | Gemini's cites | W8-01, W8-02 |
| G6-13 | Particle Core / AsyncParticles, 2x-4x | PARTLY (mods real; gain unchecked; particlecore mixins already in tree) | Modrinth | web-2, W2-10, W6-12 |
| G6-14 | VectorX: DFC kernels inert, two still useful | CONFIRMED (LGPL-3.0-only) | https://github.com/etil2jz/VectorX | Gemini-only |
| G6-15a | Quick-Pack 36 s to 2 s | CONFIRMED (author). Already embedded | Modrinth | in tree |
| G6-15b | MMCSS, AsyncLogger, FastServerPings not covered | WRONG (`MmcssBoost`, `AsyncLogging`, embedded `fastipping` exist) | tree | in tree |
| G6-mods | 74 mods: slugs, licences, downloads | CONFIRMED for 69 (Modrinth API). Many recommendations ignore features already in the tree (dynamic-fps, display-entity culling, ksyxis, serverpingerfixer, lazyai, emf/etf) | https://api.modrinth.com/v2/ | - |
| G6-mods-x | lazy-language-loader and c2me-ocl have 26.3 | WRONG (both top out at 26.2) | Modrinth API | - |
| G6-mods-y | ModernFix upstream 26.1.2 | PARTLY (that build is not Fabric; Fabric tops 1.21.4) | Modrinth API | - |
| G6-mods-z | fast-paintings, ebe-reloaded 26.4.1 | PARTLY (26.4 only) | Modrinth API | - |
| S4-1,2,3,4,7,8,9,10,11 | Listed mod incompatibilities | UNCHECKED | - | - |
| S4-5 | C2ME DFC makes VectorX density kernels inert | CONFIRMED (author statement) | VectorX README | Gemini-only |
| S4-6 | Use Ixeris 4.7.1 or newer for Flashback | PARTLY (version advice fine, reason wrong, see G6-03b) | PR 162 | - |
| Top-10 | Ranking and gain column | PARTLY (inherits G6-05, 12, 15 errors; "add" ImmediatelyFast, Particle Core, MMCSS ignores existing code) | - | - |
| S6 | Async-safety list | UNCHECKED (reasonable) | - | - |

## Gemini-7

| ID | Claim | Verdict | Evidence | Duplicate |
|---|---|---|---|---|
| Q-backend | 26.4 Vulkan default, OpenGL fallback, SDL3 HWND | CONFIRMED (`D3D12GpuSurface.java:251`) | source | W4 |
| Q-SDK | Reflex SDK EULA bans redistribution, emulating | PARTLY (proprietary, limited distribution, no reverse engineering; no "emulating" clause seen) | https://github.com/NVIDIA-RTX/REFLEX | W4 |
| Q-SL | Streamline is proprietary EULA | PARTLY (MIT-style licence; separate Nsight Perf licence for `sl_nvperf`) | Streamline `license.txt` | - |
| Q-NvAPI | NvAPI IDs proprietary/undocumented, headers forbidden | WRONG (public MIT header) | https://raw.githubusercontent.com/NVIDIA/nvapi/main/NvApiDriverSettings.h | W4-12 |
| Q-mods | Reflex AntiLag, Special K GL Reflex, driver 526.47 DXGI | CONFIRMED | https://api.modrinth.com/v2/project/reflex-antilag, https://wiki.special-k.info/en/Compatibility/List | W4 |
| G7-01a | VK_NV_low_latency2 route with sleep, markers, Boost | CONFIRMED | https://docs.vulkan.org/refpages/latest/refpages/source/VK_NV_low_latency2.html | W4-01..05, C9-01 |
| G7-01b | Enable only that one extension | WRONG (also needs `VK_KHR_present_id` or `present_id2`, plus timeline semaphores) | same | - |
| G7-01c | 10-35 ms gain | UNCHECKED (Gemini marks it) | - | - |
| G7-02 | AMD Anti-Lag 2 via VK_AMD_anti_lag | CONFIRMED (LWJGL has `AMDAntiLag`) | jar listing | W4-14 |
| G7-03 | Pacer yield-spins; use waitable timer | PARTLY (`PreciseWait` comment says so; "100% of a core" only if nothing else runs) | tree | C9-06 |
| G7-04a | Cap via minimumIntervalUs, skip vanilla limiter | CONFIRMED | https://docs.vulkan.org/refpages/latest/refpages/source/VkLatencySleepModeInfoNV.html | W4-05, C9-01 |
| G7-04b | Vanilla limiter placement causes double sleep | PARTLY (two sleepers is the risk; limiter after present is already before the next poll). FramePacer mixin target unchecked | `Minecraft.java:1390` | C9-05 |
| G7-05a | DRS: PRERENDERLIMIT + 0x1057EB71 set Low Latency | WRONG (0x1057EB71 is PREFERRED_PSTATE, power mode; prerender 0 means app-controlled, not Ultra) | NvApiDriverSettings.h | W4-12 rejects |
| G7-05b | Prefer-DXGI-present setting ID unverified | PARTLY (it is public: `0x20D690F8`, 0/1/2) | same | W4-12 |
| G7-06 | NvAPI D3D Reflex on D3D12GpuSurface, 3 buffers | PARTLY (`bufferCount(3)` at :401 right; misses `setMaximumLatency(2)` at :408; API route not proven) | source | W4-10, C9 (e) |
| G7-07 | Keep Boost above 1250 FPS; battery via DynamicBatteryChecks | PARTLY (`DynamicBatteryChecks` is a test class; real one is `BatteryTracker`) | tree | W4-06 |
| G7-08 | Latency timings readout plus trigger flash | CONFIRMED (API exists) | Vulkan spec | W4-05, W4-09 |
| G7-09 | Acquire timeout is UINT64_MAX | WRONG (5 s; `VulkanGpuSurface.java:324`) | source | - |
| G7-09b | Acquire stalls after input, check it | CONFIRMED direction; minImageCount is at least 3 (:235) | source | C9-02 |
| G7-10 | Reject Special K, RTSS, LatencyFleX, libxell | CONFIRMED as judgement | W4 | web-4 |
| Q8 | FrameView reads Vulkan latency markers automatically | WRONG (PC latency comes from PCL Stats ETW events) | https://developer.nvidia.com/blog/understanding-and-measuring-pc-latency | W4-08 |
| Q-glfw | 26.4 does not ship lwjgl-glfw | UNCHECKED | - | - |
| Order | INPUT_SAMPLE, poll, SIM_START, then work | PARTLY (legal by Vulkan spec, still after the sleep; guide calls INPUT_SAMPLE deprecated per W4) | https://docs.vulkan.org/refpages/latest/refpages/source/VkLatencyMarkerNV.html | W4-04 |

## Reflex disagreements

| # | Topic | Gemini-7 | web-4 / code-9 | Evidence favours |
|---|---|---|---|---|
| 1 | Extensions | `VK_NV_low_latency2` only | plus `VK_KHR_present_id` and its feature | Claude (spec) |
| 2 | `VkLatencySubmissionPresentIdNV` | chain on submits | not needed | Claude ("most applications do not need" it; honoured only from rev 3) |
| 3 | Marker order | INPUT_SAMPLE, poll, then SIM_START | SIM_START right after sleep; INPUT_SAMPLE deprecated in guide | Claude slightly. The Vulkan spec does not deprecate INPUT_SAMPLE |
| 4 | Acquire timeout | unbounded | 5 s | Claude (source) |
| 5 | Acquire placement | do not blindly move it; let Reflex pace | wait before input, or measure it and add to sleep (C9-02) | Open. Both say measure first; C9-02 itself says Reflex should make it mostly unnecessary |
| 6 | DXGI present | NvAPI D3D bridge, or keep off | refuse at first, fall back to FramePacer | Claude (less work, unproven route) |
| 7 | OpenGL | DRS profile, ranked 5th | rejected | Claude (ULL documented for DX9/11 only, lasting driver change, Gemini's ID is wrong) |
| 8 | Shaders | shaders force OpenGL, so no Reflex | retest Iris on Vulkan (W4-11) | Claude on the retest; today our launcher path still suspends Iris on Vulkan |
| 9 | Measurement | FrameView sees markers by itself | needs PCL Stats ETW | Claude |
| 10 | Boost | stops downclock; default On+Boost on AC | a hint; default On, never Boost | Claude (spec says "hint"). Default is a product choice |
| 11 | Flag names | `lads.reflexNative`, `lads.reflexFpsCap` | `lads.nvReflex` | Minor; `lads.reflex` is taken |
| 12 | NvAPI licence | proprietary | MIT headers | Claude |

No disagreement: backend (Vulkan default), API route on Vulkan, sleep just before `pollEvents`, one sleeper, AMD Anti-Lag via `VK_AMD_anti_lag`, no packet or anti-ban risk from the native route, reject injectors. web-4's Anti-Lag+ CS2 ban precedent concerns a driver that detoured engine functions, not `VK_AMD_anti_lag`.

## Gemini-only finds worth keeping

1. **UI caches (Blindspot), G6-04.** Friends list rebuilt every frame and sidebar full-scan every frame are both proven in source. Extra, found during this check: our own scoreboard HUD (`VanillaGameBridge26.java`, about line 70) also calls `listPlayerScores(...).stream().sorted().limit(15)` uncached, so a mod that caches only the vanilla sidebar would not cover it. Cache it ourselves (LGPL: remake or bundle with licence).
2. **DFU map decode O(N^2), G6-05.** Profile join on the 1.21.1 pack first; upstream fix is unmerged.
3. **EntityCollisionOptimizer, G6-06.** Server tick only, order-sensitive logic; A/B and behaviour check before anything.
4. **OBE, G6-07.** Broader block-entity meshing than our chest/pot path; A/B only, watch overlap.
5. **Sodium 3554, G6-02.** Cheap audit of our own hot buffer code on JDK 25.
6. **Small:** fire-spread radius short-circuit (G6-11a, must keep vanilla behaviour), NotEnoughPalette and VectorX storage kernels (marginal, need bit-exact proof).
