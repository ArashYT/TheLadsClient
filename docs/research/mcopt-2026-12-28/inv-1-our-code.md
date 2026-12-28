# I1: Inventory of what the client already does for performance on MC 26.4

Research only, 2026-12-28, static reading of the worktree. No builds, no game runs. "UNVERIFIED" marks anything not checked.

Path shorthands:
- `V` = `TheLadsCore/v26_4/src/main/java/com/thelads/core/v26_2` (26.4 code lives in package `v26_2`)
- `C` = `TheLadsCore/common/src/main/java/com/thelads/core`
- `R` = `TheLadsCore/v26_4/src/main/resources`

## 0. Headlines

**Biggest gaps**
1. Against our own 26.3 profile, 26.4 ships no ModernFix, FerriteCore, More Culling, Ixeris or FasterShadowMapper (availability for 26.4 UNVERIFIED).
2. We ship no 26.4 default config for any mod (no `configureddefaults` folder for 26.4).
3. No 26.4 FPS / frame-time benchmark: `tools/ladsbench` has only `mc26_3` and `mc1_20_1`; `Run-Benchmark.ps1` points at paths that no longer exist.
4. GC is G1 only, with no other profile per hardware (tuning was ruled out by the brief).
5. `C/perf/RawMouseBatch`, `TickSampledColor`, `AsyncModScanner` have no reference in `V` or elsewhere in `C`: not wired on 26.4.
6. No persistent shader / Vulkan pipeline cache (from `perf-2026-12/06`, not implemented as far as searched: UNVERIFIED).

**Biggest own-overhead items**
1. Embedded ETF + EMF: 130 mixins, hooks on `ModelPart.render`, entity and block-entity submit, vertex consumers and `GameRenderer.render`. ETF has a pack gate and idle path (`V/embedded/etf/features/ETFManager.java:105-125`), but the `ModelPart.render` HEAD/RETURN injectors still run.
2. Total mixin volume: 703 classes in 44 configs (launch transform cost and per-call hooks).
3. `EnumValuesHook` (`V/feature/EnumValuesHook.java`) wraps Knot's mixin transformer, so every loaded class is inspected. No `-Dlads.*` kill switch, only the saved "Jasione" module setting.
4. `FarBlockEntitiesMixin`: 2 module lookups (hash lookups by string) per block entity per frame.
5. Three or more independent injectors on `EntityRenderDispatcher.shouldRender`.
6. `DynamicLightsBlockMixin` on `LightCoordsUtil.getLightCoords` (meshing hot path); lock-free, but called even when the module is off.

## 1. Mixin configs on 26.4

All 44 are listed in `R/fabric.mod.json`. Files are `R/theladscore*.mixins.json`.

| Config | Classes | Plugin / gating |
|---|---|---|
| v26_2 (main) | 244 | `MainMixinPlugin26`: always skips the 2 Rentities mixins if listed; `PlayerChunkSenderMixin26` off with c2me; `SectionDispatcher/SectionQueueMixin26` off with c2me or sodium/embeddium |
| embedded.emf | 70 | off if `entity_model_features` installed, or ETF copy inactive |
| embedded.etf | 60 | off if `entity_texture_features` installed |
| embedded.nbtac | 27 | off if original mod installed |
| embedded.immediatelyfast | 23 | off if IF installed; per-feature IF config; Apple-GPU mixin skipped off macOS |
| async | 22 | `AsyncMixinPlugin`: off with `c2me` or `async`, or module saved off. **Inert in the shipped pack (C2ME)** |
| embedded.cushions | 18 | off with `obe`; 2 meshing mixins skipped with sodium |
| jade / pvp2 | 16 / 16 | jade: embedded copy stands down when real Jade is installed |
| qol | 15 | none seen |
| dynamicfps | 12 | no plugin |
| pvp / render | 11 / 11 | render: `RenderMixinPlugin26` gates by `BuiltInRender` (Kerria / Flerovium); probe mixins always apply |
| hudextras, world | 10, 10 | none seen |
| emotes, utility | 9, 9 | none seen |
| packs, pvp3, ebe | 8 each | none seen |
| ladsapiui | 7 | none seen |
| particlecore | 6 | off if `particlecore` / `particle-core` installed; quad render-state mixin skipped with sodium |
| quit, quickpack, controlling, entityculling, lod | 6 each | FastQuit plugin; quickpack `-Dlads.quickpack=false`; the rest stand down for the original mod |
| visuals, capes | 5 each | capes: original mod |
| tabtweaks, mapframes, ksyxis, playtime, mgworld | 4 each | ksyxis also checks `ladssmp` |
| food, screenshots, lazyai, fixbookgui, input | 3 each | screenshots off with screenshot_viewer / decentscreenshot; lazyai client only |
| flashback, clumps, hoveringhotbar | 2 each | flashback needs `flashback` loaded |
| serverpingerfixer, fastipping | 1 each | original mod |

