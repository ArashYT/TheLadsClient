# Topic G6: 2025–2026 Web, GitHub & Modrinth Minecraft Performance Findings

> Research date: 2026-12-28 | Target: Minecraft Java **26.4** (Fabric, JDK 25, Mojang names)  
> Scope: Independent survey of 2025–2026 GitHub commits/PRs, Modrinth 26.1–26.4 optimization mods, Mojang 26.x RenderPearl/Vulkan announcements, Mojira regressions, JDK 25 flags, and cross-mod incompatibilities.  
> Note: Items already implemented or ruled out in `00-summary.md` / `07-results.md` (e.g., oshi flag, parallel mipmaps, PackAssetMask, Same-SHA skip, FontWidthCache, parallel `Blocks.initCache`, heap/GC flag tuning, custom density-function compiler) are noted as already covered/ruled out rather than re-proposed.

---

## 1. Mojang 26.x Renderer, Vulkan (`RenderPearl`), SDL3 & Mojira Regressions (2026)

- **Mojang's OpenGL → Vulkan + SDL3 Shift (`26.1` → `26.4`):**
  - In Feb 2026, Mojang announced the transition of Java Edition from OpenGL to Vulkan to support *Vibrant Visuals* and macOS longevity (`https://www.minecraft.net/en-us/article/another-step-towards-vibrant-visuals-for-java-edition`).
  - `26.2`–`26.3` added an experimental **Graphics API** switch (`preferredGraphicsBackend` in `options.txt`); **`26.4` ships Vulkan as the default backend** on Vulkan 1.2-capable GPUs via `com.mojang.renderpearl.backend.vulkan.*` (`VulkanDevice.java`, `VulkanBackend.java`, `VulkanCommandEncoder.java`, `VulkanRenderPipeline.java`, `VulkanTransientMemory.java`) and switched window/input polling from GLFW to **SDL3** (`com.mojang.blaze3d.platform.SDLEventHandler`, verified in `mcsrc/26.4`).
  - **Crucial gap for our brief:** Grepping `mcsrc/26.4/com/mojang/renderpearl/backend/vulkan/*.java` confirms Mojang's `VulkanDevice` enables `EXTCalibratedTimestamps` and multi-draw extensions, **not** `VK_NV_low_latency2` (NVIDIA Reflex) or `VK_AMD_anti_lag`.
- **Mojira 2025–2026 Performance Bugs:**
  - **`MC-307938` (`MC-308102`)** — AMD GPU halved FPS, shader recompilation stalls, and micro-stutters under 26.x Vulkan vs OpenGL (`preferopengl` mod on Modrinth exists specifically to revert `options.txt`).
  - **`MC-307384`** — Fullscreen VSync tearing/pacing glitch on 26.x Vulkan (fixed in later 26.x pre-releases).
  - **`MC-307830`** — Window misdetected as background/unfocused on startup, capping FPS.
  - **`MC-313588`** — Severe 26.3/26.4 chunk-loading memory spikes (90–99% heap) and multi-second freezes 1–2 min after launch (marked fixed heading into 26.4 release).
  - **`MC-295893`** — 1.21.5+ vertex/index buffer upload FPS regression; **`MC-273262`** — periodic GC pause stutters under G1GC.
- **JDK 25 Flags Tested on Minecraft:**
  - **`-XX:+UseCompactObjectHeaders` (JEP 519, product flag in JDK 25):** Shrinks 64-bit HotSpot object headers from 12–16 B to 8 B. Measured 10–22% heap reduction and 10–15% fewer GC pauses across object-dense Java workloads (`https://happycoders.eu/`, `https://openjdk.org/jeps/519`). Safe, deterministic, zero game-code risk.
  - **Generational ZGC (`-XX:+UseZGC`, default generational in JDK 25):** Community `r/admincraft` / `r/feedthebeast` testing shows ZGC eliminates multi-ms STW pauses on >12 GB high-core servers, **but hurts client FPS / 1% lows on low-core laptops** vs tuned G1GC due to concurrent barrier/background CPU overhead (we already ruled out client GC tuning in `00-summary.md`).
  - **`--add-modules=jdk.incubator.vector` (JEP 508):** Required for `VectorX` SIMD kernels; without it, `VectorX` falls back to scalar.

---

## 2. Concrete Code-Level Findings (2025–2026, Newest First)

### G6-01 Native NVIDIA Reflex (`VK_NV_low_latency2`) + Reflex+Boost on 26.4 Vulkan (`RenderPearl`)
- **Where:** `com.mojang.renderpearl.backend.vulkan.VulkanDevice` (`VulkanDevice.java:66-120`), `VulkanQueue`, `VulkanGpuSurface`, and `com.mojang.blaze3d.systems.RenderSystem`; external precedent: `Tythee/Minecraft-Reflex` (`https://modrinth.com/mod/reflex-antilag`, `https://github.com/Tythee/Minecraft-Reflex`).
- **Problem:** Under GPU-bound workloads (Iris shaders, high render distance), vanilla `26.4` Vulkan lets the CPU queue 1–3 frames ahead into swapchain/driver queues, adding 15–50 ms of click-to-photon latency. Verified in `mcsrc/26.4/com/mojang/renderpearl/backend/vulkan/VulkanDevice.java`: Mojang enables calibrated timestamps and multi-draw, with no `VK_NV_low_latency2` or `VK_AMD_anti_lag` integration.
- **Fix:** Clean-room implementation in `TheLadsCore` (since `reflex-antilag` is **All Rights Reserved**): negotiate `VK_NV_low_latency2` (`org.lwjgl.vulkan.NVLowLatency2`) when creating `VkDevice` if supported by `VulkanPhysicalDevice`, call `vkSetLatencySleepModeNV` (`lowLatencyMode=true`, `lowLatencyBoost=true` for On+Boost, `minimumIntervalUs` synced to our FramePacer FPS limit to avoid double-capping), call `vkLatencySleepNV` before input sampling/frame start, and emit `vkSetLatencyMarkerNV` around simulation start/end, render submit start/end, and present start/end. Gate with `-Dlads.reflex=false` and fall back gracefully on OpenGL / non-NVIDIA / pre-26.2 profiles. Note: `Minecraft-Reflex`'s own README warns that placing the CPU-end marker *after* queue submission inflates estimated latency—markers must bracket exact `RENDER_SUBMIT_START/END`.
- **Thread:** Render thread (`VulkanDevice` / swapchain submit); `vkLatencySleepNV` sleeps at start of render frame before input latch.
- **Already covered by:** `reflex-antilag` (not shipped; ARR license, cannot bundle/copy).
- **Gain:** High for latency (eliminates 1–3 frames of render-queue backlog under GPU load; matches owner goal in `BRIEF.md`). Reasoned from NVIDIA Reflex / `VK_NV_low_latency2` spec + `Minecraft-Reflex` documentation; exact ms delta UNVERIFIED on arash-legion.
- **Risk:** Medium — `VkDevice` extension list & swapchain `VkSwapchainLatencyCreateInfoNV` pNext chain must tolerate Iris/Sodium hooks and non-NVIDIA GPUs (`circuit breaker` fallback). Zero anti-ban risk (client presentation only).
- **Proof:** A/B on `arash-legion` (RTX GPU, 26.4 Vulkan + Iris shaders at 99% GPU load) measuring click-to-photon latency (NVIDIA FrameView / `VK_NV_low_latency2` `vkGetLatencyTimingsNV` driver telemetry) and 1% low FPS with `-Dlads.reflex=false` vs `true`.
- **Ports:** 26.2–26.4.1 Vulkan natively; 1.21.11 / 1.21.1 / 1.20.1 / 1.8.9 OpenGL would require vendor-neutral Just-in-Time frame pacing (already partially addressed by `FramePacer`) rather than `VK_NV_low_latency2`.

