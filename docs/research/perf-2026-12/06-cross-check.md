# 06 - Round 1 Cross-Check & Uncovered Systems Audit (MC 26.4)

Scope: research only, no code edited, no Gradle builds run. Target: MC 26.4 (`minecraft-merged.jar`), shipped 26.4 mods (`TheLadsLauncher/game-mods/26.4/client-mods.json`), and `TheLadsCore/v26_4` (`com.thelads.core.v26_2`) + `common`.
Method: downloaded and decompiled the exact shipped 26.4 jars (**Sodium 0.9.4**, **C2ME 0.4.2-alpha.0.159**, **Lithium 0.27.0**, **BadOptimizations 3.0.2**, **Iris 1.12.3**), MC 26.4 vanilla/RenderPearl classes, and **OSHI 7.7.2 FFM** with CFR 0.0.9 into `%TEMP%\lads-research-xcheck`; tested local Adoptium JDK 25.0.4.1 CDS live; read all skipped `TheLadsCore` modules directly.
Legend: `[V]` = verified from code/bytecode/runtime output/official docs, `[G]` = guess/estimate needing measurement.

---

## 1. Round 1 Verdict Matrix

### 1A. `01-chunk-loading.md`

| ID | Round 1 Idea | Verdict | Quoted Code / Shipped Mod Evidence `[V]` |
|---|---|---|---|
| **S1** | Raise `DistanceManager` throttle `4` (`ThrottlingChunkTaskDispatcher`) | **PARTIALLY DONE** | C2ME `c2me-notickvd` `MixinChunkLevelManager` `@Overwrite`s `updatePlayerTickets(int viewDistance)` to drive `NoTickSystem` with `maxConcurrentChunkLoads = GlobalExecutors.GLOBAL_EXECUTOR_PARALLELISM * 3L` (`notickvd/common/Config.java`), and redirects `updateSimulationDistance` to `this.playerTicketManager.updateViewDistance(simulationDistance)`. Meanwhile `c2me-rewrites-chunk-system` `MixinChunkLevelManager` wraps `new ThrottlingChunkTaskDispatcher(executor, dispatchExecutor, maxConcurrentChunks)` keeping `maxConcurrentChunks = 4` (only swapping `dispatchExecutor` to `Runnable::run` when `syncPlayerTickets=true`). So with C2ME loaded, view-distance loading is already uncapped by `NoTickSystem`; the `4` cap only throttles simulation-distance ticking promotions. |
| **S2** | `PlayerChunkSender.collectChunksToSend` avoid per-tick full sort (memory conn) | **AGREE** | C2ME `c2me-notickvd/MixinChunkDataSender` only tweaks `local` (`memoryConnection`) in `<init>` and scales `desiredChunksPerTick` in `onChunkBatchReceivedByClient`. Nobody optimizes `collectChunksToSend`'s per-tick sort. Low gain (VD 32+ integrated server). |
| **S3** | Parallel `IOWorker.loadAsync` / `RegionFile` inflate + NBT | **ALREADY DONE BY SHIPPED MOD** | C2ME `c2me-rewrites-chunkio` `MixinVersionedChunkStorage` redirects `new IOWorker(...)` -> `new C2MEStorageVanillaInterface(...)`; `MixinStorageIoWorker` nulls `pendingWrites`, `storage`, `shutdownRequested`, `consecutiveExecutor` when `this instanceof C2MEStorageVanillaInterface`, replacing vanilla single-threaded `IOWorker` with C2ME's multi-threaded chunk IO. |
| **S4** | `SerializableChunkData.parse` hand-written NBT fast path | **AGREE** | **Not covered by C2ME!** C2ME `c2me-rewrites-chunk-serializer` `MixinThreadedAnvilChunkStorage` only `@Overwrite`s **`save(ChunkAccess)`** (write path via `NbtWriter` + `ChunkDataSerializer.write`). `c2me-rewrites-chunk-system` `MixinChunkSerializer` only wraps `PoiManager.checkConsistencyWithBlocks` and `LevelChunkSection.copy()`. Neither optimizes chunk **read** (`SerializableChunkData.parse` DFU codecs). Still high risk; integrated server only. |
| **C1** | `ClientLevel.pollLightUpdates` time-budgeted pacing | **AGREE** | Verified across all 4 shipped optimization jars: Sodium `ClientLevelMixin` only adds `ChunkTracker` + `unload` hook; Lithium `ClientLevelMixin` only handles entity class groups + biome particles; BadOptimizations & C2ME do not touch `pollLightUpdates`. Clean net-new multiplayer client win. |
| **C2** | `LevelExtractor.setBlockDirty` 27 calls -> <=8 | **ALREADY DONE BY SHIPPED MOD** | Sodium 0.9.4 `LevelExtractorMixin` `@Overwrite`s `setBlockDirty`: `this.renderer.scheduleRebuildForBlockArea(pos.getX() - 1, pos.getY() - 1, pos.getZ() - 1, pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1, important)`. `SodiumWorldRenderer.java:390-398` immediately shifts `minX >> 4 .. maxX >> 4` (1-8 calls, never 27). |
| **C3** | `SectionUpdateTracker.hasAllNeighbors` column ready cache | **ALREADY DONE BY SHIPPED MOD** | Sodium 0.9.4 `LevelRendererMixin:192-194` replaces `sectionRenderDispatcher` with `IgnoringSectionRenderDispatcher` and `viewArea` with `IgnoringViewArea`; `LevelExtractorMixin:144-146` cancels `applyFrustum`; Sodium tracks chunk + light readiness via its own `ChunkTracker` (`ClientLevelMixin`, `ClientChunkCacheMixin`, `ClientPacketListenerMixin`). |
| **C4** | `ClientChunkCache$Storage.getIndex` `floorMod` micro-opt | **AGREE** (tiny) | Sodium `ClientChunkCacheMixin` only injects after `drop` / `onChunkLoaded`; Lithium does not touch `ClientChunkCache$Storage`. Uncovered, but gain is tiny alone. |
| **C5** | `ClientPacketListener.readSectionList` drop 2 KB `.clone()` | **AGREE** | Verified: Sodium `ClientPacketListenerMixin` only injects at `applyLightData` RETURN and `handleForgetLevelChunk` RETURN; Lithium `ClientPacketListenerMixin` is debug palette only; BadOptimizations `MixinClientPacketListener` only hooks `handleLogin`. Clean net-new multiplayer GC reduction (verify packet byte[] non-reuse before implementing). |
| **C7** | Off-thread client chunk packet pre-parse | **AGREE** (defer) | No shipped mod pre-parses `ClientboundLevelChunkWithLightPacket` off-thread. High risk; keep deferred behind C1/C5. |