**Count:** 703 listed. On the shipped 26.4 set the plugins skip at least async 22, section/chunk-sender 3, cushions 2, particlecore 1 and IF Apple 1, plus IF features that are off by default. So about 670 or fewer apply (exact applied number UNVERIFIED, needs a boot log).

Every embedded copy can also be stood down with `-Dthelads.embeddedOff=<modid,...>` (`V/embedded/EmbeddedMods.java`).

## 2. Performance mixins

"on" = default on. "module" = toggle in the Lads menu, no `-D` switch (the brief requires a `-Dlads.<name>` switch for new work).

### Launch, packs, reload (`V/mixin`, `V/feature/packs/mixin`, `V/embedded/quickpack`)

| Mixin | Target#method | What | Kill switch | Default / gate |
|---|---|---|---|---|
| PathPackResourcesMixin26 | PathPackResources#getNamespaces, getResource, listResources, close | pack file index | `lads.zipIndexCache` / `packDiscoveryCache` (exact mapping UNVERIFIED) | on |
| MultiPackResourceManagerMixin26 | MultiPackResourceManager#<init> | namespace/pack mask | `lads.packAssetMask` | on |
| Minecraft/SoundManager/ShaderManager/LanguageManager/FontManager/AtlasManager/ModelManager ReloadMixin26 | reload / prepare / apply | PackAssetMask: skip reloaders a pack swap does not touch | `lads.packAssetMask` | on |
| SpriteLoaderParallelMipmapMixin | SpriteLoader#stitch | parallel mipmaps | `lads.parallelMipmaps` | on |
| DownloadQueueParallelMixin | DownloadQueue#runDownload | parallel server-pack download | `lads.parallelpacks` | on |
| ServerPackManagerMixin (+ ServerPackDataMixin, DownloadedPackSourceMixin, JsonEventLogLockMixin) | ServerPackManager#updateDownloads, triggerReloadIfNeeded | same-SHA pack skip / coalesce | `lads.sameShaPackSkip`, `lads.sameShaPackCoalesceMs` | on |
| PackSelectionScreenIconMixin | PackSelectionScreen#getPackIcon, reload, init, onClose | fast pack screen | `lads.fastpackscreen` | on |
| quickpack (FilePackResources*, SharedZipFileAccess, Gui, LoadingOverlay) | zip pack access | embedded Quick Pack | `lads.quickpack` | on |
| LevelLoadTrackerFastCloseMixin | LevelLoadTracker#isLevelReady etc. | closes loading screen sooner | none found | on |
| ksyxis (4) | MinecraftServer#prepareLevels, PrepareSpawnTask | skips spawn chunk wait | embeddedOff | on |
| quit (6) | shutdown / world save | FastQuit | `lads.fastquit` | on |
| (preLaunch) EnumValuesHook | Knot transformer wrap | cached `Enum.values()` (Jasione remake) | module "Jasione" | on; off with jasione / extensibleenums |
| (preLaunch) AsyncLogging | log4j root appenders | async logging | none | on; off with asynclogger |

### Chunks, world, lighting, server thread

