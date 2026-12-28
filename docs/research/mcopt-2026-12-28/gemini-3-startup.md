# G3 Research Report: Startup, Resource Loading & World Join (Minecraft 26.4)

Scope: Decompiled Minecraft Java 26.4 (`C:\Users\Administrator\lads-qa-ab\mcsrc\26.4\`), cross-checked against `TheLadsCore` (`v26_4`), `00-summary.md`, and `07-results.md`.  
Excluded (already shipped or ruled out): Boost class-bytes cache, `-Doshi.os.windows.eventlog=`, parallel mipmaps (`SpriteLoader`), `PackAssetMask` (`ShaderManagerReloadMixin26`, `SoundManagerReloadMixin26`, etc.), same-SHA server pack skip, pack discovery/zip index cache, `QuickPack` `LoadingOverlay` fade-out skip (`Config.removeLoadingOverlayFadeOut = true`), `LevelLoadTrackerFastCloseMixin`, and parallel `Blocks.initCache` (ruled out: `VoxelShape.faces` race).

---

## 1. End-to-End Startup Trace (`Main.main` -> First `TitleScreen` Frame)

### 1.1 `Main.main` (`net.minecraft.client.main.Main`, lines 58–299)
1. **Version & CLI parse (`Main.java:60-128`)**: `SharedConstants.tryDetectVersion()`, joptsimple `OptionParser.parse(args)`.
2. **Native libraries (`Main.java:131` -> `NativeLibrariesBootstrap.loadLibraries`, `NativeLibrariesBootstrap.java:62-115`)**:
   - `createAndCheckDirectory` (`NativeLibrariesBootstrap.java:64, 67-68, 132-164`) writes, locks (`tryLock` up to 5×10 ms sleep), reads, compares, and deletes a random `VeryImportant<n>.dll` probe file in up to 3 directories (`jna.tmpdir`, `Configuration.SHARED_LIBRARY_EXTRACT_PATH`, `io.netty.native.workdir`).
   - `loadJNA()` (`NativeLibrariesBootstrap.java:65, 117`).
   - Sets `Configuration.DEBUG_LOADER.set(true)` and installs `CapturingPrintStream`/`TeeOutputStream` on `System.out` (`NativeLibrariesBootstrap.java:69-71, 194-203`).
   - Serially loads `LWJGL system`, probes Vulkan (`VK.create()`), then shuffles and serially loads `SDL`, `OpenGL`, `OpenAL`, `STB`, `freetype`, `shaderc`, `spvc`, and `vma` (if Vulkan loader exists) (`NativeLibrariesBootstrap.java:80-99`).
3. **Timers & DataFixers (`Main.java:154-160`)**:
   - Starts `GameLoadTimesEvent` stopwatches (`LOAD_TIME_TOTAL_TIME_MS`, `LOAD_TIME_PRE_WINDOW_MS`).
   - Calls `DataFixers.optimize(DataFixTypes.TYPES_FOR_LEVEL_LIST)` (`Main.java:159`, `DataFixers.java:450-459`): triggers `DataFixers.<clinit>` (`DataFixers.java:1706-1713`) **synchronously on the main thread**, registering all schemas up to v5125 + `FileFixerUpper` and building `DATA_FIXER` + `FILE_FIXER`, then spawns a single `Priority=1` daemon thread (`"Datafixer Bootstrap #1"`) to optimize `References.LIGHTWEIGHT_LEVEL` (`DataFixTypes.java:98`).
4. **Bootstrap, BuiltInRegistries, Blocks/Items & Shape Cache (`Main.java:163-166`, `Bootstrap.java:44-66`)**:
   - `Bootstrap.bootStrap()` touches `BuiltInRegistries.REGISTRY` (`BuiltInRegistries.java:171-438`), which via `BuiltinRegistryBuilder.staticFieldBootstrap` (`BuiltinRegistryBuilder.java:89-91`) initializes all static registries sequentially (`BuiltinRegistryBuilder.java:57-65`): `GameEvent`, `SoundEvent`, `Fluid`, `MobEffect`, `Block` (`Blocks.<clinit>`), `EntityType`, `Item` (`Items.<clinit>`), `ParticleType`, `BlockEntityType`, etc., then binds empty tags and freezes every registry (`BuiltinRegistryBuilder.java:67-73`).
   - `Blocks.<clinit>` (`Blocks.java:5899-5911`) wraps all block registrations and runs `SolidDebugger.runAndDump`: iterates every `Block` -> every `BlockState` -> adds to `Block.BLOCK_STATE_REGISTRY` -> calls `state.initCache()` (`BlockBehaviour.java:520-544`), which allocates `BlockStateBase.Cache` (`BlockBehaviour.java:973-1000`, `collisionShape`, `faceSturdy[24]`, `occlusionShapesByFace[6]`).
   - `ClientBootstrap.bootstrap()` (`Main.java:164`, `ClientBootstrap.java:14-21`) initializes `DialogScreens`, `InputControlHandlers`, `DialogBodyHandlers`, `BuiltInClientRegistries`.
   - `Bootstrap.validate()` (`Bootstrap.java:120-128`) validates `DefaultAttributes` (and translations/commands if `DevUtil.IS_RUNNING_IN_IDE`).
5. **Blocking DFU join before `Minecraft.<init>` (`Main.java:243-244`)**:
   - `Util.startTimerHackThread()` (`243`), then **`dataFixerOptimization.join()` (`244`)** blocks the main thread until `DataFixers.optimize(TYPES_FOR_LEVEL_LIST)` finishes.
6. **Thread setup (`Main.java:271-273`)**: Renames thread to `"Render thread"`, calls `RenderSystem.initRenderThread()`, constructs `new Minecraft(gameConfig)`.

### 1.2 `Minecraft.<init>` (`net.minecraft.client.Minecraft`, lines 395–780)
1. **Paths, Pack Sources & Discovery (`Minecraft.java:398-417`)**:
   - Parses `allowed_symlinks.txt` (`404`), constructs `ClientPackSource`, `DownloadedPackSource`, `FolderRepositorySource`, `PackRepository` (`405-410`).
   - Calls `MinecraftServicesDiscoveryService.create(...)` (`414-416`) and `Services.create(discoveryService, gameDirectory)` (`417`, `Services.java:24-30`), which constructs `CachedUserNameToIdResolver` (`CachedUserNameToIdResolver.java:51-55`) — **synchronously reading & GSON-parsing `usercache.json`** on the main thread.
2. **Async Auth/User HTTP Futures Started (`Minecraft.java:419-430`)**:
   - `profileFuture`: `sessionService().fetchProfile(uuid, true)` on `Util.nonCriticalIoPool()`.
   - `userPropertiesFuture`: `userApiService.fetchProperties()` on `Util.nonCriticalIoPool()`.
3. **Options & Disk Reads/Writes (`Minecraft.java:438-447`)**:
   - `new Options(...)` (`440`, `Options.java:1726-1856`) reads `options.txt`, runs `DataFixTypes.OPTIONS.updateToCurrentVersion(...)`, calls `KeyMapping.resetMapping()`.
   - `new DebugScreenEntryList(...)` (`441`, `DebugScreenEntryList.java:45-78`) reads `debug-profile.json` and runs `DataFixTypes.DEBUG_PROFILE`.
   - Sets `options.startedCleanly = false` and **synchronously writes `options.txt`** (`443-444`, `Options.java:1858-1900`).
   - `new HotbarManager(...)` (`447`, `HotbarManager.java:27-34` — lazy load on first `get()`, no disk read in ctor).
4. **SDL, Graphics Device & Window Init (`Minecraft.java:465-573`)**:
   - `RenderSystem.initBackendSystem()` (`465`, `RenderSystem.java:191-210`) initializes SDL (`SDLInit.SDL_Init(32)`).
   - `new MonitorManager()` (`466`), loops `preferredGraphicsBackend.getBackendsToTry()` -> `backendToTry.loadLibrary()` + `backendToTry.createDevice(...)` (`482-513`), `RenderSystem.initRenderer(device)` (`521`, creates `PipelineBuilder` + `GlslCompiler`).
   - `new Window(...)` (`528-537`, `Window.java:79-148`) creates SDL window (`createWindow`), sets max size, queries position/mode.
   - `window.setIcon(...)` (`540-541`) reads PNG icons from `vanillaPackResources` on main thread.
   - `device.createSurface(...)` (`546-548`), `new SDLEventHandler(...)`, `new TextInputManager(...)`, ends `LOAD_TIME_PRE_WINDOW_MS` (`573`).
5. **ResourceManager & Pack Discovery (`Minecraft.java:577-579`)**:
   - `new ReloadableResourceManager(PackType.CLIENT_RESOURCES)`, `resourcePackRepository.reload()`, `options.loadSelectedResourcePacks(resourcePackRepository)`.
6. **Subsystems & Reload Listener Registration (`Minecraft.java:580-680`)** — note eager main-thread work inside constructors:
   - `SoundManager.<init>` (`594`) -> `SoundEngine.<init>` (`SoundEngine.java:82`) calls `this.deviceTracker.currentDevices()` (OpenAL device enumeration on main thread).
   - `PlayerSocialManager.<init>` (`623`, `PlayerSocialManager.java:54-55`) calls `minecraft.friendsEnabled()` and `minecraft.allowFriendRequests()` -> **`userProperties().flag(...)` -> `this.userPropertiesFuture.join()` BLOCKS THE MAIN THREAD on HTTP `fetchProperties()`**!
   - Registers all **22** `PreparableReloadListener`s (see Section 2).
7. **Pre-Overlay Shader Preload, Telemetry & KeyPair (`Minecraft.java:712-723`)**:
   - `loadCriticalShaders()` (`712`, `GameRenderer.java:256-288`): synchronously lists all `shaders/include/*.glsl` and compiles 3–4 UI pipelines (`GuiPipeline.DEFAULT`, `TEXTURED`, `MOJANG_LOGO`, optional `TRACY_BLIT`) on the main thread via `GlslCompiler` (Shaderc -> SPIR-V) into `fallbackPipelineCache`.
   - `new ClientTelemetryManager(...)` (`713`, `ClientTelemetryManager.java:54`) starts async `TelemetryLogManager.open` on `Util.backgroundExecutor()`.
   - `ProfileKeyPairManager.create(...)` (`716`) constructs `AccountProfileKeyPairManager` (lazy, no disk/network until `prepareKeyPair()` at multiplayer/online login).
   - Registers `TitleScreen`, `LoadingOverlay`, and panorama `TextureProvider2d` entries (`720-722`).
8. **Initial Resource Reload & Window Show (`Minecraft.java:724-787`)**:
   - `gui.setScreen(new GenericMessageScreen("gui.loadingMinecraft"))` (`724`).
   - `resourcePackRepository.openAllSelected()` (`725`).
   - `reloadStateTracker.startReload(INITIAL, packs)` (`726`).
   - `resourceManager.createReload(Util.backgroundExecutor().forName("resourceLoad"), this, RESOURCE_RELOAD_INITIAL_TASK, packs)` (`727-728`).
   - `gui.setOverlay(new LoadingOverlay(this, reloadInstance, ..., false))` (`731-738`).
   - `showWindow()` (`749`, `782-787`): shows window, pumps SDL events, resizes, renders first `LoadingOverlay` frame.
   - `telemetryManager.getOutsideSessionSender().send(GRAPHICS_CAPABILITIES, ...)` (`750-769`) calls `allowsTelemetry()` -> `userProperties()` (`userPropertiesFuture.join()`).
   - Starts `signalingClient` if not offline (`770-778`).

### 1.3 `LoadingOverlay` Timings & `TitleScreen` Transition
- **Reload completion (`LoadingOverlay.java:165-184`)**:
  - `LoadingOverlay.tick()` (runs at 20 Hz, 50 ms granularity) checks `reload.isDone() && isReadyToFadeOut()`.
  - `isReadyToFadeOut()` (`182-184`): returns `true` immediately on initial launch (`fadeIn == false`), or requires `>= 1000L` ms (`fadeInStart` + 1000 ms) on subsequent reloads (`fadeIn == true`).
  - Once ready, `LoadingOverlay.tick()` runs `onFinish` (`Minecraft.onResourceLoadFinished` -> `onGameLoadFinished`) and sets `fadeOutStart = Util.getMillis()`.
  - `fadeOutAnim()` (`76-78`) runs over `2000L` ms (`FADE_OUT_TIME = 1000L`: `0..1` fades progress bar, `1..2` fades overlay over the underlying screen, removed at `>= 2.0F` in `update()` at `71-73`). Note: `TheLadsCore`'s `QuickPack` `LoadingOverlayMixin` already skips `isReadyToFadeOut()` delay by calling `setOverlay(null)` immediately on `tick()` when `removeLoadingOverlayFadeOut` is true.
- **`onGameLoadFinished` -> `TitleScreen` (`Minecraft.java:808-816`, `Gui.java:412-463`)**:
  - `Gui.buildInitialScreens` calls `multiplayerBan()` (`userPropertiesFuture.join()`) and **`getProfileResult()` (`Minecraft.java:2656`: `profileFuture.join()` — blocks main thread on Mojang `sessionserver` HTTP fetch if incomplete!)**.
  - `options.startedCleanly = true; options.save();` (`814-815`) writes `options.txt` a **second time** synchronously on the main thread.
  - `showScreen.run()` opens `TitleScreen(true, ...)` (or QuickPlay). `TitleScreen.init()` (`TitleScreen.java:179-185`) initializes `RealmsNotificationsScreen`, whose `RealmsAvailability.get()` and `RealmsDataFetcher` poll asynchronously on `Util.nonCriticalIoPool()`.

---

## 2. `ReloadableResourceManager` & All 22 Client Reload Listeners

`ReloadableResourceManager.createReload` (`ReloadableResourceManager.java:39-49`) constructs `MultiPackResourceManager` synchronously on the caller (`main`) thread, then starts `SimpleReloadInstance` (`SimpleReloadInstance.java:57-94`):
- **Scheduling invariant**: All 22 listeners' `prepare` tasks launch concurrently on `taskExecutor` (`Util.backgroundExecutor().forName("resourceLoad")`). Every listener's `PreparationBarrier` (`SimpleReloadInstance.java:96-115`) waits for **all** listeners to finish `prepare` (`allPreparations`) **AND** chains sequentially on the *previous* listener's completion (`previousBarrier`). Therefore, **all 22 `apply` stages execute strictly sequentially on `reloadExecutor` (`Minecraft` main/render thread) in registration order**:

| # | Listener (`Minecraft.java` reg line) | `prepare` (`taskExecutor` / worker) | `apply` (`reloadExecutor` / main thread) | Notes / Bottleneck |
|---|---|---|---|---|
| 1 | `LanguageManager` (`585`) | **None** (`ResourceManagerReloadListener`) | **All work on main**: scans pack metadata, parses `en_us.json` + active locale JSON, loads `DeprecatedTranslationsInfo`, `Language.inject`, `reloadCallback` | **G3-06** |
| 2 | `TextureManager` (`587`) | Schedules per-registered-texture `Entry.scheduleLoad` (`TextureProvider2d` PNG decode) concurrently | Joins futures sequentially per entry, uploads to GPU (`createTexture`), closes old handles | Few textures at startup (`TitleScreen`, `LoadingOverlay`, panorama) |
| 3 | `ShaderManager` (`589`) | Reads all `shaders/` & `post_effect/*.json`; compiles each `(pipeline, subpass)` GLSL->SPIR-V via Shaderc + reflects (`PipelineBuilder`) | Main-thread bounce at `ShaderManager.java:81` to start compiles + per-pipeline `finishCompile` on `reloadExecutor` + installs `PipelineCache` | **G3-03** (warm SPIR-V disk cache + dedupe + remove bounce) |
| 4 | `SoundManager` (`595`) | `listResources` (`sounds/*.ogg`) + parses all `sounds.json` per namespace | Populates `registry` & `soundCache`, validates all `BuiltInRegistries.SOUND_EVENT` keys, calls **`SoundEngine.reload()` -> `Library.init()` (blocking OpenAL device/context init on main)** | **G3-07** |
| 5 | `AtlasManager` (`597`) | All 12 `AtlasConfig`s run `SpriteLoader.loadAndStitch`: loads sprite PNGs concurrently, stitches atlas (`Stitcher`), runs mipmaps (`increaseMipLevel`, already parallelized in `TheLadsCore`) | `updateSpriteMaps`: joins all 12 atlases, runs `TextureAtlas.upload` -> `uploadInitialContents` (per-static-sprite scratch GPU texture + blit draw per mip; Tier 3 in `00-summary.md`), builds global duplicate check | Covered in `00-summary.md` Tier 3 (`03 R4`) |
| 6 | `FontManager` (`604`) | Parses `font/*.json`, loads `BitmapProvider`/`UnihexProvider`/`TrueTypeGlyphProvider`, runs **`finalizeProviderLoading` dummy loop over ~65k+ codepoints** | Closes old `FontSet`s, calls `createFontSet` -> **`FontSet.selectProviders` loops over all ~65k+ codepoints AGAIN on main thread** | **G3-04** |
| 7 | `GrassColorReloadListener` (`606`) | Reads `textures/colormap/grass.png` to `int[]` | `GrassColor.init(pixels)` | Trivial |
| 8 | `FoliageColorReloadListener` (`607`) | Reads `textures/colormap/foliage.png` to `int[]` | `FoliageColor.init(pixels)` | Trivial |
| 9 | `DryFoliageColorReloadListener` (`608`) | Reads `textures/colormap/dry_foliage.png` to `int[]` | `DryFoliageColor.init(pixels)` | Trivial |
| 10 | `ModelManager` (`612`) | `EntityModelSet::vanilla`, `loadBlockModels`, `BlockStateModelLoader`, `BuiltInBlockModels`, `ClientItemInfoLoader`, `ModelDiscovery` (serial), `ModelGroupCollector` (serial), `ModelBakery.bakeModels` (parallel), `LoadedBlockModels.bake` (serial), `FluidStateModelSet.bake`, `createBlockStateToModelDispatch` | Assigns baked maps/caches (`ModelManager.apply`, lines 273–283) | **G3-10** |
| 11 | `EquipmentAssetManager` (`614`) | `SimpleJsonResourceReloadListener`: parses `equipment/*.json` in parallel | Collects map into `ResourceKey -> EquipmentClientInfo` | Small |
| 12 | `PalettedTextureManager` (`618`) | `Palette.listAndLoad` (loads trim/palette PNGs) | Clears dynamic paletted textures & builds `PaletteMappingCache` | Small |
| 13 | `EntityRenderDispatcher` (`641`) | **None** (`ResourceManagerReloadListener`) | **All work on main**: `EntityRenderers.createEntityRenderers` + 2× `createAvatarRenderers` (bakes ~100+ entity `LayerDefinition`s) | **G3-05** |
| 14 | `BlockEntityRenderDispatcher` (`651`) | **None** (`ResourceManagerReloadListener`) | **All work on main**: `BlockEntityRenderers.createEntityRenderers` (bakes ~26 BE `LayerDefinition`s) | **G3-05** |
| 15 | `ParticleResources` (`653`) | Parses `particles/*.json` concurrently; waits on `AtlasIds.PARTICLES` `PendingStitch` | Clears particles, binds `SPRITE_SETS` to stitched sprites | Fast |
| 16 | `GameRenderer` (`657`) | **None** (`ResourceManagerReloadListener`) | Sets `shouldResetFailedPostEffects = true` | Instant |
| 17 | `LevelExtractor` (`673`) | **None** (`ResourceManagerReloadListener`) | Sets `shouldResetSkyRenderer = true` | Instant |
| 18 | `CloudRenderer` (`674`) | Reads `textures/environment/clouds.png`, packs neighbor-empty bitmasks into `long[]` | Assigns `texture` & `needsRebuild = true` | Fast |
| 19 | `GpuWarnlistManager` (`676`) | Parses `gpu_warnlist.json` & compiles regex `Pattern`s | Matches regexes against `RenderSystem.getDevice().getDeviceInfo()` (OpenGL only) | Fast |
| 20 | `PeriodicNotificationManager` (`677`) | Parses `regional_compliancies.json` | Filters by `Locale.getDefault().getISO3Country()`, schedules/stops `Timer` | Fast |
| 21 | `SplashManager` (`679` via `Gui`) | Reads `texts/splashes.txt` and builds `Component` list | `List.copyOf(preparations)` | Fast |
| 22 | `WaypointStyleManager` (`679` via `Gui` -> `Hud.java:205`) | `SimpleJsonResourceReloadListener`: parses `waypoint_style/*.json` | Collects `ResourceKey -> WaypointStyle` map | Small |

---

## 3. World Join Trace (Singleplayer & Multiplayer)

### 3.1 Singleplayer World Open (`WorldOpenFlows` -> `IntegratedServer`)
1. `WorldOpenFlows.openWorld` (`WorldOpenFlows.java:315-354`) validates folder access, reads `level.dat` (`getUnfixedDataTag`, `fixAndGetSummaryFromTag`), checks compatibility & backups, runs `FileFixerUpper.fix` on `Util.backgroundExecutor()` if needed (`411`).
2. `WorldOpenFlows.loadWorldDataBlocking` (`241-253`) calls `WorldLoader.load(...)` and **blocks the main thread** via `minecraft.managedBlock(resourceLoad::isDone)`:
   - `WorldLoader.load` (`WorldLoader.java:32-91`):
     1. Runs `packConfig.createResourceManager()` on **`mainThreadExecutor`** (`32`).
     2. Calls `TagLoader.loadTagsForExistingRegistries(resources, STATIC)` **serially across all ~60+ static registries** (`37-39`, `TagLoader.java:126-128`).
     3. Loads `WORLD_REGISTRIES` then `DIMENSION_REGISTRIES` in parallel (`RegistryDataLoader.load`, `42-51`), invokes `worldDataSupplier`.
     4. Calls `ReloadableServerResources.loadResources` (`64-73`, `ReloadableServerResources.java:76-114`): loads `RELOADABLE_REGISTRIES` (including `LOOT_TABLE`, `ADVANCEMENT`, `RECIPE`), builds `DATA_COMPONENT_INITIALIZERS`, then **serially** constructs `RecipeManager`, `Commands.createVanilla(...)`, `ServerAdvancementManager`, and `ServerFunctionLibrary` (`46-50`), then runs `SimpleReloadInstance` for `ServerFunctionLibrary`, then applies postponed tags + components (`80`).
3. `Minecraft.doWorldLoad` (`Minecraft.java:2070-2130`):
   - Creates `LevelLoadTracker(newWorld ? 500L : 0L)` (`2079`) and sets `LevelLoadingScreen`.
   - Spawns `IntegratedServer` via `MinecraftServer.spin` (`2087`), which runs `RecipeManager.finalizeRecipeLoading` (`MinecraftServer.java:354`), then `IntegratedServer.initServer()` (`IntegratedServer.java:102-111`) -> `MinecraftServer.loadLevel()` (`MinecraftServer.java:400-420`):
     - `createLevels()` -> if new world, `setInitialSpawn` (`486-542`) scans up to **121 (`11×11`) chunks serially** on the server thread via `PlayerSpawnFinder.getSpawnPosInChunk`.
     - `prepareLevels()` (`556-579`) activates saved tickets and polls `chunkLoadCounter.pendingChunks() > 0` in 10 ms `waitUntilNextTick()` loops.
   - Meanwhile, the client main thread runs a 60 Hz polling loop (`Minecraft.java:2107-2118`: `pumpEvents`, `screen.tick()`, `renderFrame(false)`, `managedBlock`) waiting for `singleplayerServer.isReady()`.
4. **Local Connection Handshake / Configuration / Login (`Minecraft.java:2122-2129`, `ServerConfigurationPacketListenerImpl.java`, `ClientConfigurationPacketListenerImpl.java`, `ClientPacketListener.java`)**:
   - Opens memory channel, sends `ServerboundHelloPacket`.
   - `ServerConfigurationPacketListenerImpl` runs `SynchronizeRegistriesTask` -> `PrepareSpawnTask` (radius 3 around player spawn via `PlayerSpawnFinder.findSpawn` + `TicketType.PLAYER_SPAWN`, `PrepareSpawnTask.java:34, 143`) -> `JoinWorldTask`.
   - **Redundant singleplayer registry decode (`ClientConfigurationPacketListenerImpl.java:154-164`)**: `handleConfigurationFinished` opens a `KnownPacksManager` `MultiPackResourceManager` and runs `RegistryDataCollector.collectGameRegistries` (`RegistryDataLoader.load(...).join()` blocking the main thread), **then immediately overwrites `registries` with `filterRegistries(localServer.registryAccess(), ...)`**!
   - Enters Play protocol: `ClientPacketListener.handleLogin` (`ClientPacketListener.java:451-513`) creates `ClientLevel`, `LocalPlayer`, calls `startWaitingForNewLevel` -> `levelLoadTracker.startClientLoad` (`WaitingForServer`, 30 s timeout).
   - Server sends `LEVEL_CHUNKS_LOAD_START` (`ClientPacketListener.java:1560-1562` -> `levelLoadTracker.loadingPacketsReceived()` -> transitions to `WaitingForPlayerChunk`) and begins chunk batches (`handleChunkBatchStart` / `handleLevelChunkWithLight` / `handleChunkBatchFinished`, `ClientPacketListener.java:804-817, 2432-2440`; `ChunkBatchSizeCalculator` targets `7.0 ms/tick` starting from `2 ms/chunk`).
   - `LevelLoadTracker` (`LevelLoadTracker.java:54-63, 128-153`): waits for `LEVEL_CHUNKS_LOAD_START`, then waits for the player camera's chunk section to finish compiling (`playerSectionReady`), then waits `closeDelayMs` (`500L` ms on `newWorld` in vanilla; bypassed in `TheLadsCore` by `LevelLoadTrackerFastCloseMixin`).

---

## 4. Findings

### G3-01 Non-blocking `userPropertiesFuture` & `profileFuture` during startup
- Where: `Minecraft#userProperties` (`Minecraft.java:2301-2303`), `PlayerSocialManager#<init>` (`PlayerSocialManager.java:54-55`), `ClientTelemetryManager#createEventSender` (`ClientTelemetryManager.java:68`), `Gui#addInitialScreens` (`Gui.java:438, 449`), `Minecraft#getProfileResult` (`Minecraft.java:2655-2657`)
- Problem: `Minecraft.<init>` starts `profileFuture` (`419-421`) and `userPropertiesFuture` (`423-430`) on `Util.nonCriticalIoPool()`, then **synchronously joins `userPropertiesFuture` on the main thread** inside `PlayerSocialManager.<init>` (`Minecraft.java:623` -> `PlayerSocialManager.java:54-55`) *before* `loadCriticalShaders`, `LoadingOverlay`, or `showWindow()`. It joins again at `Minecraft.java:750` (`telemetryManager`), and `Gui.addInitialScreens` (`Gui.java:438, 449`) joins both `userPropertiesFuture` and `profileFuture` right before showing `TitleScreen`. Any slow DNS/TLS/HTTPS response to Mojang services stalls startup on the main thread (while `Minecraft#isNameBanned` at `Minecraft.java:2387` already uses non-blocking `getNow(null)`).
- Fix: Gate with `-Dlads.asyncAuthStartup=false`. Return `userPropertiesFuture.getNow(UserApiService.OFFLINE_PROPERTIES)` in `PlayerSocialManager.<init>`, `Minecraft#allowsTelemetry`, and `Gui#addInitialScreens`, and `profileFuture.getNow(null)` in `Gui#addInitialScreens`; attach `thenAcceptAsync(..., minecraft)` callbacks to start `RemoteFriendListUpdateHandler` / refresh `TitleScreen` button states / display ban notices once the futures resolve. Keep `getGameProfile()` blocking only when actually initiating an online server join if needed.
- Thread: main -> worker (`Util.nonCriticalIoPool()`).
- Already covered by: nobody (`TheLadsCore` and `00-summary.md` do not touch `userPropertiesFuture`/`profileFuture`; BadOptimizations 3.0.2 coverage of `PlayerSocialManager` UNVERIFIED).
- Gain: 200–1,500+ ms on cold/normal launches depending on network latency; eliminates multi-second hangs on degraded/offline networks (reasoned from two blocking HTTPS round-trips on the main thread).
- Risk: Low. Anti-ban: none (startup UI/social only; multiplayer auth in `ClientHandshakePacketListenerImpl` is untouched). Edge case: if a banned account reaches `TitleScreen` before `userPropertiesFuture` finishes, the Multiplayer/Realms buttons stay disabled or show the ban screen one frame later via callback.
- Proof: A/B wall time from `Main.main` to first `TitleScreen` frame (`-Dlads.asyncAuthStartup=true` vs `false`) on normal and throttled/offline loopback proxy.
- Ports: 1.21.11, 1.21.1, 1.20.1 (all use `userPropertiesFuture` / `profileFuture`).

### G3-02 Defer `DataFixers.optimize(TYPES_FOR_LEVEL_LIST)` join & skip no-op DFU on current-version files
- Where: `Main#main` (`Main.java:159, 244`), `DataFixers#optimize` (`DataFixers.java:450-459`), `Options#dataFix` (`Options.java:1847-1856`), `DataFixTypes#wrapCodec` (`DataFixTypes.java:72-76`)
- Problem: `Main.main:159` triggers `DataFixers.<clinit>` synchronously (building all 5125-schema fixers + `FileFixerUpper`) and launches a single low-priority (`Priority=1`) thread to optimize `TYPES_FOR_LEVEL_LIST` (`References.LIGHTWEIGHT_LEVEL`), then **`Main.main:244` calls `dataFixerOptimization.join()`** before `new Minecraft(gameConfig)` even starts—even though `LIGHTWEIGHT_LEVEL` is only used when opening `SelectWorldScreen` (or blank-ID QuickPlay). Additionally, `Options#dataFix` (`Options.java:1855`) and `DebugScreenEntryList` (`DataFixTypes.wrapCodec`, `DataFixTypes.java:72-76`) run DFU `Dynamic`/`NbtOps` traversal even when `fromVersion == currentVersion()`.
- Fix: Gate with `-Dlads.lazyDfu=false`. (1) Redirect `dataFixerOptimization.join()` at `Main.java:244` to a no-op (keep the future running on the background daemon thread, and `.join()` inside `LevelStorageSource.findLevelCandidates` / `QuickPlay.getLatestSingleplayerWorld` if not yet finished). (2) In `DataFixTypes#update` / `Options#dataFix`, return `input`/`tag` immediately when `fromVersion >= currentVersion()`.
- Thread: main -> background DFU thread (`Datafixer Bootstrap #1`).
- Already covered by: nobody on 26.4 (ModernFix/LazyDFU are not shipped on 26.4 per `BRIEF.md`).
- Gain: 300–1,200 ms saved on pre-window startup (`Main.main` -> `Minecraft.<init>`), reasoned from avoiding `Priority=1` DFU rule-rewriting join on the critical path before window creation.
- Risk: Low. Must verify `DataFixer.update` is thread-safe if called concurrently while `optimize` runs (DFU's `DataFixerUpper` builds optimized rules into `ConcurrentHashMap` / `CompletableFuture`, or joining in `LevelStorageSource` ensures completion before level list reads; mark concurrent `DataFixerUpper` internals UNVERIFIED since DFU jar is not in `mcsrc`). Determinism/anti-ban: none.
- Proof: A/B time from `Main.main` entry to `Window` creation (`LOAD_TIME_PRE_WINDOW_MS`) and `TitleScreen` first frame.
- Ports: 1.21.11, 1.21.1, 1.20.1.

### G3-03 Persistent disk cache + in-memory shader stage deduplication in `PipelineBuilder` & `ShaderManager`
- Where: `ShaderManager#reload` (`ShaderManager.java:80-97, 105-120`), `PipelineBuilder#generateBackendCreateInfo` (`PipelineBuilder.java:53-174`), `GlslCompiler#compileToSpv` (`GlslCompiler.java:93-182`), `GameRenderer#preloadUiShader` (`GameRenderer.java:256-288`)
- Problem: Every launch (and F3+T reload) compiles all ~100+ precompiled `RenderPipelines` plus `preloadUiShader` from GLSL to SPIR-V via `Shaderc.shaderc_compile_into_spv` (`GlslCompiler.java:128`) and parses SPIR-V reflection (`PipelineBuilder.java:77-153`). Multiple pipeline variants share identical `(shaderName, shaderType, source, ShaderDefines, DeviceInfoFlags)` yet `GlslCompiler` compiles each pipeline independently with zero in-memory or on-disk caching. Furthermore, `ShaderManager.java:81` bounces to `reloadExecutor` (main thread) just to assemble the pipeline list, and `compilePipelines` (`116`) dispatches every single pipeline's `finishCompile` back onto `reloadExecutor` individually.
- Fix: Gate with `-Dlads.shaderDiskCache=false`. (1) Cache compiled SPIR-V bytes on disk (e.g., `cache/lads-spirv/<sha256>.spv`) keyed by SHA-256 of `(shaderName, shaderType, preprocessed/resolved source + transitive #includes, ShaderDefines, DeviceInfo z/depth/drawParams flags, mcVersion)`, with an in-memory `ConcurrentHashMap` deduplicating shared stages within the same reload (note: `00-summary.md` Tier 3 also suggested SPIR-V + `VkPipelineCache`; this concretizes the exact `GlslCompiler#compileToSpv` target and adds intra-reload stage deduplication + removing the `ShaderManager.java:81` main-thread bounce).
- Thread: worker (`taskExecutor`); eliminates redundant `reloadExecutor` bounce at `ShaderManager.java:81`.
- Already covered by: `TheLadsCore`'s `ShaderManagerReloadMixin26` only skips pack-switch reloads (`lads$initialized && PackAssetMask.shouldSkipShaders()`), NOT initial launch or shader-pack reloads. `00-summary.md` Tier 3 lists persistent SPIR-V + `VkPipelineCache` as unimplemented prototype work.
- Gain: 0.5–2.0 s on warm launch (consistent with `00-summary.md` Tier 3 estimate; reasoned from skipping ~200+ Shaderc GLSL->SPIR-V native compilations).
- Risk: Medium. Cache key MUST include all `ShaderDefines`, `#include` contents, `DeviceInfo` macro flags (`GlslCompiler.java:78-88`), and `Shaderc` version; stale/corrupt cache entry fallback must delete and recompile via Shaderc. Iris compatibility: only cache vanilla `GlslCompiler#compileToSpv` calls; Iris shader pipelines use their own compiler path.
- Proof: A/B `ShaderManager.reload` + `preloadUiShader` duration on cold vs warm launch (2nd launch after cache populated).
- Ports: 26.4 (26.x RenderPearl SPIR-V pipeline; older versions 1.21.11/1.21.1/1.20.1 use OpenGL `ShaderInstance`/`CompiledShaderProgram` instead of `GlslCompiler`).

### G3-04 Remove duplicate 65k-codepoint pass in `FontManager` & move `FontSet.selectProviders` off the main thread
- Where: `FontManager#finalizeProviderLoading` (`FontManager.java:173-190`), `FontManager#apply` (`FontManager.java:205-224`), `FontSet#selectProviders` (`FontSet.java:98-123`), `UnihexProvider#readFromStream` (`UnihexProvider.java:86-165`)
- Problem: In `FontManager.prepare`, `finalizeProviderLoading` (`173-190`) builds an `IntOpenHashSet` of every supported glyph across all providers (~65,000+ codepoints from `unifont.hex`) and calls `provider.getGlyph(codepoint)` in a loop, discarding the result. Then in **`FontManager.apply` on the MAIN thread**, `createFontSet` -> `FontSet.reload` -> `FontSet.selectProviders` (`FontSet.java:98-123`) builds *another* `IntOpenHashSet`, loops over all ~65,000+ codepoints **a second time**, calls `provider.getGlyph(codepoint)` again, and populates `glyphsByWidth` (`Int2ObjectOpenHashMap<IntList>`). Meanwhile `UnihexProvider.readFromStream` (`UnihexProvider.java:86-165`) reads `.hex` streams one byte at a time (`input.read()` in `copyUntil`).
- Fix: Gate with `-Dlads.asyncFontPrep=false`. (1) Skip the wasted `finalizeProviderLoading` pass in `FontManager#prepare` and instead run `FontSet.selectProviders` (`usedProviders` + `glyphsByWidth`) on `taskExecutor` during `prepare` for the active `FontOption`s, so `FontManager#apply` only runs `resetTextures()` and assigns prebuilt `activeProviders`/`glyphsByWidth`. (2) Cache parsed `UnihexProvider` binary codepoint->bitmap table on disk keyed by SHA-256 of the `.hex` zip + `size_overrides` (or scan buffered `byte[]` chunks instead of per-byte `input.read()`).
- Thread: main -> worker (`taskExecutor`).
- Already covered by: `TheLadsCore`'s `FontManagerReloadMixin26` only skips pack-switch reloads; `FontWidthCacheMixin` only caches runtime string widths. Initial startup is uncovered.
- Gain: 150–450 ms on startup and F3+T reload (reasoned from eliminating ~65k+ `getGlyph` calls on the main thread + per-byte `unifont` hex parsing).
- Risk: Low. `FontManager#updateOptions` (`FontManager.java:226-235`, when toggling Force Unicode / Japanese variants in Options) still calls `FontSet.reload(fontOptions)` directly and continues to work if `selectProviders` logic is preserved.
- Proof: A/B time spent in `FontManager.prepare` + `FontManager.apply` during startup (`ProfiledReloadInstance` / timing hook).
- Ports: 1.21.11, 1.21.1, 1.20.1 (`FontManager` / `FontSet` / `UnihexProvider` share the same architecture).

### G3-05 Pre-bake `EntityModelSet` layers & move `EntityRenderDispatcher` / `BlockEntityRenderDispatcher` reload prep off the main thread
- Where: `EntityRenderDispatcher#onResourceManagerReload` (`EntityRenderDispatcher.java:211-228`), `EntityRenderers#createEntityRenderers` / `createAvatarRenderers` (`EntityRenderers.java:273-299`), `BlockEntityRenderDispatcher#onResourceManagerReload` (`BlockEntityRenderDispatcher.java:109-121`), `BlockEntityRenderers#createEntityRenderers` (`BlockEntityRenderers.java:66-82`)
- Problem: Both `EntityRenderDispatcher` and `BlockEntityRenderDispatcher` implement `ResourceManagerReloadListener` (`ResourceManagerReloadListener.java:11-24`), performing **zero async work in `prepare`** and constructing ~100+ entity renderers, 4 avatar renderers (2 player + 2 mannequin), and ~26 block entity renderers **synchronously on the main thread during `apply`**, each calling `EntityModelSet.bakeLayer` -> `LayerDefinition.bakeRoot()` (CPU geometry/UV/box allocation).
- Fix: Gate with `-Dlads.asyncEntityBake=false`. In `EntityModelSet` (created during `ModelManager`'s async `prepare` at `ModelManager.java:108`), pre-bake `ModelLayerLocation -> ModelPart` entries in parallel on `taskExecutor` (or make `bakeLayer` return a copy / thread-safe pre-baked template, noting callers mutate `ModelPart` pose angles at render time so `ModelPart` instances themselves must be cloned/unshared per renderer — precomputing the immutable `Cube`/`Polygon`/`Vertex` geometry or cloning a pre-baked `ModelPart` avoids re-running `LayerDefinition.bakeRoot()` on the main thread). Also audit renderer constructors (vanilla + 3D Skin Layers / EMF) before moving full renderer construction off-thread.
- Thread: main -> worker (`taskExecutor`).
- Already covered by: nobody (`TheLadsCore` EMF mixins hook reload start/end, not vanilla `LayerDefinition` baking).
- Gain: 80–200 ms on startup `apply` phase (reasoned from ~130+ `bakeRoot()` calls + `ModelPart` tree builds moved off the main thread).
- Risk: Medium if `ModelPart` instances are shared across renderers (pose mutation corruption!). Must clone mutable `ModelPart` transform fields while sharing immutable `Cube`/`Polygon` arrays, and keep renderer constructors on main thread unless verified GL-free (especially with EMF/Iris/3D Skin Layers).
- Proof: A/B timing of `EntityRenderDispatcher.onResourceManagerReload` + `BlockEntityRenderDispatcher.onResourceManagerReload` on main thread during startup.
- Ports: 1.21.11, 1.21.1, 1.20.1.

### G3-06 Move `LanguageManager` JSON loading (`ClientLanguage.loadFrom`) to background `prepare`
- Where: `LanguageManager#onResourceManagerReload` (`LanguageManager.java:57-87`), `ClientLanguage#loadFrom` (`ClientLanguage.java:35-58`)
- Problem: `LanguageManager` implements `ResourceManagerReloadListener` (`ResourceManagerReloadListener.java:11-24`), so pack-metadata scanning (`extractLanguages`), GSON parsing of `en_us.json` + the selected locale JSON (`ClientLanguage.loadFrom`), and `DeprecatedTranslationsInfo` loading all execute **synchronously on the main thread during `apply`**, stalling the sequential listener `apply` chain.
- Fix: Gate with `-Dlads.asyncLangLoad=false`. Override `PreparableReloadListener#reload` in `LanguageManager` (via Mixin) to run `extractLanguages` and `ClientLanguage.loadFrom` on `taskExecutor` during `prepare`, leaving only `this.languages = ...`, `Language.inject(locale)`, `this.reloadCallback.accept(locale)` (and `ErrorScreen` on `EmptyTranslationsException`) in `apply` on `reloadExecutor`.
- Thread: main -> worker (`taskExecutor`).
- Already covered by: `TheLadsCore`'s `LanguageManagerReloadMixin26` only skips pack-switch reloads (`lads$initialized && PackAssetMask.shouldSkipLang()`); initial startup and language switches still parse synchronously on the main thread.
- Gain: 40–150 ms on startup & language change (reasoned from moving `en_us.json` + locale JSON parsing off the critical main-thread `apply` chain).
- Risk: Low. `Language.inject(locale)` and `reloadCallback` (`player.connection.updateSearchTrees()`) still run on the main thread in `apply`, preserving thread safety for `I18n` and `TitleScreen`.
- Proof: A/B duration of `LanguageManager` `apply` phase during startup and `LanguageSelectScreen` switch.
- Ports: 1.21.11, 1.21.1, 1.20.1.

### G3-07 Async OpenAL `SoundEngine` device probe & initialization off the main thread
- Where: `SoundEngine#<init>` (`SoundEngine.java:82`), `SoundManager#apply` (`SoundManager.java:111`), `SoundEngine#reload` / `loadLibrary` (`SoundEngine.java:85-112`), `Library#init` (`Library.java:64-121`)
- Problem: `SoundEngine.<init>` synchronously calls `this.deviceTracker.currentDevices()` (`SoundEngine.java:82`) inside `Minecraft.<init>` (`594`). Then `SoundManager.apply` runs on the **main thread** and calls `this.soundEngine.reload()` -> `Library.init()` (`alcOpenDevice`, `ALC.createCapabilities`, `alcCreateContext`, `alcMakeContextCurrent`, `AL.createCapabilities`). On Windows (WASAPI) and Linux (PipeWire/PulseAudio), OpenAL device enumeration and context creation commonly stall the main thread for 100–500 ms.
- Fix: Gate with `-Dlads.asyncSoundInit=false`. (1) Defer `this.lastSeenDevices` initialization out of `SoundEngine.<init>` onto `Util.nonCriticalIoPool()`. (2) Move `BuiltInRegistries.SOUND_EVENT` validation into `SoundManager#prepare`, and kick off `SoundEngine.loadLibrary()` on `Util.nonCriticalIoPool()` (or defer until after the first `TitleScreen` frame, with `SoundEngine.play` / `tick` checking `if (!this.loaded)` and queuing/dropping safely until ready; `Library.init` only uses `ALC10`/`AL10` on its initialized context, and `ChannelAccess` already executes on `SoundEngineExecutor`). Note: OpenAL Soft `alcMakeContextCurrent` is process-global unless `ALC_EXT_thread_local_context` is used, so `Library.init` + `SoundBuffer.getAlBuffer`/`discardAlBuffer` must still synchronize or defer `alcMakeContextCurrent` / main-thread context check cleanly.
- Thread: main -> worker (`Util.nonCriticalIoPool()`).
- Already covered by: `TheLadsCore`'s `SoundManagerReloadMixin26` only skips pack-switch reloads when sounds didn't change; initial startup always runs `SoundEngine.<init>` and `SoundEngine.reload()` on the main thread. (Note: `Voice Chat` mod initializes its own audio capture/playback lazily on world join — UNVERIFIED).
- Gain: 100–400 ms on startup `Minecraft.<init>` + `SoundManager.apply` (reasoned from OpenAL WASAPI/device probe latency).
- Risk: Medium. `SoundBuffer.discardAlBuffer()` (`SoundBuffer.java:51-60`) and `SoundEngine.reload()` call `AL10`/`ALC10`; must guard `SoundManager.play` and `SoundEngine.destroy` with a readiness future/lock so Voice Chat or early UI clicks cannot race `Library.init`.
- Proof: A/B time of `new SoundManager(...)` + `SoundManager.apply` on startup, plus verifying UI click & world sounds play normally right after title screen appears.
- Ports: 1.21.11, 1.21.1, 1.20.1.

### G3-08 Skip redundant client registry deserialization on singleplayer world join
- Where: `ClientConfigurationPacketListenerImpl#handleConfigurationFinished` (`ClientConfigurationPacketListenerImpl.java:154-164`), `RegistryDataCollector#collectGameRegistries` (`RegistryDataCollector.java:165-182`), `ClientPacketListener#handleUpdateTags` (`ClientPacketListener.java:1782-1792`)
- Problem: On singleplayer world join, `ClientConfigurationPacketListenerImpl.handleConfigurationFinished` (`156-159`) opens `KnownPacksManager`'s `MultiPackResourceManager` (`KnownPacksManager.java:50-53`) and runs `RegistryDataCollector.collectGameRegistries` -> `RegistryDataLoader.load(...).join()` **synchronously on the main thread** to deserialize all 35+ `SYNCHRONIZED_REGISTRIES` (`Biome`, `Enchantment`, `DimensionType`, `Timeline`, etc.) from JSON/NBT—and then **immediately discards the result** at `161-162` (`if (localServer != null) registries = filterRegistries(localServer.registryAccess(), ...)`), because client and integrated server are in the same JVM! Similarly, `ClientPacketListener.handleUpdateTags` (`1784-1788`) resolves all `pendingTags` in singleplayer even though it skips `PendingTags::apply` when `isMemoryConnection()` is true.
- Fix: Gate with `-Dlads.spSkipClientRegistryDecode=false`. In `ClientConfigurationPacketListenerImpl#handleConfigurationFinished`, check `IntegratedServer localServer = this.minecraft.getSingleplayerServer();` **before** `runWithResources(collectGameRegistries...)`. When `localServer != null`, skip `KnownPacksManager.createResourceManager()` and `RegistryDataLoader.load` entirely and directly `filterRegistries(localServer.registryAccess(), ...)` over the synchronized registry keys (and in `ClientPacketListener#handleUpdateTags`, skip `this.updateTags(...)` resolution when `this.connection.isMemoryConnection()`).
- Thread: main (eliminates blocking `.join()` work on singleplayer configuration finish).
- Already covered by: nobody.
- Gain: 100–350 ms per singleplayer world join (reasoned from skipping `KnownPacksManager` pack reload + 35-registry JSON/NBT decode on the main thread).
- Risk: Low. Singleplayer integrated-server-only (`localServer != null` / `isMemoryConnection()`); multiplayer remote servers still execute the full `collectGameRegistries` and `handleUpdateTags` paths untouched. Verify `localServer.registryAccess()` already updated static registry tags & data components via `ReloadableServerResources.updateComponentsAndStaticRegistryTags()` (`WorldLoader.java:80`) — verified, `WorldLoader` runs that before `IntegratedServer` even starts!
- Proof: A/B singleplayer join leg (`title -> first frame`, `spMs` in `07-results.md` harness) and timing `handleConfigurationFinished` with flag ON vs OFF.
- Ports: 1.21.11, 1.21.1 (versions using `ClientConfigurationPacketListenerImpl` + `KnownPacksManager`).

### G3-09 Parallelize `TagLoader.loadTagsForExistingRegistries` and `ReloadableServerResources` assembly on world join
- Where: `WorldLoader#load` (`WorldLoader.java:32, 37-42`), `TagLoader#loadTagsForExistingRegistries` (`TagLoader.java:126-128`), `ReloadableServerResources#<init>` (`ReloadableServerResources.java:46-50`)
- Problem: During singleplayer world load (`WorldOpenFlows#loadWorldDataBlocking`, blocking the client main thread via `managedBlock`):
  1. `WorldLoader.java:32` executes `packConfig::createResourceManager` on `mainThreadExecutor` instead of `backgroundExecutor`.
  2. `TagLoader.loadTagsForExistingRegistries` (`WorldLoader.java:37-39`, `TagLoader.java:126-128`) iterates all ~60+ static `BuiltInRegistries` **serially on one thread**, listing and parsing all `tags/**/*.json` files one registry at a time before `WORLD_REGISTRIES` can begin loading.
  3. `ReloadableServerResources.<init>` (`ReloadableServerResources.java:46-50`) runs `new RecipeManager(fullRegistries)`, `Commands.createVanilla(...)` (full Brigadier tree + `SuggestionBox` + `ParseBox`), `new ServerAdvancementManager(fullRegistries)` (validation + `AdvancementTree.repositionNodes()`), and `new ServerFunctionLibrary(...)` **serially on one worker thread**.
- Fix: Gate with `-Dlads.parallelWorldLoad=false`. (1) Parallelize `TagLoader.loadTagsForExistingRegistries` across registries via `CompletableFuture.supplyAsync(..., Util.backgroundExecutor())`, preserving registry order when collecting `PendingTags`. (2) Run `RecipeManager` (+ `finalizeRecipeLoading` if feature flags are already known), `Commands.createVanilla`, and `ServerAdvancementManager` concurrently via `CompletableFuture`s in `ReloadableServerResources` (with `ServerFunctionLibrary` chaining on `commands.parseBox()`). (3) Move `packConfig::createResourceManager` (`WorldLoader.java:32`) to `backgroundExecutor` (verify `FolderRepositorySource` / `ServerPacksSource` safety).
- Thread: worker (`Util.backgroundExecutor()`) — fans out serial single-worker stages to multiple cores.
- Already covered by: nobody (`C2ME` parallelizes chunk generation/I/O, not `WorldLoader` / `TagLoader` / `ReloadableServerResources`).
- Gain: 150–500 ms on singleplayer world load (more with datapacks/modded recipes/tags; reasoned from parallelizing ~60 tag registries + recipe/command/advancement construction).
- Risk: Low. Output order of `PendingTags` and `RecipeMap` / `AdvancementTree` must stay deterministic by preserving input collection iteration order after parallel parse. Integrated-server/SP only; no remote packet impact.
- Proof: A/B `WorldOpenFlows.loadWorldDataBlocking` ("World resource load blocked for X ms" at `WorldOpenFlows.java:251`) on vanilla and datapack-heavy worlds.
- Ports: 1.21.11, 1.21.1, 1.20.1.

### G3-10 Parallelize `LoadedBlockModels.bake` / `ModelGroupCollector` & gate debug-only `Sets.difference` in `ModelManager`
- Where: `ModelManager#reload` (`ModelManager.java:142-148, 225-227`), `LoadedBlockModels#bake` (`LoadedBlockModels.java:42-57`), `ModelGroupCollector#build` (`ModelGroupCollector.java:25-60`)
- Problem: Inside `ModelManager.reload`:
  1. `ModelManager.java:142-148` unconditionally computes `Sets.difference(modelCache.join().keySet(), resolvedModels.models.keySet())` across thousands of model `Identifier`s even when `LOGGER.isDebugEnabled()` is false (only used for a `LOGGER.debug(...)` call!).
  2. `LoadedBlockModels.bake` (`LoadedBlockModels.java:45-56`) runs a single serial `forEach` on one thread and chains after `bakedStateResults` (`ModelManager.java:225-226`) even though `BuiltInBlockModels` only captures `bakedBlockStateModels` lazily in a `Function` lambda.
  3. `ModelGroupCollector.build` (`ModelGroupCollector.java:25-60`) iterates all ~25,000+ `BlockState`s serially on one thread and allocates `List.of(coloringValues)` + `GroupKey` for every state (even when `coloringProperties` is empty for ~95% of blocks).
- Fix: Gate with `-Dlads.fastModelBake=false`. (1) Guard `Sets.difference` in `ModelManager.java:142` with `if (LOGGER.isDebugEnabled())`. (2) Use `ParallelMapTransform.schedule` in `LoadedBlockModels.bake` and start it without blocking on `bakedStateResults` completion if `BlockModel.Unbaked.bake` only stores the `Function` (verify all `Unbaked` implementations don't call `bakedBlockStateModels.apply(...)` eagerly inside `bake()`). (3) Fast-path `ModelGroupCollector.GroupKey` when `coloringProperties.isEmpty()` (reuse `List.of()`) and parallelize group key computation.
- Thread: worker (`taskExecutor`).
- Already covered by: `TheLadsCore`'s `ModelManagerReloadMixin26` only skips pack-switch reloads; initial startup still runs full `ModelManager.reload`.
- Gain: 50–180 ms on startup `ModelManager.prepare` (reasoned from skipping `Sets.difference` + parallelizing `LoadedBlockModels` + cutting `ModelGroupCollector` allocations).
- Risk: Low. Preserves identical `Map<BlockState, BlockStateModel>` and `Object2IntMap<BlockState>` contents.
- Proof: A/B `ModelManager` prepare duration during startup and F3+T.
- Ports: 1.21.11, 1.21.1 (`ModelManager` / `ModelGroupCollector` / `Sets.difference` unguarded check).

### G3-11 Skip `NativeLibrariesBootstrap` `.dll` AV-probe file lock/sleep & eager `DEBUG_LOADER` stdout capture
- Where: `NativeLibrariesBootstrap#loadLibraries` (`NativeLibrariesBootstrap.java:64-71, 80-99`), `NativeLibrariesBootstrap#createAndCheckDirectory` (`NativeLibrariesBootstrap.java:132-181`)
- Problem: On every launch before `Stopwatch` starts (`Main.java:131`), `NativeLibrariesBootstrap.loadLibraries()` creates a random `VeryImportant<n>.dll` file in up to 3 directories (`jna.tmpdir`, LWJGL extract path, `io.netty.native.workdir`), writes bytes, calls `FileChannel.tryLock` (with 10 ms sleep retries), reads back, and deletes it. Creating and deleting `.dll`-named files in temp directories triggers Windows Defender real-time scanning on every launch. It also forces `Configuration.DEBUG_LOADER.set(true)` and installs a synchronized `CapturingPrintStream` (`TeeOutputStream` on `System.out`), and eagerly loads `vma` / `VK` even when OpenGL is configured in `options.txt`. (Note: parallelizing LWJGL library loads themselves is already noted in `00-summary.md` Tier 3 as unchecked for LWJGL thread safety.)
- Fix: Gate with `-Dlads.fastNativeBootstrap=false` (or Boost/mixin pre-`Main` hook since `loadLibraries` runs before Fabric mod init—must be a `TheLadsBoost` agent transformer or launcher patch if targeting `NativeLibrariesBootstrap` directly!). Skip `createAndCheckDirectory` write/lock/read probe (keep `Files.createDirectories` only) and skip `DEBUG_LOADER` + `CapturingPrintStream` unless `-Dlads.debugNativeLoader=true`.
- Thread: main (pre-Fabric agent/ASM hook required because `Main.main:131` runs before Fabric Loader starts mods!).
- Already covered by: `00-summary.md` Tier 3 mentions parallel native library load (02 #3); `createAndCheckDirectory` `.dll` AV-probe and `DEBUG_LOADER` capture are uncovered.
- Gain: 50–250 ms on Windows cold/warm launch (higher with Defender/AV enabled; reasoned from eliminating 3 `.dll` file-create/lock/delete cycles and `TeeOutputStream` logging).
- Risk: Low. Only skip the self-test probe if directory creation succeeds; if an actual native load fails, `loadLWJGLLibrary` still builds a crash report. Note: requires `TheLadsBoost` (instrumentation agent) rather than a Fabric Mixin because `NativeLibrariesBootstrap` runs at `Main.main:131` before Fabric initializes.
- Proof: A/B `NativeLibrariesBootstrap.loadLibraries()` wall time (`Library load time` debug log at `NativeLibrariesBootstrap.java:114`) on Windows with Defender active.
- Ports: 26.4 (26.x `NativeLibrariesBootstrap` is new; 1.21.11 and earlier do not have this class).

### G3-12 Prefetch candidate spawn chunks concurrently in `MinecraftServer.setInitialSpawn` & remove `Options.save()` double-write
- Where: `MinecraftServer#setInitialSpawn` (`MinecraftServer.java:514-531`), `Minecraft#doWorldLoad` (`Minecraft.java:2079, 2107-2118`), `Minecraft#<init>` (`Minecraft.java:443-444, 814-815`)
- Problem: Two small-to-medium serial stalls:
  1. On new singleplayer world creation (`!levelData.isInitialized()`), `MinecraftServer.setInitialSpawn` (`514-531`) loops up to 121 chunks (`Mth.square(11)`) **one chunk at a time synchronously** (`PlayerSpawnFinder.getSpawnPosInChunk`), preventing C2ME/chunk workers from generating nearby candidate chunks in parallel.
  2. `Minecraft.<init>` (`443-444`) writes all of `options.txt` synchronously (`startedCleanly:false`) and `onGameLoadFinished` (`814-815`) writes all of `options.txt` a second time (`startedCleanly:true`). Similarly `CachedUserNameToIdResolver.<init>` (`Minecraft.java:417` -> `CachedUserNameToIdResolver.java:54`) synchronously reads and GSON-parses `usercache.json` (up to 1,000 entries) on the main thread during `Minecraft.<init>` even though it is unused before entering a world.
- Fix: Gate with `-Dlads.fastInitialSpawn=false` / `-Dlads.deferUserCache=false`. (1) In `setInitialSpawn`, enqueue async `addTicketAndLoadWithRadius` futures for the inner `3×3` chunks around `spawnChunk` before scanning in exact spiral order (preserving deterministic spawn selection). (2) Load `usercache.json` asynchronously on `Util.nonCriticalIoPool()` (joining on first `get`/`add`), and store `startedCleanly` in a 1-byte marker file `.lads-startup-lock` (or flush `options.txt` asynchronously) instead of serializing all options twice on startup.
- Thread: server (`setInitialSpawn`) / main -> worker (`Util.nonCriticalIoPool()`).
- Already covered by: nobody (`C2ME` speeds up single-chunk generation steps, not `setInitialSpawn`'s serial chunk-by-chunk spiral loop).
- Gain: 50–300 ms on new world creation (`setInitialSpawn` when chunk `(0,0)` is ocean/invalid) + 15–50 ms on startup (reasoned).
- Risk: Low. Determinism check: `setInitialSpawn` MUST still scan chunks in the exact same `(xChunkOffset, zChunkOffset)` spiral order and check the exact same coordinates so the chosen spawn point is bit-identical for the same seed.
- Proof: A/B `spMs` (title-to-first-frame on new world creation across seeds with ocean spawn) + startup disk I/O trace.
- Ports: 1.21.11, 1.21.1, 1.20.1 (`setInitialSpawn` / `options.startedCleanly` / `usercache.json`).

---

## 5. Ranked Top-10 Table

| Rank | ID | Summary | Est. Gain | Risk | Effort |
|---:|---|---|---:|---|---|
| 1 | **G3-03** | Persistent SPIR-V disk cache + stage dedup + remove `ShaderManager` main-thread bounce | 0.5–2.0 s warm launch | Medium | L |
| 2 | **G3-01** | Non-blocking `userPropertiesFuture` & `profileFuture` in `Minecraft.<init>` & `Gui.buildInitialScreens` | 0.2–1.5 s+ (network-dependent) | Low | S |
| 3 | **G3-02** | Remove `Main.main` `DataFixers.optimize(TYPES_FOR_LEVEL_LIST).join()` + current-version DFU fast-path | 0.3–1.2 s cold/warm launch | Low | S |
| 4 | **G3-09** | Parallelize `TagLoader.loadTagsForExistingRegistries` & `ReloadableServerResources` on world join | 150–500 ms SP join | Low | M |
| 5 | **G3-04** | Remove duplicate `FontManager` 65k-glyph loop, move `FontSet.selectProviders` off main, cache `UnihexProvider` | 150–450 ms launch / F3+T | Low | M |
| 6 | **G3-08** | Skip redundant client `RegistryDataLoader` + `KnownPacksManager` decode in singleplayer `handleConfigurationFinished` | 100–350 ms SP join | Low | S |
| 7 | **G3-07** | Async OpenAL `SoundEngine.loadLibrary()` & `DeviceTracker.currentDevices()` off main thread | 100–400 ms launch | Medium | M |
| 8 | **G3-11** | Skip `NativeLibrariesBootstrap` `.dll` AV-probe write/lock & `DEBUG_LOADER` capture (via `TheLadsBoost`) | 50–250 ms Windows launch | Low | S |
| 9 | **G3-10** | Gate unguarded `Sets.difference` in `ModelManager`, parallelize `LoadedBlockModels` & `ModelGroupCollector` | 50–180 ms launch / F3+T | Low | M |
| 10 | **G3-05** | Pre-bake `EntityModelSet` `LayerDefinition` geometry on `taskExecutor` (`EntityRenderDispatcher` / `BlockEntityRenderDispatcher`) | 80–200 ms launch / F3+T | Medium | M |

*(G3-06 `LanguageManager` async `prepare` and G3-12 `setInitialSpawn` prefetch / `usercache.json` / `options.txt` double-save are solid S/M follow-ups just outside the top 10.)*

---

## 6. Safe to Make Async

1. **`LanguageManager` JSON parsing (`ClientLanguage.loadFrom` + `extractLanguages`)** — pure file I/O + GSON; only `Language.inject` and `reloadCallback` need the main thread (`G3-06`).
2. **`FontSet.selectProviders` (`usedProviders` + `glyphsByWidth`) & `UnihexProvider` parsing** — pure CPU `CodepointMap` / `Int2ObjectOpenHashMap` work; only `resetTextures()` touches GPU (`G3-04`).
3. **`TagLoader.loadTagsForExistingRegistries` & `ReloadableServerResources` (`RecipeManager`, `Commands.createVanilla`, `ServerAdvancementManager`)** — completely independent pure-CPU datapack parsing/indexing (`G3-09`).
4. **`CachedUserNameToIdResolver.load()` (`usercache.json`)** — pure disk JSON parse unused until world/multiplayer lookup (`G3-12`).
5. **`EntityModelSet` `LayerDefinition` baking** — pure CPU vertex/UV/box array construction when mutable `ModelPart` transforms are instantiated per renderer (`G3-05`).
6. **`Minecraft` `userPropertiesFuture` & `profileFuture` consumption** — already run on `nonCriticalIoPool()`; removing main-thread `.join()` calls in `PlayerSocialManager` and `Gui.addInitialScreens` makes startup truly async (`G3-01`).
7. **`DataFixers.optimize(TYPES_FOR_LEVEL_LIST)`** — already runs on a background thread; removing `Main.main:244` `.join()` lets it overlap with window/resource startup (`G3-02`).
8. **`LoadedBlockModels.bake` & `ModelGroupCollector.build`** — pure CPU `ModelPart` / `BlockState` grouping inside `ModelManager.prepare` (`G3-10`).