### 1B. `02-game-launch.md`

| ID | Round 1 Idea | Verdict | Quoted Code / Mod / Runtime Evidence `[V]` |
|---|---|---|---|
| **#1** | Per-jar / seeded Boost cache | **AGREE** | Unchanged; biggest post-update cold-launch lever for users. |
| **#2** | `-Doshi.os.windows.eventlog=` | **AGREE** (upgraded to `[V]` on 26.4) | Verified MC 26.4 ships `oshi-common:7.7.2` + `oshi-core-ffm:7.7.2`. `CrashReport.preload()` -> `SystemReport.<init>` -> `SystemInfoFactory.create().getOperatingSystem()` -> `WindowsOperatingSystemFFM.<clinit>` (`BOOTTIME = Advapi32UtilFFM.querySystemBootTime()`). `GlobalConfig.loadExternalConfig` copies all `System.getProperties()` starting with `"oshi."`, and `Advapi32UtilFFM.querySystemLog()` returns `null` when `GlobalConfig.get("oshi.os.windows.eventlog", "System").isEmpty()`, skipping the `ReadEventLogW` loop and falling back immediately to `Kernel32UtilFFM.querySystemUptime()`. See Section 4. |
| **#3** | Parallelize `NativeLibrariesBootstrap` | **AGREE** | Order is shuffled in vanilla; measure `Library load time` first and audit LWJGL `Library.loadSystem` static synchronization. |
| **#4** | Parallel `Blocks.<clinit>` `initCache()` | **DISAGREE** (unsafe as proposed) | **Verified data race in vanilla 26.4 `[V]`:** `BlockBehaviour.BlockStateBase.initCache()` (`BlockBehaviour.java:942`) calls `this.occlusionShape.getFaceShape(direction)`. In `VoxelShape.java:56,205-218`: `private @Nullable VoxelShape[] faces;` is lazily allocated (`this.faces = new VoxelShape[6]`) and mutated with **no synchronization and non-volatile fields**. Many `BlockState`s share the same `VoxelShape` instance, so parallel `initCache()` creates an unsafe-publication race (clobbered `faces[]` or torn reads). Additionally, vanilla `Block.SHAPE_FULL_BLOCK_CACHE` is a synchronized Guava `LoadingCache` (lock contention), which Lithium 0.27.0 (`shapes.blockstate_cache.BlockMixin`) replaces with `Object2BooleanCacheTable` (final-field `Node` makes publication safe under JLS 17.5, though concurrent overwrites redo work). Unsafe unless `VoxelShape.faces` publication is fixed first and proven identical via collision-shape hash diff. |
| **#5** | Early bg `DataFixers.<clinit>` | **AGREE** (cautious) | Guard with Boost's `preloadCachedOnly` pattern to avoid Mixin classloader monitor deadlock. |
| **#6** | Earlier Boost preload trigger | **AGREE** | Overlaps class loading with `NativeLibrariesBootstrap` and `CrashReport.preload()`. |
| **#7** | Persistent shader/pipeline cache (RenderPearl) | **PARTIALLY DONE** (Vulkan in-session only) / **AGREE & UPGRADED** | **Major finding `[V]`:** Vanilla `GlslCompiler` (`shaderc`) has **zero** disk cache; `VulkanRenderPipeline.java:267` passes `0L` for `VkPipelineCache`; Iris 1.12.3 (`MixinVulkanDevice`/`MixinVulkanRenderPipeline`) creates an **in-memory-only empty `VkPipelineCache`** (never calls `vkGetPipelineCacheData` or loads `pInitialData` from disk!); OpenGL `GlPipelineRecompiler` runs `spvc` (SPIRV-Cross) + `glCompileShader`/`glLinkProgram` every launch with no cache. Caching `GlslCompiler` SPIR-V output + persisting Vulkan `VkPipelineCache` to disk is cleaner and safer than `GL_ARB_get_program_binary`. See Section 2. |
| **#8** | Launcher parallel prep (`Task.WhenAll`) | **AGREE** | Small (~0.3-0.5 s `[G]`), lower priority. |
| **#9** | Trim mod / Core mixin count | **AGREE** | Measure per-mod init on Legion/Cyrax first. |
| **#10** | JDK 25 AOT cache (skip) + check CDS/COH | **AGREE** (CDS+COH now `[V]`) | Verified JEP 483/514/515 do not cache custom classloader (`KnotClassLoader`) classes. Verified live on local JDK 25.0.4.1: default CDS (`classes_coh.jsa`) **already maps cleanly** with `-XX:+UseCompactObjectHeaders`. See Section 4. |

### 1C. `05-our-modules.md`

