# Verification of gemini-4-tick-math.md (G4-01 to G4-16)

Method: every cited file was opened in `mcsrc/26.4`. Nothing was built, run or measured. Notes about C2 (scalar replacement, merged divisions) are reasoning, not measurements. Lithium 0.27.1 coverage comes from the C6, C7 and W7 reports plus a class-name listing of the 26.4 jar; the mixin bodies were not read.

Counts: CONFIRMED 0, PARTLY 14, WRONG 2. Paths are relative to `net/minecraft/`.

| ID | Claim | Verdict | Correct file:line | Fix safety | Duplicate of |
|---|---|---|---|---|---|
| G4-01 | GoalSelector uses EnumSet/EnumMap instead of bit masks | PARTLY | `world/entity/ai/goal/GoalSelector.java:24-26, 46-64, 66-97`; `Mob.java:733-754` | NEEDS-CARE (live flag sets, canUse order) | T07 |
| G4-02 | Criterion triggers build LootContext with zero listeners | PARTLY (headline false) | `advancements/triggers/SimpleCriterionTrigger.java:20-47` (guard at 23) | SAFE (lazy context only) | T05, W7-02 |
| G4-03 | isInRain checked although entity is not burning | PARTLY | `world/entity/Entity.java:985-987, 1658-1661, 666-668` | SAFE | Gemini-only |
| G4-04 | Entity and particle RNG uses atomic seed | PARTLY | `world/level/levelgen/LegacyRandomSource.java:14, 32-49`; `Entity.java:250`; `client/particle/Particle.java:39` | NEEDS-CARE (loses thread check) | C6-04 (particles) |
| G4-05 | doAnimateTick double lookups, atomic RNG, weather allocations | PARTLY | `client/multiplayer/ClientLevel.java:356-401, 560-570, 584-629` | Fluid: SAFE. RNG swap: UNSAFE. Weather: NEEDS-CARE | T27 (fluid); weather Gemini-only |
| G4-06 | checkInsideBlocks allocates per block and per sweep | PARTLY | `Entity.java:1343-1416`; `world/level/BlockGetter.java:175-288` | NEEDS-CARE (re-entrancy, float order) | T16; sweep part Gemini-only |
| G4-07 | Tracker does needless work for unseen entities | PARTLY | `server/level/ChunkMap.java:1188-1223, 1458-1463`; `server/level/ServerEntity.java:101-222` | UNSAFE as written; int section compare SAFE | T10, T11 |
| G4-08 | ServerPlayer reapplies attributes and map checks | PARTLY | `server/level/ServerPlayer.java:694-721, 748-753, 810-819` | NEEDS-CARE (self-heal lost) | T21 |
| G4-09 | PathFinder streams, boxed maps, quadratic path trim | PARTLY | `world/level/pathfinder/PathFinder.java:56-57, 79, 128-134, 164-175`; `PathNavigation.java:244-247, 369-383` | NEEDS-CARE (iteration and tie order) | T08; trim and getGroundY Gemini-only |
| G4-10 | Vec3 and BlockPos churn in entity ticks | PARTLY | `Entity.java:582-589, 916-927, 1084-1103`; `LivingEntity.java:3089, 3124` | NEEDS-CARE (-0.0) | Gemini-only |
| G4-11 | StateHolder neighbour tables waste tens of MB | WRONG | `world/level/block/state/StateHolder.java:21-23, 69-77, 107-136`; `StateDefinition.java:125-126, 229-260` | NEEDS-CARE, not worth it | none (C6 table note) |
| G4-12 | Enum.values() clones and OptionalInt in hot code | WRONG (moot) | `FireBlock.java:114, 249, 264`; `SculkSensorBlock.java:226`; `LeavesBlock.java:112-138` | SAFE, already done by us | W5-09, C6 table note |
| G4-13 | Component hash and equals uncached on hot paths | PARTLY (near WRONG) | `core/component/DataComponentMap.java:174-204`; `PatchedDataComponentMap.java:233-242`; `world/item/ItemStack.java:648-654, 689-696` | SimpleMap: SAFE. Patched map: NEEDS-CARE | W7-06, C6 table note |
| G4-14 | trackingEmitters removeAll allocates each client tick | PARTLY | `client/particle/ParticleEngine.java:88-99` | SAFE in vanilla | Gemini-only |
| G4-15 | betweenClosed divisions, bobber iterators, LevelTicks full scan | PARTLY | `core/BlockPos.java:382-404`; `FishingHook.java:400-431`; `world/ticks/LevelTicks.java:101-125` | Loops: SAFE. Tick gate: NEEDS-CARE. Heap: UNSAFE | Gemini-only |
| G4-16 | Recipe lookup scans every recipe of type | PARTLY | `world/item/crafting/RecipeMap.java:48-50`; `RecipeManager.java:112-120, 169-186`; `AbstractFurnaceBlockEntity.java:171-174` | NEEDS-CARE (order, modded ingredients) | T20; index Gemini-only |