| Mixin | Target#method | What | Kill switch | Default / gate |
|---|---|---|---|---|
| ClientLevelLightPollMixin | ClientLevel#pollLightUpdates | time-budgeted light drain | `lads.budgetedLightPoll`, `lads.lightPollBudgetMs` | on |
| ChunkGeneratorFeatureCacheMixin | ChunkGenerator#applyBiomeDecoration | feature-order cache | `lads.wg.featureCache` | on |
| HeightmapFastPrimeMixin | Heightmap#primeHeightmaps | fast priming | `lads.wg.fastHeightmap` | on |
| MaterialRuleContextPool / NoiseBasedChunkGeneratorPool / PrefillableDensityGetterPool | buildTerrain, getMinSurfaceLevel, prefillIfNeeded | object pooling | `lads.wg.materialPool` | on |
| SectionDispatcherMixin26 / SectionQueueMixin26 | SectionRenderDispatcher#setCameraPosition / SectionTaskDynamicQueue#poll | chunk priority | `lads.chunkPriority` | **inert** (sodium, c2me) |
| PlayerChunkSenderMixin26 | PlayerChunkSender#sendNextChunks | chunk send order | `lads.chunkPriority` (UNVERIFIED) | **inert** (c2me) |
| async (22) | ChunkMap, Entity, Level, Mob, PathNavigation, PoiManager ... | async mob ticking | module "Async" | **inert** (c2me) |
| lazyai (3) | Mob, PathNavigation, Sensor#tick | throttles AI (changes game logic: check against the brief) | embeddedOff | on, client environment |
| Smooth{Client,Entity,Server}Mixin26 | Minecraft#tick, ServerEntity#sendChanges, MinecraftServer#tickServer | Smooth Singleplayer | `lads.smoothsp` | on; private SP only; stands down for smooth_singleplayer / smooth_animations |

### Network

| Mixin | Target#method | What | Kill switch | Default / gate |
|---|---|---|---|---|
| ConnectionActivityMixin | Connection#channelActive | TCP_NODELAY, keepalive, TOS | `lads.connTuning` | on |
| same | Connection#channelActive | Netty FlushConsolidationHandler | `lads.flushBatch` | not with krypton, not on LocalChannel, gated by server rules |
| same | Connection#channelRead0 | stores last packet time | none | on (volatile write only) |
| fastipping, serverpingerfixer | AddressResolver, server pinger | faster ping/connect | embeddedOff | on |
| PacketDecodeGuardMixin | PacketDecoder#decode | crash guard, not a speed feature | none | on |

### Render, entities, particles, GUI

