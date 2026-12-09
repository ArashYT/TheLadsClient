# 03 - Resource Pack Loading & Reload Pipeline, MC 26.4

Scope: research only, no code changed, no Gradle builds. Target: `TheLadsCore/v26_4` (Java package `com.thelads.core.v26_2`) + `TheLadsCore/common`.
Method: decompiled only the needed MC 26.4 classes from `minecraft-merged.jar` with CFR 0.0.9 into `%TEMP%\lads-research-packs\src`, inspected shipped 26.4 mod jars (`sodium`, `iris`, `badoptimizations`, `resourcify`) into `%TEMP%\lads-research-packs\mods`, read our `v26_4`/`common` pack code and memory notes, and ran web research for ecosystem mods.
Legend: `[V]` = verified from decompiled code, repo source, shipped mod jars, or memory notes; `[G]` = guess / estimate needing measurement.

---

## 0. Vanilla MC 26.4 Resource Pack & Reload Pipeline `[V]`

### Pack discovery, open & layering
- **`PackRepository.reload()`** -> iterates `RepositorySource`s. `FolderRepositorySource.loadPacks()` calls `Pack.readMetaAndCreate(...)` for **every** `.zip` and folder in `resourcepacks/`, opening a fresh `FilePackResources.SharedZipFileAccess` (`new ZipFile(file)`), parsing `pack.mcmeta` (`AbstractPackMetadataResources.getMetadataSection`), and closing it — synchronously on the main thread, even for unselected packs.
- **`PackRepository.openAllSelected()`** -> `FilePackResources.FileResourcesSupplier.openResources(...)` creates a new `SharedZipFileAccess` per reload (`new ZipFile(this.file)`). Note: in 26.4, `AbstractPackResources` was split into `AbstractPackMetadataResources` + `PackResources` (`FilePackResources`, `PathPackResources`, `OverlayedPackResources`, `VanillaPackResources`).
- **`MultiPackResourceManager.<init>`**: calls `pack.getNamespaces(type)` **twice** per pack (lines 48 & 51) and reads `ResourceFilterSection` (`pack.mcmeta`) per pack, pushing packs into per-namespace `FallbackResourceManager`s.
- **`FallbackResourceManager`**: `getResource` walks `fallbacks` top-down calling `fallback.getResource(type, location)`. `listResources` / `listResourceStacks` walk all packs bottom-up calling `packResources.listResources(...)` and collect into a `TreeMap`.
- **`PathPackResources`**: `listResources` runs `Files.find(targetPath, Integer.MAX_VALUE, ...)` on every call (heavy on Windows NTFS); `getNamespaces` opens a fresh `Files.newDirectoryStream`. No caching.
- **`ReloadableResourceManager.createReload`**: immediately calls `this.resources.close()` (closing old `ZipFile` handles), constructs `new MultiPackResourceManager`, and creates `SimpleReloadInstance`.

### Reload scheduling (`SimpleReloadInstance` & `Minecraft`)
- **`Minecraft.reloadResourcePacks(boolean, GameLoadCookie)`** runs **synchronously on the main thread**: `resourcePackRepository.reload()`, `resourcePackRepository.openAllSelected()`, `resourceManager.createReload(Util.backgroundExecutor().forName("resourceLoad"), this, RESOURCE_RELOAD_INITIAL_TASK, packs)`, and sets `LoadingOverlay`. On finish: `this.levelExtractor.allChanged()`, `downloadedPackSource.onReloadSuccess()`, `onResourceLoadFinished(loadCookie)`.
- **`SimpleReloadInstance.prepareTasks`**: runs `prepareSharedState(sharedState)` on all listeners (main thread), then starts every listener's `reload(...)` chained by a sequential `PreparationBarrier`: all `prepare` work runs concurrently on `taskExecutor` until every listener reaches `barrier.wait(...)` (`allPreparations`), then `apply` runs **serially on `mainThreadExecutor` (render thread)** in registration order:
  `LanguageManager` -> `TextureManager` -> `ShaderManager` -> `SoundManager` -> `AtlasManager` -> `FontManager` -> `Grass/Foliage/DryFoliageColorReloadListener` -> `ModelManager` -> `EquipmentAssetManager` -> `PalettedTextureManager` -> `EntityRenderDispatcher` -> `BlockEntityRenderDispatcher` -> `ParticleResources` -> `GameRenderer` -> `LevelExtractor` -> `CloudRenderer` -> `GpuWarnlistManager` -> `RegionalCompliancies` -> `Gui` listeners.

### Heavy listeners verified in 26.4
- **`AtlasManager` (replaces `AtlasSet`)**: owns **12 atlases** (`BANNER_PATTERNS`, `BLOCKS` [mipmapped], `ITEMS` [separate atlas in 26.4], `CHESTS`, `DECORATED_POT`, `GUI`, `MAP_DECORATIONS`, `PAINTINGS`, `PARTICLES`, `SHIELD_PATTERNS`, `SHULKER_BOXES`, `CELESTIALS`). All 12 run `SpriteLoader.loadAndStitch` and `TextureAtlas.upload` on every reload.
- **`SpriteLoader` + `NativeImage` + `MipmapGenerator` + `TextureAtlas`**:
  - PNG decode (`SpriteLoader.runSpriteSuppliers` -> `SpriteResourceLoader` -> `NativeImage.read` -> `STBImage.stbi_load_from_memory`) **is parallel** on `taskExecutor`.
  - `Stitcher.stitch()` is serial per atlas (sorts holders, packs rectangles).
  - **Mipmap generation is 100% SERIAL per atlas**: `SpriteLoader.stitch` line 122 runs `CompletableFuture.runAsync(() -> result.values().forEach(s -> s.contents().increaseMipLevel(mipLevel)), executor)`. In 26.4, `MipmapGenerator.generateMipLevels` adds `TextureUtil.solidify` (full pixel BFS) + cutout alpha-coverage preservation (`alphaTestCoverage` 4×4=16 subsamples/pixel × up to 5 binary-search iterations per mip level), AND loops column-major (`for (x) for (y)`).
  - **`TextureAtlas.uploadInitialContents()` (renderpearl)**: on the render thread, allocates a **separate `GpuTexture`** + `mipLevelCount` redundant `GpuTextureView`s per static sprite, uploads every sprite×mip via `writeToGpuTexture`, runs `staticSprites.size() * mipLevelCount` separate `ANIMATE_SPRITE_BLIT` draw calls, then destroys all scratch textures.