## Notes per item

**G4-01 PARTLY.** The EnumSet and EnumMap work is real. The `removeIf` lambda at 76 captures nothing, so it does not allocate per call. Full `tick()` runs every second tick; the other ticks only run `tickRunningGoals(false)`. A mask must be refreshed when `Goal#setFlags` is called directly or through `WrappedGoal`, `getFlags()` returns the live mutable set, and goal order must stay because `canUse()` draws RNG.

**G4-02 PARTLY.** Line 23 already tests `listenersForType != null && !listenersForType.isEmpty()` before `createContext` at 24. Zero listeners cost no allocation. Gemini also describes the older `Set<Listener>` / `listener.run` code. What remains is building the context only after `matcher.test` passes. `createContext` draws no RNG, so that is safe. TICK and LOCATION use an always-true matcher, so they gain only for listeners without a player predicate. "High" gain is not supported.

**G4-03 PARTLY.** The code is in `applyEffectsFromBlocks`, not `baseTick`, and runs only when `isAffectedByBlocks()`. `Level.precipitationAt` (`Level.java:955-966`) returns at once when it is not raining, so clear weather wastes one BlockPos and cheap checks. The heightmap and biome cost exists only in rain.

**G4-04 PARTLY.** There is no CAS retry loop: one CAS that throws on contention. `SingleThreadedRandomSource` uses the same generator and gives identical values. Gemini missed the biggest particle site, `Particle.java:39` (one source per particle). Swapping entities removes vanilla's cross-thread crash check, so limit it to particles. `WorldgenRandom.java:32` tests `instanceof LegacyRandomSource`: never touch worldgen or `Level.random`.

**G4-05 PARTLY, one part UNSAFE.** `animateRandom` is created at 562, not 565. Taking the fluid from the block state is safe. Moving draws from `this.random` to `animateRandom` changes RNG call order: UNSAFE. An `isAir` skip must keep the marker and ambient particle code (610-628), which leaves almost no gain. A mutable position in the weather loop needs a copy, because `rainParticlePosition` is used after the loop (392-398).

**G4-06 PARTLY.** The allocations are real, but the proposed `Shapes.block()` shortcut already exists at 1375 and air already returns early. A pooled or thread-local set is not re-entrancy safe, since block effects can move entities. A scalar clip must keep exact float order, visit order and step index.

**G4-07 PARTLY, UNSAFE as written.** Line 1209 is `sectionPosChanged = true`, not `sendChanges()`. Lines 1458-1463 are the `sendChanges` caller and are gated, not unconditional. Skipping the item-frame block (`ServerEntity.java:109-122`) when `seenBy` is empty breaks maps: it sends to all `level.players()` and calls `tickCarriedBy`. The tick counters, last-sent state, dirty data and `sendToTrackingPlayersAndSelf` must also still run. Only the int section comparison is safe.

**G4-08 PARTLY.** Both attribute paths already exit early, so the gain is tiny. They depend on creative and crouching only, not on spectator or vehicle. A cached flag stops vanilla from restoring a modifier that a mod removed.

**G4-09 PARTLY.** `trimPath` runs per new path, not per tick, and its quadratic part is a short array copy. Replacing the maps must keep HashMap iteration order and the first-minimum tie rule, or mobs pick different targets.

