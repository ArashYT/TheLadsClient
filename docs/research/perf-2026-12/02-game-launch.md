# 02 - Game launch (Play click to title screen), MC 26.4

Research only, no code changed, gradle not run. Marks: [V] verified in code or memory notes, [G] guess, needs measuring.
MC 26.4 was decompiled with CFR from the Loom merged jar (no sources jar). Extracted to `%TEMP%\lads-research-launch`.

## 1. Prior measurements

| Date, rig | What | Result |
|---|---|---|
| 11-16, Legion, 26.3 | Launcher prep before java start, with FileHashCache | 2.0 s to 0.7 s [V] |
| 11-16 | 26.3 timeline | bootstrap done 14 s, reload 20-23 s, title ~22 s. Main: ~5 s mixin transforms, ~3.4 s Blocks initCache, ~0.7 s DataFixers, ~0.5 s ViaFabricPlus preload. Render thread: 14-20 s of ~45 mods' init, no single hotspot [V] |
| 11-16 | Parallel initCache | ruled out on 26.3 because FerriteCore shares non-thread-safe fastutil maps [V] |
| 11-11 | Heap and GC flag sets (Xms 512m vs 2048m, StringDedup, G1NewSize) | 29.6 vs 29.7 s, no-op [V] |
| 11-11, 11-16 | ModernFix tuning, `-XX:-BytecodeVerificationRemote`, Defender exclusions | no-op or not usable on JDK 25 [V] |
| 11-20, cyrax, 26.3 | Boost agent (post-mixin class cache) | 39.9 to 33.8 s; cache + preload thread ~31.4 s [V] |
| 11-20 | JDK 25 AOT cache | -3.7 s, but 231-264 s training, ~250 MB per PC/JDK/classpath, needs clean exit; hung with the agent. Not shipped [V] |
| 11-20 | `-Doshi.os.windows.eventlog=` | -1.9 s (CrashReport.preload reads the Windows event log, 4.3 s on a PC with 5 days uptime) [V] |
| 11-22 | Boost shipped for 26.3, 1.20.1, 1.8.9 | warm -17%, -41%, -30% [V] |
| 11-30 | Shared assets | win on install, not launch [V] |

No 26.4 timing exists: `launcher_debug.txt` on this PC has no `[Launch timing]` lines and there is no 26.4 `latest.log`. Every 26.4 gain below is extrapolated from 26.3.

Already done, so not ideas: quickpack `removeLoadingOverlayFadeOut` removes the 2 s overlay fade; Ksyxis removes the 500 ms world-load delay; `PackAssetMask` reload skips apply only to pack-switch reloads; silent MSA login starts in parallel; natives dir reused via `.lads-natives-ok`; Java major read from the `release` file; FileHashCache covers bundled mods, client mods and mod inventory; QuickLaunch skips asset verification.

## 2. Launcher-side launch path

Source: `TheLadsLauncher/MainWindow.axaml.cs` (about lines 5315-5730), `Services/LaunchService.cs` (505-640), `Services/StartupBoost.cs`.

Serial awaited steps, each logged with `Mark(step)` as `[Launch timing]`: shared content, EnsureJava, packwiz, GraphicsRenderer.PrepareAsync, BundledModInstaller, InstallClientMods, (OptiFine, Forge only), ModInventory.BuildAsync, SignIn, start prep. [V]

Findings:
- All steps are warm-cache cheap, ~0.7 s total on 26.3 [V]. Parallelizing them (java check, bundled mods, client mods, inventory are independent) could save ~0.3-0.5 s [G]. Risk moderate (shared mod dir writes). Low priority.
- Agent jar SHA-256 is recomputed each launch (`StartupBoost.cs`, `JarSha256`). Tiny, but route it through FileHashCache [G, <20 ms].
- JVM flags (`BuildOptimizedJvmArguments`): G1, `ParallelRefProcEnabled`, `G1NewSizePercent=30`, `MaxGCPauseMillis=50`, `ReservedCodeCacheSize=512m`, `-XX:-UsePerfData`, `UseCompactObjectHeaders` (Java 25). Heap/GC tuning is a proven no-op. No `-Xshare` flag is added for Java 17+, so the default CDS archive is used; whether it still maps with COH on is unchecked [G]. Check with `-Xlog:cds` once.
- Process stdout is parsed line by line into the splash and log. Cheap [G].

