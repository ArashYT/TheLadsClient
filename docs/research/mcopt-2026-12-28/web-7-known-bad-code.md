# W7: known bad code in Minecraft Java (tick / game logic)

Researched 2026-12-28. Web sources only.

Limits, read first:
- The decompiled 26.4 tree (`lads-qa-ab\mcsrc\26.4`) did not exist, so **every vanilla line number is UNVERIFIED** and none is given. Vanilla behaviour below is inferred from Paper/Leaf/Gale diffs. Check each class in the real 26.4 source before writing a mixin.
- No in-game measurement was done. All gains are reasoned or guessed unless marked otherwise.
- "Not in Lithium" means no matching option in the 0.27.1 config doc. C2ME and ScalableLux overlap was judged from their scope, not from their mixin lists.

Sources:
- Lithium: https://github.com/CaffeineMC/lithium/blob/mc26.4-0.27.1/lithium-fabric-mixin-config.md
- Paper (commit 287332f2, 2026-12-27, MC 26.4.1): https://github.com/PaperMC/Paper/tree/main/paper-server/patches
- Leaf (ver/26.3): https://github.com/Winds-Studio/Leaf/tree/ver/26.3/leaf-server/minecraft-patches/features
- Gale (1.21-era): https://github.com/GaleMC/Gale
- Pufferfish: https://github.com/pufferfish-gg/Pufferfish ; Purpur: https://github.com/PurpurMC/Purpur ; Canvas: https://github.com/CraftCanvasMC/Canvas ; SparklyPaper: https://github.com/SparklyPower/SparklyPaper
- Mojira: `https://bugs.mojang.com/browse/MC/issues/<key>`
- Debugify: https://github.com/isXander/Debugify

## 1. What Lithium 0.27.1 already covers

All options are on by default except `compat.worldedit` (turns on with WorldEdit), `debug` and `experimental`. Because the `experimental` parent is off, `experimental.entity.block_caching`, `.block_support`, `.suffocation` and `.item_entity_merging` are **inactive** although their own flag says true.

| Category | Covers |
|---|---|
| ai | non-POI block search early exit; path node type + chunk cache; POI search; fast portals (slightly non-vanilla); raid bar/banner work; sensor stream removal; secondary POI sensor skip; task launch/run/memory; useless behaviours and sensors |
| alloc | chunk random, composter, passengers, entity iteration, tracker set, enum `values()` (piston, redstone), explosion behaviour, NBT map |
| block | state flattening, fluid flow, hopper (cache/notify/sleep), moving block shapes, redstone wire |
| block_pattern_matching | end portal search |
| cached_hashcode | hashCode caching |
| chunk | entity class groups, no locking, no validation, palette, serialization |
| client_tick | unused ambient sound / water supply / brain work on client entities; biome particles |
| collections | attributes, block entity tickers, brain, chunk tickets, entity by type / filtering / ticking, mob spawning, POI types |
| entity | collisions (block effects, intersection, movement, cramming), equipment tracking, elytra check, fast retrieval, framed maps (quadratic inventory scan, useless map updates), inactive navigations, projectile collisions, type predicates, sprint particles |
| gen | cached generator settings |
| math | fast BlockPos, fastutil math, sine LUT |
| minimal_nonvanilla | frog sensor, empty-space collisions, spawning iteration order, support cache, expiring chunk tickets |
| profiler | static profiler fields |
| shapes | blockstate cache, lazy shape context, matching, precomputed arrays, merging, specialized shapes |
| util | accessors, block entity retrieval, block/chunk/status tracking, data storage, entity movement and section tracking, inventory change / comparator / component tracking, world border listener |
| world | block entity ticking and sleeping (brewing, campfire, chest, crafter, furnace, hopper, sculk, shulker), chunk access, random/precipitation ticking, heightmaps, explosions (`skip_air` non-vanilla edge), game events, inline block access and height, raycast, temperature cache, tick scheduler |

## 2. Paper / Moonrise performance patches (26.4.1)

B = changes behaviour or timing (not allowed). S = treated here as pure speedup. SP = matters for an integrated server (high/med/low). Numbers are feature patch numbers.

