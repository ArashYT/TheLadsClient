# W9: Sunflower MC (modded 1.21.1 Fabric pack): performance gaps

Research only (2026-12-28). Nothing was built or run. "Measured" means the join profile of 2026-12-27 (`Lads Client Extras\arash-ryleigh-pack\reports\join-profile-2026-12-27\REPORT.md`): one cold and one warm run, Core v1.17.35, pack 1.0.45, high-end desktop, no shaders, no real network. Treat its numbers as indicative.

**Bottom line:** the pack has no large, proven performance mod missing. The biggest open costs are join stalls, and those need small fixes in TheLadsCore. Two things in the current setup also appear to change game behaviour (P5).

## What the pack already has

| Area | Mod (version) | Note |
|---|---|---|
| Rendering | Sodium 0.8.15, Reese's 2.2.9, Iris 1.8.14-beta.1 (off by default), fastershadowmapper 1.0.2, fastpaintings | |
| Rendering/loading (embedded in Core) | ImmediatelyFast, EntityCulling, EBE, Particle Core, ETF/EMF, quickpack, ksyxis, fast IP ping, FastQuit | Which of EBE/FastQuit/Particle Core are active under the pack profile: UNVERIFIED |
| Server logic | Lithium 0.15.4, C2ME 0.4.0-alpha.0.30, ScalableLux 0.3.0-alpha.0.7, Noisium 2.7.0, ServerCore 1.5.19, Alternate Current 1.9.0, structure_layout_optimizer 1.0.14, async-locator-refined 1.6.0 | Noisium 2.7.0: Modrinth shows 2.3.0 as newest 1.21.1 Fabric; jar origin UNVERIFIED |
| Memory/loading | ModernFix 5.25.1 (`dynamic_resources=true`), FerriteCore 7.0.3, modelfix 1.6, resource-pack-optimizer 1.5.0, gpumemleakfix 1.8, BadOptimizations 3.0.1 | |
| Network | Krypton 0.2.8, packetfixer 3.3.1, connectivity 7.7 | |
| Join/JEI | jeioptimizations 1.0.5, Core `FuelCache121` | |
| Tick throttling | immersive_optimization 0.3.0 (client + server); server also enttick 0.2.0, TT20 0.9.4 | See P5 |
| Other | Ixeris 4.7.1, Kerria, WindowsPriorityBoost, clumps (embedded client, jar on server), Chunky 1.4.23 (server), spark | |

## Outside mods checked