- **`ModelManager` / `ModelBakery` / `BlockStateModelLoader` / `ModelDiscovery` / `ClientItemInfoLoader`**:
  - `loadBlockModels`, `BlockStateModelLoader.loadBlockStates`, `ClientItemInfoLoader.scheduleLoad` run in parallel on `taskExecutor`, spawning one `CompletableFuture` per JSON file (~4,000–5,000+ futures).
  - `ModelDiscovery` resolves parent chains serially (`ArrayDeque`), then `ModelBakery.bakeModels` bakes blockstate and item models in parallel via `ParallelMapTransform.schedule`.
- **`FontManager`**: `prepare` parses all `font/*.json`, loads `BitmapProvider` PNGs and `UnihexProvider` (decompresses `.hex` inside unifont `.zip`, allocates `CodepointMap`), and `finalizeProviderLoading` iterates every supported codepoint calling `getGlyph`. `apply` tears down all `FontSet`s/`GlyphProvider`s and rebuilds `AtlasGlyphProvider`s on the render thread.
- **`SoundManager` / `SoundEngine`**: `prepare` lists all `.ogg` files and parses `sounds.json`; `apply` calls `soundEngine.reload()` -> `destroy()` (stops channels, clears buffers, shuts down OpenAL `Library.cleanup()`) + `loadLibrary()` (re-opens OpenAL device).
- **`LanguageManager` / `ClientLanguage`**: implements `ResourceManagerReloadListener` — runs **100% on the render thread**, reading `LanguageMetadataSection` from all packs and parsing `lang/en_us.json` + selected lang JSON synchronously.
- **`ShaderManager`**: lists `shaders/` AND `post_effect/*.json`, compiles all static+dynamic render pipelines async via `PipelineBuilder.compilePipeline` (shaderc/spvc) and finishes each via `CompiledRenderPipeline.Pending::finishCompile` on the render thread.
- **`DownloadedPackSource` / `ServerPackManager` / `DownloadQueue` / `ClientCommonPacketListenerImpl`**:
  - `ClientCommonPacketListenerImpl.handleResourcePackPush` / `handleResourcePackPop` forward to `DownloadedPackSource`.
  - `DownloadQueue` caches packs at `downloads/<uuid>/<sha1>` (`MAX_KEPT_PACKS = 20`); `HttpUtil.downloadFile` re-hashes the full file via SHA-1 on every cache hit.
  - `ServerPackManager` tracks `ServerPackData` and emits `ServerboundResourcePackPacket` (`ACCEPTED`, `DOWNLOADED`, `SUCCESSFULLY_LOADED`, `DECLINED`, `FAILED_DOWNLOAD`, `FAILED_RELOAD`, `DISCARDED`). `pushNewPack` marks any existing active pack with the same UUID as `SERVER_REPLACED` and forces a reload. `tick()` runs on the next main-thread drain and immediately triggers `minecraft.reloadResourcePacks()` whenever no downloads are pending.

---

## 1. What Lads Client & Shipped Mods Already Do (Do Not Re-Propose) `[V]`

### Already shipped in `TheLadsCore/v26_4` & `common`
| Feature | Implementation | Notes / Gaps left on the table |
|---|---|---|
| **QuickPack zip indexing** | `embedded/quickpack/QuickPack.java`, `FilePackResourcesMixin`, `FileResourcesSupplierMixin` | Indexes `FilePackResources` entries into `TreeSet<String>` + namespaces map for `listResources`/`getNamespaces`. **Gaps**: rebuilds from scratch on main thread every reload using regex `path.split("/")`; ignores `PathPackResources`; doesn't short-circuit negative `FilePackResources.getResource`. (`common/perf/ZipPackIndex.java` is unused in `v26_4`.) |
| **Remove LoadingOverlay fade** | `embedded/quickpack/mixin/LoadingOverlayMixin`, `GuiMixin` (`removeLoadingOverlayFadeOut = true`) | Removes the 1.0 s fade-in minimum hold and 2.0 s fade-out after `reload.isDone()`. Still blocks screen during `prepare`. |
| **Partial reload via `PackAssetMask`** | `common/.../PackAssetMask.java`, `MinecraftReloadMixin26`, `PackSelectionModelMixin26`, `ShaderManagerReloadMixin26`, `SoundManagerReloadMixin26` | Skips `ShaderManager` & `SoundManager` on manual pack-screen switches when unchanged. **Gaps**: NEVER runs on server pack reloads (`DownloadedPackSource`); `shouldSkipLang/Fonts/ModelsBlockstates/CemRandomEntities` exist in `PackAssetMask` but have **zero callers** in `v26_4`; misses `post_effect/` and `items/` paths; no per-atlas mask. |
| **Async pack.png icons** | `feature/packs/PackIcons26`, `PackSelectionScreenIconMixin` (`-Dlads.fastpackscreen=false`) | Decodes `pack.png` off-thread when opening pack screen. Does NOT cache `FolderRepositorySource` `pack.mcmeta` scans. |
| **Parallel server pack downloads** | `feature/packs/ParallelPacks26`, `DownloadQueueParallelMixin`, `JsonEventLogLockMixin` (`-Dlads.parallelpacks=false`) | Downloads up to 4 server packs in one batch concurrently and deduplicates identical `url\|hash` within that single batch. **Gaps**: no cross-UUID / cross-batch SHA-1 cache lookup, still re-hashes cached zips, still reloads twice on pop+push. |
| **Failed-transfer pack cleanup** | `VanillaGameBridge26.clearServerResourcePacks()` (fix 1.13.31; `server-pack-transfer-qa.md`) | Unloads stale `server/` packs when returning to Disconnected/Title/Multiplayer with `level == null && connection == null`. |
| **Embedded EMF / ETF / EBE reload hooks** | `emf/.../MixinResourceReloadStart` & `End`, `etf/.../MixinResourceReload`, `ebe/EbeModelManagerMixin` | EMF & ETF unconditionally reset their caches on EVERY reload (`Minecraft.reloadResourcePacks` / `onResourceLoadFinished`), ignoring `PackAssetMask.shouldSkipCemRandomEntities()`. |

### Shipped 26.4 mods verified from jars (`client-mods.json`) `[V]`
- **Sodium `0.9.4+mc26.4`**: `sodium-common.mixins.json` only touches animated-sprite visibility tracking (`features.textures.animations.tracking.*`), `SpriteFinderCache` reset on `TextureAtlas.upload`, and `ItemModelGeneratorMixin`. **Zero** overlap with `SpriteLoader`, `MipmapGenerator`, `Stitcher`, `TextureAtlas.uploadInitialContents`, `ModelManager`, or pack I/O.
- **Iris `1.12.3+mc26.4`**: `mixins.iris.bettermipmaps.json` is **empty** (`"client": []`) on 26.4. `texture.pbr.MixinTextureAtlas` hooks `TextureAtlas.upload` (`RETURN` -> `TextureTracker.trackTexture`) and `cycleAnimationFrames`.
- **BadOptimizations `3.0.2-26.1-4`**: **zero** resource pack, reload, atlas, model, font, sound, or shader mixins.
- **Resourcify `1.8.8`**: UI-only pack browser (`PackScreenAccessor`, `ThemeReloadListener`); **zero** reload speedups.
- **Not shipped on 26.4**: ModernFix (official up to 26.1; community fork `ModernFix-mVUS` up to 26.4), Remove Reloading Screen (RRLS — available on Modrinth for 26.4 Fabric), Fastload (discontinued past 1.20.1), Keep The ResourcePack / Don't Reload My Resource Packs.

