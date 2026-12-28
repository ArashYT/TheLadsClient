# W3: Minecraft Java startup, resource reload and world join (web research, 2026-12-28)

## How this was checked

- Code facts for 26.4 come from `javap` on `C:\Users\Administrator\.gradle\caches\fabric-loom\26.4\minecraft-merged.jar` (unobfuscated) and authlib 13.0.85. The decompiled tree named in BRIEF.md does not exist on this machine, so there are no line numbers.
- Licences and game versions come from Modrinth, repos and READMEs. Published gains are author claims unless said otherwise. Nothing was run or measured here.
- UNVERIFIED = not checked against a source or code.

Baseline (perf-2026-12/07-results, cyrax, 26.4): launch to title 35.8 s -> 28.0 s all ON; title -> first world frame about 11.7 s.

## Findings

### W3-01 Fast-close of the loading screen is not server-gated (anti-ban)
- Where: `LevelLoadTracker#isLevelReady` / `ClientPacketListener#notifyPlayerLoaded`; `TheLadsCore/v26_4/src/main/java/com/thelads/core/v26_2/mixin/LevelLoadTrackerFastCloseMixin.java`; same mixin in `v26_3`, `v1_21_11`; `ReceivingLevelScreenFastCloseMixin` in `v1_21_1`, `v1_20_1`.
- Problem: the mixin returns "ready" as soon as `loadingPacketsReceived()` fires, skipping the chunk-compiled wait and the 500 ms `LEVEL_LOAD_CLOSE_DELAY_MS`. The tick path then calls `notifyPlayerLoaded()`, which sends `ServerboundPlayerLoadedPacket`. So it changes the timing of a client->server packet on every server. BRIEF.md and AGENTS.md forbid that. No gate or kill switch in the mixin, and grep found none elsewhere. How anti-cheats treat an early "player loaded" is UNVERIFIED. 1.20.1 and 1.21.1 may not have this packet at all (it is newer, UNVERIFIED); there the effect is that the player can act and move earlier (UNVERIFIED).
- Fix: apply only in singleplayer/LAN and on own servers (`HypixelSafetyManager` rules; unknown server = off). Add `-Dlads.fastClose=false`. Alternative: keep the screen hidden early but send the packet at the vanilla moment (more work, movement still needs checking).
- Thread: main (client tick).
- Already covered by: this is our own shipped code. Public equivalent: kennytv's force-close mod (W3-12).
- Gain: removes risk, not time. Cost: up to about 0.5 s plus chunk compile wait on unknown servers.
- Risk: anti-ban today; also falling through unloaded terrain (kennytv README notes the visual version).
- Proof: log packet send time relative to login, ON/OFF, on a local test server; gate test for unknown server.
- Ports: 1.20.1, 1.21.1, 1.21.11, 26.3, 26.4.