### G6-02 `Sodium` PR #3555: Java 25 `VarHandle` / `MemorySegment` Performance Regression → `sun.misc.Unsafe`
- **Where:** `CaffeineMC/sodium` Issue `#3554` (`https://github.com/CaffeineMC/sodium/issues/3554`) & PR `#3555` (`https://github.com/CaffeineMC/sodium/pull/3555`, 2026-03-26, `IMS212`).
- **Problem:** Under JDK 25 (`26.1`+), `VarHandle`/non-`Unsafe` memory paths suffered severe JIT/barrier regressions in vertex/chunk memory hot loops: Vogon reproduced vanilla dropping from **900 FPS → 48 FPS** (<50 entities) and Sodium dropping from **>1,000 FPS → ~500 FPS** (`#3554`).
- **Fix:** Sodium PR `#3555` added `MemoryIntrinsics.java` and switched `SectionRenderDataUnsafe`, `CompactChunkVertex`, `VertexSerializerFactory`, `ChunkMeshBufferBuilder`, `GlBufferStreamer`, `MultiDrawBatch`, `BufferBuilderMixin`, etc. to direct `Unsafe` access. **Actionable for `TheLadsCore`:** audit any hot-loop off-heap/array vertex/packet/image buffers in `TheLadsCore` and avoid non-static-final `VarHandle` or `MemorySegment` inside per-vertex/per-block inner loops on JDK 25.
- **Thread:** Render / chunk worker threads.
- **Already covered by:** Sodium `0.9.4` (shipped) covers Sodium's own paths; `TheLadsCore` must still audit its own off-heap/buffer helpers.
- **Gain:** Prevents 2x–18x catastrophic JDK 25 regressions when writing native-memory buffers (measured by Sodium team in `#3554`).
- **Risk:** Low (`Unsafe` requires `--add-opens` / standard Fabric launch flags, already present).
- **Proof:** JMH microbenchmark or FPS A/B on JDK 25 comparing `MemorySegment`/`VarHandle` vs `Unsafe` in any custom buffer serializer we write.
- **Ports:** All JDK 25 targets (`26.4`, and older MC versions if run on JDK 25).

### G6-03 `Ixeris`: Threaded SDL3 Event Polling + Windows `GetRawInputBuffer` Batching
- **Where:** `com.mojang.blaze3d.platform.SDLEventHandler#pollEvents` (`SDLEventHandler.java:37-94`, `mcsrc/26.4`), `SDLEventHandler#flushInputEvents` (`:101-104`); external mod `decce6/Ixeris` (`https://modrinth.com/mod/ixeris`, `https://github.com/decce6/Ixeris`, v4.7.1 for `26.4.1`, `LGPL-3.0-only`).
- **Problem:** `SDLEventHandler.pollEvents()` calls `SDLEvents.SDL_PollEvent(event)` in a loop on the **render thread** every frame. On Windows with high-polling-rate mice (2000–8000 Hz), individual `GetRawInputData` syscalls + JNI/FFM upcalls starve rendering and cause huge FPS drops during mouse movement. `decce6/Ixeris` measured (grabbed cursor, Windows): **8000 Hz mouse: 12 FPS (vanilla) → 83 FPS (threaded polling) → 121 FPS (+ buffered `GetRawInputBuffer`, 10.1x)**; **2000 Hz: 76 → 135 FPS (1.78x)**; **1000 Hz menu cursor: 133 → 165 FPS (1.24x)**.
- **Fix:** Either **add** `Ixeris` (`4.7.1+`, which merged PR `#162` on 2026-12-14 specifically for **Flashback** raw-input compatibility!) OR **remake** its two mechanisms in `TheLadsCore`: (1) run SDL event polling on main thread and rendering on a dedicated render thread, dispatching main-thread-only SDL/window calls; (2) on Windows, drain mouse raw input in batches via `GetRawInputBuffer` instead of per-event `GetRawInputData`. Gate `-Dlads.bufferedInput=false`.
- **Thread:** Main thread (event polling) decoupled from Render thread; SDL callbacks marshalled safely.
- **Already covered by:** `ixeris` (not shipped yet).
- **Gain:** Very high on high-Hz mice (1.13x–10.1x FPS during camera turn, measured by `decce6`).
- **Risk:** Medium — thread-safety of SDL3/window calls and raw-input interop with Flashback (solved in Ixeris PR `#162`!). Zero anti-ban risk (same input events delivered to `MouseHandler`, just lower OS/JNI polling overhead).
- **Proof:** A/B with 2000/8000 Hz mouse circle-panning test on Windows comparing frame times & FPS (`-Dlads.bufferedInput=false` vs `true` or Ixeris).
- **Ports:** `26.4` (SDL3), `1.21.11` / `1.21.1` / `1.20.1` / `1.8.9` (GLFW).

### G6-04 `Blindspot`: Per-Frame Client Caching for Scoreboard Sidebar, Tab List, Friends List, Boats & Map Walls
- **Where:** `Cheter0410/blindspot` (`https://modrinth.com/mod/blindspot`, `https://github.com/cheter0410/blindspot`, `LGPL-3.0-only`, built for `26.4`/`26.4.1`). Verified directly in `mcsrc/26.4`:
  - `net.minecraft.world.scores.Scoreboard#listPlayerScores(Objective)` (`Scoreboard.java:170-179`)
  - `net.minecraft.client.gui.screens.social.PlayerSocialManager#getFriends()` (`PlayerSocialManager.java:67-69`)
  - `net.minecraft.world.entity.vehicle.boat.AbstractBoat#getStatus()` (`AbstractBoat.java:409-414`, called `:215`)
  - `net.minecraft.client.renderer.MapRenderer#render` (`MapRenderer.java:41`)