| Patch | Type | SP | Note / overlap |
|---|---|---|---|
| 0002 Rewrite dataconverter | S, huge | med | replaces DFU for world upgrades; too large to port |
| 0003 Moonrise: Starlight, chunk system | S/B mix | high | covered by ScalableLux, C2ME |
| 0003 Moonrise: collisions, chunk tick iteration, palettes, bitstorage, POI | S | high | mostly Lithium/C2ME |
| 0003 Moonrise: blockstate property access, state tag/holder, fluid property reads | S | med | no Lithium option seen; overlap UNVERIFIED |
| 0003 Moonrise: Entity/Level random replacement | **B** | - | RNG change |
| 0004 Entity Activation Range 2.0 | **B** | - | |
| 0005 connection/packets, 0008 native compression | S, network | low | flag: touches network |
| 0006 voxel shape merging | S | med | Lithium shapes |
| 0007 dirt/snow spreading | S, check RNG | low | |
| 0009 oversized block entities, 0019, 0021 region writes | robustness | low | |
| 0010 BlockPos/SectionPos inlining | S | low | JIT already inlines most |
| 0011, 0023 remove streams (gossip, sensors, pathfinder) | S | low | partly Lithium ai |
| 0012 Eigencraft, 0013 Alternate Current | **B** | - | update order |
| 0014 incremental saving | **B** (timing) | high | see W7-09 |
| 0018 GoalSelector flag set ops | S | low | |
| 0020 entity load/save limit, 0027/0028 per-player spawns | **B** | - | |
| 0022 remove debug logging | S | low | |
| 0031 Optimize Hoppers | S in parts, B in parts | med | Lithium block.hopper |
| 0032 preload off main at startup | S | low | |
| 0033/0034 map holder tracking, unload map data | fix | low | W7-10 |

Inline source patches worth knowing: lazy `LootContext` in `SimpleCriterionTrigger` (W7-02); recipe "check last recipe first" (W7-05); cached map id and item-frame tick only when seen (W7-07); DFU rewrite rules cached on demand, `Either` allocations, no `toString` on NBT (W7-11); bigger expected size in `MappedRegistry`; `CrudeIncrementalIntIdentityHashBiMap` resize; `EnumProperty`/`IntegerProperty` hashCode/equals; `isInWorldBounds`/`hasChunkAt`; fluid lookup; secondary POI sensor (Lithium has it); async profile-cache save and command map build; worker count on low-core CPUs; CompoundTag memory; `ItemLore` equals/hashCode; separate dimension data IO pool; CombatTracker leak (W7-08); bell block entity leak.

"Do not load chunks during pathfinding / hoppers / maps / Vex / spawning" and "offset item frame ticking" are **behaviour changes**.

## 3. Fork extras

Behaviour changes (do not take): Pufferfish DAB, suffocation every 10 ticks, mob spawning optimisation, goal selector throttle, reduced projectile chunk loading, chunk-tick random calls; thread-unsafe / xor-shift random; in-wall check interval; climbable cache (stale after block change); skip entity move on zero motion; skip negligible planar movement and `CubePointRange` division-to-multiply (float bits); targeting check reorder (changes visibility cache use); async pathfinding, multithreaded tracker, region or parallel world ticking; Leaf 0288 `isOnFire` (drops a client flag); swapping goal/gamerule/criterion maps (iteration order risk).

Pure speedups seen by name (most micro): SIMD map colours (Paper-API plugin map path, not the vanilla client map texture, so useless to us); `Math.floor` intrinsics; faster floorMod; no iterators in `Inventory#contains`; reduce fluid lookups with no fluids; container checking bitset; biome temperature cache (Lithium has it); inline level height (Lithium); reused loot/explosion lambdas; reduce entity allocations (`computeIfAbsent` lambda in `AttributeMap`); avoid `Class.isAssignableFrom` in `ClassInstanceMultiMap`; cache shape pair key hash; advancement criteria cloning; item-merge skip for full stacks; VarInt size; skull slot lookup only when type matches; chunk serialization; chunk packet construction. Purpur is mainly features. Canvas is mainly region threading.

## 4. Mojira: open performance bugs

State as queried 2026-12-28. "Open" means unresolved; confirmation status was not checked for every row.