---

## 2. Optimization Ideas

### R1. Parallelize `SpriteLoader` mipmap generation + row-major `MipmapGenerator` / `TextureUtil.solidify`
- **Target `[V]`**: `net.minecraft.client.renderer.texture.SpriteLoader#stitch`, `MipmapGenerator#generateMipLevels`, `com.mojang.blaze3d.platform.TextureUtil#solidify`
  ```java
  // SpriteLoader.java:122 (decompiled 26.4)
  CompletableFuture<Void> readyForUpload = CompletableFuture.runAsync(
      () -> result.values().forEach(s -> s.contents().increaseMipLevel(mipLevel)), executor);
  ```
  ```java
  // MipmapGenerator.java:121-129 (decompiled 26.4)
  for (int x = 0; x < width; ++x) {
      for (int y = 0; y < height; ++y) {
          int color1 = lastData.getPixel(x * 2 + 0, y * 2 + 0);
          ...
  ```
- **What is wasteful**: The entire `blocks` atlas (~1,000+ sprites) generates mipmaps serially on **one** worker thread. In 26.4, every cutout sprite runs `TextureUtil.solidify` (BFS allocating two `int[w*h]` arrays + `IntArrayFIFOQueue`) and `MipmapGenerator.scaleAlphaToCoverage` (up to 5 binary-search passes × `alphaTestCoverage` 4×4=16 subsamples/pixel per mip level), while both `MipmapGenerator` and `TextureUtil.solidify` traverse pixels column-major (`x` outer, `y` inner) across row-major native memory.
- **Proposed change**:
  1. `@Redirect` / `@WrapOperation` on `SpriteLoader.stitch` line 122 to partition `result.values()` into chunks (or per-sprite tasks weighted by `width * height * frameCount`) submitted in parallel on `executor` via `CompletableFuture.allOf(...)`.
  2. Swap loop order to row-major (`y` outer, `x` inner) in `MipmapGenerator.generateMipLevels` and `TextureUtil.solidify`, and read/write via direct `MemoryUtil.memGetInt` / `memPutInt` over `NativeImage` pixel pointer (eliminating bounds checks per texel).