- **Problem:** Overlooked client hot paths that run every frame or every tick:
  1. **Scoreboard sidebar:** Every frame calls `Scoreboard.listPlayerScores(objective)`, iterating *all* tracked `playerScores` in the scoreboard, allocating `new ArrayList<>()` and `PlayerScoreEntry`s, filtering hidden entries, sorting all, and taking top 15. With ~5,000 score entries (common on minigame/SMP servers), Blindspot measured **1.3 ms/frame → 0.04 ms/frame** (455 → 1,188 FPS).
  2. **Tab list:** Re-sorts all players every frame while open (looking up both players' teams per comparison) and re-wraps header/footer text lines every frame (150 players: **731 → 869 FPS**; long header/footer: **0.2 ms → 0.1 ms**).
  3. **Friends list:** `PresenceHandler.tick()` calls `PlayerSocialManager.getFriends()` every *rendered frame* (`Minecraft.runTick`), rebuilding a remapped `List` each time even though `remoteFriendListUpdateHandler` only updates on packet arrival.
  4. **Map walls:** Vanilla linear-scans existing draw calls per map (`~80,000` comparisons/frame on a 400-map wall); hash lookup + cached item-frame base model boosted **207 → 400 FPS** with Fabric API (note: we also have `MapFrameCache26` in `00-summary.md`, check overlap with `submitCustomGeometry` hash lookup).
  5. **Boat status:** `AbstractBoat.getStatus()` re-scans surrounding fluids & blocks every tick even for stationary/server-moved boats whose AABB & surrounding chunks did not change.
- **Fix:** **Add `blindspot`** (LGPL-3.0-only, 26.4 native, already tested by author with Sodium/Iris/Lithium/C2ME/ScalableLux/Xaero!) OR **remake** its per-objective versioned sidebar cache, tab-list sort/header-footer cache, `PlayerSocialManager.getFriends()` cache, and chunk-versioned client boat-status cache in `TheLadsCore` with `-Dlads.uiCaches=false`.
- **Thread:** Render thread (`Scoreboard`, `Tab`, `Friends`, `MapRenderer`) & client tick thread (`AbstractBoat`). Must stay on render/client thread, guarded by version counters.
- **Already covered by:** `blindspot` (not shipped; note `00-summary.md` #12 covers `MapFrameCache26` opacity cache, NOT sidebar/tab/friends/boats).
- **Gain:** Very high on multiplayer servers with big scoreboards/tabs/maps (455 → 1,188 FPS sidebar; 731 → 869 FPS tab; 207 → 400 FPS map wall, measured by `Cheter0410` on 26.4.1).
- **Risk:** Low (`-Dblindspot.verifyCaches=true` differential verification confirms zero visual/state drift; zero anti-ban risk since client-only read caches; dynamic-shape blocks excluded from boat cache).
- **Proof:** A/B on Hypixel/Lads Lobby & 5,000-entry scoreboard / 150-player tab test measuring frame time (`Scoreboard` / `PlayerTabOverlay` spark samples) and 1% low FPS.
- **Ports:** `26.4` (`blindspot` native); `1.21.11` / `1.21.1` / `1.20.1` / `1.8.9` share the exact same `Scoreboard` / `PlayerTabOverlay` patterns (check `1.8.9` `Scoreboard#getSortedObjectives`).

### G6-05 `FastMapCodec` / DFU `MC-?`: O(N²) `BaseMapCodec.decode()` via `Object2ObjectArrayMap`
- **Where:** `com.mojang.serialization.codecs.BaseMapCodec#decode` (`Mojang/DataFixerUpper`, commit `e0b245e`, PR `#110` `https://github.com/Mojang/DataFixerUpper/pull/110`); mod `nekotxs/fastmapcodec` (`https://modrinth.com/mod/fastmapcodec`, `https://github.com/nekotxs/fastmapcodec`, `MIT`). *Note: DFU jar contents in 26.4 runtime UNVERIFIED locally (not in `mcsrc/26.4`), though `fastmapcodec` targets `1.21`–`26.3`.*
- **Problem:** `BaseMapCodec.decode()` inserts decoded entries into fastutil `Object2ObjectArrayMap`, which performs an **O(N) linear scan per `put()`**, making map codec decoding **O(N²)**. For large player advancement JSONs or datapack/modded registries (thousands of keys), player join freezes the main/server thread for **10–15 seconds** (reported by `nekotxs`).
- **Fix:** Try `ImmutableMap.Builder.buildOrThrow()` first (O(N), fastest at all N in `nekotxs/BaseMapCodec-bench`); on `IllegalArgumentException` (duplicate keys, ~0.004% on modded servers), fall back to `Object2ObjectOpenHashMap` to preserve vanilla duplicate-key / partial-result error semantics. Mixin or bundle `fastmapcodec` (MIT). Gate `-Dlads.fastMapCodec=false`.
- **Thread:** Server / main / resource-reload threads (runs synchronously during player join & datapack load).
- **Already covered by:** `fastmapcodec` (only up to `26.3` on Modrinth; trivial MIT fix to remake/port for `26.4` if DFU#110 is not yet in 26.4's DFU version).
- **Gain:** Eliminates multi-second join stalls on large advancement/map codecs (measured in `BaseMapCodec-bench`; 10–15 s → ms on large modded advancement files).
- **Risk:** Low (preserves exact DFU partial-error & duplicate-key semantics; verify first whether 26.4's DFU jar already merged `DataFixerUpper#110`). Zero anti-ban risk.
- **Proof:** JMH / synthetic 20,000-entry `UnboundedMapCodec.decode` test + integrated-server join with large advancement file.
- **Ports:** `1.21.1` (Sunflower 300+ mods!), `1.21.11`, `26.1`–`26.4` (if unmerged).

### G6-06 `EntityCollisionOptimizer`: Structure-of-Arrays (SoA) Section AABBs + Bitmask Narrowing
- **Where:** `net.minecraft.world.entity.Entity#push`, `EntityGetter#getEntityCollisions`, `Level#getEntities`; external mod `water2004/EntityCollisionOptimizer` (`https://modrinth.com/mod/entity-collision-optimizer`, `https://github.com/water2004/EntityCollisionOptimizer`, `MIT`, supports `26.4.1`).
- **Problem:** Even with **Lithium 0.26.2** installed, dense entity enclosures (mob farms, stacked players/zombies) iterate object references and per-entity AABBs sequentially with poor cache locality and O(N²) pair checks. In `water2004`'s 26.3 GameTest with **1,500 zombies in 1 block**: Vanilla = **672.4 ms MSPT**, Lithium = **394.1 ms MSPT**, Lithium + ECO = **34.5 ms MSPT** (**11.4x faster than Lithium alone**, staying under the 50 ms 20-TPS budget!).
- **Fix:** **Add** `entity-collision-optimizer` (MIT, pure Java, zero native libs, explicitly preserves vanilla insertion order & `maxEntityCramming`) OR port its SoA layout (`double[] minX/minY/minZ/maxX/maxY/maxZ` per entity section + bitmask candidate pre-filtering + batched consecutive vanilla pushes) into `TheLadsCore` for integrated/local servers (`-Dlads.soaCollisions=false`).
- **Thread:** Server / integrated-server tick thread (must stay on server tick thread to preserve exact push order & velocity visibility between pairs).
- **Already covered by:** `entity-collision-optimizer` (not shipped; Lithium does NOT do SoA + bitmask batching).
- **Gain:** Up to **11x** in dense entity collisions over Lithium (measured by `water2004` in GameTest CSV); modest in sparse worlds.
- **Risk:** Low–Medium — takes over Lithium's collision hooks (tested compatible with Lithium by author); incompatible with `Async` entity multithreading; client-side prediction unchanged (server/SP only -> zero anti-ban risk).
- **Proof:** Replicate `water2004` GameTest (500–1,500 mobs in 1x1 enclosure) comparing Lithium 0.27.1 vs Lithium + ECO on 26.4.
- **Ports:** `26.2`–`26.4.1` (`water2004` branches); concept applies to `1.21.1` / `1.21.11`.

### G6-07 `Better Block Entities` / `OBE`: Conditional Terrain-Meshing of Static Block Entities
- **Where:** `net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher` & block-entity renderers (chests, shulkers, signs, beds, banners, bells, pots, copper golems); external mods `ceeden/betterblockentities` (`LGPL-3.0-or-later`, 13.6M dl, `26.4.1`) & `maDU59/OptimisedBlockEntities` (`obe`, `LGPL-3.0-or-later`, 3.9M dl, `26.4.1`).
- **Problem:** Even with Sodium `0.9.4`, every chest, sign, bed, shulker, and banner submits per-frame immediate-mode/entity geometry on the CPU. In `maDU59`'s benchmark (**18,000 chests, MC 26.1.2, RTX 5060 + Ryzen 7 260, FHD**): **Sodium only = 50 FPS**, **Sodium + BBE = 370 FPS (7.4x)**, **Sodium + OBE = 470 FPS (9.4x)**.
- **Fix:** **Add `obe` or `better-block-entities`** (both `LGPL-3.0-or-later`, 26.4.1 native, keep animations when chests/shulkers open by dynamically falling back from terrain chunk mesh to entity renderer). Do **not** use both together! Prefer `obe` if using non-vanilla/modded block entities or `better-block-entities` if wanting tighter Sodium chunk-mesh integration (both support EMF/ETF).
- **Thread:** Chunk meshing workers (static terrain mesh) + Render thread (animating fallback).
- **Already covered by:** `obe` / `better-block-entities` (neither shipped!).
- **Gain:** **3x–9.4x FPS** in storage rooms, bases, and lobbies with chests/signs/beds/banners (measured by `maDU59` and `ceeden`).
- **Risk:** Low — minor chunk-remesh cost when opening a chest; compatible with Sodium + Iris + ImmediatelyFast; zero anti-ban risk.
- **Proof:** A/B in a 5,000-chest / sign-heavy lobby world on `arash-legion` measuring FPS and frame time with Sodium vs Sodium + OBE/BBE.
- **Ports:** `26.4`, `1.21.11`, `1.21.1` (`obe` / `bbe` / `ebe-reloaded`).

### G6-08 `ImmediatelyFast` + `Tekst`: Immediate-Mode Batching & Text Draw Caching
- **Where:** `RaphiMC/ImmediatelyFast` (`LGPL-3.0-or-later`, 148.9M dl, `26.4.1`) & `Tektonikal/Tekst` (`GPL-3.0-only`, 700K dl, `26.4`).
- **Problem:** `00-summary.md` noted `FontWidthCache` and `HudTexture` already exist in `TheLadsCore`, *and* `ImmediatelyFast` was listed as NOT shipped in `BRIEF.md` (`07-results.md` included it in its test pack). Vanilla `GuiGraphics`, `MapRenderer`, entity immediate buffers, and `Font` submit hundreds of tiny unbatched draw calls per frame. `ImmediatelyFast` measured **335 → 630 FPS (+88%)** on HUD, **47 → 320 FPS (6.8x)** on 930 maps, and **21 → 82 FPS (3.9x)** on 1,000 cows over Sodium alone. `Tekst` adds text-specific caching on top of ImmediatelyFast + Sodium (**+75% FPS with F3 open, +15% in Hypixel lobbies**, measured by `Tektonikal`).
- **Fix:** **Add `immediatelyfast`** (`LGPL-3.0-or-later`, compatible with Sodium + Iris + 26.4 Vulkan/OpenGL). **Evaluate/skip `tekst`** for bundling because of `GPL-3.0-only` license and potential overlap with `TheLadsCore`'s `FontWidthCache`/`HudTexture` (or test `tekst` vs `ImmediatelyFast` + `Blindspot`).
- **Thread:** Render thread (batched `MultiBufferSource` / atlas).
- **Already covered by:** `immediatelyfast` / `tekst` (not shipped in `client-mods.json` per `BRIEF.md`).
- **Gain:** 1.2x–6.8x FPS in entity/sign/HUD/map-heavy scenes (measured by `RaphiMC` on 1.19.3; UNVERIFIED exact delta on 26.4 Vulkan vs OpenGL).
- **Risk:** Low–Medium — historical VulkanMod conflicts; check `ImmediatelyFast` experimental `hud_batching` vs `TheLadsCore`'s `HudTexture` and `Gnetum` (`ImmediatelyFast` + `Exordium` work together). Zero anti-ban risk.
- **Proof:** A/B on `arash-legion` in Hypixel Lobby + F3 open + 500-entity scene measuring FPS & draw-call count.
- **Ports:** `26.4`, `1.21.11`, `1.21.1`, `1.20.1`.

### G6-09 `Jasione` / `Redirected`: Eliminating `Enum#values()` Array-Clone Allocations
- **Where:** JVM bytecode-wide call sites of `<Enum>.values()` (`decce6/Jasione`, `LGPL-3.0-only`, 442K dl, `26.4.1`, `https://github.com/decce6/Jasione`; `txnimc/Redirected`, `LGPL-3.0-only`, 6.2M dl, `26.4.1`, `https://github.com/txnimc/Redirected`).
- **Problem:** Java's compiler generates `values()` with `$VALUES.clone()`, allocating a fresh array on every call—HotSpot C2 JIT still fails to scalar-replace/eliminate these clones even in simple `for (var e : MyEnum.values())` loops (confirmed via `decce6/Jasione_JMH`). While `Redirected` notes MC 26 reduced vanilla call sites (~50 hot mixins vs ~80–100 in 1.20.1/1.21.1), mods (300+ in Sunflower MC!) and remaining vanilla loops still allocate millions of small enum arrays.
- **Fix:** **Add `jasione`** (uses ASM `asm-analysis` escape/mutation analysis across *all* loaded classes including mods, generating per-enum static cache holders) OR use **`redirected`** (static mixins on ~50 known hot paths, zero runtime ASM transform risk). Prefer `redirected` for stability or `jasione` for 300-mod packs (`1.21.1`).
- **Thread:** All threads (reduces young-gen allocation rate / GC pressure).
- **Already covered by:** `jasione` / `redirected` (neither shipped).
- **Gain:** Small–Medium on 26.4 (fewer vanilla calls left); Medium on `1.21.1` 300-mod Sunflower pack (reasoned + JMH verified by `decce6`).
- **Risk:** `jasione` transforms 100% of loaded classes at classload (triggers NeoForge warning, small startup ASM cost); `redirected` is safer. Zero anti-ban risk.
- **Proof:** A/B allocation-rate profiling (`async-profiler -e alloc` / JFR TLAB allocations) during 60s world fly-through + chunk gen.
- **Ports:** `26.4`, `1.21.11`, `1.21.1`, `1.20.1`.

### G6-10 `NotEnoughPalette`: O(1) Direct-Array `PalettedContainer` (Bypassing `SimpleBitStorage` Bit-Unpacking)
- **Where:** `net.minecraft.world.level.chunk.PalettedContainer` (`PalettedContainer.java:25`, verified in `mcsrc/26.4`) & `net.minecraft.util.SimpleBitStorage`; external mod `NativeThreading/NotEnoughPalette` (`MIT`, `https://github.com/NativeThreading/NotEnoughPalette`, `26.2`–`26.3`).
- **Problem:** Every block/biome `get()`/`set()` in a chunk section performs bit-shifting/masking inside `SimpleBitStorage.cellIndex()` across packed `long[]` words. On `26.2` (125 TNT, i9-12900HX, 3 runs), **Lithium 0.25.0** ran at **201.9 ms mean MSPT (542.4 ms max)**; adding `NotEnoughPalette` dropped this to **192.6 ms mean MSPT (-4.6%) and 495.1 ms max (-8.7%)**.
- **Fix:** Port `NotEnoughPalette` (MIT) into `TheLadsCore` for `26.4` (extending `PalettedContainer<T>` with direct `byte[]` / `char[]` / `int[]` arrays while preserving codec/network serialization and Lithium's `PalettedContainer.pack()` compatibility). Gate `-Dlads.directPalette=false`.
- **Thread:** Server tick thread, worldgen workers, client chunk-load/meshing threads.
- **Already covered by:** `notenoughpalette` (not shipped; currently only up to `26.3` on Modrinth, MIT license!).
- **Gain:** ~4.6% mean MSPT / ~8.7% max MSPT during heavy block updates/worldgen on top of Lithium (measured by `NativeThreading` on 26.2).
- **Risk:** Medium — `PalettedContainer` is touched by Lithium (`block_tracking`, `pack()`), C2ME, and Sodium (`ChunkSection` copy). Must ensure `ThreadingDetector` & Sodium's `PalettedContainer` fast-copy mixins stay intact! Zero anti-ban risk if network `write`/`read` stays bit-identical.
- **Proof:** A/B worldgen + TNT/fluid-update benchmark on 26.4 comparing Lithium vs Lithium + DirectPalette + checking 3,072-chunk SHA-256 parity.
- **Ports:** `26.2`–`26.4`, `1.21.11`, `1.21.1`.

### G6-11 `CaffeineMC/Lithium` & `Winds-Studio/Leaf` Server/World-Tick Micro-Optimizations (2025–2026)
- **Where:**
  - `CaffeineMC/lithium` commit `fbfec718` (`2026-12-28`, `HopperHelper.java`) & Issue `#743` (`2No2Name`, sleeping/empty hoppers).
  - `Winds-Studio/Leaf` commits `178dd0cd` (`#961`, `ServerLevel.java`), `80b75b0e` (`#1034`, `NaturalSpawner.java`), `ea927859` (`#1033`), `e5093197` (`#1044`) (`2026-12-26`).
  - `RelativityMC/C2ME-fabric` `0.4.x` (`2026-12-16` `d2568ab4` `dfc 26.4 port`, `f8ff3772` `shortcut getWorldChunk`).
- **Problem & Fixes Found:**
  1. **Fire-spread player check (`Leaf #961`):** `ServerLevel` checks for nearby players for ticking fire even when `doFireTick` / fire-spreading gamerule is disabled (~0.5 mspt wasted on servers with fire spread off). Fix: short-circuit before player proximity lookup.
  2. **Per-player mob-cap chunk reuse (`Leaf #1034`):** `NaturalSpawner` re-looks up chunk data per mob category instead of reusing chunk data across categories per chunk.
  3. **Sleeping hoppers (`Lithium #743` / `fbfec718`):** Empty/cooldown hoppers still incur invalidation/tick overhead in massive storage arrays; `2No2Name` explores 8-tick-bucketed wakeup queues + `HopperHelper` avoiding redundant invalidations when direction != `DOWN`.
  4. **Deferred container decoding (`Leaf`):** Delay deserializing `BlockEntity` container inventory NBT until actually accessed.
- **Thread:** Server / integrated-server tick thread (must remain deterministic on tick thread).
- **Already covered by:** Lithium `0.27.1` (shipped) already has `fbfec718` in upstream HEAD (check if 0.27.1 predates 2026-12-28!). Leaf patches are Paper-server only, not in Fabric Lithium.
- **Gain:** 0.5–2 mspt on active singleplayer/LAN worlds (Leaf #961 measured ~0.5 mspt).
- **Risk:** Low for `doFireTick` short-circuit; Medium for deferred NBT decoding (must preserve comparators/advancements). Zero anti-ban risk (SP/server only).
- **Proof:** Integrated-server `/spark profiler` with fire spread off + active mob spawning.
- **Ports:** `26.4`, `1.21.11`, `1.21.1`, `1.20.1`.

### G6-12 `FerriteCore` + `ModernFix`: What Remains Relevant on 26.4 vs 1.21.1
- **Where:** `malte0811/FerriteCore` (`MIT`, `summary.md`, commit `54eebaca` `Update FastMap code for 26.1`, `db0d76ca` `Remove unused config values`), `embeddedt/ModernFix` & `coredex-source/ModernFix---mVUS` (`LGPL-3.0-only`).
- **Problem:** Vanilla `StateHolder#with` builds a `Table<Property<?>, Comparable<?>, S>` per `BlockState` (~600 MB in modded packs; FerriteCore `FastMap` compresses this to shared integer-indexed lookup tables) and deduplicates `BakedQuad` / `ModelResourceLocation` arrays. Note: Mojang natively integrated several heap optimizations in 1.21.6+, and `FerriteCore` trimmed obsolete config options in `db0d76ca` (`2026-03-15`), **keeping `FastMap` active for 26.1–26.4**.
- **Fix:** **Add `ferrite-core` (MIT)** to 26.4 (zero conflict, pure RAM win, especially with resource packs / modded packs) and **skip `modernfix-mvus` on vanilla-ish 26.4** (most of ModernFix's big wins target 100+ mod packs like our `1.21.1` Sunflower pack; enabling `dynamic_resources` also breaks custom model APIs).
- **Thread:** Startup / main / worker threads.
- **Already covered by:** `ferrite-core` (not shipped per `BRIEF.md`).
- **Gain:** 10–15% RAM on light 26.4 profiles; 40–50% RAM on heavy 1.21.1 modded packs (measured by `malte0811`).
- **Risk:** Very low for FerriteCore (Moonrise auto-disables overlapping FerriteCore hooks if both present). Zero anti-ban risk.
- **Proof:** A/B heap measurement (`jcmd GC.heap_info` after world load) on 26.4 with vs without `ferrite-core`.
- **Ports:** `26.4`, `1.21.11`, `1.21.1`, `1.20.1`.

### G6-13 `Particle Core` vs `AsyncParticles`: Particle Frustum Culling & GPU Vertex Transform Offload
- **Where:** `fzzyhmstrs/pc` (`Particle Core`, `MIT`, 21M dl, `26.4.1`) & `Harveykang/AsyncParticles` (`LGPL-3.0-only`, 10.5M dl, `26.4.1`).
- **Problem:** Vanilla renders all particles within distance regardless of FOV/frustum (~11/12 outside standard FOV!) and transforms particle quads on the CPU every frame. Notice `00-summary.md` #5 gated an old `particlecore` mixin under Sodium—whereas `Particle Core` (`26.4`) explicitly defers vertex opts to Sodium while still providing frustum culling + lightmap polling optimization, and `AsyncParticles` moves particle vertex transforms to GPU + caches particle lightmap async!
- **Fix:** **Add `particle-core` (MIT)** cleanly alongside Sodium `0.9.4` (or evaluate `asyncparticles` with `badoptimizations` `enable_particle_manager_optimization: false`).
- **Thread:** Render thread (frustum cull / GPU buffer); `AsyncParticles` runs particle ticks & light cache async.
- **Already covered by:** `particle-core` / `asyncparticles` (neither shipped).
- **Gain:** Up to 2x–4x FPS during heavy particle scenes (explosions, campfires, PvP crits/pots).
- **Risk:** `particle-core` = Low; `asyncparticles` = Medium (self-labeled permanent beta; requires disabling BadOptimizations' particle manager opt!). Zero anti-ban risk.
- **Proof:** A/B on `arash-legion` facing away from vs toward 1,000 campfires/splash potions measuring FPS.
- **Ports:** `26.4`, `1.21.11`, `1.21.1`, `1.20.1`.

### G6-14 `VectorX`: Java 25 Vector API (`jdk.incubator.vector`) for Canyon Carver & Packed Storage (While C2ME DFC Covers Density Functions)
- **Where:** `etil2jz/VectorX` (`LGPL-3.0-only`, `26.2`–`26.4.1`, `https://github.com/etil2jz/VectorX`).
- **Problem & Important Discovery:** `00-summary.md` ruled out our own density-function Vector API compiler (bit-exactness risk + C2ME already has DFC). `VectorX`'s README **independently proves** via source inspection of `C2ME-fabric dev/26.3.0` (`c2me-opts-dfc`) that C2ME's DFC completely bypasses `UnaryFunction$*Sampler` / `ClampFunction$Sampler` anyway! **However**, `VectorX` has two *other* kernels untouched by C2ME:
  1. `packedStorageUnpack`: vectorizes `SimpleBitStorage` `long[]`↔`int[]` pack/unpack and `getAll` (used on every chunk load/save & `PalettedContainer.count()`).
  2. `canyonCarverSkip`: vectorizes `WorldCarver.carveEllipsoid` vertical column skip checks (`CanyonWorldCarver` only, avoiding `CaveWorldCarver`'s RNG closure), validated at startup by a **differential scalar-vs-vector self-test**.
- **Fix:** Optionally test `vectorx` with `--add-modules=jdk.incubator.vector` (keeping C2ME DFC enabled), or remake `packedStorageUnpack` with a mandatory startup bit-exact self-test (`-Dlads.simdStorage=false`).
- **Thread:** Server / worldgen / chunk I/O workers.
- **Already covered by:** `vectorx` (not shipped).
- **Gain:** Modest on top of C2ME (chunk I/O unpack & canyon carving; `min`/`max`/`lerp` kernels are idle under C2ME DFC).
- **Risk:** Low with startup differential test + fail-open scalar fallback; requires `--add-modules=jdk.incubator.vector` JVM arg. Zero anti-ban risk.
- **Proof:** Chunk load/save throughput + `WorldGenHashTest26` SHA-256 verification across 3,072 chunks.
- **Ports:** `26.2`–`26.4.1` (JDK 25).

### G6-15 `Quick-Pack` / `FastServerPings` / `AsyncLogger` / `Windows Priority Boost`
- **Where:** `DrexHD/quick-pack` (`MIT`, 3.25M dl, `26.4.1`), `vansencool/FastServerPings` (`MIT`, 1.37M dl, `26.4.1`), `decce6/AsyncLogger` (`LGPL-3.0-only`, 3.61M dl, `26.4.1`), `girlbossdev/MinecraftMMCSS` (`windows-priority-boost`, `MIT`, 585K dl, `26.4.1`).
- **Problem:**
  1. `Quick-Pack`: Vanilla zip resource/datapack directory traversal is slow on huge zips (Polymania 44.3 MB / 60,369 entries: **36s vanilla → 2s quick-pack**). Note: `00-summary.md` #13 (`zipIndexCache` in `07-results.md`) already targets zip indexing in `TheLadsCore`!
  2. `FastServerPings`: Vanilla multiplayer list pings sequentially with thread limits; `FastServerPings` uses parallel Netty I/O + stale-while-revalidate caching.
  3. `AsyncLogger`: Vanilla Log4j synchronous I/O stalls calling threads during heavy log bursts (e.g., error spam or debug logging).
  4. `Windows Priority Boost` (`MinecraftMMCSS`): Registers Minecraft's main/render thread as `"Games"` with Windows Multimedia Class Scheduler Service (`AvSetMmThreadCharacteristicsW`) to reduce OS scheduler preemption stutters during multitasking.
- **Fix:** **Remake `MinecraftMMCSS` (`AvSetMmThreadCharacteristicsW("Games")`)** cleanly in `TheLadsCore`/`TheLadsBoost` (50 lines via FFM/JNA on Windows, `-Dlads.mmcss=false`) and **add `asynclogger`** (or Log4j2 `AsyncAppender` config). Keep our own `zipIndexCache` instead of `quick-pack`.
- **Thread:** Startup / OS scheduler / Log4j background thread / Netty event loop.
- **Already covered by:** `00-summary.md` #13 covers zip index; MMCSS, AsyncLogger, FastServerPings are NOT covered.
- **Gain:** Small–Medium (MMCSS improves 1% lows under background load; AsyncLogger eliminates log-burst micro-stutters; FastServerPings speeds up large server lists).
- **Risk:** Very low (all client-internal; `FastServerPings` only affects multiplayer screen pings, not in-game packets).
- **Proof:** Frame-time 0.1% lows with background browser/video playback on Windows (`-Dlads.mmcss=false` vs `true`).
- **Ports:** All Windows MC versions (`MMCSS`), all versions (`AsyncLogger`, `FastServerPings`).

---

## 3. Modrinth 26.1–26.4 Optimization Mods Inventory (Not Currently Shipped)

> Baseline already shipped on 26.4 (`BRIEF.md`): `sodium` (0.9.4), `lithium` (0.27.1), `c2me-fabric` (0.4.2-alpha), `scalablelux` (0.3.0), `badoptimizations` (3.0.2), `framepacer` (1.2.1), `better-render-distance`, `iris` (1.12.5), `sodium-extra` (+ `entityculling` custom equivalent in `TheLadsCore`).  
> Queried Modrinth API (`categories:optimization`, `project_type:mod`, `versions:26.1..26.4`): 1,233 tagged projects total (many are gameplay/PvP tweaks or unmaintained bloat). Below are **all substantive optimization mods** with `26.1`–`26.4` builds, newest/most impactful categorized, with exact slug, 26.x support, downloads, license, code problem fixed, and recommendation.

| Slug | 26.x Ver | Downloads | License | Exact Code Problem Fixed | Rec | Why (Conflicts / License / Anti-ban) |
|---|---|---:|---|---|---|---|
| `ferrite-core` | **26.4.1** | 179,426,853 | `MIT` | Deduplicates `BlockState` neighbor tables (`FastMap`) & model memory | **Add** | MIT, zero conflicts with Sodium/Lithium/C2ME, safe RAM/GC win |
| `immediatelyfast` | **26.4.1** | 148,962,060 | `LGPL-3.0-or-later` | Batches immediate-mode entities, maps, text, HUD draw calls | **Add** | LGPL-3.0+, huge FPS gain; test HUD batching vs our `HudTexture` |
| `modernfix-mvus` | **26.4.1** | 15,435,803 | `LGPL-3.0-only` | ModernFix port for 26.4 (model/launch/memory tweaks) | **Skip** | Little gain on light 26.4 pack; `dynamic_resources` risks model breaks |
| `modernfix` | 26.1.2 | 88,975,895 | `LGPL-3.0-only` | Upstream ModernFix (stopped Fabric on newer 26.x; use on 1.21.1) | **Skip** | No 26.4 build; keep for `1.21.1` Sunflower pack only |
| `moreculling` | **26.4.1** | 81,674,363 | `GPL-3.0-only` | Leaf/blockstate/item-frame/sign face culling & radius culling | **Skip / Eval** | GPL-3.0; author forbids merging into clients without permission; test standalone only |
| `dynamic-fps` | **26.4.1** | 77,216,236 | `MIT` | Throttles FPS/GPU when window unfocused, minimized, or on battery | **Add** | MIT, zero conflict, saves GPU/power when alt-tabbed |
| `krypton` | **26.4** | 48,136,527 | `LGPL-3.0-only` | Velocity native zlib/cipher + Netty flush consolidation | **Skip (Anti-ban)** | Flush consolidation alters packet flush timing; Linux-tuned; overlaps our gated `FlushBatching` |
| `language-reload` | 26.3 | 46,843,300 | `MIT` | Skips full resource reload when switching languages; fallback langs | **Skip** | No 26.4 build; minor UX only |
| `debugify` | **26.4.1** | 42,286,403 | `LGPL-3.0-only` | Fixes ~70+ Mojira bugs (some gameplay/client) | **Skip** | Some fixes alter vanilla quirks/anti-ban edge cases |
| `distanthorizons` | **26.4.1** | 40,521,497 | `LGPL-3.0-only` | LOD terrain rendering beyond vanilla render distance | **Skip** | Heavy VRAM/disk/Iris shader complexity; optional addon, not core perf |
| `packet-fixer` | **26.4.1** | 33,360,314 | `MIT` | Raises NBT/packet size limits to prevent kicks on modded servers | **Skip** | Only needed for 300-mod packs (`1.21.1`), not vanilla 26.4 |
| `rrls` | **26.4.1** | 30,395,471 | `OSL-3.0` | Non-blocking background resource pack loading screen | **Skip** | Visual UX only; `TheLadsCore` already optimizes pack load (`B8`/`B9`) |
| `fast-ip-ping` | **26.4.1** | 28,087,720 | `LGPL-3.0-only` | Skips reverse DNS lookup on literal IP server addresses | **Remake** | Tiny 1-mixin fix; easy to put behind `-Dlads.fastIpPing=false` |
| `lmd` | **26.4.1** | 26,969,163 | `LGPL-3.0-only` | Lets mobs holding picked-up items despawn | **Skip** | Changes vanilla mob-despawn gameplay rules (server-side) |
| `fastquit` | 26.3 | 26,609,618 | `MIT` | Returns to title screen while SP world finishes saving async | **Skip** | No 26.4 build; SP quit UX only |
| `ixeris` | **26.4.1** | 21,194,177 | `LGPL-3.0-only` | Moves SDL3/GLFW polling off render thread + `GetRawInputBuffer` | **Add** | Huge high-Hz mouse win; PR #162 fixed **Flashback** compat on 26.4! |
| `servercore` | **26.4.1** | 21,133,343 | `MIT` | Server EAR, villager lobotomy, dynamic sim distance | **Skip** | Alters vanilla mob AI/rules; dedicated-server mod |
| `particle-core` | **26.4.1** | 21,044,785 | `MIT` | Particle frustum culling, lightmap & type limits (Sodium-compat) | **Add** | MIT, clean Sodium compat, big particle FPS gain |
| `vmp-fabric` | **26.4.1** | 19,748,150 | `MIT` | Async entity/chunk tracking for high-playercount servers | **Skip** | Server-side high-playercount only; irrelevant for client |
| `better-block-entities` | **26.4.1** | 13,619,006 | `LGPL-3.0-or-later` | Meshes static chests/shulkers/signs/beds into Sodium terrain | **Skip (use `obe`)** | Hard Sodium coupling; `obe` benchmarked faster (470 vs 370 FPS) |
| `obe` | **26.4.1** | 3,906,655 | `LGPL-3.0-or-later` | Hybrid terrain meshing for 16+ static block entities + animations | **Add** | 9.4x chest FPS over Sodium, EMF/ETF compat, less intrusive than BBE |
| `alternate-current` | **26.4.1** | 13,039,878 | `MIT` | Fast non-locational redstone dust update algorithm | **Skip** | Changes redstone update order (non-vanilla for technical redstone) |
| `cull-leaves` | **26.4.1** | 11,631,576 | `MIT` | Culls interior leaf block faces (visual change) | **Skip** | Sodium + `sodium-extra` already have leaf culling options |
| `zfastnoise` | 26.3 | 11,583,971 | `MPL-2.0` | Optimizes chunk block/biome writes in `populateNoise/Biomes` | **Skip** | No 26.4 build; C2ME overlaps noise/chunk worldgen |
| `fast-paintings` | **26.4.1** | 10,906,098 | `ARR` | Renders paintings as block models / mipmaps | **Skip** | All Rights Reserved |
| `asyncparticles` | **26.4.1** | 10,499,111 | `LGPL-3.0-only` | GPU particle vertex transform + async particle tick/light cache | **Skip** | Conflicts with BadOptimizations (`enable_particle_manager_optimization`); beta stability |
| `structure-layout-optimizer` | **26.4.1** | 10,040,540 | `MIT` | Optimizes Jigsaw structure placement & NBT template lookups | **Add** | MIT, SP worldgen win, no C2ME conflict |
| `ksyxis` | **26.4.1** | 9,909,204 | `MIT` | Removes spawn-chunk loading delay on SP world load | **Skip** | Vanilla 26.x already reduced/changed spawn chunks; check parity |
| `gputape` | 26.2 | 8,971,524 | `GPL-3.0-only` | OpenGL DSA & fast math hooks | **Skip** | No 26.4 build; GPL-3.0; OpenGL-only (26.4 defaults to Vulkan) |
| `forcecloseworldloadingscreen` | **26.4.1** | 8,713,079 | `MIT` | Skips world loading/reconfig wait screen | **Skip** | Visual/UX only, causes pop-in |
| `voxy` | 26.3 | 8,696,546 | `ARR` | Voxel LOD renderer | **Skip** | No 26.4 build + ARR license |
| `nvidium` | **26.4.1** | 7,791,354 | `LGPL-3.0-only` | NVIDIA-only OpenGL mesh-shader terrain backend for Sodium | **Skip** | OpenGL + NVIDIA-only; incompatible with Iris shaders & Vulkan |
| `gnetum` | **26.4.1** | 7,155,365 | `LGPL-3.0-only` | Splits HUD into passes rendered across multiple frames | **Skip** | Adds HUD visual latency/stutter; we have `HudTexture` |
| `sodiumleafculling` | **26.4.1** | 6,716,600 | `MIT` | Smart leaf culling addon for Sodium | **Skip** | Visual trade-off; Sodium Extra already covers |
| `krypton-fnp` | 26.2 | 6,610,501 | `LGPL-3.0-only` | Forge/NeoForge port of Krypton | **Skip** | Not Fabric, no 26.4 build |
| `exordium` | 26.1.2 | 6,578,063 | `GPL-3.0-only` | Throttles GUI/HUD render framerate | **Skip** | No 26.4 build; GPL-3.0 |
| `redirected` | **26.4.1** | 6,198,309 | `LGPL-3.0-only` | Replaces ~50 hot `Enum#values()` clones with shared array + map | **Add** | Safer than `jasione` (no mass class transform), LGPL-3.0 |
| `vulkanmod` | 26.1.2 | 5,629,566 | `LGPL-3.0-only` | Replaces OpenGL with custom Vulkan renderer | **Skip** | No 26.4 build; hard-incompatible with Sodium & Iris; 26.4 has native Vulkan |
| `lazy-language-loader` | 26.3 | 5,431,080 | `LGPL-3.0-only` | Lazy language JSON loading | **Skip** | No 26.4 build |
| `fast-item-frames` | **26.4.1** | 4,359,139 | `MPL-2.0` | Renders static item frames as block models | **Skip** | Adds custom color/vanish features (not pure perf); check `Blindspot` instead |
| `despawn-tweaks` | **26.4.1** | 4,253,817 | `LGPL-3.0-only` | Tweaks mob despawn rules | **Skip** | Alters vanilla gameplay |
| `cerulean-advancements` | **26.4.1** | 3,814,443 | `GPL-3.0-only` | Optimizes `InventoryChangeTrigger` advancement checks | **Skip** | GPL-3.0; mainly helps large modpacks (`1.21.1`) |
| `rsls` | **26.4.1** | 3,798,863 | `MIT` | Raises OpenAL sound source limit to 4095 + async sound cleanup | **Add** | MIT, by `ishland`, prevents sound-drop lag in farms/lobbies |
| `asynclogger` | **26.4.1** | 3,611,452 | `LGPL-3.0-only` | Moves Log4j logging & I/O off main/render threads | **Add** | LGPL-3.0, zero gameplay risk, prevents log-burst hitches |
| `quick-pack` | **26.4.1** | 3,253,473 | `MIT` | Optimizes zip directory reads during pack loading | **Skip** | Overlaps `TheLadsCore` `zipIndexCache` (`00-summary.md` #13) |
| `noisiumforked` | 26.2 | 3,063,695 | `LGPL-3.0-only` | Fork of Noisium (`populateNoise` direct palette writes) | **Skip** | No 26.4 build; `MC-241546` minor biome edge risk |
| `immersive-optimization` | 26.3 | 3,001,463 | `GPL-3.0-or-later` | Distance-based entity tick scheduler | **Skip** | No 26.4 build; changes tick order/vanilla parity |
| `does-it-tick` | **26.4.1** | 2,760,787 | `LGPL-3.0-only` | Skips ticking distant entities/block entities | **Skip** | Breaks vanilla farm/tick parity |
| `lightspeedre` | 26.2 | 1,871,016 | `LGPL-3.0-or-later` | Modpack launch speedup | **Skip** | No 26.4 build; `TheLadsBoost` already handles launch |
| `polydium` | **26.4.1** | 1,640,548 | `Polyform-Shield` | Particle batch/cull, GUI item bake, F3 cache, Vulkan opts | **Skip** | Polyform-Shield license forbids commercial/bundled client redistribution; overlaps Sodium Extra/Particle Core |
| `fastserverpings` | **26.4.1** | 1,368,126 | `MIT` | Parallel Netty server list pings + SWR cache | **Add / Remake** | MIT, great multiplayer server-list UX, safe |
| `async` | 26.3 | 888,167 | `GPL-3.0-or-later` | Multithreaded entity ticking (`AxalotLDev`) | **Skip** | No 26.4 build; high race/desync risk with Lithium/mods |
| `reflex-antilag` | **26.4.1** | 784,925 | `ARR` | `VK_NV_low_latency2`, `VK_AMD_anti_lag`, software frame warp | **Remake (Clean-room)** | ARR license prohibits bundling; remake `VK_NV_low_latency2` in `TheLadsCore`! |
| `zfastsurface` | 26.3 | 754,279 | `MPL-2.0` | Optimizes `buildSurface` chunk reads/writes | **Skip** | No 26.4 build yet |
| `tekst` | **26.4** | 700,082 | `GPL-3.0-only` | Caches rendered text geometry/quads (+75% F3 FPS) | **Skip / Eval** | GPL-3.0-only; test alongside our `FontWidthCache` + `ImmediatelyFast` |
| `zmaterial-rule-compiler` | **26.4** | 671,917 | `MPL-2.0` | ASM-compiles surface material rules per biome set | **Skip (Eval SP)** | Experimental worldgen; verify bit-exactness before touching SP |
| `railoptimization` | **26.4.1** | 611,009 | `GPL-3.0-only` | 21x faster powered/activator rail state propagation | **Skip** | GPL-3.0; server-side redstone edge-case risk |
| `slipstream` | **26.4.1** | 582,092 | `MIT` | Optimized frame presentation on macOS (up to 3x FPS) | **Add (macOS)** | MIT, harmless on Windows, big macOS win if targeting macOS |
| `windows-priority-boost` | **26.4.1** | 585,016 | `MIT` | Registers main thread as `"Games"` with Windows MMCSS | **Remake** | Tiny MIT Windows API call; trivial to put in `TheLadsCore` |
| `smart-particles` | **26.4** | 535,568 | `MIT` | Distance priority + particle limit | **Skip** | `particle-core` is superior (frustum culling + vertex opts) |
| `jasione` | **26.4.1** | 442,136 | `LGPL-3.0-only` | Bytecode escape analysis eliminating `Enum#values()` clones | **Skip (use `redirected`)** | Mass-transforms 100% of classes; `redirected` is safer on 26.4 |
| `c2me-ocl` | 26.3 | 410,136 | `ARR` | OpenCL GPU noise/biome worldgen for C2ME | **Skip** | No 26.4 build, ARR, shifts biome borders by 1–2 blocks (`MC-241546`) |
| `moonrise-opt` | **26.4.1** | 272,871 | `GPL-3.0-only` | Paper's chunk/entity/Starlight engine for Fabric | **Skip** | **Hard-incompatible with C2ME & ScalableLux** (both shipped!) |
| `faster-shadow-mapper` | **26.4.1** | 231,493 | `MIT` | Culls unneeded renders in shader shadow pass | **Skip** | Built into Iris `1.11.2+` (we ship Iris `1.12.5`) |
| `ebe-reloaded` | **26.4.1** | 107,172 | `LGPL-3.0-only` | Port of Enhanced Block Entities | **Skip (use `obe`)** | `obe` covers more block entities & keeps animations |
| `titanium-budgetgamer1503` | **26.4.1** | 11,155 | `LGPL-3.0-only` | Entity/BE/particle distance culling + dynamic distance | **Skip** | Overlaps our `EntityCulling` + `Better Render Distance` + `particle-core` |
| `blindspot` | **26.4.1** | 3,636 | `LGPL-3.0-only` | Caches friends list, scoreboard sidebar, tab list, boat status, maps | **Add or Remake** | LGPL-3.0; huge verified 26.4.1 wins; overlaps only `MapFrameCache26` |
| `cull-display-entities` | **26.4.1** | 1,198 | `MIT` | Computes visibility bounding boxes so display entities frustum-cull | **Remake** | Tiny MIT fix for server lobbies/holograms using Display Entities! |
| `pure-metal` | **26.4.1** | 1,038 | `Apache-2.0` | Native Apple Silicon Metal renderer | **Skip** | macOS-only renderer replacement |
| `resource-pack-optimizer` | **26.4.1** | 845 | `MIT` | Background reload + delta pack reload | **Skip** | `TheLadsCore` `PackAssetMask` + `SameShaSkip` already covers |
| `vectorx` | **26.4.1** | 683 | `LGPL-3.0-only` | JDK 25 Vector API SIMD kernels + scalar fallback | **Eval / Remake** | Only `packedStorageUnpack` & `canyonCarverSkip` active under C2ME |
| `entity-collision-optimizer` | **26.4.1** | 228 | `MIT` | SoA entity section AABBs + bitmask narrowing (11x faster in crowds) | **Add (SP/Server)** | MIT, vanilla-accurate, compatible with Lithium |
| `notenoughpalette` | 26.3 | 394 | `MIT` | Direct `byte[]`/`char[]`/`int[]` `PalettedContainer` (-4.6% MSPT) | **Remake (Eval)** | MIT, needs 26.4 port + Lithium `pack()` / Sodium compat check |
| `fastmapcodec` | 26.3 | 1,495 | `MIT` | Replaces O(N²) `Object2ObjectArrayMap` in DFU `BaseMapCodec` | **Remake** | Check 26.4 DFU jar first; 20-line MIT fix if DFU#110 unmerged |

---

## 4. Known Mod Incompatibilities (26.4 Ecosystem)

1. **`moonrise-opt` ❌ `c2me-fabric` & `scalablelux`:** Hard incompatibility — Moonrise replaces the chunk system (breaking C2ME) and bundles Starlight (conflicting with ScalableLux). **We ship both C2ME and ScalableLux → never add Moonrise.**
2. **`vulkanmod` / `pure-metal` / `metalrender` ❌ `sodium` & `iris`:** Renderer replacements are mutually exclusive with Sodium/Iris.
3. **`nvidium` ❌ `iris` & 26.4 Vulkan backend & AMD/Intel:** Nvidium requires OpenGL + NVIDIA mesh shaders; incompatible with Iris shaders and 26.4 default Vulkan.
4. **`asyncparticles` ❌ `badoptimizations` (partial):** Must set `enable_particle_manager_optimization: false` in `badoptimizations.txt`.
5. **`c2me-fabric` (`useDensityFunctionCompiler=true`) ↔ `vectorx`:** C2ME's DFC folds `ClampFunction` / `UnaryFunction` into bytecode before vanilla samplers are constructed, making 4 of VectorX's 6 kernels (`densityFunction*`) inert (no crash, just dead code).
6. **`ixeris` (< 4.7.1) ↔ `flashback`:** Fixed in Ixeris PR `#162` (2026-12-14, v4.7.1) for raw input compatibility — **must use `>= 4.7.1`**.
7. **`obe` ↔ `better-block-entities` ↔ `ebe-reloaded` ↔ `fastchest-revived`:** Pick **one** block-entity mesher only (`obe` recommended).
8. **`entity-collision-optimizer` ↔ `async` (AxalotLDev):** Incompatible/untested together; ECO is compatible with Lithium.
9. **`modernfix` (`dynamic_resources=true`) ↔ custom model APIs:** Can break mods with non-standard baked-model injection; disabled by default.
10. **`redirected` ↔ `jasione`:** Both rewrite `Enum#values()`; use only one (`redirected` is cleaner on 26.4).
11. **`immediatelyfast` ↔ `vulkanmod` / `tekst` / `gnetum`:** Historical ImmediateFast glitches under VulkanMod (OpenGL assumptions) and overlapping HUD/text hooks with Gnetum/Tekst; test carefully on 26.4 Vulkan vs OpenGL.

---

## 5. Ranked Top-10 Table

| Rank | ID | Summary | Est. Gain | Risk | Effort |
|---:|---|---|---|---|---|
| 1 | **G6-01** | Clean-room NVIDIA Reflex (`VK_NV_low_latency2` + Boost) on 26.4 `RenderPearl` Vulkan | Eliminates 1–3 frames GPU-queue latency | Medium | **L** |
| 2 | **G6-04** | Add/remake `Blindspot` (sidebar, tab list, friends list, boat status caches) | 1.3→0.04 ms sidebar; 731→869 FPS tab; 207→400 FPS maps | Low | **S–M** |
| 3 | **G6-07** | Add `OBE` (or `BBE`) for static block-entity terrain meshing | 3x–9.4x FPS near chests/signs/beds (50→470 FPS) | Low | **S** (add mod) |
| 4 | **G6-03** | Add `Ixeris >= 4.7.1` (threaded SDL3 polling + `GetRawInputBuffer`) | 1.2x–10.1x FPS during high-Hz mouse turns | Medium | **S** (add mod) |
| 5 | **G6-08** | Add `ImmediatelyFast` (immediate-mode batching for entities/maps/HUD/text) | 1.2x–6.8x FPS in busy scenes | Low–Med | **S** (add mod) |
| 6 | **G6-12** | Add `FerriteCore` + enable `-XX:+UseCompactObjectHeaders` (JDK 25 JEP 519) | 10–25% lower heap RAM & fewer GC pauses | Very Low | **S** |
| 7 | **G6-13** | Add `Particle Core` (frustum culling + Sodium-safe particle opt) | 2x–4x FPS in heavy particle scenes | Low | **S** (add mod) |
| 8 | **G6-06** | Add/port `EntityCollisionOptimizer` (SoA AABBs + bitmask narrowing) | Up to 11.4x MSPT reduction in dense crowds | Medium | **M** |
| 9 | **G6-05** | Verify & fix DFU `BaseMapCodec.decode()` O(N²) `Object2ObjectArrayMap` (`FastMapCodec`) | Eliminates 10–15 s join stalls on big maps/advancements | Low | **S** |
| 10 | **G6-15** | Remake Windows MMCSS (`AvSetMmThreadCharacteristicsW`) + add `AsyncLogger` & `RSLS` | Smoother 0.1% lows + no log/sound stalls | Very Low | **S** |

---

## 6. Safe to Make Async

1. **SDL3/GLFW raw input event polling (`G6-03`):** Poll OS/SDL input events on main thread while running frame rendering on a dedicated render thread (marshalling window/swapchain mutations cleanly).
2. **Log4j2 formatting & file I/O (`G6-15` / `AsyncLogger`):** Fully safe off main/render threads via async appender ring buffer.
3. **Multiplayer server-list status pings (`FastServerPings`):** Off-thread Netty I/O + stale-while-revalidate UI cache.
4. **OpenAL sound source cleanup & non-positional sound scheduling (`RSLS`):** Safe background cleanup of finished sound sources.
5. **Client resource-pack zip indexing / background reload prep (`00-summary.md` #13, `RRLS`):** Already partially in `TheLadsCore`; disk I/O & zip TOC reads are safe async before main-thread handle swap.
6. **Particle lightmap cache & non-colliding particle ticks (`AsyncParticles` concept):** Safe if isolated from world mutation and BadOptimizations' particle hook.
7. **Not safe to make async (keep on-thread):** `EntityCollisionOptimizer` pair pushes (`G6-06` — order-dependent velocities), `Scoreboard`/`Tab` sidebar rebuilds (`G6-04` — cheap versioned render-thread cache), `BaseMapCodec.decode` (`G6-05` — synchronous DFU callers), `NaturalSpawner` / `ServerLevel` tick checks (`G6-11` — server tick determinism).