| Key | Summary | Relevance |
|---|---|---|
| MC-260743 | redundant entity collision checks (Confirmed, 1736 votes) | Lithium entity.collisions covers most |
| MC-270159 | autosave / save-all freezes world (since 23w44a) | W7-09 |
| MC-301114 | CombatTracker memory leak | W7-08 |
| MC-101260 | crosshair target keeps previous world on title | W7-12 |
| MC-272673 | block entity tickers leak in Level (reported 1.20.6) | UNVERIFIED on 26.4 |
| MC-305091 | item models retained after resource reload | client leak |
| MC-186052, MC-261339, MC-270896, MC-252339, MC-173001 | texture reload / offheap / player / chunkgen / POI-light leaks | verify per case |
| MC-303238, MC-5169 | signs (complex NBT / many) FPS drop | W7-13 |
| MC-249635, MC-226966 | text rendering cost, glowing signs | W7-13 |
| MC-262527, MC-195832 | item frame models, thousands of framed maps | client; MapFrameCache26 covers maps |
| MC-249302, MC-248907 | multicolour beacon beams, block marker particle | client, niche |
| MC-206978, MC-226503 | advancement unlock / revoke stutter | client |
| MC-307147 | creative inventory with large saved hotbars | client, niche |
| MC-165963, MC-218606 | respawn and smooth-lighting spikes | client |
| MC-301664 | weakly loaded chunks accumulate projectiles | gameplay, leave |
| MC-314425, MC-263407, MC-250276 | high spawn Y, spawnRadius, locate freeze | server, niche |
| MC-314510 | 26.4.1 very low FPS vs 26.4 (single report) | watch before moving to 26.4.1 |
| MC-314298 | freeze deleting worlds | client |
| MC-273024, MC-273262, MC-271756 | chunk border stutter, GC spikes | general |
| MC-263969 | narrator lag spikes | client |
| MC-190836, MC-132488, MC-5417 | blue-ice chunk loading, animated textures, many chests | 132488/5417: Sodium covers |
| MC-123584, MC-81098, MC-7895, MC-135289 | block updates, redstone dust, fences, water | Sodium/Lithium or behaviour-bound |

