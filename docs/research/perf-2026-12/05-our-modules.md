# 05 - Our own perf modules, Minecraft 26.4 (audit, research only)

Scope: TheLadsCore/v26_4 (package com.thelads.core.v26_2) + common. No code edited, nothing built or run.
Tags: [V] verified from code read, [G] guess / needs measurement.
Paths: V = TheLadsCore/v26_4/src/main/java/com/thelads/core/v26_2, C = TheLadsCore/common/src/main/java/com/thelads/core.
Shipped 26.4 pack (TheLadsLauncher/game-mods/26.4/client-mods.json) includes Sodium, Sodium Extra, Lithium, C2ME, BadOptimizations, FramePacer, Iris, Euphoria Patches, Better Render Distance. That makes several Lads modules inert there.

## Ranked findings (gain / risk)

### 1. Module.isEnabled() + Option getters do string work every call [V]
- C/config/Module.java:65-77: `isBlockedByServer()` calls `HypixelSafetyManager.isDisallowed(name)` (blockOf/blockFor at 353-398, `isRiskyModule` ~306-345 with ~25 equalsIgnoreCase, `address()` 447-450), then `ServerPolicy.active()`, `policy.module(name)`, `policy.refusesChanges()`.
- C/client/ladsapi/ServerPolicy.java:122-129 `applyBool`: `policy.option(module, option)` string-key lookup on every `BoolOption.get()` (BoolOption.java:21); `SliderOption.getValue()` (SliderOption.java:64) goes through `applySlider` 132-155. `playerRefusesChanges()` 107-118 walks `ModuleManager.getModule("Server Control").getOption(...)` per call.
- Called per frame by about 80 HudElements (HudManager.render 135-162, renderElements 302-345, HudElement.isEnabled 227-233) and from per-entity paths (PlayerLod bits).
- Why slow: dozens of String compares and hash lookups per module per frame, for answers that change only on server join, rule packet, bypass toggle or option write.
- Fix: global `epoch` counter bumped on those events; each Module/Option caches `(epoch, result)`. `isEnabled()` becomes one volatile int compare.
- Gain: est. 0.05-0.3 ms/frame CPU in HUD-heavy setups [G on numbers].
- Measure: JFR / async-profiler on a Legion 26.4 client with HUD on, samples under Module.isEnabled; 1% lows with 30 HUD elements.
- Risk: LOW-MED. Anti-ban gating must stay exact: invalidate on every input HypixelSafetyManager reads (address, bypass, rules). Add a test: switch server, assert module blocks at once. No packet change.

### 2. Dead / inert mixins still applied on 26.4 [V]
- Rentities off via `gate()` (V/rentities/RentitiesRenderer.java:175-180, `disable("not available on Minecraft 26.4 ...")`), but RentitiesLevelRendererMixin and RentitiesModelFeatureMixin (cancellable HEAD inject on prepareModel) are still in the mixin config. RentitiesMeshes does a WeakHashMap lookup per entity (lines 42, 51).
- ChunkPriority26 (ChunkPriority26.java:18-20: OTHER_ENGINE c2me, MESH_ENGINE sodium), PlayerChunkSenderMixin26, SectionDispatcherMixin26, SectionQueueMixin26 stand down with the shipped pack. AsyncMixinPlugin.supported() is false with c2me.
- Fix: gate with a mixin plugin `shouldApplyMixin` (as AsyncMixinPlugin does) so the config is not applied at all.
- Gain: small per frame, plus a bit of startup (fewer transformed classes) [G].
- Measure: temp counters; startup A/B with mixin debug; JFR.
- Risk: LOW.

### 3. PlayerLod synchronized gate on the per-entity path [V]
- C/perf/PlayerLod.java:27 `public static synchronized String standDownReason()`; reached from PlayerLodAvatarMixin, PlayerLodHandItemMixin, LodFlags26.avatarBits (bits 38-57, zoomed 60-64). After `decided` it still takes the monitor each call.
- Fix: volatile `reason`/`decided` with double-checked init, or compute at module toggle.
- Gain: tiny per entity, adds up with 100+ players [G]. Risk: LOW.

### 4. EntityCulling render-thread micro-costs [V]
- V/embedded/entityculling/EntityCulling.java:124-132 `exempt()`: `Minecraft.getInstance()`, about 7 instanceof, `isCurrentlyGlowing()/hasCustomName()/isPassenger()/isVehicle()`, `getBoundingBox()`, and `MobOverlayModule.outlined(PvpVisuals26.mobKind(entity))` per entity.
- Fix: cache exempt result per entity in the Cullable mixin field for 5-10 ticks; run the Mob Overlay lookup only when that module is enabled; order cheap checks first.
- `hidden()` 134-144 is fine (volatile fields only, no map).
- ArrayOcclusionCache: 524 KB byte[] wiped every 50 ms. Use a generation counter instead of the wipe. File is claimed by t6355fb03 right now; coordinate, do not edit.
- Gain: 0.05-0.2 ms/frame with many entities [G]. Risk: LOW-MED (stale exempt could cull a glowing entity; keep the cache short).
- Measure: Legion 26.4, 300 mobs in superflat, average frame time culling on/off, before/after.