## 3. TheLadsBoost

Source: `TheLadsBoost/src/.../BoostHooks.java` (computeKey ~155, lookup ~283), `KnotPatcher.java`.

What it caches [V]: the output of `KnotClassDelegate.getPostMixinClassByteArray(String,boolean)`. Hit returns stored post-mixin bytes, miss runs the original and stores. Format LBC2: `cache.idx` + mmap'd `cache-<millis>.dat`, CRC32 per entry. A preload daemon (min(4, cores/2) threads) calls `Class.forName(name,false,knotLoader)` for recorded classes when `net.minecraft.client.main.Main` loads, cached-only.

Invalidation [V]: one SHA-256 over java.version, vm.version, every classpath entry (path, size, mtime), game jar, every file in mods dir (path, size, mtime), mixin-ish config content hash, salt, `agent=5`. Any change drops the whole cache. Flush at 90 s or shutdown; a `pending` file marks a crashed run. Every start walks the mods dir for the key.

Left on the table:
1. Mixin config parse + prepare is not skipped. Core has 678 mixin classes in 46 configs; on 26.3 the ~5 s of transforms is mostly class transform, but config prepare still runs at the normal time [V that it runs, G on its size].
2. All-or-nothing key: updating one mod (Fabric API, Sodium, a Core release) means a fully cold next launch (~+8 s). First launch after each update is cold for every user [V].
3. Cache is built on the user's machine. Nothing is seeded at install/update time.
4. No parallel `defineClass`; no jar index or zip-open cache; classes referencing `/generated/` and other loaders' classes are skipped; late Mixin configs cause misses.
5. AOT (JEP 483/514/515 on JDK 25): -3.7 s alone, Boost warm beats AOT, AOT + Boost not better than Boost alone (README). Knot-loaded classes are the blocker. Leyden status beyond JDK 25 is background knowledge only [G].

## 4. MC 26.4 startup, stage by stage

Order, from decompiled `Main.main` and `Minecraft.<init>` [V]. "Main" = main thread.

| # | Stage | Thread | Blocks? | Defer / parallel / cache / skip |
|---|---|---|---|---|
| 1 | `SharedConstants.tryDetectVersion`, JOpt | main | tiny | none |
| 2 | `NativeLibrariesBootstrap.loadLibraries()` (new in 26.4): probe-lock files in jna/lwjgl/netty dirs, then LWJGL system, Vulkan, SDL, OpenGL, OpenAL, STB, freetype, shaderc, spvc (+vma). List is `Collections.shuffle`d, so order-independent | main, serial | yes | parallel load [G] |
| 3 | `DataFixers.optimize(...)`: `DataFixers.<clinit>` (builder, addFixers, build) on main, then optimize on a priority-1 daemon thread | main + bg | clinit ~0.7 s on 26.3 | start clinit earlier on a bg thread [G] |
| 4 | `CrashReport.preload()`: `MemoryReserve.allocate` + building a full friendly report (SystemReport, oshi, event log) | main | 1.9-4.3 s on Windows | skip event log, or run async [V for flag on 26.3] |
| 5 | `Bootstrap.bootStrap`: registries, then `Blocks.<clinit>` ending with the loop `block.getStateDefinition().getPossibleStates()` -> `Block.BLOCK_STATE_REGISTRY.add(state); state.initCache();` | main | ~3.4 s on 26.3 | split serial registry add from parallel initCache [G] |
| 6 | `ClientBootstrap`, `Bootstrap.validate`, GameConfig, `Util.startTimerHackThread`, `dataFixerOptimization.join()` | main | join is a barrier | none |
| 7 | `new Minecraft`: pack repositories, services discovery, Options (options.txt), graphics backend loop (`loadLibrary`, `createDevice`), `new Window` (SDL), icon, surface | main | window + device creation | little; driver bound |
| 8 | Reload listeners registered, `loadCriticalShaders()` (`GameRenderer.preloadUiShader`), GameRenderer, LevelRenderer, Gui, Realms, telemetry, profile keys (async futures on nonCriticalIoPool for profile and user properties) | main | shader compile | persistent shader cache, G |
| 9 | `createReload(backgroundExecutor, ...)`: ModelManager is mostly `supplyAsync` on the task executor; ShaderManager `compilePipelines` compiles async on taskExecutor and only `finishCompile` runs on the reload (render) executor; atlas stitch async | bg + render | 2-3 s on 26.3 | already parallel |
| 10 | `LoadingOverlay`, `showWindow`, first `renderFrame`, title via `onGameLoadFinished` | main | fade already removed by quickpack | none |