**G4-10 PARTLY.** The single temporaries at 582-589, 3089 and 3124 are real. `getOnPos` allocates at most one BlockPos, the returned one, not three or four. `applyEffectsFromBlocks` creates a Movement only when the list is empty or the end position differs. Any "unchanged" test must compare raw bits, so -0.0 is kept.

**G4-11 WRONG.** There is no `Reference2ObjectArrayMap` and no `populateNeighbours`. The class uses plain `Property<?>[]` and `Comparable<?>[]` arrays and `initializeNeighbors`. `valueIndex` scans property keys by identity, not values. `statesByPivotCache` already shares neighbour rows between states, so "tens of MB" has no basis.

**G4-12 WRONG (moot).** Our own `EnumValuesHook` (26.4, installed from `LadsPreLaunch`, "Jasione" module, default on) already rewrites `values()` calls in game classes. I did not check the rewrite count for each site. Several sites are also misdescribed: `RedstoneTorchBlock.java:44` is `notifyNeighbors`, `LivingEntity.java:1414` is the totem check on lethal damage, and `DiodeBlock.java:77` runs only when the block pops off. The `OptionalInt` in `LeavesBlock` is a short-lived temporary that C2 should remove.

**G4-13 PARTLY.** The hash is uncached, but the only `hashItemAndComponents` caller found is `ItemStackLinkedSet.java:11` (creative tabs), not inventories, hoppers or networking. The "missing identity shortcut" already exists inside record and fastutil `equals`. Gemini's hash formula is reversed: the real one is `prototype.hashCode() + patch.hashCode() * 31`. Caching the patched map needs invalidation on every mutation.

**G4-14 PARTLY.** The `isEmpty()` check at 88 already exists, so nothing is allocated without emitters. With emitters it is a handful of objects that live three ticks. Negligible.

**G4-15 PARTLY, one variant UNSAFE.**
- `betweenClosed`: order and shared cursor are as claimed, but C2 should merge each `/` and `%` pair, giving about two divisions, not four. A carry loop is safe if it keeps X, then Y, then Z, and the product rule for empty sizes. Worldgen uses it too.
- Fishing bobber: 426-431 is `getOpenWaterTypeForArea`; `calculateOpenWater` is 400-424 and runs only while bobbing. Tiny.
- `LevelTicks`: the full map scan each tick is real, but the map holds only chunks with pending ticks. An "earliest tick" gate must also be lowered in `addContainer` (51-60) and `updateContainerScheduling` (150-152), and stay due while a chunk fails `tickCheck`. Gemini names only `schedule`.
- The sorted or heap variant is UNSAFE: `LevelChunkTicks.unpack` (109-119) gives each chunk its own negative sub-tick range, so ticks can tie across chunks and queue insertion order decides.

**G4-16 PARTLY.** The linear stream is real, but a furnace whose last recipe still matches never scans. The scan repeats each tick only for a lit furnace with an unmatched input. An index must keep `byType` order, try the last-recipe hint first, still call `matches`, use an ordered fallback for custom ingredients, and be rebuilt on reload. Brewing is not single-item.

**"Safe to make async" section.** The advancement save matches T02. Async pathfinding applied one tick later is not vanilla-identical: UNSAFE.

## Gemini-only findings worth keeping

1. **G4-03, skip `isInRain` when `getRemainingFireTicks() <= 0`.** `clearFire` then only writes the value back. The one vanilla setter override (`Player.java:1769`, `Math.min(ticks, 1)` when invulnerable) is also a no-op there. Small change, helps only in rain. A mod that overrides `clearFire` or the setter could notice.
2. **G4-15, `LevelTicks` earliest-tick gate.** Only with all the update points above. Modest gain, on servers with many chunks holding pending ticks.
3. **G4-16, per-item recipe index.** Only useful for furnaces with inputs that match nothing, or large modded recipe sets.
4. **G4-05, weather loop allocations and second lookup.** Small, only in rain, with the position copy.
5. **G4-15, plain loop for `betweenClosed`.** Measure first.

Not worth it: G4-10, G4-14, the fishing bobber loop, `trimPath`, and `getGroundY` on its own.