| Mixin | Target#method | What | Kill switch | Default / gate |
|---|---|---|---|---|
| entityculling (6) | EntityRenderDispatcher#shouldRender, BlockEntityRenderDispatcher#tryExtractRenderState, LevelExtractor#extract | async occlusion culling (`V/embedded/entityculling`) | module | stands down for the mod |
| FarBlockEntitiesMixin | BlockEntityRenderer#shouldRender | longer BE distance (adds work) | module | |
| ebe (8) | ModelManager#loadModels/apply, BlockEntityRenderDispatcher#tryExtractRenderState, LevelRenderer#render | chests etc. baked into chunk mesh | `lads.ebe` | on |
| cushions (18) | SectionCompiler#compile, LevelExtractor#frame, ServerLevel#tick, SodiumChunkMeshMixin | cushions baked into mesh | embeddedOff | on; off with obe |
| ItemFeatureRendererCullMixin, ProjectionCullMixin, RenderSystemCullMixin | ItemFeatureRenderer#buildGroup, prepareMainSubmit; RenderSystem#setProjectionMatrix | item back-face cull (Flerovium remake) | `lads.flerovium` | on; off with real mod |
| TextureAtlasAnimationMixin, AnimationState* | TextureAtlas#cycleAnimationFrames, uploadAnimationFrames | cheaper texture animation (Kerria remake) | `lads.kerria` | on; off with real mod |
| SodiumAnimateAllMixin | TextureAtlas#cycle/uploadAnimationFrames | server rule overrides Sodium "animate only visible" (adds work) | server rule | off unless rule (`C/client/ladsapi/SodiumAnimation.java`) |
| immediatelyfast (23) | GlCommandEncoder, GlSurface, GuiRenderer, Font, sign, map atlas | IF 9 active features on 26.4 | IF config / embeddedOff | on |
| particlecore (6) | ParticleEngine#createParticle, extract; SingleQuadParticle#extract; Particle#getLightCoords | particle culling/light cache | module / embeddedOff | |
| mapframes (4) | ItemFrameRenderer#extractRenderState, submit; ClientPacketListener#handleMapItemData | skip hidden map frames | `lads.mapframes`, `lads.mapFrameOpacityCache` | on; off with fastimageframe |
| PlayerLod (5 lod mixins) | AvatarRenderer#extractRenderState, submitNameDisplay; layer submits | player LOD | `lads.playerlod` | off with xenon |
| RentitiesLevelRenderer / ModelFeature | - | entity renderer | `lads.rentities*` | **disabled on 26.4** |
| DisplayEntityCullingMixin | Display#updateCulling | culling box for display entities | none | on |
| FontWidthCacheMixin, FontMetricsMixin | Font#width, FontManager#reload | 4096-slot width cache | `lads.fontWidthCache` | on |
| AsyncChatMixin26, WrapComponentsMixin26 | ChatComponent#addMessage, ComponentRenderUtils#wrapComponents | chat off-thread | `lads.asyncChat` | on (UNVERIFIED) |
| GuiHudCapMixin, GuiRendererHudTextureMixin, GuiRenderStateCaptureMixin | Gui#extractRenderState, GuiRenderer#render/draw | HUD rate cap + HUD framebuffer (`V/feature/HudTexture.java`) | `lads.hudTexture` | on |
| WindowMinimizedPollMixin | GameRenderer#extractWindow | cheaper minimised poll | `lads.minimizedPoll` | on |
| RenderScaleMixin | GameRenderer#render | render scale | module | |
| dynamicfps (12) | Minecraft#renderFrame and others | lower FPS when unfocused / idle | module | |
| XaeroWorldMapPace/Gate, XaeroMinimapHudPass, XaeroConfigMemo | Xaero internals, Gui#setScreen | paces and memoises Xaero work | `lads.xaeroMapPace`, `lads.xaeroConfigMemo` | on, Xaero present |
| InputLatencyMixins26 | RenderSystem#pollEvents, renderFrame | input latency (reflex remake) | `lads.reflex`, `lads.reflexFast` | |

### Non-mixin perf features

| Feature | Where | Switch / gate |
|---|---|---|
| MemoryGuard: every 30 s, trims caches above 85% heap, at most once per 2 min | `C/perf/MemoryGuard.java`, END_CLIENT_TICK | `lads.memoryGuard`, `lads.memoryguard.threshold` |
| MMCSS "Games" thread registration | `C/perf/MmcssBoost.java`, `V/render/Render26.java:17` | `lads.mmcss`; off with windows-priority-boost |
| FramePacer / LowLatencyTuner / PreciseWait | `C/perf`, module "Low Latency" | module |
| Raw input SDL hint | `V/feature/NativeQualityOfLife.rawInput()` | module Input Optimizer |
| Wait for background pool on close (crash fix) | `ClientTickMixin` | none |

## 3. Per-frame and per-tick cost of our code

This lists the hooks found on hot methods. Bodies were read only where a note says so. No timing was measured.

### Per frame