Mod init (render thread) is the largest chunk on 26.3 (14-20 s of ~45 mods). 26.4 ships only 25 mods in `game-mods/26.4/client-mods.json` (Architectury, BadOptimizations, Balm, Better Render Distance, Better Statistics Screen, C2ME, Euphoria Patches, Fabric API, Fabric Language Kotlin, Flashback, FramePacer, Fzzy Config, Iris, Lithium, Mod Menu, Modpack Core Essentials, Reese's Sodium Options, Resourcify, Simple Voice Chat, Sodium, Sodium Extra, TCDCommons API, Xaero's Minimap, Xaero's World Map, YACL). Not present on 26.4: ModernFix, FerriteCore, ViaFabricPlus, Jasione, Ixeris, MoreCulling, Continuity, JEI, Cloth Config. So the 26.3 profile (ViaFabricPlus 0.8 s, Jasione 0.5 s) does not carry over, and the 26.4 mod-init total is probably lower [G]. Core embeds many mods (EMF 70 mixins, ETF 60, ImmediatelyFast, NBTac, Cushions, Jade, EntityCulling) so Core is still the biggest mixin source [V].

Existing startup mixins in v26_4 (no duplicates to propose): `LadsPreLaunch` (AsyncLogging, EnumValuesHook), Ksyxis MinecraftMixin, quickpack LoadingOverlayMixin, Lads LoadingOverlayMixin skin, Shader/Sound/MinecraftReloadMixin26 (pack-switch only), EbeModelManagerMixin, dynamicfps LoadingOverlayMixin, emf/etf reload hooks. None touch DataFixers, Bootstrap, NativeLibrariesBootstrap, CrashReport or initCache. [V]

## 5. Ranked ideas

Gain column = estimate for the cyrax/Legion title time; all unmeasured on 26.4.

### 1. Seed or share the Boost cache, and key it per jar (verified gap, large)
- Where: `BoostHooks.computeKey` (line ~155) hashes the entire mods dir and classpath into one key; any change invalidates everything.
- Why slow: every update (any mod, Fabric API, Core) makes the next launch cold, about +8 s on 26.3 (33.8 vs 41-42 s). 26.4 is already in `StartupBoost.Versions`, but its warm gain is unmeasured.
- Change: (a) per-entry validation keyed on the class's source jar (size+mtime or hash) rather than one global key, so unchanged jars stay warm; (b) after an update, optionally prewarm in the launcher by running a headless boot once at install time, or ship a cache built in CI per release for the exact shipped jar set (needs identical mod files and JDK).
- Gain: 0 s on warm launches; avoids ~8 s on first launch after every update. Biggest for users, since most launches after updates are cold [G on frequency].
- Measure: Legion harness, 26.4, launch cold, warm, then touch one mod jar and relaunch; compare title time.
- Risk: medium (stale bytes if a dependent class changes, mixin targets from another jar). Needs per-class dependency tracking or conservative whole-group invalidation. [guess on design]

### 2. Disable the oshi event-log read in CrashReport.preload
- Where: `net.minecraft.client.main.Main` calls `CrashReport.preload()`, which builds a full report via SystemReport/oshi on main, before Bootstrap.
- Change: add `-Doshi.os.windows.eventlog=` to JVM args in `LaunchService.BuildOptimizedJvmArguments` (Windows only, Java 25).
- Gain: -1.9 s measured on 26.3 cyrax; up to 4.3 s on long-uptime PCs [V on 26.3, G on 26.4 since oshi version in 26.4 not rechecked].
- Measure: A/B 5 runs each on Legion, 26.4; check `latest.log` for oshi lines.
- Risk: very low. Only crash-report system info loses event-log entries. Anti-ban neutral.

### 3. Parallelize `NativeLibrariesBootstrap` library loading
- Where: 26.4 `NativeLibrariesBootstrap.loadLibraries()` loads SDL, OpenGL, OpenAL, STB, freetype, shaderc, spvc serially on main in shuffled order via `loadLWJGLLibrary(stopCapturing, name, loader)`.
- Why slow: each is a native extract-plus-load; shaderc and spvc are big. Order is already randomized by vanilla, so independence is designed in.
- Change: in `LadsPreLaunch`, start a daemon thread that loads those same libraries through the same LWJGL `Library.loadSystem` path so the main-thread call finds them loaded; or a mixin wrapping the entries loop in a parallel stream.
- Gain: 0.3-1 s [G].
- Measure: add timing around the call (vanilla logs `Library load time`; check), harness 5x A/B.
- Risk: medium. LWJGL `Library` static init and `Configuration` state are not documented thread-safe. Verify the loader class and the stopCapturing handshake first.

### 4. Parallel `initCache` for block states
- Where, decompiled `Blocks.<clinit>`:
```
for (Block block : BuiltInRegistries.BLOCK) {
    for (BlockState state : block.getStateDefinition().getPossibleStates()) {
        Block.BLOCK_STATE_REGISTRY.add(state);
        state.initCache();
    }
}
```
  `initCache` does getFluidState, isRandomlyTicking, `new Cache(...)`, calculateSolid, occlusionShape, 6 face shapes, light dampening. The `add` must stay serial (id assignment).
- Why slow: ~3.4 s on 26.3 on the main thread, single-core.
- Change: mixin redirect that does the `add` loop first, then runs `initCache` over states in a ForkJoin pool of N-1 threads and joins before Bootstrap proceeds.
- Gain: up to ~2 s on 8+ cores [G].
- Blocker removed: the 26.3 rule-out was FerriteCore's shared fastutil maps. FerriteCore is not in the 26.4 mod list, but vanilla `Shapes` / `VoxelShape` caches (`Shapes.join`, occlusion shape cache) and Lithium's shape mixins must be checked for thread safety, and results must stay deterministic or collisions differ (ban/anti-ban risk noted in memory).
- Measure: harness; plus a hash of all state collision shapes dumped before/after to prove identical.
- Risk: high until the shape-cache audit is done.

### 5. Start `DataFixers.<clinit>` early on a background thread
- Where: `Main.main` calls `DataFixers.optimize(DataFixTypes.TYPES_FOR_LEVEL_LIST)`; the static init (builder, addFixers, build) runs on main before Bootstrap; only `optimize` is async.
- Change: in `LadsPreLaunch` (runs before Main), `Class.forName("net.minecraft.util.datafix.DataFixers")` on a thread.
- Gain: ~0.7 s on 26.3 [G on 26.4].
- Risk: Mixin class-load monitor deadlock with 2+ threads (documented in startup-boost notes), class-init lock inversion with Main's own `DataFixers` access. Boost's `preloadCachedOnly` approach avoided this; reuse that guard.

### 6. Persist the Boost preload set across the first Bootstrap
- Where: `BoostHooks` preload trigger is `net.minecraft.client.main.Main`.
- Why: an earlier trigger (agent premain, once the Knot loader exists) would overlap class loading with stages 1-4, which are mostly non-class work (native loads, event log).
- Change: trigger preload from `LadsPreLaunch` or the first Knot class-load instead of `Main`.
- Gain: the measured preload-alone value was -2.5 s; extra overlap maybe 0.5-1 s [G].
- Risk: the prior trap (prepare=lazy MixinTargetAlreadyLoaded, deadlock with 2+ threads, no cache); keep cached-only.

### 7. Persistent compiled shader/pipeline cache (renderpearl, new in 26.4)
- Where: `ShaderManager.reload` compiles `staticPipelinesToPrecompile` plus dynamic ones, each via `pipelineBuilder.compilePipeline(...)` async on the task executor, then `CompiledRenderPipeline.Pending::finishCompile` on the render executor; `loadCriticalShaders` precompiles the UI shader on main. 26.4 uses shaderc/spvc.
- Why: GLSL to SPIR-V to GLSL/driver compile every launch.
- Change: cache the SPIR-V (or the driver binary via `ARB_get_program_binary`) keyed by shader source hash.
- Gain: unknown, possibly seconds [G]; I did not read the backend code.
- Risk: high (driver cache invalidation, Iris/Sodium replace shaders). Measure first by timing `compilePipeline` calls.

### 8. Launcher: overlap independent prep steps
- Where: `MainWindow.axaml.cs` ~5315-5730, serial awaits of java, bundled mods, client mods, inventory.
- Change: `Task.WhenAll` for independent steps.
- Gain: 0.3-0.5 s [G]. Risk: moderate. Only after bigger items.

### 9. Trim mod count / Core mixin count
- 678 Core mixin classes in 46 configs, plus 25 mods. Candidates: Fabric Language Kotlin (only needed if a mod needs it), Sodium Extra, Better Statistics Screen (retired earlier), Resourcify. Gain unknown [G]; measure with a per-mod init timing sweep on the harness before cutting anything.

### 10. JDK 25 AOT cache
- Measured -3.7 s alone, no gain over Boost; training 4 minutes, 250 MB, per-PC, hangs with the agent. Not worth it now [V]. Revisit if Boost moves to a loader that CDS can see. Check `-Xshare:auto` + `-Xlog:cds` for the default archive with COH [G].

Ruled out again: heap/GC flags, ModernFix tuning, `TieredStopAtLevel=1` (hurts peak FPS, G), `AlwaysPreTouch` (adds startup), Defender exclusions.

## 6. Measurement recipe (arash-legion only, never arash-hp)
- Use the Legion QA harness (see memory: wk1208 and startup-profile notes; cyrax is cleaner for A/B if Legion is noisy). Brightness 0 first.
- Per variant: 5 runs after one discard run, report median of "game start to title" and `[Launch timing]` lines from `launcher_debug.txt`. Stop all games and watchers afterward.
- Add stage timestamps with `-Xlog:class+load` off; use JFR as in the 26.3 profile recipe.

## 7. Not read or not verified
- No 26.4 timing data, no 26.4 `latest.log`.
- Reload code for SoundManager/SoundEngine, FontManager, SpriteLoader, TextureAtlas not read in detail (ShaderManager was). The renderpearl GpuDevice and shader compile internals were not inspected.
- Unchecked: whether the 26.4 version JSON sets `org.lwjgl.librarypath` and whether LWJGL re-extracts natives each run; default CDS archive vs COH; TheLadsCoreClient26 init for sync work; oshi version in 26.4.
- JEP 514/515 and Leyden status come from background knowledge, no web search.