- **Expected gain `[G]`**: High — 20–45% faster `blocks` atlas prepare on 16x packs (~150–400 ms), **50–75% faster (1–4+ s)** on 64x–512x HD packs; helps startup AND every reload.
- **Measurement (QA PC `arash-legion` / `cyrax-pc`)**: Instrument `SpriteLoader.stitch` `readyForUpload` wall-time in ms across 5 runs (1 discard) on vanilla 16x, a 128x PvP pack, and a 256x pack; dump atlas PNGs via `SharedConstants.DEBUG_DUMP_TEXTURE_ATLAS` and assert byte-identical pixels.
- **Risk**: Very low — sprites are completely independent (`SpriteContents` mutates only its own `byMipLevel`); pixel output is bit-for-bit identical.
- **Shipped mod / Core overlap**: None `[V]` (Sodium 0.9.4 doesn't touch mipmaps; Iris 1.12.3 `bettermipmaps` is empty).
- **Anti-Ban**: Safe (pure client-side CPU work, zero packets).

---

### R2. Extend `PackAssetMask` to server pack reloads + unwired listeners (`Language`, `Font`, `Model`, `EMF`, `ETF`) & fix mask gaps
- **Target `[V]`**: `DownloadedPackSource#startReload`, `LanguageManager#onResourceManagerReload`, `FontManager#reload`, `ModelManager#reload`, `Minecraft#reloadResourcePacks` (`levelExtractor.allChanged()`), `PackAssetMask#classifyEntryPath`, `emf/.../MixinResourceReloadStart`, `etf/.../MixinResourceReload`.
  ```java
  // DownloadedPackSource.java:314-315
  this.packSource = DownloadedPackSource.configureSource(packs);
  this.minecraft.reloadResourcePacks();
  // PackSelectionModelMixin26.java:66-71 (our code)
  private static int resolvePackMask(Path packDir, String id) {
      if (packDir != null && id != null && id.startsWith("file/")) {
          return PackAssetMask.getMask(packDir.resolve(id.substring(5)));
      }
      return PackAssetMask.ALL;
  }
  ```
- **What is wasteful**:
  1. `DownloadedPackSource.startReload` never feeds `PackAssetMask`, so every server pack join/switch forces full `ShaderManager` (shaderc/spvc recompile), `SoundManager` (OpenAL `destroy()` + `loadLibrary()`), `FontManager` (Unihex zip re-parse + 50k+ glyph finalize), `LanguageManager` (main-thread JSON parse), `ModelManager`, and `EMF`/`ETF` reloads — even if the server pack only adds custom item textures or GUI icons!
  2. `PackAssetMask.shouldSkipLang()`, `shouldSkipFonts()`, `shouldSkipModelsBlockstates()`, and `shouldSkipCemRandomEntities()` are already implemented in `common` but **never called** in `v26_4`.
  3. `PackAssetMask.classifyEntryPath` misses `post_effect/` (read by `ShaderManager.POST_CHAIN_ID_CONVERTER`, risk of false skip!) and `items/` (read by `ClientItemInfoLoader` in `ModelManager`).
  4. `Minecraft.reloadResourcePacks` unconditionally calls `this.levelExtractor.allChanged()` even on sound/lang/font/GUI-only reloads.
- **Proposed change**:
  1. Fix `PackAssetMask.classifyEntryPath`: add `post_effect/` to `SHADERS`, `items/` to `MODELS_BLOCKSTATES`, and add texture-atlas bits (see R3).
  2. Inject at `DownloadedPackSource.startReload` (computing diff between previous and new `List<IdAndPath>` via `PackAssetMask.getMask(path)`) to call `PackAssetMask.beginPackSwitchReload(diffMask, newSelectedMask)` before `minecraft.reloadResourcePacks()`.
  3. Wire `LanguageManager` (`@Inject HEAD` on `onResourceManagerReload`, skip if initialized & `shouldSkipLang()`), `FontManager` (if initialized & `shouldSkipFonts()`, skip `prepare` and full font-set rebuild — **CRITICAL `[V]`**: still rebuild `this.atlasProviders` on apply if any atlas reloaded, because `AtlasGlyphProvider` caches `TextureAtlasSprite` instances!), `EMF` (`MixinResourceReloadStart`/`End`), and `ETF` (`MixinResourceReload`) to check `shouldSkipCemRandomEntities()`.
  4. Gate `ModelManager` skip on `shouldSkipModelsBlockstates()` AND `BLOCKS`/`ITEMS` atlases unchanged (R3), and skip `levelExtractor.allChanged()` when block models + `BLOCKS` atlas + colormaps are unchanged.
- **Expected gain `[G]`**: High — cuts 0.8–3.0 s from server-pack joins/switches and manual pack toggles that don't touch shaders/sounds/fonts/lang/CEM.
- **Measurement (QA PC `arash-legion`)**: Use `C:\LadsQA\te3a` Paper server rig with (a) tiny lang-only pack (`qa.zip`), (b) item/GUI-only server pack, and (c) full pack; log per-listener wall time via `ProfiledReloadInstance` (debug log) across 5 joins each.
- **Risk**: Low-medium — main pitfall is stale `AtlasGlyphProvider` refs (handled above) or missing a path prefix in `PackAssetMask` (unit-test every vanilla reload listener's resource prefix; keep F3+T as full reload escape hatch).
- **Shipped mod / Core overlap**: Extends our own `PackAssetMask`; no shipped mod does this `[V]`.
- **Anti-Ban**: Safe (client-side listener optimization; `DownloadedPackSource.onReloadSuccess()` still fires after real reload completion, sending `SUCCESSFULLY_LOADED` identically to vanilla).

---

### R3. Per-atlas dirty skipping in `AtlasManager` (12 independent atlases in MC 26.4)
- **Target `[V]`**: `net.minecraft.client.resources.model.sprite.AtlasManager#reload` & `#updateSpriteMaps`
  ```java
  // AtlasManager.java:57 & 137 (decompiled 26.4)
  private static final List<AtlasConfig> KNOWN_ATLASES = List.of(
      BANNER_PATTERNS, BLOCKS, ITEMS, CHESTS, DECORATED_POT, GUI,
      MAP_DECORATIONS, PAINTINGS, PARTICLES, SHIELD_PATTERNS, SHULKER_BOXES, CELESTIALS);
  pendingStitches.pendingStitches.forEach(pending -> pending.entry.scheduleLoad(...));
  ```
- **What is wasteful**: Changing a single item texture (`textures/item/diamond_sword.png`) or GUI sprite (`textures/gui/`) forces decoding, stitching, mipmapping, and GPU-uploading **all 12 atlases** — including `BLOCKS` (mipmapped), `PAINTINGS`, `GUI`, `PARTICLES`, `CHESTS`, `BANNER_PATTERNS`, etc.
- **Proposed change**:
  - Extend `PackAssetMask` with a 12-bit atlas dirty mask (plus `ATLAS_DEFS` bit for `atlases/*.json`, which marks all 12 dirty). Map `textures/<dir>/` prefixes to their owning atlas (`block/` -> `BLOCKS`, `item/` -> `ITEMS`, `gui/` -> `GUI`, `particle/` -> `PARTICLES`, `painting/` -> `PAINTINGS`, etc.; any unknown `textures/` prefix or mipmap/anisotropy option change conservatively marks all dirty).
  - In `AtlasManager`, retain the previous `SpriteLoader.Preparations` metadata (or a lightweight `RetainedAtlas` holding `regions` + `missing` + `width/height/mipLevel`) per atlas. On a pack-switch/server-pack reload, for each clean atlas: complete `pending.preparations` immediately with a sentinel `Preparations` (`readyForUpload = completedFuture(null)`), and in `PendingStitch.joinAndUpload` skip `atlas.upload(...)` while still copying its existing `texturesByName` into `AtlasManager.spriteLookup`.
- **Expected gain `[G]`**: High — 30–80% faster pack-switch & server-pack reloads when only 1–2 atlases change (especially PvP item/overlay packs and server GUI/custom-item packs).
- **Measurement (QA PC `arash-legion`)**: Time reload with (a) GUI-only pack, (b) item-only PvP pack, (c) full 64x pack; measure `AtlasManager` prepare + apply ms via JFR / `ProfiledReloadInstance`. Verify Iris shaders + PBR + Sodium `SpriteFinderCache` still render cleanly.
- **Risk**: Medium — must invalidate all atlases if `atlases/*.json` changed, mipmap/anisotropy option changed, or Iris PBR `_n`/`_s` textures changed. Unchanged atlases keep their existing `GpuTexture` so Iris `TextureTracker` and Sodium `SpriteFinderCache` stay valid.
- **Shipped mod / Core overlap**: None `[V]` (ecosystem mod *InstantReload* does a similar idea, not shipped).
- **Anti-Ban**: Safe (client-side rendering only).

---

### R4. Replace per-sprite scratch `GpuTexture` + draw-call storm in `TextureAtlas.uploadInitialContents()`
- **Target `[V]`**: `net.minecraft.client.renderer.texture.TextureAtlas#uploadInitialContents`
  ```java
  // TextureAtlas.java:195-218 (decompiled 26.4)
  for (int i = 0; i < staticSprites.size(); ++i) {
      TextureAtlasSprite sprite = staticSprites.get(i);
      sprite.uploadSpriteUbo(buffer, i * uboBlockSize, ...);
      GpuTexture scratchTexture = device.createTexture(..., sprite.contents().width(), sprite.contents().height(), 1, this.mipLevelCount);
      GpuTextureView[] views = new GpuTextureView[this.mipLevelCount];
      for (int level = 0; level <= this.maxMipLevel; ++level) {
          sprite.uploadFirstFrame(scratchTexture, level);
          views[level] = device.createTextureView(scratchTexture); // creates mipLevelCount identical views!
      }
      scratchTextures.add(views);
  }
  // Then for each mip level: RenderPass + staticSprites.size() separate setUniform + draw(6,1,0,0)!
  ```
- **What is wasteful**: On the **render thread**, for every static sprite across all 12 atlases (~3,000+ sprites total; ~1,500 in `blocks` alone), 26.4's renderpearl path allocates a separate `GpuTexture` + `mipLevelCount` redundant `GpuTextureView`s, issues `writeToGpuTexture` per sprite × mip level, runs `staticSprites.size() * mipLevelCount` (~7,500 for `blocks` alone!) individual blit draw calls with per-sprite uniform binds, and destroys every scratch texture (even calling `view.texture().close()` `mipLevelCount` times per sprite!).
- **Proposed change**:
  - During `SpriteLoader.stitch` (`readyForUpload` on background threads), CPU-composite all static sprites (with exact clamp-to-edge padding matching `ANIMATE_SPRITE_BLIT`) into one atlas-sized `NativeImage` per mip level (parallelizable per mip level or per tile row).
  - In `TextureAtlas.uploadInitialContents`, upload each mip level with **1** `NativeImage.writeToGpuTexture(...)` call (`mipLevelCount` uploads total instead of ~1,500 `GpuTexture` allocs + ~7,500 uploads + ~7,500 draw calls!), then call `uploadAnimationFrames()` as usual.
  - Guard/fallback to vanilla path if `Iris` PBR holder is active on that atlas (or apply the same composite to PBR sheets).
- **Expected gain `[G]`**: Medium-high — saves 200–1,000+ ms of main-thread GPU driver stall per reload (and on cold startup), especially on OpenGL/Intel/AMD Windows drivers where thousands of `glGenTextures` + draw calls stall heavily.
- **Measurement (QA PC `arash-legion` / `cyrax-pc`)**: Time `TextureAtlas.uploadInitialContents()` in ms across all 12 atlases with 5 runs each; compare dumped atlas PNGs (`DEBUG_DUMP_TEXTURE_ATLAS`) pixel-for-pixel against vanilla at every mip level (including padding borders with anisotropy enabled!).
- **Risk**: Medium — padding edge math must match `ANIMATE_SPRITE_BLIT` shader exactly (especially with anisotropic filtering padding > 0) and must cooperate with Iris PBR.
- **Shipped mod / Core overlap**: None `[V]` (verified Sodium 0.9.4 and Iris 1.12.3 do not replace `uploadInitialContents`).
- **Anti-Ban**: Safe (GPU upload path only).

---

### R5. Velocity/Proxy server-switch pack deduplication & pop+push coalescing (`ServerPackManager`)
- **Target `[V]`**: `net.minecraft.client.resources.server.ServerPackManager#pushNewPack`, `#tick`, `#triggerReloadIfNeeded`; `DownloadedPackSource#startReload`
  ```java
  // ServerPackManager.java:88-95 & 147-152 (decompiled 26.4)
  private void pushNewPack(UUID id, ServerPackData pack) {
      this.markExistingPacksAsRemoved(id);
      this.packs.add(pack);
      if (this.packPromptStatus == PackPromptStatus.ALLOWED) {
          this.acceptPack(pack);
      }
      this.registerForUpdate();
  }
  public void tick() {
      boolean downloadsPending = this.updateDownloads();
      if (!downloadsPending) { this.triggerReloadIfNeeded(); }
      this.cleanupRemovedPacks();
  }
  ```
- **What is wasteful**:
  1. **Redundant same-pack reload**: If a server or Velocity backend re-pushes a pack whose SHA-1 hash matches an already-`ACTIVE` pack (either same UUID or a rotated UUID with identical SHA-1), `pushNewPack` marks the active pack `SERVER_REPLACED` and triggers a full resource reload.
  2. **Pop+push double reload on proxy switch**: When switching Velocity sub-servers, a `ClientboundResourcePackPopPacket` followed 1–5 ticks later by `ClientboundResourcePackPushPacket` causes `tick()` to immediately fire a full unload reload on tick 1, and then a second full load reload on tick 2–5.
- **Proposed change**:
  1. **Verified same-SHA-1 short-circuit**: Before scheduling a download/reload in `ServerPackManager`, if `pack.hash != null` and an already-`ACTIVE` pack has the exact same verified SHA-1 (and its cached file still exists), keep the active pack loaded in `MultiPackResourceManager`, update its tracked UUID mapping if changed, and emit the truthful vanilla ack sequence (`ACCEPTED` -> `DOWNLOADED` -> `SUCCESSFULLY_LOADED`) without calling `minecraft.reloadResourcePacks()`.
  2. **Short pop coalescing window (150–250 ms)**: When `triggerReloadIfNeeded()` sees *only* `packsToUnload` (no `packsToLoad`) while connected to a server (not disconnecting — `cleanupAfterDisconnect()` flushes immediately!), defer `scheduleReload` by ~200 ms. If a `pushPack` arrives within that window: (a) if identical SHA-1, cancel the unload completely (0 reloads!); (b) if different pack, coalesce pop+push into **1** reload after the new pack downloads instead of 2!
- **Expected gain `[G]`**: High on Velocity/Bungee networks — eliminates 100% of reload time (2–8 s) on identical-pack switches and 50% (1 full reload) on pack-changing switches.
- **Measurement (QA PC `arash-legion`)**: Extend `C:\LadsQA\te3a` Paper/Velocity rig to test: (a) re-push same pack same UUID, (b) pop + push same pack 50 ms apart, (c) pop + push different pack 50 ms apart, (d) disconnect / failed transfer (verify pack still unloads via `clearServerResourcePacks`). Count `"Reloading ResourceManager"` log lines and measure switch time.
- **Risk**: Medium — edge cases around disconnect, transfer failure, and `waitForPackFeedback` (realms/local world). Never coalesce after `cleanupAfterDisconnect()`.
- **Shipped mod / Core overlap**: None `[V]` (ecosystem has *Don't Reload My Resource Packs* / *Keep The ResourcePack*, not shipped; Velocity-side plugins like *PackLayer*/*VCResourcePacks* only help on our own proxy, not external servers).
- **Anti-Ban (CRITICAL)**: Must **NEVER** spoof `SUCCESSFULLY_LOADED` for an unverified or unloaded pack. Only short-circuit when the exact SHA-1-verified pack is genuinely active in the live `ResourceManager`, and always emit `ACCEPTED` -> `DOWNLOADED` -> `SUCCESSFULLY_LOADED` in exact vanilla order. Keep the coalescing delay short (<=250 ms) so servers waiting on a pop/push handshake don't time out; if a server sends a config-phase finish/barrier, flush immediately.

---

### R6. Cache `FolderRepositorySource` pack metadata & skip unselected zip scans on reload
- **Target `[V]`**: `net.minecraft.server.packs.repository.FolderRepositorySource#loadPacks`, `Pack#readMetaAndCreate`, `Minecraft#reloadResourcePacks`
  ```java
  // Minecraft.java:1277 & FolderRepositorySource.java:72-75 (decompiled 26.4)
  this.resourcePackRepository.reload(); // runs on main thread on EVERY reload!
  FolderRepositorySource.discoverPacks(this.folder, this.validator, (content, resources) -> {
      Pack pack = Pack.readMetaAndCreate(locationInfo, resources, this.packType, ...);
  });
  ```
- **What is wasteful**: Every reload (server pack push/pop, manual pack switch, F3+T) synchronously opens **every single `.zip` and directory** in `.minecraft/resourcepacks/` on the main thread, parses its `pack.mcmeta`, and closes it — even if the player has 50–200 unselected PvP packs sitting in the folder and none changed!
- **Proposed change**:
  - In `FolderRepositorySource` (or `Pack.readPackMetadata`), cache `Pack.Metadata` keyed by `(Path, fileSize, lastModifiedTime)` (for directories: `pack.mcmeta` mtime+size). On cache hit, construct `Pack` directly without opening `ZipFile`.
  - Additionally, when a reload is triggered solely by `DownloadedPackSource.startReload`, skip re-enumerating `FolderRepositorySource` completely (only refresh `DownloadedPackSource`'s repository source).
- **Expected gain `[G]`**: Medium — scales linearly with installed pack count: ~100–800 ms saved on the main thread per reload for players with 30–200 packs in `resourcepacks/`.
- **Measurement (QA PC `arash-legion`)**: Populate `resourcepacks/` with 100 real `.zip` packs (only 1 selected) and time `resourcePackRepository.reload()` in ms across 5 server-pack reloads and 5 pack-screen opens.
- **Risk**: Low — `(size, mtime)` matches our `PackAssetMask` and `FileHashCache` invalidation; clear cache on F3+T or `PackSelectionScreen.reload()`.
- **Shipped mod / Core overlap**: None `[V]` (our `PackIcons26` only async-decodes `pack.png`; it does not cache `pack.mcmeta` discovery).
- **Anti-Ban**: Safe (local filesystem cache only).

---

### R7. Persistent zip index + `PathPackResources` directory index + eliminate `MultiPackResourceManager` double scan (QuickPack upgrades)
- **Target `[V]`**: `com.thelads.core.v26_2.embedded.quickpack.QuickPack#initializeFileTrees`, `FilePackResources#getResource`, `PathPackResources#listResources` & `#getNamespaces`, `MultiPackResourceManager#<init>`
  ```java
  // QuickPack.java:47-48 (our embedded code, runs on main thread in openAllSelected!)
  String path = entry.getName();
  String[] parts = path.split("/");
  ...
  treeSetByPrefix.computeIfAbsent(prefix, s -> new TreeSet<>()).add(path);
  // MultiPackResourceManager.java:48 & 51 (decompiled 26.4)
  List namespaces = packs.stream().flatMap(p -> p.getNamespaces(type).stream()).distinct().toList();
  for (PackResources pack : packs) {
      Set<String> providedNamespaces = pack.getNamespaces(type); // called TWICE!
  ```
- **What is wasteful**:
  1. `QuickPack.initializeFileTrees` runs synchronously on the main thread during `openAllSelected()`, rebuilding a `TreeSet<String>` from scratch on every reload and executing regex `path.split("/")` on every zip entry (tens of thousands of allocations on large packs).
  2. `FilePackResources.getResource(String)` still calls `zipFile.getEntry(...)` for misses instead of O(1) checking the already-built in-memory entry set (`common/perf/ZipPackIndex.java` exists in our repo but is unused on `v26_4`).
  3. `PathPackResources` (unzipped folder packs) is untouched by QuickPack: every `listResources` call walks the NTFS directory tree via `Files.find`, and `MultiPackResourceManager` calls `getNamespaces` twice per pack.
- **Proposed change**:
  1. Cache QuickPack's parsed index (sorted `String[]` + `HashSet<String>` for O(1) miss rejection in `FilePackResources.getResource` + namespaces map; parse using `indexOf('/')` instead of regex `split("/")`) in a weak/bounded cache keyed by `(File, size, mtime)`.
  2. Add a single-pass in-memory tree index on `PathPackResources` (built once when opened for a reload, cleared on `close()`, or cached by directory mtime with F3+T bypass).
  3. Cache `pack.getNamespaces(type)` across lines 48 & 51 of `MultiPackResourceManager.<init>`.
- **Expected gain `[G]`**: Medium — 50–300 ms per reload for large zip packs; 200–1,000+ ms on Windows NTFS for unzipped folder packs.
- **Measurement (QA PC `arash-legion`)**: Time `openAllSelected()` + `new MultiPackResourceManager(...)` + total `listResources()` wall time on (a) a 15,000-entry zip pack and (b) the same pack unzipped as a folder, 5 runs each.
- **Risk**: Low — bounded cache + mtime/size key; F3+T bypasses cached indexes so live pack-author edits always show up.
- **Shipped mod / Core overlap**: Extends our embedded `QuickPack`; none in `client-mods.json` `[V]`.
- **Anti-Ban**: Safe (local file indexing only).

---

### R8. Cross-UUID SHA-1 deduplication & mtime-guarded hash cache in `DownloadQueue` / `HttpUtil`
- **Target `[V]`**: `net.minecraft.client.resources.server.DownloadQueue#runDownload` (`MAX_KEPT_PACKS = 20`), `net.minecraft.util.HttpUtil#downloadFile` & `#checkExistingFile`
  ```java
  // DownloadQueue.java:85 & HttpUtil.java:70 (decompiled 26.4)
  Path targetDir = this.cacheDir.resolve(id.toString());
  // HttpUtil.checkExistingFile reads and SHA-1-hashes the ENTIRE file on every cache hit:
  if (HttpUtil.checkExistingFile(targetFile, hashFunction, requestedHash)) { ... }
  ```
- **What is wasteful**:
  1. Cache is partitioned by `UUID` (`downloads/<uuid>/<sha1>`): if two servers or Velocity backends push the same pack SHA-1 under different UUIDs, vanilla misses the cache and re-downloads the entire zip over HTTP. (Our `ParallelPacks26` only deduplicates within a single batch.)
  2. On every cache hit, `HttpUtil.checkExistingFile` streams and SHA-1-hashes the entire cached zip from disk (50–100 MB on heavy custom-asset servers).
  3. `MAX_KEPT_PACKS = 20` evicts cached packs quickly for players hopping across many servers.
- **Proposed change**:
  1. In `DownloadQueueParallelMixin` / `ParallelPacks26`, before calling vanilla `runDownload`, if `request.hash() != null` and `<uuid>/<sha1>` is absent, check an in-memory map of `sha1 -> existing Path` (scanned once on `DownloadQueue` init) and hard-link (`Files.createLink`, fallback copy) to `<uuid>/<sha1>`.
  2. Memoize verified `(Path, size, mtime) -> sha1` in session memory so `HttpUtil.checkExistingFile` skips re-reading 50–100 MB files that haven't changed since last verified in this JVM session.
  3. Optionally raise `DownloadQueue.MAX_KEPT_PACKS` from `20` to `64`.
- **Expected gain `[G]`**: Medium-high on networks with rotating pack UUIDs or large 30–100 MB server packs (eliminates multi-second HTTP re-downloads + 50–300 ms SHA-1 disk read per join).
- **Measurement (QA PC `arash-legion`)**: Serve a 40 MB zip from `t9cbsrv` under two different UUIDs with the same SHA-1; measure HTTP hit count (should be 1, not 2) and `DownloadQueue.runDownload` ms on warm rejoin.
- **Risk**: Low — still verifies SHA-1 on first download and whenever file size/mtime changes; falls back cleanly to vanilla download on any IO error.
- **Shipped mod / Core overlap**: Extends our `ParallelPacks26`; no shipped mod overlaps `[V]`.
- **Anti-Ban**: Safe (identical externally to vanilla's own `HttpUtil` cache hit; never alters request headers or `ServerboundResourcePackPacket` acks).

---

### R9. Persistent LZ4 disk cache for stitched atlases & mipmaps (keyed by pack-stack hash)
- **Target `[V]`**: `net.minecraft.client.renderer.texture.SpriteLoader#loadAndStitch`, `AtlasManager#reload`
  ```java
  // SpriteLoader.java:138 (decompiled 26.4)
  return CompletableFuture.supplyAsync(() -> SpriteSourceList.load(manager, atlasInfoLocation).list(manager), taskExecutor)
      .thenCompose(sprites -> SpriteLoader.runSpriteSuppliers(spriteResourceLoader, sprites, taskExecutor))
      .thenApply(resources -> this.stitch(resources, maxMipmapLevels, taskExecutor));
  ```
- **What is wasteful**: Every cold launch and every switch back to a previously-used pack stack repeats PNG decompression (`STBImage.stbi_load_from_memory` on ~3,000+ PNGs), `TextureUtil.solidify`, `MipmapGenerator`, and `Stitcher.stitch()` from scratch — even though the exact pack stack bytes, mipmap level, and anisotropy setting are unchanged.
- **Proposed change**:
  - Build a content key = SHA-256 of `(MC 26.4, mod versions, ordered selected packs [id + size + mtime or server SHA-1], maxMipmapLevels, anisotropyBit, atlasId)`.
  - Store per-atlas cache blob (LZ4-compressed): atlas dimensions, per-sprite UV/padding/transparency/animation metadata, and pre-composited RGBA8 mip buffers (pairs naturally with R4!). On warm hit, skip PNG decode, `solidify`, mipmapping, and stitching — decompress directly into native buffers and upload.
  - **Do NOT** start with a baked-model disk cache or ModernFix-style lazy/dynamic `ModelBakery` on 26.4: `BlockStateModel`/`ItemModel` graphs embed live `TextureAtlasSprite`, `EntityModelSet`, `RegistrySwapper`, and Sodium/Fabric quad hooks, making serialization brittle and risking first-render stutters. Revisit only if JFR shows `ModelBakery` dominates after R1–R4.
- **Expected gain `[G]`**: High on warm startup & repeated switches between HD packs (1–3+ s saved on 128x–512x packs; smaller ~200–500 ms on vanilla 16x).
- **Measurement (QA PC `arash-legion` / `cyrax-pc`)**: Measure cold vs warm launch and 128x pack-switch `AtlasManager` total time (5 runs each), plus disk cache size cap (e.g. LRU 256 MB).
- **Risk**: High — cache key must include every input affecting sprites (Iris PBR `_n`/`_s`, EBE, dynamic mod sprite sources, graphics filter options) or stale/corrupt textures appear; requires strict version header + fallback.
- **Shipped mod / Core overlap**: None `[V]` (ModernFix not in 26.4 `client-mods.json`).
- **Anti-Ban**: Safe (local rendering asset cache only).

---

### R10. Task-batched JSON model/item loading + optional non-blocking reload overlay (RRLS pattern)
- **Target `[V]`**: `ModelManager#loadBlockModels`, `BlockStateModelLoader#loadBlockStates`, `ClientItemInfoLoader#scheduleLoad`, `Minecraft#reloadResourcePacks`, `ReloadableResourceManager#createReload`
  ```java
  // ClientItemInfoLoader.java:61-69 (decompiled 26.4)
  resources.forEach((resourceId, resource) -> pendingLoads.add(CompletableFuture.supplyAsync(() -> {
      PlaceholderLookupProvider lookup = new PlaceholderLookupProvider(staticRegistries);
      RegistryOps ops = lookup.createSerializationContext(JsonOps.INSTANCE);
      ClientItem parsedInfo = ClientItem.CODEC.parse(ops, StrictJsonParser.parse(reader))...
  }, executor)));
  // ReloadableResourceManager.java:65-67 (decompiled 26.4)
  this.resources.close(); // closes old packs immediately BEFORE prepare finishes!
  this.resources = new MultiPackResourceManager(this.type, resourcePacks);
  ```
- **What is wasteful**:
  1. `ModelManager.loadBlockModels`, `BlockStateModelLoader`, and `ClientItemInfoLoader` enqueue ~4,000–5,000+ tiny individual `CompletableFuture` tasks (scheduling overhead + `Util.sequence` array allocation), and `ClientItemInfoLoader` allocates a new `PlaceholderLookupProvider` + `RegistryOps` per item file (~1,500×).
  2. Even with QuickPack removing the fade-out, `LoadingOverlay` still freezes UI interaction for the entire background `prepare` phase while the render thread is idle.
- **Proposed change**:
  1. **(Low-risk CPU win)** Chunk `loadBlockModels`, `BlockStateModelLoader.loadBlockStates`, and `ClientItemInfoLoader.scheduleLoad` into batches of ~64 files per `CompletableFuture` task (using `ParallelMapTransform` or simple list partitioning) and reuse a per-batch `RegistryOps` when `lookup.hasRegisteredPlaceholders()` is false.
  2. **(Optional UX win, RRLS pattern)** Offer an opt-in non-blocking reload bar while `SimpleReloadInstance` runs background `prepare`, deferring `this.resources.close()` on the old `MultiPackResourceManager` until `apply` begins (otherwise lazy reads like streaming `.ogg` or ETF textures crash with closed `ZipFile`!). Only enable on non-server-config reloads (menus / manual pack switches).
- **Expected gain `[G]`**: Batching = low-medium (~50–200 ms CPU/GC cut); RRLS-style non-blocking overlay = high *perceived* latency win (UI stays usable during prepare; 0 ms raw reload-time change).
- **Measurement (QA PC `arash-legion`)**: JFR CPU + allocation profile of `ModelManager.reload` before/after batching; manual QA of menu interaction + audio streaming during background reload for RRLS mode.
- **Risk**: Low for task batching; medium-high for non-blocking overlay (must delay closing old `MultiPackResourceManager` and block conflicting actions like starting a second reload or entering a world mid-swap).
- **Shipped mod / Core overlap**: None `[V]` (RRLS supports 26.4 Fabric on Modrinth but is NOT in `client-mods.json`; QuickPack only removes fade-out).
- **Anti-Ban**: Safe for task batching; for non-blocking overlay, **do NOT** use during server-forced configuration-phase reloads or allow gameplay/movement packets while the server expects a blocking reload.

---

## 3. Ranked Top-10 Table (Ordered by Gain / Risk)

| # | Idea | Area | Gain `[G]` | Risk | Shipped Mod Overlap | Anti-Ban |
|---|---|---|---|---|---|---|
| 1 | **R1**: Parallel `SpriteLoader` mipmaps + row-major `MipmapGenerator`/`solidify` | Atlas / Mipmaps | High (20–75% atlas prepare; 1–4 s HD) | Very low | None `[V]` (Sodium/Iris don't touch) | Safe |
| 2 | **R2**: Extend `PackAssetMask` to server packs + `Language`/`Font`/`Model`/`EMF`/`ETF` + fix `post_effect/` & `items/` | Partial Reload | High (0.8–3.0 s / switch & server join) | Low-med | Extends our `PackAssetMask` `[V]` | Safe |
| 3 | **R3**: Per-atlas dirty skipping across MC 26.4's 12 `AtlasManager` atlases | Atlas / Partial Reload | High (30–80% when 1–2 atlases change) | Med | None `[V]` | Safe |
| 4 | **R6**: Cache `FolderRepositorySource` metadata & skip unselected zip scans on reload | Pack Discovery I/O | Med (100–800 ms w/ 30–200 packs) | Low | None `[V]` (PackIcons26 is `pack.png` only) | Safe |
| 5 | **R5**: Velocity/proxy server-pack same-SHA-1 short-circuit + 200 ms pop+push coalescing | Server Packs | High (50–100% / 2–8 s on proxy switch) | Med | None `[V]` | **Caution**: never spoof acks; verified active SHA-1 only |
| 6 | **R4**: CPU-composite static sprites per mip level; remove `TextureAtlas.uploadInitialContents` scratch-texture & draw-call storm | GPU Upload (renderpearl) | Med-high (200–1,000+ ms main thread) | Med | None `[V]` (check Iris PBR) | Safe |
| 7 | **R7**: Persistent zip index + `PathPackResources` index + O(1) miss check + single `getNamespaces` | Pack I/O / QuickPack | Med (50–300 ms zip; 200–1,000 ms folder) | Low | Extends our QuickPack `[V]` | Safe |
| 8 | **R8**: Cross-UUID SHA-1 dedup & session mtime hash cache in `DownloadQueue`/`HttpUtil` | Server Pack Cache | Med-high (skips full HTTP + 50–300 ms hash) | Low | Extends our `ParallelPacks26` `[V]` | Safe |
| 9 | **R10**: Batch JSON model/item futures + optional non-blocking reload overlay (RRLS) | Model Load / UX | Low-med CPU (50–200 ms); high perceived UX | Low (batch) / Med-high (RRLS) | None `[V]` (RRLS not shipped) | Safe (keep RRLS off for server config reloads) |
| 10 | **R9**: Persistent LZ4 disk cache for stitched atlases + mipmaps | Disk Cache | High warm (1–3 s HD; 200–500 ms 16x) | High | None `[V]` | Safe |

---

## 4. Anti-Ban Summary
- **R1, R2, R3, R4, R6, R7, R8, R9, R10 (batching)** are 100% client-internal CPU, disk, or GPU optimizations. They send zero extra packets, do not modify packet payloads, and do not expose non-vanilla gameplay information.
- **R5 (Server pack dedup & pop+push coalescing)** touches `ServerPackManager`, which drives `ServerboundResourcePackPacket` (`ACCEPTED`, `DOWNLOADED`, `SUCCESSFULLY_LOADED`, `DECLINED`, `FAILED_DOWNLOAD`, `FAILED_RELOAD`, `DISCARDED`):
  - **Hard rule**: NEVER spoof `SUCCESSFULLY_LOADED` for a pack that was not downloaded, SHA-1 verified, and genuinely loaded in the active `ResourceManager`.
  - Short-circuiting is only legal when the **exact byte-identical SHA-1-verified pack is already active** in `MultiPackResourceManager`, and must still send `ACCEPTED` -> `DOWNLOADED` -> `SUCCESSFULLY_LOADED` in exact vanilla order.
  - Pop-coalescing must stay brief (<=200–250 ms) and flush immediately on disconnect or configuration-phase transitions so server anti-cheat / proxy pack-enforcement plugins never see an unexpected hang.
- **R10 (RRLS non-blocking overlay)**: if implemented, restrict to manual pack switches / menus; never allow player movement or world interaction while a server-required pack is mid-configuration.

---

## 5. Not Read / Unverified
- **No MC 26.4 live reload timings taken yet**: all millisecond and percentage gains (`[G]`) require A/B profiling on QA PCs (`arash-legion` or `cyrax-pc`, never `arash-hp`) using `ProfiledReloadInstance` / JFR and the `C:\LadsQA\t9cb` / `te3a` pack rigs.
- **Not decompiled / not read**:
  - Renderpearl GPU backend implementations (`GlCommandEncoder`, `VulkanCommandEncoder`, `PipelineBuilder` / shaderc-spvc internals — covered partially in `02-game-launch.md`).
  - `TextureManager`, `ParticleResources`, `EquipmentAssetManager`, `PalettedTextureManager`, `SoundBufferLibrary`, `DownloadCacheCleaner`, `VanillaPackResources`, `OverlayedPackResources`, `BlockModelSet` / `LoadedBlockModels`, `ModelGroupCollector`, `CuboidModel`, `FaceBakery`.
  - Iris `texture.pbr.MixinSpriteContents`, `MixinDirectoryLister`, `MixinShaderManager_Overrides`, and `PBRAtlasHolder` internals (only `MixinTextureAtlas` and mixin JSONs were inspected).
  - Remaining 21 non-pack mods in `client-mods.json` (e.g. `Flashback`, `Xaero's`, `Fabric API` resource-loader module — Fabric API may register additional `PackResources` or reload listeners that `PackAssetMask` should treat conservatively).
  - Exact `ANIMATE_SPRITE_BLIT` shader source inside `minecraft-merged.jar` (needed before implementing R4's CPU clamp-to-edge padding).
  - Exact behavior of `ModernFix-mVUS` on 26.4 (verified existence via web search only; jar not downloaded or inspected).