| Mod | 1.21.1 Fabric | Licence | Verdict |
|---|---|---|---|
| ImmediatelyFast 1.6.16 | yes | LGPL-3 | Already embedded. Compare the embedded version with upstream (not checked). |
| [More Culling](https://modrinth.com/mod/moreculling) 1.0.11 | yes | GPL-3 | Keep out: the pack team measured +1.27 GB heap. |
| [Better Block Entities](https://github.com/ceeden/betterblockentities) 1.3.5 | yes | LGPL-3+ | A/B only; see P10. |
| [VMP](https://github.com/RelativityMC/VMP-fabric) 0.2.0 alpha | yes | MIT | No: aimed at many players; this server has two. |
| Debugify, ThreadTweak, FastSuite (unofficial port) | yes | LGPL/MIT | No join or FPS case found. ModernFix turns off its own thread options if ThreadTweak is present. |
| [Let Me Despawn](https://github.com/frikinjay/let-me-despawn), Async (multithreaded entities), fast-item-frames | yes | varies | No: they change gameplay. |
| c2me-ocl (GPU worldgen) | yes | ARR | No: determinism risk, open [OpenCL issues](https://github.com/RelativityMC/C2ME-fabric/issues/627). |
| Memory Leak Fix, FastLoad, Smooth Boot, FastFurnace | no 1.21.1 Fabric build on Modrinth | | n/a |
| lightspeed, packforge (faster loading) | UNVERIFIED | | Claims seen in search only. |

## Findings

### P1 Fuel map is rebuilt for every moonlight data-map entry on each join
- Where: `net.mehvahdjukaar.moonlight.platform.DataMapBridge$BurnTimes#applyEntry` (moonlight 3.9.6); `TheLadsCore/v1_21_1/.../perf/mixin/FuelCacheMixin121`, `FuelRegistryMixin121`; [FuelRegistryImpl](https://raw.githubusercontent.com/FabricMC/fabric/1.21.1/fabric-content-registries-v0/src/main/java/net/fabricmc/fabric/impl/content/registry/FuelRegistryImpl.java)
- Problem: measured 1539 ms frame (66% fuel rebuild) warm, 588 ms frame (100%) in a second scenario, 43% of a 7.0 s frame cold. The existing cache does not help because `applyEntry` calls `FuelRegistry.get` then `add` for each item (seen with javap), and `add` clears both the vanilla cache and ours, so the next `get` rebuilds everything.
- Fix: mixin on `DataMapBridge$BurnTimes#applyEntry` (only if moonlight is loaded): redirect its `get` to one snapshot of the fuel map taken at the start of the batch, and write each `add` into that snapshot. The `add` calls stay unchanged, so resulting fuel values are identical. The revert runnables (`clear` + `get` per item) need the same treatment. Alternative: in `FuelRegistryImpl#add`, patch the cached map in place instead of dropping it (more edge cases: tag precedence, time 0).
- Thread: render (packet handler) and server in SP. Batching, not async: registry writes stay on-thread.
- Already covered by: `FuelCache121` covers JEI-style repeated reads only, not this pattern.
- Gain: about 0.6 to 1.5 s off a join frame. Measured cost, cause confirmed in bytecode; the saving itself is not measured.
- Risk: low. Client fuel values must equal the server's. Kill switch `-Dlads.fuelBatch=false`.
- Proof: join the same server twice each way; longest frame and `getFuelTimes` samples; dump the fuel map and compare.
- Ports: only versions with moonlight data maps plus Fabric FuelRegistry (1.21.1 here).

### P2 Singleplayer datapack reload: carryon wildcard matching
- Where: carryon `ListHandler.addWithWildcards` / `StringHelper.matchesWildcards`
- Problem: 16% of a 7.1 s warm reload frame on the render thread (measured). The rest: vanilla 49%, ModernFix blockstate cache rebuild 9%, fabric-content-registries 6%.
- Fix: compile each pattern once and match each registry id once, keeping the same result set and order. Needs the carryon bytecode read first.
- Thread: render/SP load. Could be computed on a worker, but the simple cache is safer.
- Already covered by: nobody found.
- Gain: up to about 1 s per SP world open; reasoned from the share above.
- Risk: the blacklist must be identical (it is game logic). Kill switch `-Dlads.carryonCache=false`.
- Proof: compare the resulting lists; time "Initial datapack load took".
- Ports: 1.21.1 pack only.

### P3 weatherglass forces the dynamic blockstate cache on the render thread
- Where: weatherglass `FilmSprites.tick` -> `GlassBlocks.newMods`
- Problem: 294 / 439 / 517 ms on every join (measured). Related: ModernFix dynamic resources makes all-blockstate scans expensive.
- Fix: run the scan once per game launch, or spread it over ticks. Exact mixin needs a bytecode read.
- Thread: main/render; chunking preferred over a worker (the cache is not proven thread-safe).
- Already covered by: nobody.
- Gain: 0.3 to 0.5 s per join; measured cost.
- Risk: glass film visuals late by a few seconds. Kill switch `-Dlads.glassScan=false`.
- Proof: join frame times before/after; check the glass looks the same.
- Ports: 1.21.1 pack only. (swinginglanterns `ClientFreeChains.tick`, 662 ms once, is the same kind of spike.)

### P4 JEI: quadratic tab building and post-join recipe insert
- Where: fabric `FabricItemGroupEntries.addAfter` called by Regions Unexplored; `JeiOptimizations.frame` -> `InsertJob` -> `RecipeManagerInternal.addRecipes`
- Problem: `LinkedList.get` in a loop is 42% of a 1175 ms join frame. The deferred insert takes 53 to 69% of render samples in the first 5 s (cold), and 19 to 44% in seconds 5 to 15 (measured).
- Fix: (a) replace the indexed walk with a single pass (same insertion order). (b) Give `InsertJob` a smaller per-frame time budget, trading a later full JEI list for smoother frames. Whether jeioptimizations exposes a setting for this is UNVERIFIED (not on Modrinth; source not found).
- Thread: render. JEI registration stays on-thread.
- Already covered by: jeioptimizations covers the big JEI cost (8 s to 2 s per the pack notes), not these two.
- Gain: (a) up to about 0.5 s; (b) smoother first 15 s, size unknown.
- Risk: creative tab order must match. Kill switch `-Dlads.jeiJoin=false`.
- Proof: "Starting JEI took", 1% low fps for seconds 0 to 15.
- Ports: 1.21.1 pack only.

### P5 Behaviour-changing tick throttles already present (rule conflict, not a speed-up to add)
- Where: server and client `config/immersive_optimization.json`; server `enttick`, `tt20`; Core `embedded/lazyai`
- Problem: [ImmersiveOptimization](https://github.com/Luke100000/ImmersiveOptimization) slows entity tick rate by distance. Server config read: `enableEntities=true`, `enableBlockEntities=false`, `cobblemon` exempt, `*` otherwise on. TT20 (server) speeds up timers when TPS drops (block breaking, fluids, potions, mob timers are on). Core Lazy AI slows mob goals, sensors and pathfinding past 32 blocks on the integrated server (client environment only, so singleplayer/LAN). enttick's settings were not read (UNVERIFIED).
- Fix: owner decision. If "vanilla-identical" applies to this pack, remove or disable them; then measure MSPT. With two players the need for them is doubtful (guess). Removing a mod needs the full add/remove checklist and the server update gate.
- Thread: server.
- Already covered by: n/a.
- Gain: correctness of farms and mob behaviour; may cost some MSPT.
- Risk: higher tick time near big bases.
- Proof: spark MSPT on a copy of the world with each on and off; a mob farm yield test.
- Ports: Lazy AI exists wherever Core embeds it.

### P6 Registry sync remap on dedicated server join
- Where: fabric `RegistrySyncManager.apply` (`MappedRegistry` remap, `StateIdTracker.recalcStateMap`)
- Problem: 598 ms cold, 669 ms warm frame, about 40% of load samples (measured). Core's own handler is about 2% of it.
- Fix: skip the remap when the received map equals the current ids, or defer `recalcStateMap` to run once. It is not yet known why a full remap runs when both sides have the same mods. Investigate first.
- Thread: main/render; must stay on-thread.
- Already covered by: nobody found.
- Gain: up to about 0.6 s; guess.
- Risk: high. Wrong ids corrupt the client's view. No change to what is sent. Kill switch `-Dlads.registrySkip=false`.
- Proof: A/B join time; compare block and item id maps.
- Ports: any Fabric profile with registry sync.

### P7 ModernFix options that are off by default
- Where: `config/modernfix-mixins.properties`; [ModernFixEarlyConfig 1.21.1](https://raw.githubusercontent.com/embeddedt/ModernFix/1.21.1/src/main/java/org/embeddedt/modernfix/core/config/ModernFixEarlyConfig.java)
- Problem: only `dynamic_resources` is turned on. Also off by default: `perf.dynamic_entity_renderers`, `perf.deduplicate_location`, `perf.deduplicate_climate_parameters`, `perf.faster_item_rendering`, `perf.clear_mixin_classinfo`.
- Fix: A/B one at a time, starting with `deduplicate_location` and `dynamic_entity_renderers` (memory). Leave `deduplicate_climate_parameters` off unless worldgen output is proven identical.
- Thread: load/render.
- Already covered by: ModernFix itself.
- Gain: unmeasured.
- Risk: they are off for a reason; dynamic entity renderers may break mods with custom renderers (UNVERIFIED). Known [dynamic resources bugs](https://github.com/embeddedt/ModernFix/issues/702) already exist.
- Proof: heap after GC, startup time, entity sweep rig.
- Ports: ModernFix profiles.

### P8 GC and allocation (A/B only)
- Where: pack JVM args; server `jvm.args`
- Problem: young pauses of 40 to 100 ms, 2.3 to 2.4 GB/s allocation in the first seconds (measured). Top allocators cold: fwa 19%, `io.github.deftesthawk` 13%, jeioptimizations 13%.
- Fix: the fleet brief rules out flag tuning, so this is one A/B only: `-XX:+UseZGC -XX:+ZGenerational` on Java 21, and/or a larger `-Xms` (Core now scales it for modpacks since 1.17.37). [ATM guide](https://allthemods.github.io/alltheguides/help/java/) suggests ZGC for large heaps on fast CPUs; keep G1 by default.
- Thread: JVM.
- Already covered by: G1 flags from the launcher.
- Gain: shorter pauses, possibly lower fps and more memory; guess.
- Risk: the pack already needs about 10 GB; ZGC needs headroom.
- Proof: frame-time 99.9th percentile and pause log over join plus 10 minutes.
- Ports: all.

### P9 Cold-start and first-join class loading
- Where: `TheLadsLauncher/Services/ModpackLauncher.cs` (`ShouldUseStartupBoost`)
- Problem: about 9400 classes loaded and heavy JIT on the first join of a launch (measured). The modpack path now applies StartupBoost (added 1.17.37, after the profiled build), so older notes saying it never does are stale.
- Fix: nothing new to build yet; measure the current pack with Boost on and off.
- Thread: startup.
- Already covered by: TheLadsBoost.
- Gain: unmeasured on this pack.
- Risk: class cache with 300+ mods; its own kill switch applies.
- Proof: launch-to-menu and first-join time, 3 runs each.
- Ports: all supported versions.

### P10 Many block entities
- Where: chests, signs, beds, decorative blocks in large bases
- Problem: no measurement on this pack. Steady fps in the profile was high (about 700).
- Fix: first confirm whether Core's EBE mixins are active in the pack. If not, compare them with Better Block Entities (needs Sodium).
- Thread: render/worker.
- Already covered by: Core EBE (activation in the pack UNVERIFIED), Sodium, EntityCulling.
- Gain: unknown; the Better Block Entities 3x figure is the author's claim.
- Risk: conflicts with modded chest renderers and the purple texture pack.
- Proof: fps in a 500-container test area.
- Ports: all.

## Server side (two players, Windows)

- The mod set is already complete. Do not add VMP, c2me-ocl or entity multithreading.
- View 12 / simulation 8: keep. Lowering simulation distance would change farms and spawning.
- Heap 4 to 6 GB with G1, Java 21: no evidence of a problem.
- Pregenerate with the installed Chunky while the server is empty, inside the area players will use. It removes worldgen lag, not tick cost. Pregenerated chunks keep today's worldgen, so later worldgen mod changes will not appear in them.
- `c2me.toml` has `globalExecutorParallelism=3`; fine. C2ME has an open [lighting desync report](https://github.com/RelativityMC/C2ME-fabric/issues/464).
- Krypton on Windows uses Java fallbacks; native compression is Linux-only (UNVERIFIED here).

## Java 21 to 25 for this pack

No documented case of a large 1.21.1 Fabric pack on Java 25 was found (UNVERIFIED either way). Java 25 is the official target only from [26.1](https://fabricmc.net/2026/03/14/261.html). Loader warns when Java is newer than the level its mixin library supports ([example](https://github.com/GeyserMC/Geyser/issues/6259)). Possible benefit: compact object headers for memory. Do not switch without a boot test plus the item/entity sweep.

## Ranked top 10

| Rank | ID | Gain | Risk | Effort |
|---|---|---|---|---|
| 1 | P1 fuel batch | 0.6 to 1.5 s per join | low | S |
| 2 | P3 glass scan | 0.3 to 0.5 s per join | low | S |
| 3 | P4 JEI join | up to 0.5 s plus smoother 15 s | low to medium | M |
| 4 | P2 carryon cache | up to 1 s per SP open | medium | S to M |
| 5 | P5 throttles | behaviour correctness | owner call | S |
| 6 | P6 registry remap | up to 0.6 s per join | high | M to L |
| 7 | P8 GC A/B | fewer hitches (guess) | medium | S |
| 8 | P9 Boost measure | unknown | low | S |
| 9 | P7 ModernFix options | memory (guess) | medium | S |
| 10 | P10 block entities | unknown | medium | M |

Kill switches use `-Dlads.<name>=false` as the brief asks. The existing fuel cache uses `-Dthelads.fuelCache=false`.