| Target | Ours | Note |
|---|---|---|
| Minecraft#renderFrame | dynamicfps wrap, BetterF3 GPU timing, input latency | cost UNVERIFIED |
| RenderSystem#pollEvents / renderFrame | InputLatencyMixins26 | |
| GameRenderer#render / extract | RenderScaleMixin (WrapMethod, try block every frame), WindowMinimizedPoll, ETF `stackVerifyEmpty`, EMF, GameRendererProbeMixin (4 injects) | probe is idle: `RenderQa.phaseStart` returns unless recording, `ShowcaseDirector26` unless active. QA code still ships in the hot path |
| Hud / Gui#extractRenderState | many separate injectors (GuiMixin, POV HUD, crosshair, signal loss, kill banner, dialog, food, boss bar ...), HUD cap, HudManager widgets | HUD draw capped and cached by `HudTexture`; HudManager per-build anchor lookups remain (perf-2026-12/06) |
| Camera#calculateFov, lightmap extract | Zoom, Fullbright | small |
| BakedSheetGlyph#renderChar | nametag shadow depth | per glyph |
| LevelRenderer / LevelExtractor | entityculling extract, emote body, cushions, ebe, ETF submitEntities, `COLLECT_SUBMITS` listeners (PvpVisuals26, Qol26 chunk borders + schematic, minigame world) | the listeners run when their module is off and must early-return (UNVERIFIED) |
| EntityRenderDispatcher#shouldRender | main mixin, PVP mixin, entityculling; ETF/EMF on submit | per entity; 3+ stacked injectors |
| BlockEntityRenderer#shouldRender | FarBlockEntities | 2 lookups by string per BE; `isEnabled` itself is epoch cached (`C/config/Module.java`), so the old string scan is fixed |
| AvatarRenderer#extractRenderState | AvatarRendererMixin, old animations, PlayerLod, emotes | per player |
| ModelPart#render | ETF depth counter HEAD/RETURN, EMF | per model part; allocation on the emissive path only |
| LightCoordsUtil#getLightCoords | dynamic lights | very hot in meshing; `DynamicLights.WORLD.at` lock-free |
| TextureAtlas#cycle/upload | Kerria, SodiumAnimateAll | |

### Per tick (client 20 Hz unless noted)

| Hook | Runs |
|---|---|
| Minecraft#tick HEAD/TAIL (`V/mixin/ClientTickMixin.java`) | NativeMenuKey, NativeFeatures (PvpView26 ...), NativeQualityOfLife (HUD info, stack refill, minecart camera, narrator, minimap, `Raised26.titleProbe`, paper doll, kill banner, raw input, shulker, Discord), vertical bob, old animations |
| `TheLadsCoreClient26.java:119` END_CLIENT_TICK | MemoryGuard, LadsGameBridge, Nicknames, catalog export check, `LogProbe.tick` |
| Other Fabric tick listeners | about 25 registrations: ChatTweaks26, DynamicLights (scan), ItemPhysics, ParticleCore, Hypixel, ServerOptions, Qol26, Utility26, HudExtras26, PvpVisuals26 (two classes register), Spectate26, emotes, cushions tracker, clumps, play time, hovering hotbar, screenshots, LadsApiUi26; QA-only ones (showcase, world verification, hash test) mostly gated |
| MinecraftServer#tickServer | Smooth Singleplayer; minecraft-gameplay mixins (not audited) |
| ServerLevel#tick | cushions |
| Connection#channelRead0 | one volatile write |
| ClientPacketListener handlers | kill banner packets, damage tilt, shulker, map frames, dynamic-light explosion |

Flags: module lookups are by string (`NativeQualityOfLife.module()` uses a ConcurrentHashMap), used all over tick and frame paths. `PlayerLod.standDownReason()` calls a `synchronized` init (`C/perf/PlayerLod.java:41-53`). Entity culling `exempt()` is still per entity per frame (`V/embedded/entityculling/EntityCulling.java`). No allocation profile was taken, so allocation flags are UNVERIFIED beyond the above.

## 4. TheLadsBoost (`TheLadsBoost/`, from README; Java sources not read)

