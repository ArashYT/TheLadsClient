# Frame-cost audit, 26.4 (2027-01-01)

Read-only source audit. Nothing was built, run or measured now. Numbers marked "12-28" come from `docs/research/mcopt-2026-12-28/`; every other cost or gain is an **estimate**. `speed/` folders were not read.

Path prefixes:
- `C` = `TheLadsCore/common/src/main/java/com/thelads/core`
- `V` = `TheLadsCore/v26_4/src/main/java/com/thelads/core/v26_2`
- `L` = `TheLadsLauncher`

## Read this first

- Our own hooks were 10.14 % of the render thread on Legion, 9.3 / 6.9 / 16.4 % on arash-pc (stand / fly / stress) (12-28). Several fixes shipped since. **Trimming our code alone cannot give +20 %** (estimate: +3 to +8 % CPU-bound for everything in ranks 5-30).
- +20 % needs the large items: Xaero (26 %), Fabric events (16.7 %), Sodium (14.6 %), own-player extraction, allocation/GC (500-600 MB/s, causes almost all >33 ms frames on the laptop), swapchain wait (arash-pc, 43-53 %). All 12-28 figures.
- arash-pc is already proven: Reflex took uncapped 522-531 to 897-902 fps (12-28), but the setting ships Off. GTX 1660 Ti saw no change.
- Nothing below changes what or when the client sends to a server.

## Top 30 candidates (ranked by expected cost x frequency, default config)