### 5. MemoryGuard heuristic counts garbage as used [V]
- C/perf/MemoryGuard.java:108-125 `check()`: `heap.used()` vs `TRIM_AT` 0.85 of max. Used heap (total - free) includes uncollected garbage, so a healthy heap can read above 85% just before a young GC and trim caches for nothing (re-fetch = hitch). Cooldown limits it; it logs "MemoryGuard trimmed".
- Fix: use `MemoryPoolMXBean.getCollectionUsage()` (live set after last GC).
- Gain: fewer spurious trims and hitches [G]. Measure: grep logs for "MemoryGuard trimmed" over 30 min on Legion at 4 GB heap. Risk: LOW.

### 6. HUD has no framebuffer cache; HudFrameCap caches draw lambdas only [V]
- HudManager.render 135-162 walks every element every frame; `isExempt` 271-279 and `coverChanged` 201-223 recompute; HudElement.restoreSavedPosition ~91-101, HudSettings.getPosition 197 and getAnchor 216 are lookups per element per frame; HudFrameCap.due 167-181 replays recorded lambdas.
- New: render slow-changing elements (coords, clock, ping, idle keystrokes) into a GPU texture and blit it each frame; redraw on dirty or every 250 ms. Turn position/anchor lookups into fields refreshed on settings change.
- Gain: est. 0.2-1 ms/frame with many text elements [G].
- Anti-ban: visual only. Risk: MED (RenderPearl API on 26.4, blend/scissor state, blur on GUI scale change: invalidate on resize/scale).
- Measure: Legion 26.4, all HUD on, FPS cap off, frame time in superflat.

### 7. ClientTickMixin and tick listeners [V partial]
- V/mixin/ClientTickMixin.java: NativeMenuKey, NativeFeatures, NativeQualityOfLife at HEAD and NativeVerticalBob, NativeOldAnimations at TAIL every tick. Bodies not read; each must early-out when disabled [not verified]. `ladsSwingWhileUsing` is a WrapOperation on consumeClick: fine.
- Many features register their own ClientTickEvents (EmoteAnim26, ShowcaseEmote26, ChatTweaks26, NativeClumps, NativeCheats ...): lambda per tick, harmless (<0.01 ms). Probe classes guard on `Boolean.getBoolean` at register time: good.

### 8. Embedded ImmediatelyFast on top of Sodium [V config, G effect]
- V/embedded/immediatelyfast/feature/core/ImmediatelyFastConfig.java: all features default true; the plugin applies the Apple-GPU fix mixin regardless of vendor unless filtered. With Sodium + Sodium Extra shipped, only HUD/text batching likely has value.
- Action: list active ImmediatelyFast mixins on 26.4, disable ones targeting code Sodium replaces, measure HUD time with only the HUD batching. Risk: MED (visual glitches).

### 9. Flush batching [V flag class only]
- C/perf/FlushBatching.java is a flag class; the 26.4 Netty flush handler was not located. Packet flush batching changes when packets leave, not their content. Anti-ban flag: keep it under vanilla tick granularity and off on servers with unknown rules. [Not fully covered]

### 10. AsyncTicking [V partial]
- V/feature/async/AsyncTicking.java (ReentrantLock, region phases, self-check) is inert with c2me. Candidate to drop from the 26.4 build to cut surface.

## New optimization ideas and shipped-mod overlap
| Idea | Already shipped? | Notes |
|---|---|---|
| Block-entity culling | Ours (embedded EntityCulling covers BlockEntityRenderDispatcher); Sodium frustum-culls too | Check our BE check is not duplicate work (Sodium Extra has per-type BE distance). |
| Block-entity batching | No (EBE only as BakedBlockEntitiesProbe263) | Big for chest rooms; high effort on RenderPearl. |
| Particle culling (frustum + per-type cap) | Sodium Extra toggles only | Cheap, visual only [G]. |
| Nametag/text vertex caching | No | MED effort; FontWidthCache mixins exist, not read. |
| Far-entity animation LOD | Partly (our Player LOD, players only) | Skip setupAnim every other frame past N blocks; popping risk. |
| HUD framebuffer cache | No | Finding 6. |
| Item render cache | BadOptimizations may cover [not verified] | Check its feature list first. |
| Light update batching | Lithium/Sodium | Skip. |
| Map frames fast path | Ours (t9cb) | Not re-read. |

## Not covered
- dynamicfps, mapframes, fast pack screen and parallel packs, DisplayEntityCullingMixin, Smooth* qol mixins, cushions, particlecore, FontWidthCache, DynamicLights, GuiHudCapMixin, FarBlockEntitiesMixin: not read.
- ModuleManager tick dispatch and event bus overhead; the 26.4 flush-batching handler.
- docs/MODULE_AUDIT.md, INTEGRATED_MODULES.md, HUD_PERFORMANCE.md and the memory notes only skimmed.
- No profiling run; all gains are estimates.