| ID | Round 1 Idea | Verdict | Quoted Code / Mod Evidence `[V]` |
|---|---|---|---|
| **#1** | Epoch-cache `Module.isEnabled()` & Option getters | **AGREE & UPGRADED** | Found a major additional hot caller Round 1 missed: `FarBlockEntitiesMixin.java:17-18` calls BOTH `NativeQualityOfLife.number("FarBlockEntities", "Distance", 128)` AND `NativeQualityOfLife.enabled("FarBlockEntities")` on **every `BlockEntityRenderer.shouldRender` call, every frame** — hitting `HypixelSafetyManager` (25 `equalsIgnoreCase`) and `ServerPolicy.applySlider` per block entity! |
| **#2** | Gate dead/inert 26.4 mixins in mixin plugins | **AGREE** | Confirmed Rentities, ChunkPriority26, AsyncTicking (with C2ME), and also Cushions `RenderSectionMixin`/`SectionCompilerMixin` when Sodium is loaded. |
| **#3** | Remove `synchronized` on `PlayerLod.standDownReason()` | **AGREE** | Verified in `05`; trivial volatile fix. |
| **#4** | `EntityCulling.exempt()` short cache + `ArrayOcclusionCache` gen counter | **AGREE** | Coordinate `ArrayOcclusionCache` with active claim. |
| **#5** | `MemoryGuard` use `getCollectionUsage()` | **AGREE** | Prevents pre-GC false trims. |
| **#6** | HUD framebuffer cache ("HudFrameCap caches draw lambdas only") | **DISAGREE — ALREADY DONE** | Round 1 did not read `GuiHudCapMixin` -> `HudCapture.java` -> **`HudTexture.java`** ("1.9.12 perf round 2"). `HudTexture.java:81-164` **already** renders the capped HUD via a second `GuiRenderer` into a window-sized `TextureTarget("Lads HUD", w, h, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT)` and blits it every frame as one `BlitRenderState(GuiPipeline.TEXTURED_PREMULTIPLIED_ALPHA)`. Only `HudManager`'s per-build position/anchor lookup cleanup remains. |
| **#7** | Audit `ClientTickMixin` & tick listeners | **AGREE** (low priority) | Read `ClientTickMixin.java` and `NativeQualityOfLife.tick()`; 20 Hz dispatch is already lightweight. |
| **#8** | Prune embedded `ImmediatelyFast` on top of Sodium | **DISAGREE** (wrong premises) | Round 1 claimed "all features default true" and "only HUD/text batching likely has value" next to Sodium. Verified `ImmediatelyFast` 1.18.0+26.4: `experimental_sign_text_buffering` defaults `false` (and auto-disables with Iris), `fix_slow_buffer_upload_on_apple_gpu` is gated at runtime in `ImmediatelyFast.onRenderSystemInit():85` to Apple+OpenGL only, and **zero** of its 9 active 26.4 features overlap with Sodium 0.9.4. See full mixin table in Section 3. |
| **#9** | Locate & review `FlushBatching` | **PARTIALLY DONE** (located) | Located in `ConnectionActivityMixin.java:44-52`: installs Netty `FlushConsolidationHandler(256, true)`. See Section 3 & Anti-Ban Flags. |
| **#10** | Drop `AsyncTicking` when C2ME ships | **AGREE** | Inert whenever C2ME is present. |
| **Table** | "Item render cache — BadOptimizations may cover" | **DISAGREE** | Full decompile of `BadOptimizations-3.0.2-26.1-4.jar` (`Config.java` + all 16 mixins) proves **BadOptimizations has NO item render cache**. Its features are: `lightmapCaching`, `skyColorCaching`, `skyAngleCaching`, `debugRendererDisableIfNotNeeded`, `particleManagerOptimization` (empty-skip), `toastOptimizations`, `entityRendererCaching` (field on `Entity`/`EntityType`), `blockEntityRendererCaching` (field on `BlockEntityType`), `entityFlagCaching`, `removeRedundantFovCalcs`, `removeTutorialIfNotDemo`. Vanilla 26.4 `GuiRenderer` already caches item renders in `GuiItemAtlas` (extended by ImmediatelyFast's `batch_animated_item_updates`). |

---

## 2. Vanilla MC 26.4 Uncovered Systems

### 2.1 RenderPearl `GpuDevice` & Shader Pipeline Compile Path (Startup Win) `[V]`
- **Exact path (`[V]`):**
  1. `ShaderManager.reload` (`ShaderManager.java:97-105`) loads configs and calls `PipelineBuilder.compilePipeline` async on `taskExecutor`, then `CompiledRenderPipeline.Pending::finishCompile` on `reloadExecutor`.
  2. `PipelineBuilder` (`com.mojang.blaze3d.pipeline.PipelineBuilder`) invokes `GlslCompiler` (`com.mojang.blaze3d.pipeline.GlslCompiler`):
     ```java
     long shaderOptions = Shaderc.shaderc_compile_options_initialize();
     Shaderc.shaderc_compile_options_set_target_env(shaderOptions, 0, 0x402000);
     ... // 3 DeviceInfo macro booleans: isZZeroToOne, isExplicitDepthRequired, shaderDrawParameters
     ```
     Compiles every GLSL stage to SPIR-V via `shaderc` on **every launch** — zero disk cache.
  3. `FrontendGpuDevice.createSpvModule` validates SPIR-V (`PipelineValidator.validateSPIRV`) and wraps it in `SPIRVModule`.
  4. **Vulkan backend** (`VulkanRenderPipeline.java:267`):
     ```java
     VK12.vkCreateGraphicsPipelines(device.vkDevice(), 0L, createInfo, null, pointer3)
     ```
     Vanilla passes `0L` (`VK_NULL_HANDLE`) for `VkPipelineCache`. **Iris 1.12.3** (`MixinVulkanDevice.java:53-68`, `MixinVulkanRenderPipeline.java:24-27`) injects a `VkPipelineCache` handle, **but** creates it empty (`VkPipelineCacheCreateInfo` with `pInitialData = null`) and destroys it on `close()` without ever calling `vkGetPipelineCacheData` to persist it!
  5. **OpenGL backend** (`GlDevice.java:353-367`, `GlPipelineRecompiler.java:72-128`, `GlProgram.java:71`): runs `Spvc.spvc_context_parse_spirv` -> `spvc_compiler_compile` (SPIRV-Cross decompiling SPIR-V back to GLSL 330!) on every launch, then `glCompileShader`/`glLinkProgram` with no `GL_ARB_get_program_binary` or SPIRV-Cross cache.
- **Waste:** Full GLSL->SPIR-V (`shaderc`), SPIR-V->GLSL (`spvc` on GL), and GPU driver pipeline compilation run cold on every launch.
- **Proposed change (two clean layers):**
  - **Layer A (Backend-agnostic SPIR-V disk cache):** Key `GlslCompiler` output by SHA-256 of `(shader source + resolved includes + ShaderDefines + ShaderType + 3 DeviceInfo booleans)`. Deterministic byte->byte, zero driver-invalidation risk, helps both OpenGL and Vulkan.
  - **Layer B (Persistent Vulkan `VkPipelineCache`):** Hook `VulkanDevice` (or chain after Iris's `MixinVulkanDevice`) to load cached bytes into `VkPipelineCacheCreateInfo.pInitialData` on init and write `vkGetPipelineCacheData` on close (keyed by device/driver header — Vulkan ICD natively validates `VkPipelineCacheHeaderVersionOne` and safely ignores stale blobs after driver updates).
  - *(Optional Layer C on OpenGL)*: Cache `GlPipelineRecompiler.decompileShader` output keyed by `(SHA-256(spv) + drawParametersSupported + debugMode)` — pure deterministic string cache, avoiding risky `GL_ARB_get_program_binary` driver bugs.
- **Gain `[G]`:** 0.5-2.0 s off launch + faster resource-pack reloads (measure by timing `GlslCompiler`, `GlPipelineRecompiler.decompileShader`, and `vkCreateGraphicsPipelines` on Legion 26.4).
- **Risk:** Low for Layer A & B (Vulkan cache header validation is built into the spec; SPIR-V cache is pure content-addressed); Medium for `GL_ARB_get_program_binary` (skip initially).
- **Shipped mod overlap:** Iris 1.12.3 only does in-memory Vulkan cache; Sodium 0.9.4 does not cache RenderPearl pipelines.
- **Anti-ban:** Purely visual/startup; 100% safe.

### 2.2 `SpriteLoader` Serial Mipmap Generation (Startup Reload Win) `[V]`
- **Exact code (`net.minecraft.client.renderer.texture.SpriteLoader.java:106`):**
  ```java
  CompletableFuture<Void> readyForUpload = CompletableFuture.runAsync(
      () -> result.values().forEach(s -> s.contents().increaseMipLevel(mipLevel)), executor);
  ```
- **Waste:** Sprite PNG decoding (`runSpriteSuppliers`, line 116) fans out across `executor`, and stitching runs async, **but** mipmap downsampling (`increaseMipLevel(mipLevel)`) for all ~1,500+ block/item/entity sprites runs **serially on a single worker thread** inside one `CompletableFuture.runAsync` lambda!
- **Proposed change:** Mixin `@Redirect`/`@WrapOperation` on that `runAsync` to partition `result.values()` into chunks (e.g. 64 sprites/task) submitted to `executor` and joined via `CompletableFuture.allOf(...)` (or `parallelStream()` inside a custom pool, avoiding blocking `ForkJoinPool.commonPool()`). Each `SpriteContents` owns its own `NativeImage[] byMipLevel`, so per-sprite mipmapping is independent.
- **Gain `[G]`:** 0.2-0.8 s faster startup and resource-pack reload at mipmap level 4 (more with high-res 32x-128x packs). Measure by timing `readyForUpload` in `SpriteLoader.stitch`.
- **Risk:** Low (verify `SpriteContents.increaseMipLevel` touches no shared static mutable buffers and Sodium's `SpriteContentsMixin` is thread-safe).
- **Shipped mod overlap:** Sodium `TextureAtlasMixin` / `SpriteContentsMixin` tracks animated sprites, does not parallelize `SpriteLoader.stitch`'s mip loop; Iris `mixins.iris.bettermipmaps.json` modifies mipmap math per sprite (check its thread-safety before shipping).
- **Anti-ban:** Startup texture prep only; 100% safe.

### 2.3 Vanilla Terrain Renderer (`LevelRenderer`, `SectionRenderDispatcher`, `SectionOcclusionGraph`, `ViewArea`) `[V]`
- **Exact 26.4 architecture (`[V]`):**
  - `SectionRenderDispatcher`: uses `SectionTaskDynamicQueue` + per-layer `SectionUberBuffers` (`Map<ChunkSectionLayer, SectionUberBuffers>`) with a `ReentrantLock copyLock`.
  - `ViewArea`: backed by `RotatingSectionStorage<RenderSection>` (`repositionCenter` invalidates `SectionOcclusionGraph`).
  - `SectionOcclusionGraph`: maintains `GraphState(GraphStorage, LinkedBlockingQueue<RenderSection>)` with `SectionToNodeMap`, `Octree`, and `Long2ObjectMap<LongList> sectionsWaitingForChunkLoads`.
- **Shipped mod interaction (`[V]`):** Sodium 0.9.4 `LevelRendererMixin:186-196` cancels `invalidateCompiledGeometry` and installs `IgnoringSectionRenderDispatcher` + `IgnoringViewArea`, replaces `prepareChunkRenders` with `SodiumChunkSection`, and `LevelExtractorMixin` cancels `applyFrustum` and overwrites all `set*Dirty` methods.
- **Verdict:** **Do not invest in vanilla terrain-mesher optimizations.** With Sodium 0.9.4 shipped, all four classes are bypassed.

### 2.4 `ChunkHolder`, `ChunkStatusTasks`, `ThreadedLevelLightEngine` `[V]`
- **`ChunkHolder`:** Uses `ShortOpenHashSet[] changedBlocksPerSection` + `BitSet blockChangedLightSectionFilter`/`skyChangedLightSectionFilter`. Compact and clean; no obvious waste.
- **`ChunkStatusTasks`:** Pure `CompletableFuture<ChunkAccess>` pipeline (`generateStructureStarts`, `loadStructureStarts`, etc.). C2ME `c2me-rewrites-chunk-system` (`TheChunkSystem`) already schedules and parallelizes these tasks.
- **`ThreadedLevelLightEngine.java:163-182`:**
  ```java
  int totalSize = Math.min(this.lightTasks.size(), 1000);
  ObjectListIterator iterator = this.lightTasks.iterator();
  ```
  Runs on a single `ConsecutiveExecutor` in batches up to 1,000 tasks (`PRE_UPDATE` pass, `runLightUpdates`, `POST_UPDATE` pass). C2ME ships `c2me-threading-lighting` (`MixinServerLightingProvider`) which already hooks `ThreadedLevelLightEngine`. **Skip** (overlapping C2ME; server-side only).

### 2.5 `SectionPos` & `ChunkPos` Packing Math `[V]`
- **`SectionPos.java:36-44`:** 22-bit X (`<< 42`), 22-bit Z (`<< 20`), 20-bit Y (`<< 0`), masks `0x3FFFFFL` / `0xFFFFFL`.
- **`ChunkPos.java:94-100`:** `getX(long)` = `(int)(pos & 0xFFFFFFFFL)`, `getZ(long)` = `(int)(pos >>> 32 & 0xFFFFFFFFL)`.
- **Verdict:** Already optimal pure shift/mask arithmetic; zero waste.

### 2.6 `SoundManager` & `FontManager` Startup Audit `[V]`
- **`FontManager.java:136-158`:** Already fans out per-font JSON parsing and `safeLoad` provider loading via `CompletableFuture.supplyAsync(..., executor)` and sequences them cleanly. No major serial bottleneck.
- **`SoundManager` / `SoundEngine`:** `SoundManager.prepare` parses `sounds.json` async on `backgroundExecutor`; `apply` reloads `SoundEngine` (OpenAL context init is driver-bound). Low upside compared to `SpriteLoader` and RenderPearl shader caching.

---

## 3. Lads Core (`v26_4` + `common`) Uncovered Modules Audit

### 3.1 `FarBlockEntitiesMixin` + `NativeQualityOfLife` — **High-Impact Per-BE-Per-Frame Hotspot** `[V]`
- **Where:** `v26_4/.../mixin/FarBlockEntitiesMixin.java:14-19` -> `feature/NativeQualityOfLife.java:83-111`.
- **Code:**
  ```java
  @ModifyArg(method = "shouldRender", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/Vec3;closerThan(Lnet/minecraft/core/Position;D)Z"), index = 1)
  private double lads$loadedRenderDistance(double vanilla) {
      return FarBlockDistance.resolve(vanilla, NativeQualityOfLife.number("FarBlockEntities", "Distance", 128),
          NativeQualityOfLife.enabled("FarBlockEntities"));
  }
  ```
- **Waste:** Executed on **every block entity every frame** (chests, signs, hoppers, skulls, beacons). Each call does two `ConcurrentHashMap` lookups (`MODULE_CACHE.get("FarBlockEntities")`), a `SliderOption.getValue()` -> `ServerPolicy.applySlider` -> `ModuleManager.getModule("Server Control")` lookup, AND `Module.isEnabled()` -> `HypixelSafetyManager.isDisallowed` (~25 `equalsIgnoreCase`).
- **Fix:** Fold into the epoch-cached `Module`/`Option` fix (05 Finding #1), or cache `volatile boolean farBeEnabled` + `volatile double farBeDistance` refreshed on option/server change. Anti-ban safe (visual distance).

### 3.2 `FontWidthCache` — **Misses Modern `Component`/`FormattedCharSequence` Paths + Full-Clear Cliff** `[V]`
- **Where:** `common/.../perf/FontWidthCache.java`, `v26_4/.../mixin/FontWidthCacheMixin.java`, `FontMetricsMixin.java`.
- **Waste:**
  1. `FontWidthCacheMixin` **only** hooks `Font.width(Ljava/lang/String;)I`. In MC 26.4, chat, scoreboards, nametags, tooltips, and screens predominantly call `Font.width(FormattedText)` and `Font.width(FormattedCharSequence)` — **all of which completely bypass `FontWidthCache`!**
  2. `FontWidthCache.put()` calls `CACHE.size() >= 4096` (`ConcurrentHashMap.size()` sums counter cells) and performs an abrupt `CACHE.clear()` wiping all hot HUD/scoreboard entries at once.
- **Fix:** (a) Add bounded caching for plain/styled `FormattedText` (or `Component` when single-style/cached) if profiling shows width hotspots; (b) replace `ConcurrentHashMap` + full-clear cliff with a fixed-size open-addressed / 2-way associative ring or `Object2IntOpenHashMap` on the render thread (or thread-local cache) with O(1) slot eviction. Anti-ban safe (visual layout).

### 3.3 `GuiHudCapMixin` -> `HudCapture` -> `HudTexture` — **Already Has GPU Framebuffer Cache!** `[V]`
- **Where:** `v26_4/.../mixin/GuiHudCapMixin.java`, `feature/HudCapture.java`, `feature/HudTexture.java`.
- **Finding:** Completely refutes Round 1 `05` Finding #6. `HudTexture.java` (1.9.12 perf round 2) already renders the capped HUD into a `TextureTarget("Lads HUD", w, h, RGBA8_UNORM, D32_FLOAT)` via a dedicated `GuiRenderer` and blits it every frame as a single premultiplied `BlitRenderState`. Elements whose blend mode reads the destination (crosshair inversion, vignette, nausea) are kept in `LIVE` and drawn directly.
- **Remaining minor waste:** `HudCapture.extractDeferred()` still replays `DEFERRED` lambdas (`subtitles`, Fabric `addLast` layer: Jade, Item Physics, Flashback) through the main `GuiRenderState` every frame (could optionally bake non-live deferred elements too, though low risk/reward). Clean and well-engineered overall.

### 3.4 Embedded `ImmediatelyFast` (1.18.0+26.4) vs Sodium 0.9.4 — **Complete Mixin Cross-Check** `[V]`
Contrary to Round 1 `05` Finding #8, ImmediatelyFast 1.18.0+26.4 is the modern RenderPearl/GuiRenderState edition. **Zero active mixins overlap with Sodium 0.9.4:**

| IF Mixin Package (in `theladscore.embedded.immediatelyfast.mixins.json`) | Default | Runtime Gate | Sodium 0.9.4 Overlap? | Verdict |
|---|---|---|---|---|
| `avoid_redundant_framebuffer_switching` (`GlCommandEncoder`, `GlSurface`) | `true` | Disabled on Intel UHD/Xe OpenGL (`ImmediatelyFast.java:86`) | **None** (Sodium doesn't hook `GlCommandEncoder._glBindFramebuffer`) | **KEEP** (real GL state-change win) |
| `batch_animated_item_updates` (`GuiRenderer`) | `true` | Always on | **None** (Sodium doesn't touch `GuiRenderer`/`GuiItemAtlas`) | **KEEP** (real GUI item atlas win) |
| `enhanced_batching` (`RenderTypeFeatureRenderer$Group` + `compat.iris.*`) | `true` | Iris compat only applied if Iris loaded (`Plugin:105`) | **None** (Sodium doesn't touch `RenderTypeFeatureRenderer`) | **KEEP** (entity/BE batching win) |
| `fast_gui_layer_lookup` (`GuiRenderState`, `GuiRenderState$Node`) | `true` | Always on | **None** (Sodium doesn't touch `GuiRenderState`) | **KEEP** (fast GUI overlap/layer check) |
| `fast_text_lookup` (`TextFeatureRenderer$GlyphRenderer`) | `true` | Always on | **None** (Sodium hooks `BakedGlyphMixin`, not `TextFeatureRenderer`) | **KEEP** (3D/world text batching win) |
| `font_atlas_resizing` (`FontTexture`) | `true` | Always on (1024 px) | **None** (Sodium doesn't touch `FontTexture`) | **KEEP** (fewer font atlas textures/binds) |
| `map_atlas_generation` (`MapRenderer`, `MapTextureManager*`, `GuiGraphicsExtractor`) | `true` | Always on (2048 px) | **None** (Sodium doesn't touch `MapTextureManager`) | **KEEP** (big win for map walls!) |
| `skip_text_translucency_sorting` (`RenderTypes`) | `true` | Always on | **None** (Sodium doesn't touch `RenderTypes` text sorting) | **KEEP** (avoids useless text quad sorting) |
| `resource_pack_conflict_handling` (`Minecraft`) | `true` (`disable=false`) | Always on | **None** | **KEEP** (safety) |
| `fix_slow_buffer_upload_on_apple_gpu` (`GlCommandEncoder`) | `true` | **Gated in `onRenderSystemInit:85` to `isApple && OpenGL && !DSA/buffer_storage`** | **None** | **TINY CLEANUP**: skip mixin on Windows/Linux in `ImmediatelyFastMixinPlugin` (saves 1 transform) |
| `sign_text_buffering` (`AbstractSignRenderer`, `SignText`) | **`false`** | Off by default + force-disabled with Iris (`earlyInit:57-62`) | N/A (not applied) | **INERT** (already skipped by plugin) |
| `print_additional_error_information` (`GlDebug`) | **`false`** | Off by default | N/A (not applied) | **INERT** (already skipped by plugin) |

### 3.5 `FlushBatching` (`ConnectionActivityMixin.java:44-52`) `[V]`
- **Exact code:**
  ```java
  @Inject(method = "channelActive", at = @At("HEAD"))
  private void lads$flushBatching(ChannelHandlerContext context, CallbackInfo callback) {
      io.netty.channel.Channel channel = context.channel();
      if (receiving != PacketFlow.CLIENTBOUND || channel instanceof io.netty.channel.local.LocalChannel) return;
      if (!FlushBatching.shouldInstall(FabricLoader.getInstance().isModLoaded("krypton"))) return;
      if (channel.pipeline().get("lads_flush_batch") != null) return;
      channel.pipeline().addFirst("lads_flush_batch",
          new io.netty.handler.flush.FlushConsolidationHandler(FlushBatching.EXPLICIT_FLUSH_AFTER, true));
  }
  ```
- **Mechanism:** Identical to Krypton — uses Netty's built-in `FlushConsolidationHandler(256, consolidateWhenNoReadInProgress = true)`. Consolidates multiple writes issued during one event-loop pass (or back-to-back off-thread main-thread writes scheduled onto the event loop) into a single `socket.flush()` syscall. Packet order, framing, and payload are byte-identical; no timer or cross-tick batching.
- **Anti-ban evaluation:** See Anti-Ban Flags below.

### 3.6 Other Uncovered Lads Core Modules `[V]`
- **`feature/dynamicfps`:** Derived from Dynamic FPS 3.11.9 (12 mixins + `WindowObserver` + `IdleHandler` + `SmoothVolumeHandler`). **Note on `BatteryTracker.java`:** uses `oshi.ffm.SystemInfo` on a dedicated `ScheduledExecutorService` background thread (desktops with no battery fail/return empty and stay quiet). No per-frame allocation issue when focused; negligible CPU cost.
- **`feature/mapframes` (`MapFrameCache26`, `MapFrameRendererMixin26`):** Caches "is this map frame's backing model occluded by a solid block behind + 4 neighboring map frames" on each `ItemFrame` for 20 ticks (`lads$mapStamp`/`lads$mapHidden`), skipping `BlockModelRenderState.submitWithZOffset`. **Minor waste (`MapFrameCache26.java:32-48`):** every 20 ticks per map frame in a map wall, `opaque()` scans all 16,384 bytes of `data.colors` AND runs 4 `level.getEntitiesOfClass(ItemFrame.class, new AABB(...))` spatial queries. In a 500-frame map wall, that's 8M byte reads + 2,000 entity AABB queries per second! **Fix:** cache opacity per `MapId` (invalidated on `MapFramePacketMixin26` map-data packet!) and increase re-check interval or stagger by `frame.getId() % 20`.
- **`DisplayEntityCullingMixin` + `DisplayEntityBoundingBoxCalculator`:** Only runs when `display.getWidth() == 0 && display.getHeight() == 0` inside `Display.updateCulling()` (not every frame — only when synced data updates). Allocates 3 `Vector3f` + `Transformation`/`Matrix4f` per call. Worth optimizing only on servers with thousands of animated 0x0 text/block displays (e.g. Holograms/Cosmetics): reuse scratch `Vector3f`s on thread-local or stack locals.
- **`Smooth*` mixins:**
  - `SmoothMovementMixin` -> `SmoothMovementHandler`: client-only `LivingEntity.createInterpolationHandler` override fixing MC-311974 stepped interpolation stutter. Purely visual, zero server/packet effect.
  - `SmoothClientMixin26` / `SmoothServerMixin26` / `SmoothEntityMixin26` (`SmoothSingleplayer`): strictly gated to `server != null && !server.isPublished()` (private singleplayer integrated server only). Anti-ban safe.
  - `SmoothScrollMixin` / `SelectionListSmoothScrollMixin`: GUI scroll interpolation only.
- **`embedded/cushions`:** Optimized Cushions 1.0.0. Client bakes static cushions into chunk meshes (`SodiumChunkMeshMixin` hooks Sodium's `FabricLevelRenderHooks.runChunkMeshAppenders`; `LevelExtractorMixin` already fixed in 1.9.12 from `@WrapOperation` to `@ModifyExpressionValue` saving 11.7% static-scene allocs). **Small cleanup:** `RenderSectionMixin` and `SectionCompilerMixin` apply even when Sodium is loaded (dead targets under Sodium); gate them on `!sodium` in `CushionsMixinPlugin`.
- **`particlecore`:** `ParticleCoreMixinPlugin` cleanly skips all 6 mixins if external `particle_core` is loaded. `SingleQuadParticleMixin` reuses a static `Quaternionf LADS_ROTATION` (saves 1 alloc/particle/frame). `QuadParticleRenderStateMixin` already defers to Sodium (`NativeParticleCore.deferVertices()`), though the `@Inject(HEAD)` still runs two boolean checks per particle quad when Sodium is present — skipping `QuadParticleRenderStateMixin` in `ParticleCoreMixinPlugin` when Sodium is loaded eliminates that per-particle hook altogether.
- **`DynamicLights` (`common/client/DynamicLights.java`, `NativeDynamicLights.java`, `DynamicLightsBlockMixin`, `DynamicLightsEntityMixin`):** Well-engineered lock-free `volatile Lit` immutable snapshot with section bitmask hash + precomputed squared-distance table (zero alloc on `at()`). **Two minor wastes:** (a) `NativeDynamicLights.tick():141` calls `level.getEntities((Entity)null, mc.player.getBoundingBox().inflate(64), e -> true)` allocating a `List<Entity>` every tick (20 Hz); (b) `DynamicLightsBlockMixin` hooks `LightCoordsUtil.getLightCoords` on every meshed block (cheap `sources.length == 0` early-out when idle, acceptable when active).
- **`ModuleManager` tick dispatch & event bus:** Verified `ModuleManager.java` is **strictly a config/registry `LinkedHashMap<String, Module>`** with **no tick loop and no custom event bus**. Ticks are dispatched via 5 direct static calls in `ClientTickMixin` + Fabric `ClientTickEvents.END_CLIENT_TICK`. Zero hidden bus/reflection overhead.

---

## 4. JDK 25 AOT / Compact Object Headers / CDS & OSHI 26.4 Verification

### 4.1 JDK 25 AOT Cache (JEP 483 / 514 / 515) vs Fabric `KnotClassLoader` `[V]`
- **JEP 483 (JDK 24)**, **JEP 514** (`-XX:AOTCacheOutput=...` one-step training), and **JEP 515** (AOT method profiling for faster JIT warmup) all build on HotSpot CDS.
- **Hard limitation `[V]`:** AOT caches only archive classes loaded by the built-in boot/platform/application class loaders. Classes loaded via custom class loaders (**unregistered classes**, which includes all Minecraft + mod classes loaded through Fabric's `KnotClassLoader` after Mixin transformation) are **not** stored or profiled in the AOT cache. This matches prior measurement (`02-game-launch.md`: only -3.7 s from JDK/loader classes alone, beaten by Boost warm cache, and incompatible/hanging with the Boost javaagent). **Verdict: do not ship AOT cache for Fabric.**

### 4.2 Compact Object Headers (JEP 519) + Default CDS (`-Xshare`) `[V]`
- **Verified live on local Adoptium JDK 25.0.4.101** (`java -XX:+UseCompactObjectHeaders -Xlog:cds -version`):
  ```text
  [0.017s][info][cds] trying to map C:\Program Files\Eclipse Adoptium\jdk-25.0.4.101-hotspot\bin\server\classes_coh.jsa
  [0.036s][info][cds] Opened shared archive file ...\bin\server\classes_coh.jsa.
  [0.036s][info][cds] The shared archive file was created with UseCompressedOops = 1, UseCompressedClassPointers = 1, UseCompactObjectHeaders = 1
  [0.057s][info][cds] Heap data mapped at 0x00000007ffc00000, size = 1113880 bytes
  [0.057s][info][cds] use_full_module_graph = true; java.base = 0x000000003e5770f8
  ```
- **Verdict:** Adoptium JDK 25 ships `classes_coh.jsa` pre-built for JEP 519, and HotSpot automatically selects and maps it with `-XX:+UseCompactObjectHeaders` (including the 1.11 MB archived heap + full module graph). No extra `-Xshare` flag is needed.

### 4.3 OSHI Version & Event-Log Flag in MC 26.4 `[V]`
- **Version in MC 26.4 (`mojang_minecraft_info.json`):** `com.github.oshi:oshi-common:7.7.2` + `com.github.oshi:oshi-core-ffm:7.7.2` (migrated from JNA 6.x to JDK FFM 7.7.2!).
- **Call chain verified end-to-end in bytecode `[V]`:**
  1. `CrashReport.java:254`: `new CrashReport("Don't panic!", new Throwable()).getFriendlyReport(ReportType.CRASH)` -> `new SystemReport()`.
  2. `SystemReport.java:90,127`: `this.putSoftware(SystemInfoFactory.create())` -> `systemInfo.getOperatingSystem()`.
  3. `WindowsOperatingSystemFFM.java:98`: `private static final long BOOTTIME = Advapi32UtilFFM.querySystemBootTime();`.
  4. `Advapi32UtilFFM.java:251-319`: `querySystemBootTime()` opens `OpenEventLogW` and reads 64 KB chunks backwards (`ReadEventLogW` with `EVENTLOG_BACKWARDS_READ | EVENTLOG_SEQUENTIAL_READ`) across the entire Windows System Event Log unless `querySystemLog()` returns `null`.
  5. `Advapi32UtilFFM.java:307-309`:
     ```java
     String systemLog = GlobalConfig.get("oshi.os.windows.eventlog", "System");
     if (systemLog.isEmpty()) { return null; }
     ```
  6. `GlobalConfig.java:89-94` copies all `System.getProperties()` starting with `"oshi."` into `CONFIG`, and `Advapi32FFM.OpenEventLog(arena, null)` returns `Optional.empty()` via `ExceptionUtil.getOrDefault`, falling back immediately to `Kernel32UtilFFM.querySystemUptime()`.
- **Verdict:** `-Doshi.os.windows.eventlog=` **100% applies to MC 26.4 (OSHI 7.7.2 FFM)** and is an immediate, zero-risk ~1.9-4.3 s Windows launch win!

---

## 5. Ranked Top-10 Table (Net-New / Re-Ranked Opportunities from Cross-Check)

| # | Opportunity | Area | Status vs R1 | Est. Gain `[G]` | Risk | Anti-Ban |
|---|---|---|---|---|---|---|
| 1 | Add `-Doshi.os.windows.eventlog=` to 26.4 Windows JVM args | Launch (`LaunchService`) | **Upgraded to `[V]`** (OSHI 7.7.2 FFM confirmed) | **1.9-4.3 s** cold/warm launch | Very Low | Safe |
| 2 | Epoch-cache `Module.isEnabled()` + Option getters (fixes HUD **AND** `FarBlockEntitiesMixin` per-BE hotspot) | Runtime CPU (`common` + `v26_4`) | **Upgraded** (new per-BE caller found) | **0.1-0.5 ms/frame** (HUD + chest/sign rooms) | Low-Med | Safe (exact epoch invalidation) |
| 3 | RenderPearl **SPIR-V (`GlslCompiler`) + persistent Vulkan `VkPipelineCache`** disk cache (plus optional `GlPipelineRecompiler` GLSL cache) | Launch & Reload (`RenderPearl`) | **Net-new architecture `[V]`** (Iris VK cache is in-memory only) | **0.5-2.0 s** warm launch | Low-Med | Safe (visual/startup) |
| 4 | Parallelize `SpriteLoader.stitch` `increaseMipLevel` loop | Launch & Pack Reload (Vanilla 26.4) | **Net-new `[V]`** | **0.2-0.8 s** launch + pack reload | Low | Safe |
| 5 | `ClientLevel.pollLightUpdates` time-budgeted drain (C1) | Multiplayer Chunk Load (Vanilla 26.4) | **Confirmed gap** (0 mod overlap) | Faster fully-lit join/TP, fewer re-meshes | Low-Med | Safe (internal) |
| 6 | `ClientPacketListener.readSectionList` eliminate 2 KB light array `.clone()` (C5) | Multiplayer Chunk Load (Vanilla 26.4) | **Confirmed gap** (0 mod overlap) | ~50 KB less GC/chunk at 32+ chunks/s | Med | Safe (internal) |
| 7 | Per-jar / seeded Boost cache | Launch (`TheLadsBoost`) | **Confirmed** | **~8 s** saved on first launch after every update | Med | Safe |
| 8 | Gate dead/redundant 26.4 mixins in mixin plugins (Rentities, ChunkPriority26, AsyncTicking, Cushions `RenderSection`/`SectionCompiler` w/ Sodium, ParticleCore `QuadParticleRenderStateMixin` w/ Sodium, IF Apple-GPU on Win/Linux) | Startup + Micro-CPU (`v26_4`) | **Expanded `[V]`** | Small CPU + fewer startup transforms | Low | Safe |
| 9 | `FontWidthCache`: cover `FormattedText`/`FormattedCharSequence` + replace `CHM.clear()` cliff | Runtime CPU (`v26_4` + `common`) | **Net-new `[V]`** | Lower text layout CPU on HUD/chat/scoreboard | Low | Safe (visual) |
| 10 | `MapFrameCache26`: cache `opaque()` by `MapId` (invalidated on map packet) + stagger neighbor check | Runtime CPU (`v26_4`) | **Net-new `[V]`** | Cuts 8M byte scans + 2k AABB queries/s in 500-frame map walls | Low | Safe (visual) |

*(Dropped from R1 Top lists due to shipped-mod coverage or safety: **C2, C3** = already done by Sodium 0.9.4; **S3** = already done by C2ME 0.4.2; **05 #6 HUD framebuffer** = already done by our own `HudTexture.java`; **05 #8 IF pruning** = no Sodium overlap; **02 #4 parallel `initCache`** = unsafe `VoxelShape.faces` race as proposed.)*

---

## 6. Anti-Ban Flags

1. **`FlushBatching` (`ConnectionActivityMixin.java:44-52`) — Review Gating:** Installs Netty `FlushConsolidationHandler(256, true)` with `consolidateWhenNoReadInProgress = true` on all remote servers (not gated by `HypixelSafetyManager`). Although identical to Krypton (sub-millisecond event-loop consolidation, same packet bytes & order, no tick delay), `consolidateWhenNoReadInProgress = true` defers off-thread main-thread writes by one event-loop pass, which can coalesce multiple client->server packets into one TCP write/burst. Under the strict Anti-Ban Rule, verify whether this should remain always-on (Krypton parity, already has `-Dlads.flushBatch=false` + toggle) or be reviewed for strict anticheat servers (Grim/Polar/Watchdog packet-burst timing checks).
2. **`Module.isEnabled()` Epoch Cache (05 #1):** Must bump epoch on **every** input `HypixelSafetyManager` and `ServerPolicy` consult (server address/join/disconnect, policy packet receipt, bypass toggle, module/option write) with a unit test verifying immediate blocking on server switch.
3. **Parallel `Blocks.<clinit>` `initCache` (02 #4 — DO NOT SHIP AS PROPOSED):** Unsafe publication on `VoxelShape.faces` could yield corrupt/missing face shapes, causing client/server collision desync (direct movement-anticheat ban risk). Must stay off unless `VoxelShape.faces` is made thread-safe and verified bit-for-bit identical.
4. **All other Top-10 items** (OSHI flag, RenderPearl shader cache, SpriteLoader mipmaps, C1 light queue pacing, C5 light clone drop, Boost per-jar cache, mixin plugin gating, FontWidthCache, MapFrameCache26) are purely client-internal CPU/startup/visual optimizations with zero packet or server-visible effect.

---

## 7. Not Read / Unverified

- **Runtime measurements:** None taken on this PC (hosts live servers). All estimated gains marked `[G]` require Legion/Cyrax 26.4 A/B harness runs (JFR + launch timing).
- **Mod internals not fully decompiled:** `Sodium Extra 0.9.9`, `FramePacer 1.2.1`, `Better Render Distance 1.2.3`, `C2ME` `c2me-threading-lighting` body (`MixinServerLightingProvider`), `Iris` `mixins.iris.bettermipmaps` thread-safety for `SpriteLoader` parallel mipmaps, and `C5` packet `byte[]` aliasing proof inside `ClientboundLightUpdatePacketData`.
- **Vanilla 26.4:** `SoundEngine` OpenAL init internals; `LWJGL Library.loadSystem` static thread-safety for `02` #3; `C2ME` `TheChunkSystem` internal thread-pool sizing beyond config defaults.
- **Lads Core:** `MapFramePacketMixin26` exact invalidation hook; `NativeDynamicLights` `getEntities` allocation impact in profiler; `HudManager` per-build lookup cost when `HudTexture` is active.