Closed: MC-117075, MC-1138 (Cannot Reproduce), MC-9886 (Duplicate), MC-183518 (fixed 24w33a), MC-151802 (fixed 1.14.3), MC-17630 (16w15b), MC-108469 (20w45a), MC-252228 (Won't Fix).

## 5. Write-ups and dev notes

This topic is **weak**: searches for ModernFix/CaffeineMC/ishland hotspot write-ups returned nothing specific, and no Codec/data-component profile with numbers was found. Usable items only:
- Advancement triggers: third-party mods exist for `InventoryChangeTrigger` cost ([Cerulean](https://www.curseforge.com/minecraft/mc-mods/cerulean), [Icterine](https://www.curseforge.com/minecraft/mc-mods/icterine)). Neither is shipped. Their 26.4 support was not checked.
- Debugify patch list is mostly not performance. Its disabled-in-multiplayer defaults are a reminder that client fixes can trip anti-cheat.
- AllTheLeaks targets NeoForge 1.21.1 leaks, so it does not apply to Fabric.

## 6. Gap list

Common to all: kill switch `-Dlads.<name>=false`; none sends anything from the client to a remote server differently (all are integrated-server or client-internal); "Covered by" is from the Lithium doc and mod scope. Ports are **UNVERIFIED** unless said.

### W7-01 InventoryChangeTrigger scans inventory with nobody listening
- Where: `InventoryChangeTrigger#trigger(player, inventory, changedItem)`; Leaf 0291
- Problem: every slot is read to count full/empty/occupied before `SimpleCriterionTrigger` checks for listeners.
- Fix: inject at HEAD of the 3-arg `trigger`; return if the player has no listeners for this trigger.
- Thread: server; no async needed.
- Already covered by: nobody shipped (Lithium inventory tracking is a different thing).
- Gain: small per call, larger with many mods/items moving (1.21.1 pack). Reasoned.
- Risk: very low; same outcome. Check where 26.4 stores listeners.
- Proof: spark, mass item pickup / hopper-into-player, method self time.
- Ports: 1.21.11, 1.21.1, 1.20.1 likely; 1.8.9 has a different (achievement) system.

### W7-02 LootContext built for criteria before knowing it is needed
- Where: `net.minecraft.advancements.triggers.SimpleCriterionTrigger#trigger`; Paper `sources/.../SimpleCriterionTrigger.java.patch`
- Problem: `EntityPredicate.createContext(player, player)` runs even when no listener matches the matcher. Affects tick and location triggers.
- Fix: create the context lazily, at the first listener that passes.
- Thread: server.
- Already covered by: nobody shipped.
- Gain: allocation cut per player per trigger. Reasoned.
- Risk: low. Context creation must not consume RNG (verify in `LootContext.Builder`).
- Proof: allocation profile, idle player with full advancements.
- Ports: 1.20.1 to 1.21.x likely.

### W7-03 broadcastChanges allocates per slot per tick
- Where: `AbstractContainerMenu#broadcastChanges`; Leaf 0265
- Problem: `Suppliers.memoize(current::copy)` is created for every slot every tick, changed or not.
- Fix: redirect so the supplier/copy is only made when the slot differs from the last or remote copy.
- Thread: server (also runs for the client-side player menu if called there, UNVERIFIED).
- Already covered by: nobody.
- Gain: tens of objects per player per tick, hundreds with a big modded container. Reasoned.
- Risk: listener order must stay; mods that mixin this method (1.21.1 pack) can conflict, use a redirect that fails soft. Integrated server only changes allocation, not packets.
- Proof: allocation rate with a double chest open.
- Ports: 1.17+.

### W7-04 Random tick registry lookup in grass/mycelium spread
- Where: `SpreadingSnowyBlock#randomTick`; Leaf 0297
- Problem: `level.registryAccess().lookupOrThrow(Registries.BLOCK)` on each random tick.
- Fix: redirect to `BuiltInRegistries.BLOCK`.
- Thread: server.
- Already covered by: nobody (Lithium random_block_ticking is about selection).
- Gain: tiny but constant in grassy areas. Reasoned.
- Risk: very low; no RNG change.
- Proof: spark at high `random_tick_speed`.
- Ports: 26.x; older class is `SpreadingSnowyDirtBlock` (UNVERIFIED whether it looks up).

### W7-05 Crafting grid recipe lookup ignores the previous result
- Where: `CraftingMenu` / `ResultSlot` calling `RecipeManager#getRecipeFor`; Paper source patches
- Problem: mass or shift crafting searches all crafting recipes each time.
- Fix: pass the last matched recipe as hint and test it first.
- Thread: server.
- Already covered by: nobody.
- Gain: large only for shift-click with thousands of recipes (1.21.1 pack). Reasoned.
- Risk: **not automatically identical**: if two recipes match the same grid, the hint can win where vanilla picks another. Only use when the recipe is unambiguous, otherwise skip.
- Proof: time a shift-craft of 64 in the pack.
- Ports: 1.21.x; 1.20.1 and 1.8.9 need their own check.

### W7-06 PatchedDataComponentMap equals
- Where: `PatchedDataComponentMap#equals`; Leaf 0257
- Problem: full compare where a patch size mismatch could answer at once.
- Fix: inject a size check.
- Thread: server and render.
- Already covered by: nobody (FerriteCore not shipped on 26.4).
- Gain: small. Guess.
- Risk: the check is only valid if both maps share the same prototype; follow Leaf's exact condition.
- Proof: microbench or profile of stack comparisons.
- Ports: 1.20.5+.

### W7-07 Item frames: map work and tick with no viewer
- Where: `ServerEntity#sendChanges`, `ItemFrame`; Paper source patches
- Problem: every 10 ticks vanilla reads `DataComponents.MAP_ID` from the framed stack and does per-player map work.
- Fix: cache the map id on `ItemFrame` (reset on item set); skip the loop when no player tracks the frame.
- Thread: server.
- Already covered by: Lithium `entity.framed_maps` covers only the inventory scan part.
- Gain: only on map walls. Reasoned.
- Risk: map data packets must go out at the same ticks; do not take Paper's tick offset.
- Proof: 500 framed maps, server tick time.
- Ports: 1.20.5+ (older versions use NBT, same pattern).

### W7-08 CombatTracker memory leak (MC-301114)
- Where: `CombatTracker`; Paper/Leaf source patch
- Problem: open leak report; entries are retained.
- Fix: take Paper's change. Read it against 26.4 first; if it caps entries, death messages must stay the same.
- Thread: server.
- Already covered by: nobody.
- Gain: heap on long sessions, size unknown. UNVERIFIED.
- Risk: death message text if the cap drops the relevant entry.
- Proof: mob farm soak, heap histogram of `CombatEntry`.
- Ports: all modern versions likely.

### W7-09 Autosave freeze (MC-270159)
- Where: `MinecraftServer` save path; Paper 0014
- Problem: autosave and save-all stall the world.
- Fix: first measure with C2ME installed (its async IO may remove most of it). Only then consider spreading chunk and player saves over ticks.
- Thread: server serializes, worker writes.
- Already covered by: C2ME partly (UNVERIFIED how much).
- Gain: removes periodic spikes if still present. Guess.
- Risk: high: crash consistency, mods hooking save. Save timing differs from vanilla.
- Proof: MSPT max around autosave during fast flight.
- Ports: all.

### W7-10 Map data never unloaded
- Where: Paper 0033/0034
- Problem: loaded map data and tracking state accumulate.
- Fix: unload unreferenced map data after saving.
- Thread: server.
- Already covered by: nobody.
- Gain: heap only, map-heavy worlds. Guess.
- Risk: lost map updates if unloaded dirty; mods holding references. Low priority.
- Proof: heap after exploring with many maps.
- Ports: all modern.

### W7-11 DataFixerUpper startup and upgrade cost
- Where: `DataFixerBuilder`, `Either` (datafixers library); Paper source patches
- Problem: rewrite rules and `Either` allocations are wasteful.
- Fix: cache rules on demand. Needs a library patch or mixin into a non-game jar, which Fabric may not transform.
- Thread: worker / startup.
- Already covered by: BadOptimizations/vanilla behaviour UNVERIFIED.
- Gain: only world upgrade and startup. Guess.
- Risk: data conversion correctness. Not recommended.
- Proof: upgrade an old world, time it.
- Ports: all with DFU.

### W7-12 Old world kept alive by the crosshair target (MC-101260)
- Where: `Minecraft` disconnect path (crosshair entity / hit result fields)
- Problem: report says the previous world stays referenced on the title screen.
- Fix: null those fields on level change to null. Check 26.4 first: it may already do so.
- Thread: main.
- Already covered by: nobody; check our memory-guard code before adding.
- Gain: one world's heap until next join. UNVERIFIED.
- Risk: very low.
- Proof: leave world, heap dump, path to `ClientLevel`.
- Ports: 1.8.9 and up, verify each.

### W7-13 Sign and name-tag text cost (MC-5169, MC-249635, MC-303238)
- Where: sign block entity renderer and text display submission (class names on 26.4 UNVERIFIED)
- Problem: many signs or glowing signs drop FPS.
- Fix: cache the laid-out sign lines and glow outline, or distance-cull sign text. Culling changes visuals, so make it a setting.
- Thread: render.
- Already covered by: FontWidthCache covers width only; ImmediatelyFast not shipped on 26.4; our EntityCulling does not cover text layout (UNVERIFIED).
- Gain: medium in sign-heavy lobbies and storage rooms. Guess.
- Risk: Sodium/Iris render path; this is render-side, so another agent's render findings may overlap.
- Proof: 1000 signs, FPS A/B.
- Ports: all, different code per version.

### W7-14 Small allocations (batch)
- Where: `ContextMap.Builder#buildAndValidate` (two `Sets.difference` per loot context, Leaf 0182); `Identifier#toString` concatenation (Leaf 0272); `AttributeMap` `computeIfAbsent` lambda (Pufferfish 0014); debug subscriber tick (Leaf 0283)
- Problem: avoidable garbage on hot paths.
- Fix: individual mixins, only the ones a 26.4 allocation profile actually shows.
- Thread: server; `toString` any thread.
- Already covered by: nobody.
- Gain: very small each. Guess.
- Risk: debug throttling changes debug renderers; a cached `toString` field costs memory.
- Proof: JFR allocation profile.
- Ports: varies.

Rejected as already covered or not allowed: hoppers, POI/secondary sensor, collisions (MC-260743), block entity ticker map (Leaf 0195, Lithium `collections.block_entity_tickers`), lighting, chunk system, and everything marked behaviour change.

One free check that is not new code: Lithium's four `experimental.entity.*` options are off. Turning them on is a config change, but they are labelled experimental and were not reviewed for behaviour identity here.

## Top 10

| Rank | ID | Gain | Risk | Effort |
|---|---|---|---|---|
| 1 | W7-03 broadcastChanges allocations | medium (allocation) | low, mod overlap | S |
| 2 | W7-01 InventoryChangeTrigger short-circuit | small-medium | very low | S |
| 3 | W7-02 lazy criterion LootContext | small-medium | low | S |
| 4 | W7-13 sign / name-tag text caching | medium FPS in sign-heavy scenes | medium | M |
| 5 | W7-05 recipe hint (unambiguous only) | medium on big packs | medium (result identity) | M |
| 6 | W7-09 autosave spike (measure first) | high if present | high | L |
| 7 | W7-07 item frame map work | niche, large on map walls | low-medium | S |
| 8 | W7-08 CombatTracker leak | unknown heap | low | S |
| 9 | W7-04 random tick registry lookup | tiny | very low | S |
| 10 | W7-12 crosshair world leak (verify) | one world of heap | very low | S |