### W3-02 Class cache is fully cold after every update
- Where: `TheLadsBoost/README.md` (cache key covers all jar contents).
- Problem: any jar change drops the whole cache, so the first launch after each update is slower (about +8 s, from perf-2026-12/02). Updates are frequent.
- Fix: options are (a) launcher runs a hidden prewarm after update, (b) CI ships a seed cache per release and version. Per-jar keying was removed in agent=8 because mixing crashed; do not bring it back without a full mixin-config hash.
- Thread: launcher / agent writer.
- Already covered by: partly Boost (warm starts only). NeoForge has a smaller cache ([FML PR 478](https://github.com/neoforged/FancyModLoader/pull/478): cached AT target set, author reports about 11 s on a 326-mod pack; it does not cache transformed classes). No official Fabric Loader transform cache found in [its PRs](https://github.com/FabricMC/fabric-loader/pulls).
- Gain: about 6-8 s on the first launch after update (from our measured warm/cold gap; reasoned).
- Risk: stale transformed bytes crash. A windowless prewarm is required (no visible windows).
- Proof: update jar, launch with and without seed, 3 runs each.
- Ports: every version Boost runs on.

### W3-03 Lazy creation of entity renderers and faster mixin setup (Lazyyyyy)
- Where: [Lazyyyyy](https://modrinth.com/mod/lazyyyyy), [source](https://github.com/SettingDust/lazyyyyy); vanilla `EntityRenderDispatcher` reload.
- Problem: all entity, block-entity and player renderers are built during reload. Mixin config and refmap lookup searches the classpath.
- Fix: create renderers on first use (sync or async); resolve refmaps without the global search. ModernFix calls this `dynamic_entity_renderers`.
- Thread: main/render; async option in Lazyyyyy.
- Already covered by: nobody on 26.4 (ModernFix not shipped).
- Gain: small. The author's numbers: dispatcher reload 5.6 ms -> 0.5 ms on a near-vanilla set, 589 -> 412 ms rebuild with EMF+ETF (that row is EMF optimisations, not laziness). The author says these samples show no startup speedup. Mixin-lookup gain UNVERIFIED. Matters mostly for large packs.
- Risk: first-sight hitch (up to +96 ms to build all 129 lazily); mods that expect eager renderers. Licence CC-BY-SA-4.0: use as a shipped mod or write our own, do not copy code.
- Proof: A/B title time and first-draw frame time, 26.4 and the 1.21.1 pack.
- Ports: 26.4, 1.21.1 (mod supports both).

### W3-04 Resource listing for mod and vanilla jars is still walked each time
- Where: our `PathPackResourcesMixin26` (folder packs only, `-Dlads.zipIndexCache`), `MultiPackResourceManagerMixin26` (namespace de-dup). Fabric mod packs use Fabric's own NIO pack class (UNVERIFIED name), vanilla uses `VanillaPackResources`.
- Problem: each reload listener calls `listResources`, walking jar filesystems repeatedly. ModernFix calls its cache for this a "key optimization" ([patch list](https://github.com/embeddedt/ModernFix/wiki/1.20.4-Summary-of-Patches), `resourcepacks`).
- Fix: build one immutable path index per jar pack (mod and vanilla jars never change in a session), answer `listResources` from it.
- Thread: reload workers; concurrent reads of an immutable index.
- Already covered by: partly us (folder and zip packs, namespaces); mod/vanilla listing by nobody on 26.4.
- Gain: guess 0.1-0.5 s vanilla+core, more on the 300-mod pack. Profile first (JFR samples in `ZipFileSystem`/`Files.walk` during reload).
- Risk: resource order and override semantics must match exactly.
- Proof: compare the sorted listing output hash ON/OFF, then time reload.
- Ports: 26.4, 26.3, 1.21.x, 1.20.1.

### W3-05 Serial native library loading
- Where: `NativeLibrariesBootstrap` (26.4: SDL, OpenGL, OpenAL, STB, FreeType, shaderc, SPIR-V Cross; from perf-2026-12/02).
- Problem: DLLs load one after another on the startup thread.
- Fix: preload independent ones on workers early; keep window/GL calls on the main thread.
- Thread: worker, async.
- Already covered by: nobody found.
- Gain: guess 0.1-0.3 s. Measure per library first.
- Risk: loader-lock or init-order crashes that only show on some PCs.
- Proof: timestamps per library, A/B 5 runs.
- Ports: 26.4 (SDL); LWJGL subset on older.

### W3-06 DataFixerUpper schema build
- Where: `net.minecraft.client.main.Main` calls `DataFixers.optimize(Set)` before `Bootstrap.bootStrap()` (javap).
- Problem: about 0.7 s on 26.3 (perf-2026-12/02) on the critical path, if the class init blocks there (which part is synchronous is UNVERIFIED).
- Fix: start the class init on a background thread at launch, or build only on first upgrade (ModernFix `dynamic_dfu`). [LazyDFU](https://github.com/astei/lazydfu) (MIT) stopped at 1.20.x; its large old figure (tens of seconds on a weak CPU) predates vanilla optimising only selected types.
- Thread: worker.
- Already covered by: nobody on 26.4.
- Gain: up to about 0.7 s (reasoned).
- Risk: class-init deadlock between threads; world upgrade must still wait for the schema. Saved data must be identical.
- Proof: `-Dlads.earlyDfu`, A/B title time; upgrade an old world.
- Ports: 26.4, 1.21.x, 1.20.1.

### W3-07 Persistent shader/pipeline cache
- Where: 26.4 compiles GLSL through shaderc/SPIR-V Cross (from the native list above); precompile runs during reload.
- Problem: recompiled every launch.
- Fix: disk cache keyed on source hash + driver + GPU + shaderc version. DashLoader did this for shaders on older versions.
- Thread: render + worker.
- Already covered by: driver cache for GL programs (partly). Nothing for the SPIR-V step (UNVERIFIED that vanilla has none).
- Gain: unknown, guess under 1 s. Time the step before building.
- Risk: black screen on a stale cache; Iris and resource-pack shaders.
- Proof: log total compile time; only build if above about 300 ms.
- Ports: 26.x.

### W3-08 Binary cache of baked models, atlases and fonts (DashLoader idea)
- Where: [DashLoader](https://github.com/alphaqu/DashLoader) (LGPL-3.0, last push 2025-08, up to 1.21.4).
- Problem: every launch re-parses model JSON, bakes, stitches atlases and builds fonts.
- Fix: serialise results once, load in parallel on all threads next time. That skipped parsing, baking and stitching, which is why it was fast (reasoned from README and package layout).
- Thread: workers, then render-thread upload.
- Already covered by: nobody on 26.x.
- Gain: a few seconds in large packs, small in vanilla (guess). README warns the first launch is much slower and many mods conflict.
- Risk: high. Visual corruption, mod render models, breaks every version.
- Proof: first profile the reload phase split; do not start without a number.
- Ports: would be rewritten per version. Recommend not building now.

### W3-09 JDK AOT cache and archives: status
- Where: [JEP 483](https://openjdk.org/jeps/483) (JDK 24, class loading/linking), [514](https://openjdk.org/jeps/514) (JDK 25, simpler creation), [515](https://openjdk.org/jeps/515) (JDK 25, method profiles), [516](https://openjdk.org/jeps/516) (JDK 26, object caching with any GC), [544](https://openjdk.org/jeps/544) (AOT code compilation, status Completed, release 28).
- Problem: Knot-loaded classes are not cached. Custom class loader support is in no release; design is early ([leyden-dev, Jan 2026](https://mail.openjdk.org/pipermail/leyden-dev/2026-January/002900.html)); related draft work [leyden PR 135](https://github.com/openjdk/leyden/pull/135) (merge state UNVERIFIED).
- Fix: nothing to ship now. Re-measure when Minecraft moves past JDK 25, especially JDK 28.
- Thread: JVM.
- Already covered by: measured by us: -3.7 s, not shipped (training 4x slower, 250 MB, hang with agent).
- Gain: unknown on newer JDKs.
- Risk: JVM must match Mojang's bundled runtime.
- Proof: repeat the 26.3 A/B on the new JDK.
- Ports: not 1.8.9 (custom system class loader).

Other JVM options, none worth a change:
- Default CDS (`-Xshare:auto`) is already on for JDK classes. `-XX:+AutoCreateSharedArchive -XX:SharedArchiveFile` covers little of Knot-loaded code (UNVERIFIED) and our earlier AppCDS attempt hung (commit 048c2aa9f).
- CRaC: real checkpoint/restore is Linux only; Windows is simulated ([Azul](https://docs.azul.com/crac/usage/running-crac)). Not usable.
- `-XX:TieredStopAtLevel=1`: ruled out (peak FPS). `AlwaysPreTouch`: adds startup time. Large pages need a Windows privilege and do not target startup.
- Verification: `-Xverify`/`-noverify` are deprecated; `BytecodeVerificationRemote=false` measured no-op here. `-XX:-StackTraceInThrowable` would ruin crash reports.
- Jar signature checks and nested-jar extraction (Fabric [extracts nested jars to disk](https://docs.fabricmc.net/develop/loader/)): cost UNVERIFIED, expected small. Check in a JFR file I/O view.
- Windows Defender: no published Minecraft number found; exclusions measured no-op here. Do not add exclusions.

### W3-10 Narrator, sound device and network calls on the startup path
- Where: `GameNarrator#<init>`, `Library#init` (`alcOpenDevice`), `SoundEngine#loadLibrary`, `Minecraft#<init>`.
- Narrator: already handled. `NarratorMixin` replaces `getNarrator()` with `NativeNarrator.create()`.
- OpenAL: device open is slow on some Linux setups (about 2 s, [pipewire 3592](https://gitlab.freedesktop.org/pipewire/pipewire/-/issues/3592)); on Windows usually small (UNVERIFIED). Which thread runs it in 26.4 was not confirmed. Fix only if a timestamp shows more than 100 ms: open on a worker, join before the first sound.
- Network: profile and user-properties fetches are already `supplyAsync` on `Util.nonCriticalIoPool`. Authlib discovery uses `RetryableFetch` on a scheduled executor, but its supplier joins the future, so whether startup blocks on it is UNVERIFIED. Test with the network blocked. Do not change what is sent to Mojang or servers.
- Telemetry, Realms, profile keys: constructed in `Minecraft#<init>`; no blocking call confirmed.
- `SharedConstants` checks and `Bootstrap.validate`: cost UNVERIFIED, no lead.
- Already covered by: narrator by us. Gain: guess 0-0.3 s. Ports: all modern.

### W3-11 Loading overlay, early window and background reload
- Where: `LoadingOverlay` (fade out 1000 ms, fade in 500 ms); [RRLS](https://github.com/dima-dencep/rrls) (OSL-3.0, 26.2-26.4.1).
- Status: fade-out already removed (embedded quickpack). Forge/NeoForge early window only shows a window sooner; it is perceived time (UNVERIFIED detail). RRLS lets pack reloads run in the background, so it helps reload waiting after startup, not cold start.
- Fix: none for startup. A background server-pack reload would be a separate UX choice.
- Risk: RRLS-style early interaction can hit half-loaded assets; server pack status packet timing must not change.
- Gain: 0 for cold start.
- Loading-screen tips mods do not speed anything.

### W3-12 World join: what is left
- Where: `MinecraftServer#prepareLevels`, `PrepareSpawnTask$Preparing` (ticket `PLAYER_SPAWN`, radius 3), `LevelLoadTracker`.
- Status:
  - [Ksyxis](https://modrinth.com/mod/ksyxis) (MIT, supports 26.4) is embedded; it also removes the 500 ms sleep in `doWorldLoad`.
  - [kennytv force-close](https://github.com/kennytv/kennytvs-epic-force-close-loading-screen-mod-for-fabric) (MIT, 26.4) removes the vanilla wait; see W3-01 for our version.
  - [Fastload](https://github.com/BumbleSoftware/Fastload) (LGPL-2.1, to 1.20.1) removed spawn pregeneration; 1.20.5+ spawn changes make it mostly obsolete.
  - [SeamlessChunks](https://modrinth.com/mod/seamlesschunks) changes chunk send rates and reports 35 -> 22 s first generation (author). Not for multiplayer.
- Open cost: integrated server datapack reload (recipes, tags, loot, `ReloadableServerResources`) and registry sync. ModernFix has `faster_ingredients`, `faster_loot_loading`, `tag_id_caching`, `fast_registry_validation`, `suspend_integrated_server_during_load`. None ship on 26.4. Size in vanilla is UNVERIFIED and probably small.
- Fix: JFR the title -> first frame leg (11.7 s) before choosing; it did not improve with our ON set.
- Thread: server/worker.
- Gain: unknown. Risk: loot and recipe results must be identical.
- Proof: phase timestamps (server start, datapacks, spawn chunks, login, first compiled section).
- Ports: all.

### W3-13 Sunflower MC pack (1.21.1, 300+ mods)
- Where: ModernFix ([repo](https://github.com/embeddedt/ModernFix), LGPL-3.0, has 1.21.1).
- Problem: large packs spend time and memory in model loading, JEI and search trees.
- Fix: check the pack first (its mod list and ModernFix config were not checked: UNVERIFIED). Candidates: `dynamic_resources` (opt-in; [FAQ](https://github.com/embeddedt/ModernFix/wiki/Dynamic-Resources-FAQ) reports 1.7 GB -> 945 MB on one pack, faster launch, some mod incompatibility), `blast_search_trees` with JEI (author: several seconds on world load), "Just Enough Threads" for JEI startup.
- Thread: mixed.
- Already covered by: UNVERIFIED.
- Gain: seconds possible (author claims), memory large.
- Risk: `dynamic_resources` breaks some mods' models; needs the pack crash sweep.
- Proof: cold launch and first join, 3 runs ON/OFF, then the item/block sweep.
- Ports: 1.21.1.

### W3-14 Splash-time and parallelism mods (nothing to take)
- [Smooth Boot](https://modrinth.com/mod/smoothboot-fabric) and [ThreadTweak](https://github.com/getchoo/threadtweak) (MIT): ThreadTweak says the main problem was fixed in vanilla 1.19.4. Thread priority only.
- [lazy-language-loader](https://github.com/ChachyDev/lazy-language-loader) (LGPL-3.0) and [Language Reload](https://github.com/Jerozgen/LanguageReload) (MIT): speed up language switching, not startup.
- Lightspeed / LightSpeedRe / StartupFlow: old Forge versions; multi-threaded baking that vanilla now largely does (UNVERIFIED).
- [FerriteCore](https://modrinth.com/mod/ferrite-core) (MIT, 26.4): memory, not a startup win by claim.
- ModernFix options already equal to ours or vanilla: parallel mipmaps, blockstate cache laziness (we ruled out parallel `initCache` for a shape race; `reduce_blockstate_cache_rebuilds` is lazy rather than parallel and could be measured, mainly for packs).

## Already covered or ruled out

- Covered: oshi event-log flag, Boost class cache and preload, parallel mipmaps, pack asset mask, pack discovery and zip index caches, overlay fade-out, Ksyxis, inert mixin gating, lazy narrator.
- Ruled out by measurement or earlier work: heap/GC flags, ModernFix tuning, verification flag, Defender exclusions, parallel `Blocks` init, AOT cache (for now), C1-only.
- Not researched or not confirmed: Quilt chasm, Sinytra Connector, MixinSquared and "Mixin AOT" as startup caches; a mod named "Startup QoL"; registry freeze cost; unihex font load thread and cost (`UnihexProvider`, ModernFix `compress_unihex_font` is memory); DNS/SRV lookup time on join.

## Ranked top 10

| Rank | ID | What | Gain | Risk | Effort |
|---|---|---|---|---|---|
| 1 | W3-01 | Gate loading-screen fast-close | removes anti-ban risk | low | S |
| 2 | W3-02 | Boost prewarm/seed after update | 6-8 s on first launch after update | medium | M |
| 3 | W3-12 | Profile then cut the title->world leg | unknown, leg is 11.7 s | low (profiling) | S |
| 4 | W3-13 | ModernFix/JEI options in Sunflower pack | seconds + memory (claimed) | medium-high | M |
| 5 | W3-06 | DFU init in background | up to 0.7 s | medium | S |
| 6 | W3-04 | Mod/vanilla jar listing index | 0.1-0.5 s (guess) | medium | M |
| 7 | W3-05 | Parallel native loading | 0.1-0.3 s (guess) | medium | S |
| 8 | W3-07 | Shader/SPIR-V cache | under 1 s (guess) | medium | M |
| 9 | W3-03 | Lazy renderers + mixin setup | small | medium | S (mod) |
| 10 | W3-09 | AOT revisit on newer JDK | unknown | low | S |