| Item | Detail |
|---|---|
| Added by | `TheLadsLauncher/Services/StartupBoost.cs`, only when the jar matches `JarSha256`; versions 26.4, 26.3, 1.21.11, 1.21.1, 1.20.1, 1.8.9 |
| Does | post-mixin class cache (`KnotClassDelegate`, 1.8.9 `RfbPatcher`); background class preload without init in recorded order; gating of late mixin configs |
| Key | Java/VM version, mixin configs in `config/`, salt, agent version, all class-path and mods jars. Any jar change drops the cache; launcher seeds caches (`LADS_BOOST_SEED`, `LADS_BOOST_PER_JAR`) |
| Off | `-Dlads.boost=false`, file `off`, setting `StartupBoost=false`, `LADS_BOOST=0` |
| Limits | no generated classes; mixin plugin decisions replayed; Knot classes only; no resources / models / heap objects; `preloadCachedOnly` required or it deadlocks |
| Could extend to (ideas, UNVERIFIED) | earlier preload trigger, more preload threads, shader/SPIR-V and pipeline cache, resource-index / model-bake cache, finer invalidation |

JDK AOT cache was tested 2026-11-22 and not shipped.

## 5. Launcher (`TheLadsLauncher/`)

**Default 26.4 flag line** (Windows, Java 25; `Services/LaunchService.cs:521-649`, `EnsureSecurityJvmArguments` + `BuildOptimizedJvmArguments`):

```
-XX:+DisableExplicitGC -XX:+DisableAttachMechanism -XX:+IgnoreUnrecognizedVMOptions -XX:+UnlockExperimentalVMOptions -XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40 -XX:MaxGCPauseMillis=50 -XX:ReservedCodeCacheSize=512m -XX:-UsePerfData -XX:+UseCompactObjectHeaders -Doshi.os.windows.eventlog=
```

Plus: `-Xmx` / `-Xms`, the Boost `-javaagent`, loading colour properties, crash `-XX:OnError`, pack properties.

| Area | Behaviour |
|---|---|
| Max heap | `settings.MaxRamMb` or 4096; recommended: up to 8 GB PC = half, else 4 + (GB - 8) / 4, clamped 2..8 GB (`LauncherSettings.cs:198-204`) |
| Initial heap | `min(max, max(configured min, 2048))` MB (`LaunchService.cs:653`); min default 512 |
| GC | G1 only |
| Priority | AboveNormal while loading (cap 120 s), then Normal (`Services/GameSession.cs`); launcher lowers itself from High/Realtime |
| Caches | cached natives dir; `FileHashCache` for mod and Boost hashes; shared Minecraft assets hard-linked (`SharedAssets.cs`); Boost seed cache |
| Cleanup | deletes stray `*appcds-jdk*.jsa`; no CDS / AOT of our own |
| Not done | no large pages, no affinity, no `-XX:+AlwaysPreTouch`, no ZGC |

## 6. Shipped 26.4 mods (`game-mods/26.4/client-mods.json`, 27)

| Perf mod | Version | Config we ship or force |
|---|---|---|
| Sodium | 0.9.4 | none shipped; server rule can override "animate only visible textures" |
| Sodium Extra | 0.9.9 | none |
| Lithium | 0.27.1 | none |
| C2ME | 0.4.2-alpha.0.159 | none |
| ScalableLux | 0.3.0-alpha.0.10 | none |
| BadOptimizations | 3.0.2 | none |
| FramePacer | 1.2.1 | none |
| Better Render Distance | 1.2.3 | none |
| Iris | 1.12.5 | jar suspended by the launcher when shaders are off (`Services/GraphicsRenderer.cs`; 26.4 behaviour UNVERIFIED) |

Features each mod has off by default were **not checked** (mod jars not opened). `GameOptionsService.cs` and `ClientModInstaller.cs` match the search for video / mod option names; whether they force any 26.4 value is UNVERIFIED.

Others: Architectury, Balm, Better Statistics Screen, Euphoria Patches, Fabric API, Fabric Language Kotlin, Flashback, Fzzy Config, Mod Menu, Modpack Core Essentials, Reese's Sodium Options, Resourcify, Simple Voice Chat, 3D Skin Layers, TCDCommons, Xaero Minimap + World Map, YACL.

### Gap against other profiles (`retired` = we replaced it with embedded code)