| # | file:line | problem | fix sketch | risk | proof |
|---|---|---|---|---|---|
|1| Fabric API event dispatch; our registrations in `V/TheLadsCoreClient26.java` | 16.7 % of render thread (12-28) was never broken down by listener | JFR, group samples under `Event` invokers by listener class; then early-out or unregister idle listeners (ours), name third-party ones | none (analysis) | JFR `jdk.ExecutionSample` stack grouping; per-listener nanoTime counter under a `-Dlads` flag |
|2| `extractPlayerState` (vanilla + mods) | 10-21 % of render Java samples standing (12-28), never attributed | JFR subtree of extractPlayerState; attribute to mixins (ours, skinlayers, ETF/EMF, Iris) before touching | none (analysis) | JFR flame graph, A/B with each mod removed |
|3| `client-mods.json` xaeroworldmap/minimap; `V/mcopt/xaero/XaeroSlice.java:15` | Xaero 26 % of render thread; only time slicing shipped. `ConsistentBitArray` = 27.6 % of render allocation; no minimap draw cap | reuse the bit array in the writer; cap minimap content redraw (keep rotation/arrow per frame) | medium: Xaero internals; cap must not be visible | alloc samples by class; counter of minimap redraws/s; screenshot compare |
|4| `V/mcopt/reflex/Reflex.java`, `ReflexMixinPlugin.java:18` | Reflex default Off; AMD Anti-Lag unmeasured (`-Dlads.antilag` off); VRR cap and acquire-before-input never done | measure then decide default On for NVIDIA; coordinate: "pacing" belongs to Lads Speed | Reflex caps fps under VRR/vsync; needs owner-visible setting kept | fps + frame time A/B on arash hardware class (cyrax-pc); JFR park in swapchain acquire |
|5| `V/embedded/etf/mixin/mixins/MixinModelPart`, `V/embedded/emf/mixin/mixins/MixinModelPart` (+ ~60 ETF mixins) | ETF/EMF are active on 26.4; per `ModelPart.render` hooks run even when no pack uses ETF/EMF | on resource reload set one static flag "pack has ETF/EMF files"; hooks return first line | medium: visual must be identical with packs; reload edge cases | counter of hook calls with flag off; JFR samples in `embedded.etf/emf`; screenshot compare with a CEM pack |
|6| `V/mixin/FontWidthCacheMixin.java:60,88-124` | every `Font.width` of a styled/sibling Component builds an ArrayList, visit lambda, key records and `List.copyOf` before the lookup, **even on a hit**; ThreadLocal remove/set per call | key on the FormattedText identity (WeakHashMap) or only cache single-segment literals; drop ThreadLocal | low-medium: mutable components (append after measure) need content check | alloc samples under `lads$buildFormattedKey`; hit/miss counter; compare to `-D` flag off |
|7| `C/client/hud/HudManager.java:190-191,318-350` | HUD cap is on by default (60 FPS) yet every frame loops all ~75 elements twice (legacy test at :328, then draw loop) just to draw exempt ones | build the exempt list once per config/registry epoch; iterate only it | low | counter elements visited/frame (expect ~150 to <5); JFR self time of `renderElements` |
|8| `C/client/hud/HudManager.java:287` `isExempt` | per element per frame: settings lookup, `ModuleManager.getModule`, instanceof, `getOption` by string | resolve into a boolean on the element, invalidate by config epoch | low: epoch must bump on profile switch | `getModule` calls/frame counter |
|9| `C/client/hud/HudElement.java:127-134,150-163,111-122` | `getScale()` = getModule + getOption("Size"), called several times per element per draw (`getRenderWidth/Height`); same for colour/background | cache module + option refs per element; cache scale per epoch | low | same counter; JFR self time in `HudElement` |
|10| `C/client/hud/HudManager.java:147-197` + `V/feature/HudTexture.java` | each HUD frame replays every cached op; HudTexture adds a second GuiRenderer pass into a window-size target + fullscreen blit, plus new BlitRenderState/Matrix3x2f/TextureSetup per build | A/B `-Dlads.hudTexture` off; if the pass costs more than replay on Vulkan, default off on 26.4 | low: same pixels both ways | GPU timer (`RenderQa`) + fps A/B; alloc samples |
|11| `V/mixin/GuiRenderStateCaptureMixin.java`; `V/feature/HudCapture.java:70-77` | every GUI element of every screen/HUD passes a capturing lambda even when not recording; item path calls `Objects.hash` (boxing) | `if (HudCapture.recording())` guard before creating the lambda | low | alloc samples for lambda classes (JIT may already remove: verify first) |
|12| `V/feature/HudCapture.java`, `V/adapter` `GuiGraphicsExtractorLadsAdapter`, `V/feature/NativeAutohide.java renderLadsHud`, `C/client/hud/HudScale.java:31-37` | new adapter per frame (even with Autohide off), new scale wrapper per frame when HUD scale differs | reuse one instance per graphics/frame | low | alloc samples by these classes |
|13| `V/mixin/GuiHudCapMixin.java` | two `@WrapOperation`s create capturing lambdas every frame | static method refs / flag fields | low | alloc samples |
|14| `V/feature/ChatHeads` mixins: `ChatHeadsLineMixin`, `NativeChatHeads.java:101-105` | ChatHeads on by default: per visible chat line per frame two capturing lambdas; before-name mode also int[1] + lambda walk + 2 slices + `font.width` | compute split + width once at `attach()`, store on the line; translate with push/pop without lambda | low | alloc samples with 100 lines open chat; counter |
|15| `V/mixin/EntityRenderDispatcherMixin.java` + `V/embedded/entityculling/EntityCulling.java` | players are exempt from occlusion culling: hidden players are fully extracted and drawn (body, armour, capes, cosmetics, skin layers) in lobbies/bases | occlusion test players too, cancel body only, **keep name tag/glow exactly as vanilla shows it** | medium: pop-in, see-through name tags, shadows | culled-player counter; side-by-side video at corners |
|16| `V/embedded/entityculling/EntityCulling.java:43,277` | `REACH=64`: anything beyond ~60 blocks is never occlusion culled although entity/BE distance is often larger | raise reach (e.g. 128) with longer retest interval beyond 64 | low-medium: worker CPU | culled/tested counters by distance band; worker thread CPU |
|17| `V/mixin/FarBlockEntitiesMixin.java:17-18` | per block entity per frame two string lookups, module on or off | cache enabled+distance per client tick | low | lookup counter; storage-room scene |
|18| `V/mixin/ShulkerIconRendererMixin.java:33-43`, `ShulkerIconStateMixin` | module on by default: per visible shulker per frame 5+ string option lookups, `Vec3.atCenterOf`, contents resolve, item model re-resolve; extra ItemStackRenderState per state | cache options per tick; cache resolved icon per BE until contents change; squared-distance without Vec3 | low-medium: animated/predicate item models must still update | alloc samples; 200-shulker wall fps A/B |
|19| `V/mixin/visuals/EntityRendererVisualMixin26.java:24` | `PvpVisuals26.mobKind(entity)` for every entity every frame even with MobOverlay/MobSize off | pass 0 unless a consuming module is active | low | call counter; 500-mob scene |
|20| `V/mixin/NametagBackgroundMixin`, `V/feature/NativeNicknames.java:20-34` | per name tag: rename + 3 string lookups; lambda when faded | per-tick cached flags | low | lookups/frame counter with 100 tags |
|21| `V/mixin/particlecore/ParticleEngineMixin`, `NativeParticleCore.java:74-81` | per particle spawn: builds id String, potion ids allocate an inflated AABB; timeBegin/End per layer | IdentityHashMap keyed on particle type; compare coords without AABB; timing only when a QA window records | low | alloc samples under `NativeParticleCore.allow` in particle stress |
|22| particles (`V/mixin/particlecore/QuadParticleGroupMixin`) | frustum point test only; particles behind walls are extracted and uploaded | skip extract for particles whose 16^3 section Sodium marks not visible (tick still runs) | medium: must use the section list of this frame; translucent edges | culled-particle counter; campfire-farm-behind-wall scene |
|23| `V/world/World26.java:62-95`, `V/mixin/world/CapeLayerWavyMixin` | wavy capes on by default: cloth update + mesh build per frame per caped player, including far/hidden | update at tick rate when far; skip when culled (follows #15) | low-medium: cape catches up on reappear | counter of cape builds/frame |
|24| `V/cosmetics/wearables/CosmeticsWearablesLayer26`, `CosmeticsManager.shouldRender` | hats/glasses CPU-transformed per frame; `CosmeticsModule.get()` per slot; RENDERERS map never evicted | cache module per tick; upload static mesh once and set only the pose; evict on disconnect | low-medium | vertex/call counter; 50-cosmetic lobby |
|25| `C/client/NametagDepth.java:18-23` via `V/mixin/NametagShadowDepthMixin` | runs for every glyph of all text, includes `Math.sqrt` | compute once per string/pose, or only while a name tag batch renders | low | JFR self time; text-heavy screen |
|26| `C/config/HudSettings.java:289` `getGroupMembers`; `HudManager.java:216-235` `coverChanged` | `Set.copyOf` per call (only with groups); linear "BossBar" lookup each capped frame | return unmodifiable view; cache element ref | none | alloc samples |
|27| `C/client/hud/elements` Armor `:32-43,121-132`, Scoreboard `:51-128`; `V/adapter/VanillaGameBridge26.java:49-79` | per HUD build (60/s): new arrays, string concat, snapshot lists, StringBuilder; sidebar rebuild with streams + legacy() each tick | cache on value change (FPS element already shows the pattern) | low | alloc samples per HUD build |
|28| `V/feature/NativeDynamicLights.java:148` | default on: new entity list 20/s over a 128^3 box | `getEntities` into a reused list / visitor | low | alloc samples per tick |
|29| `V/feature/NativeDiscordPresence.java:13-21`, `V/qol/Qol26.java:95-140`, `V/TheLadsCoreClient26` + `V/.../LadsGameBridge.java:322-323`, `CoreCatalogExporter.exportIfChanged` | per tick: presence/Mumble strings built while off; `Nicknames.tick` runs twice; exporter cost unchecked | gate on enabled; remove duplicate call | low | tick-time counter; alloc samples |
|30| `client-mods.json` (26.4) | no FerriteCore on 26.4 (planned "now"); ScalableLux alpha.0.10, not alpha.0.19 | add / bump after boot + world QA | medium: 26.4.1 compatibility | heap after GC, alloc rate, fps A/B |

Also tiny: `C/perf/FontWidthCache.java:43` calls `System.getProperty` on every check (no allocation; make it a static boolean with #6). `V/mixin/ScoreboardMixin` `extractEffects` HEAD iterates effects (iterator per frame).

## Checked and fine (do not spend time)

| code | why |
|---|---|
| FPS / Coordinates / Keystrokes / Ping text | cached, rebuilt only on change (`FPSHudElement` ~:56-116) |
| Potion HUD `PotionHudElement.java:45-46` | bridge snapshots per tick (`VanillaGameBridge26.java:477-496`); `List.copyOf` of an immutable list returns it |
| `TelegraphState.active` :40-44, minigame beams/ghosts | `List.of()` / early exit when empty |
| `RenderQa.itemStart/End` from `ItemFeatureRendererCullMixin:21,24` | no-op unless recording |
| `PvpVisuals26.submit` :425-434, kill banner render :291-296, boss bar / tab list / own-nametag mixins | early exit or no allocation |
| `DynamicLights.at()` :101-120, `DynamicLightsBlockMixin` | allocation-free |
| `ScoreboardMixin` sidebar path, `HudCover.frame()` | tick-cached scoreboard, buffer swap |
| `MapFrameCache26.hidden`, player LOD extract | staggered / cheap; LOD already drops far name/items |
| `CrowdPlayerHider` off Hypixel | one server check per avatar |
| `PlayerTabOverlayMixin` | allocates 2 Vector2f + lambda per fill, only while Tab held |
| `ItemCull26`, projection cull mixins | net optimisations |

## Culling coverage

| object | covered now | missed |
|---|---|---|
| entities | occlusion on worker (`EntityCulling`, REACH 64, retest 50 ms) | players, displays, projectiles, named, leashed, glowing, >6 block boxes (`MAX_EDGE`, :161), anything >~60 blocks |
| block entities | same; off-screen-rendering types exempt | >~60 blocks (#16) |
| name tags | vanilla distance + player LOD | intentionally not occlusion culled: keep vanilla behaviour |
| particles | frustum point test, ParticleCore limits | occlusion (#22) |
| cosmetics / capes / skin layers | follow the avatar | behind walls, since avatars are exempt (#15, #23) |
| Iris shadow pass | culling disabled (correct) | nothing to do |

Named non-player mobs: body could be culled while keeping the tag (same technique as #15).

## Default-on modules: idle cost (all estimates)

| module | idle cost |
|---|---|
| FPS, Coordinates, Ping, Armor, Potion, Boss bar, Action bar, Minimap | HUD pipeline (#7-#13, #27) |
| ParticleCore (always on) | per spawn (#21), per layer timing, refresh per tick |
| EntityCulling, ThreadPriority | worker thread; per `shouldRender` camera check / negligible |
| ChatHeads | per chat line per frame (#14) |
| ShulkerBoxUtils | per shulker per frame (#18) |
| WavyCapes, Cosmetics, SkinLayers | per avatar per frame (#23, #24); SkinLayers is third party, unmeasured |
| DynamicLights | per tick entity query (#28) |
| DiscordRpc | per tick strings (#29) |
| ToggleNametags / LadsBadge | per name tag (#20) |
| ItemPhysics, OldAnimations, VerticalBobbing, DamageTilt, Zoom, SmoothHotbar, Raised, ToggleSprint, TntTimer, TabList, KillBanner, PlayerLod, CustomSky, NotEnoughAnimations, MenuBlur, Voice Chat, Jade, Jasione | no waste found in the hooks read (CustomSky 0.7 % on Legion, 12-28); third-party mods not audited |

## 12-28 plan status

### Shipped (verified by grep today)

| idea | code |
|---|---|
| particle hook boxing (`lads.particleNoBox`) | `V/mcopt/frame/FrameMixinPlugin.java:15` |
| entity cull boxing (`lads.entityCullFast`, no visible gain) | `FrameMixinPlugin.java:16` |
| one frame pacer (`lads.onePacer`) | `V/mcopt/pace/FrameCap.java:16` |
| pacer fence sleep (opt-in only) | `FrameCap.java:23` |
| Reflex Off/On/Boost (default Off) | `V/mcopt/reflex/Reflex.java` |
| AMD Anti-Lag 2 (opt-in, unmeasured) | `V/mcopt/reflex/ReflexMixinPlugin.java:18` |
| Xaero map time slice | `V/mcopt/xaero/XaeroSlice.java:15` |
| Sodium lazy biome copy / cache sweep | `V/mcopt/sodium/SodiumMixinPlugin.java:14,15` |
| level.dat open off-thread / session lock no sync | `V/mcopt/io/mixin/MinecraftLevelDatOpenMixin.java:24`, `DirectoryLockNoSyncMixin.java:16` |
| Xaero Patreon async, config flush skip | `V/mcopt/start/mixin/XaeroLibClientPatreonMixin.java:21`, `SodiumExtraConfigWriteMixin.java:20` |
| worldgen rule fold (opt-in), biome zoom, gen hash | `V/mcopt/gen/GenMixinPlugin.java:15,16,18` |
| parallel entity tick (opt-in, inert with C2ME), client light poll floor | async mixins, `ClientLevelLightPollMixin` |
| enum values hook | `EnumValuesHook.reportOnce` from `TheLadsCoreClient26` |
| HUD cap + HudTexture | `C/config/HudSettings.java:32-45`, `V/feature/HudTexture.java` |
| sidebar snapshot cached per tick (partial) | `V/adapter/VanillaGameBridge26.java:49-79` |
| GC A/B (G1 pauses equal 1443 vs 1387 ms; ZGC worse lows; flags unchanged) | `L/Services/LaunchService.cs` ~587-620 |

### Rejected (PLAN.md section 3 and demotions)

| idea | why |
|---|---|
| math helper rewrites, own density compiler / Vector API / fma | unsafe or no gain |
| parallel block shape cache, parallel Commands, >C2ME workers, sound/narrator off thread, dropping join sound | unsafe or no gain |
| early join replies, Krypton-style net, IP_TOS, late mouse read | protocol / anti-ban risk |
| entity tick throttling, parallel entity ticking by default, async pathfinding, late chunk apply | behaviour change |
| NvAPI / DLL injectors | injection risk |
| ZGC / other GC flag changes | measured, no gain |
| Gemini G1-04/08/11, G2-03/06/07/09, G3-08/09/12, G4-02/07/11/12, G5-02/05/06/07/08/09/12 | judged wrong or unsafe |
| C2-08, C8-05, C2-02, C2-01/C8-03, C6-02, C6-03 | demoted |

### NEVER DONE (no implementation found)

| item | affects |
|---|---|
| Fabric event dispatch breakdown (P1-7, 16.7 %) | frame |
| own-player extraction (P1-14) | frame |
| allocation sites: Xaero `ConsistentBitArray`, ore generation, `SectionOcclusionGraph.scheduleFullUpdate`, Xoroshiro, climate TargetPoint | GC spikes |
| AOT cache / AutoCreateSharedArchive, prewarm after updates; AlwaysPreTouch, string dedup (the Boost class-cache agent is a different thing and exists) | boot / pauses (boot is Lads Speed's) |
| Ixeris A/B, Optimized Block Entities A/B | frame |
| ScalableLux bump; FerriteCore on 26.4; ModernFix (was "wait") | memory / light |
| AMD Anti-Lag measurement; VRR cap (C9-03); acquire swapchain image before input (C9-02); blocking pacer instead of spin (C9-06); nanosecond partial tick (C9-07); borderless flip (C9-09); GL error queries (C9-04); adaptive vsync (C9-10); Reflex default On; latency measurement | pacing (overlaps Lads Speed) |
| `lads bench` repeatable harness | proof for everything above |
| Xaero minimap draw cap (P1-5) | frame |
| HUD build deeper work (P1-6) | frame (#7-#13) |
| voice chat config writes / stdout logging (P1-3); creative tabs TCDCommons (P1-10); ordered background writer for stats/advancements/player data/options/servers.dat (P1-8); RegionFile.write exceptions ~90/s (P1-15) | hitches |
| sign/name tag/text caches (C4-01/02/05, G2-04/10); layered mobs (C4-03); glowing outline (C4-04); item bbox (C4-07); ETF/EMF ModelPart hook; FarBlockEntities lookups | frame |
| weather biome cache (C3-01), descriptor work (C3-02), Vulkan pipeline cache, atlas upload | frame / load |
| C1-02 height query, C1-04 stronghold cache, carver cache, jigsaw, C2ME density compiler A/B, palette, Structure Layout Optimizer, mixin config prep, registry reparse, DFU off-thread, auth calls, parallel tags, entity autosave spread, sound start, advancement scan | worldgen / tick / load (partly Lads Speed's) |
| tick-loop micro bundle, `cullPitCrowdPlayer` test (8.11 % in stress), ports to older versions, Sunflower join stalls | various |

## Suggested order

1. Bench scene + JFR once; do #1, #2 and the allocation profile (decides whether +20 % is reachable on CPU-bound machines).
2. Cheap, safe batch: #6-#9, #11-#14, #17-#19, #21, #28, #29.
3. Bigger: #3 (Xaero), #5 (ETF/EMF idle), #15/#16/#22 (culling), #10 A/B.
4. Pacing decision (#4) with the Lads Speed owner.