| Perf mod | 26.4 | 26.3 | 1.21.11 | 1.21.1 | 1.20.1 |
|---|---|---|---|---|---|
| ModernFix (with our `modernfix-mixins.properties`) | **no** | 5.27.21 | 5.26.3 | 5.25.1 | 5.25.2 |
| FerriteCore | **no** | 9.0.0 | 8.2.0 | 7.0.3 | 6.0.1 |
| More Culling | **no** | 1.9.1 | 1.6.2 | 1.0.11 | 0.24.6 |
| Ixeris | **no** | 4.7.1 | 4.7.1 | 4.7.1 | 4.7.1 |
| FasterShadowMapper | **no** | 1.0.7 | 1.0.2 | 1.0.5 | 1.0.6 |
| Bobby | no | no | no | yes | yes |
| Indium | no | no | no | no | yes |
| ImmediatelyFast, EntityCulling | embedded | embedded | embedded | embedded | not in list |
| C2ME, Lithium, Sodium | yes | yes | yes | yes | yes |
| ScalableLux | yes | no | yes | yes | no |
| BadOptimizations | yes | yes | yes | yes | yes |

Krypton, Noisium and Jasione are in none of these lists (flush batching and Jasione are our own remakes).

`perf-2026-12/07-results.md` says its 26.4 test instance had FerriteCore. It is not in the current shipped list: confirm before relying on those numbers.

## 7. Benchmark and QA tooling

| Tool | Run | Output | 26.4 use |
|---|---|---|---|
| `tools/ladsbench` | `bench.ps1 -Configs .. -Rounds 3 -Seconds 20 -Scenes settle,spawn,hudoff,entities,fly [-Jfr] [-JvmExtra ..]`; `python -I report.py <dir>` | JSON per run; table of avg FPS, 1% low, p99 ms, startup s, join s, GC | **no 26.4 module**; porting `mc26_3` is the shortest route |
| `tools/ladsbench/JfrAttr.java` | on a `.jfr` | sample attribution | version independent (UNVERIFIED) |
| In-mod `RenderProbe26` + `C/perf/RenderQa(.Pack)` | QA capture | frame phase times, screenshots | yes |
| `C/perf/LatencyMeter`, `InputLatencyQa` | QA switches | input latency | yes |
| `V/world/WorldGenHashTest26` | `-Dlads.wg.hashTest=<out>` (`hashBaseline`, `hashSeeds`) | chunk hashes, mismatches, `totalGenMs` | yes; use as the worldgen identity gate |
| `TheLadsLauncher.Verification` | exe `<version> <repoRoot> [--title\|--settings\|--pack-smoke]`, also `--modpack`, `--external`, `--parse-log` | sandbox launch under `artifacts/verification` | yes; used with `07-results` A/B |
| `perf-2026-12/07-results.md` | manual A/B with kill-switch flag sets on cyrax-pc | launch-to-title, pack load, SP first frame, worldgen ms | baseline: -7.8 s launch with all on + warm Boost |
| `tools/pack-qa-sweep` | `run.ps1` | crash/hang sweep, not perf | 1.21.1 pack |
| `Run-Benchmark.ps1` | dev `runClient` | `benchmark_results.json` | **stale**: `TheLadsCore/run` and `src/main/resources` do not exist |
| `Run-E2ETests.ps1`, `tests/` | gradle tests / Python tiers 1-4 | pass/fail only | no timing |

## 8. Do not re-propose (already present)

Parallel mipmaps, PackAssetMask, same-SHA pack skip, parallel pack download, pack discovery / zip index caches, Quick Pack, fast pack screen, budgeted light poll, worldgen feature cache / pooling / fast heightmap, font width cache, HUD framebuffer cache, map frame culling, entity culling, baked block entities, embedded ImmediatelyFast, ParticleCore, Flerovium / Kerria remakes, connection tuning, flush batching, async chat and logging, cached `Enum.values()`, MMCSS, frame pacer, FastQuit, spawn-wait skip, module epoch cache, MemoryGuard, Smooth Singleplayer, Boost class cache + preload, OSHI event-log flag, compact object headers.
