# C7: the tick loop (integrated server tick + client tick), MC 26.4

Agent C7, 2026-12-28. Research only. Nothing was built, run or measured: **every gain below is reasoned or a guess from reading code, not a measurement.**

File references are relative to `net/minecraft/` in the decompiled 26.4 tree. "Nobody" under *Already covered by* means: no matching mixin class in Lithium 0.27.1, C2ME 0.4.2-alpha.0.159 or BadOptimizations 3.0.2 (jar listing), and none seen in our mod. Where I checked the mixin bytecode with `javap` it says **javap**; "by name" means only the mixin's name was seen.

## Short version

- The tick loop is mostly in good shape once Lithium is in. What is left is in places Lithium does not touch: **saving, sound starts, advancement triggers, menu sync, goal selection, pathfinder bookkeeping, entity tracking**.
- Things a player can *see* (spikes): T01, T02, T03, T06. Everything else lowers average server-tick cost and garbage.
- In singleplayer the server runs on its own thread, so average server savings only turn into FPS on PCs short of cores, or through less GC. Do not promise FPS for T04 to T25.

## Findings

### T01 Starting a sound blocks the main thread on the sound thread
- Where: `SoundEngine#play` (client/sounds/SoundEngine.java:391-393), `ChannelAccess#createHandle` and `#scheduleTick` (client/sounds/ChannelAccess.java:28-41, 47-60), `Channel#pumpBuffers`/`#updateStream` (com/mojang/blaze3d/audio/Channel.java:126-159)
- Problem: every sound start submits "acquire channel" to the single "Sound engine" thread and calls `handleFuture.join()` on the main thread. That same thread decodes music: `attachBufferStream` pumps 4 buffers of about 1 s of audio in one task (Channel.java:129-130), and `scheduleTick` refills streams. A sound started during that time makes the main thread wait for the whole decode. Even with an idle sound thread, each sound costs a park/unpark round trip.
- Fix: decode ahead. Wrap the `AudioStream` so `read` for the next buffer runs on a worker and the sound thread only uploads finished data. `play()` stays as it is, so its return value and maps do not change. Bigger second step: drop the join by keeping a free-channel count on the main thread; this must keep the `NOT_STARTED` result when the pool is full (SoundEngine.java:394-399).
- Thread: main waits today; decode can move to a worker. OpenAL calls stay on the sound thread.
- Already covered by: nobody. Our `SoundEngineMixin` (dynamicfps) and `SoundEngineQolMixin26` only touch mute, volume and pitch.
- Gain: removes occasional main-thread stalls when music or a jukebox starts or refills. Stall length UNVERIFIED (guess: a few ms up to tens of ms on slow CPUs). No average FPS change expected.
- Risk: low to medium. Underrun if the worker is late; stream close/seek order; Sound Physics-type mods also mix into `Channel`.
- Proof: time the `join()` with a nanoTime probe, log the max per minute. Scene: mob farm with music on, start a jukebox repeatedly. Compare p99.9 frame time.
- Ports: 1.21.x and 1.20.1 likely the same shape (UNVERIFIED). 1.8.9 uses a different sound library.

### T02 Player data, stats, advancements and level.dat are written synchronously on the server thread
- Where: `PlayerDataStorage#save` (world/level/storage/PlayerDataStorage.java:33-47), `ServerStatsCounter#save` (stats/ServerStatsCounter.java:80-90), `PlayerAdvancements#save` (server/PlayerAdvancements.java:129-141), `LevelStorageSource` (world/level/storage/LevelStorageSource.java:604-616). Callers: autosave (server/MinecraftServer.java:992-995, 623-636) and **every pause with Esc** (client/server/IntegratedServer.java:134-139)
- Problem: the server thread encodes, gzips and does file create/replace itself. Stats and advancements are written as full JSON with no dirty check, even if nothing changed. With a big pack (hundreds of advancements, long stats) and an antivirus or HDD, this is one long tick every 300 s and at each Esc. World saved data already writes on `Util.ioPool()` (SavedDataStorage.java:176-184), so vanilla has the pattern.
- Fix: encode on the server thread (snapshot), then gzip and write on one ordered IO queue. Add a dirty flag for advancements. Stats change every tick through play time (ServerPlayer.java:733-744), so a dirty flag does not help there. Join the queue on `flush=true` saves, on server stop, and before that player's files are read again.
- Thread: encode stays on the server thread; compression and disk go to IO.
- Already covered by: nobody. C2ME's autosave work is about chunks only (by name).
- Gain: smaller autosave spike, and the server is ready sooner after a quick Esc tap. Size UNVERIFIED: measure first. Largest on slow disks.
- Risk: **data safety is the whole risk.** Write order, crash between snapshot and write, `safeReplaceFile` must be kept. Must work with FastQuit's `awaitSaves`. Mods that hook the save methods may expect the file to exist on return.
- Proof: time `saveEverything` split per part on the Sunflower MC pack world; tick-time max around autosave, A/B. Kill the process mid-save, reload, compare files.
- Ports: all modern versions have synchronous player saves in some form (UNVERIFIED line by line).

### T03 Entity autosave re-encodes every loaded chunk's entities in one go
- Where: `PersistentEntitySectionManager#autoSave` (world/level/entity/PersistentEntitySectionManager.java:247-269, 180-188), `EntityStorage#storeEntities` (world/level/chunk/storage/EntityStorage.java:89-111), called from `ServerLevel#save` (server/level/ServerLevel.java:881-908)
- Problem: no dirty check and no spreading. All loaded chunks with entities are turned into NBT on the server thread in a single tick, every 300 s and on every pause. Only the final region write is async.
- Fix: spread the periodic autosave over ticks (N chunks per tick, using spare tick time). Pause, `/save-all` and shutdown keep saving everything at once.
- Thread: encoding must stay on the server thread (live entities).
- Already covered by: nobody seen. C2ME's `enhanced_autosave` handles chunks, not entities (javap).
- Gain: the autosave spike in entity-heavy worlds (farms, 300+ mod packs with large entity NBT). Reasoned; size UNVERIFIED.
- Risk: medium. Blocks and entities of one chunk are then saved further apart, so a crash inside the window can duplicate or lose an entity that moved between chunks. Vanilla already has a smaller version of this window because chunks unload independently. Keep the window at a few seconds.
- Proof: 1000 mobs with items, log max tick time at autosave, on/off.
- Ports: 1.17+ has this entity storage split (UNVERIFIED per version).

### T04 Every inventory change scans the whole inventory and all advancement listeners
- Where: `InventoryChangeTrigger#trigger` (advancements/triggers/InventoryChangeTrigger.java:27-44, matching 87-110), `SimpleCriterionTrigger#trigger` (advancements/triggers/SimpleCriterionTrigger.java:20-46)
- Problem: one slot change does a full inventory count, builds a loot context (line 24) and then walks every listener linearly. Recipe-unlock advancements are the bulk of these: roughly a thousand in vanilla (estimate, not counted), more in packs. Only listeners still locked count, so the cost is highest in new worlds.
- Fix: (a) return before the scan if the player has no listeners; (b) index listeners whose condition is a single item predicate with a plain item set: item to listeners. Predicates without a plain item set stay in an "always check" list. Matches are already collected first and run afterwards; keep the vanilla iteration order when several match, since the order decides toast and reward order.
- Thread: server.
- Already covered by: nobody.
- Gain: medium per pickup or sort in big packs. Shift-click sorting and hopper-like item flows into the player give bursts. Reasoned.
- Risk: medium. Listener add/remove and datapack reload must keep the index right. Mod-added predicates must fall back to the full check.
- Proof: microbench on the pack: pick up 1000 different stacks with a fresh player, server time in this method; check that the same advancements unlock in the same order.
- Ports: 1.20.1, 1.21.1, 1.21.11 have the trigger; internals differ. 1.8.9 has achievements instead.

### T05 The loot context for a trigger is built even when no listener needs it
- Where: `SimpleCriterionTrigger#trigger` (advancements/triggers/SimpleCriterionTrigger.java:24)
- Problem: `EntityPredicate.createContext(player, player)` runs before the first matcher. The per-tick caller is `TICK.trigger` (server/level/ServerPlayer.java:680).
- Fix: create it lazily, the first time a listener with a player predicate gets that far. Checked: building it draws no random numbers (advancements/predicates/entity/EntityPredicate.java:92-98; world/level/storage/loot/LootContext.java:139-143 only reads the level's random source).
- Thread: server.
- Already covered by: nobody.
- Gain: small, constant garbage. Pairs with T04 (same class).
- Risk: very low.
- Proof: JFR allocation profile, idle player and pickup scene.
- Ports: 1.20.1+ same idea (UNVERIFIED).

### T06 Server thread waits on disk to check whether a chunk file is full
- Where: `ChunkMap#isExistingChunkFull` (server/level/ChunkMap.java:779-799, `readChunk(pos).join()` at 786)
- Problem: when an unfinished (proto) chunk is saved, the server thread blocks on a disk read and NBT parse if the chunk type is not known yet. The only caller is `ChunkMap#save` (line 749).
- Fix: count how often it happens first; then move the check into the async part of the save.
- Thread: server today.
- Already covered by: probably C2ME's chunk IO rewrite; **UNVERIFIED**, check before any work.
- Gain: UNVERIFIED. Zero if C2ME replaces it.
- Risk: medium: the check stops a finished chunk from being overwritten by an unfinished one.
- Proof: count calls and time while flying through old terrain, with C2ME on.
- Ports: likely 1.18+ (UNVERIFIED).

### T07 GoalSelector uses sets, maps and iterators for four flags
- Where: `GoalSelector#tick` (world/entity/ai/goal/GoalSelector.java:46-63, 66-97; `removeIf` with an iterator at 76)
- Problem: for every goal of every goal-driven mob: `EnumSet` iterators in `goalContainsAnyFlags` and `goalCanBeReplacedForAllFlags`, plus an entry-set `removeIf` per run. Each mob has two selectors.
- Fix: keep flags as an int bitmask on `WrappedGoal` and in the selector, locked goals in a small array. Same goal order, same `canUse` call order, so the same RNG use. The mask must be refreshed when a goal's flags change (`WrappedGoal#setFlags`, and `Goal#setFlags` called directly on the inner goal).
- Thread: server.
- Already covered by: nobody seen. Lithium has AI tasks, sensors and pathing, but no GoalSelector class. Paper has the same idea (0018 in web-7).
- Gain: small to medium with hundreds of goal mobs. Reasoned.
- Risk: low to medium. Mods read `getAvailableGoals()` or `lockedFlags` by accessor; keep the original fields filled or bail out when another mixin is present. Our `lazyai` mixins act next to this.
- Proof: 500 zombies plus 500 cows in a closed test world, fixed seed: mspt A/B, and identical positions after 2000 ticks.
- Ports: 1.20.1 to 26.4 (names same, lines UNVERIFIED). 1.8.9 `EntityAITasks` is different code.

### T08 PathFinder bookkeeping: stream, set iteration per node, insert at front
- Where: `PathFinder` (world/level/pathfinder/PathFinder.java:56-57, 90, 128-134, 152-162, 164-174)
- Problem: targets go through a stream into a HashMap; then for each visited node *and* each neighbour the target set is iterated with a new iterator. Path rebuild uses `nodes.add(0, ...)`, quadratic in path length.
- Fix: copy the map's key order once into a `Target[]` and loop over it; append and reverse in `reconstructPath`. The array must follow the HashMap's own iteration order so ties stay the same.
- Thread: server.
- Already covered by: nobody. Lithium's `ai.pathing` covers node evaluators, block state path types and the region (by name), not `PathFinder`.
- Gain: small to medium in villages and hordes; block reads probably dominate. Reasoned.
- Risk: low.
- Proof: replay 10,000 recorded path requests old vs new; paths must be equal; compare time.
- Ports: 1.14+ similar (UNVERIFIED).

### T09 Open-menu sync allocates two objects per slot per tick
- Where: `AbstractContainerMenu#broadcastChanges` (world/inventory/AbstractContainerMenu.java:197-216, comparisons 242 and 255)
- Problem: `Suppliers.memoize(current::copy)` is built for every slot each tick, used only if the slot changed. The player's own inventory menu alone is 46 slots, always active: about 1800 objects/s per player, several times that with a big modded storage menu open.
- Fix: compare first; build the copy only on a mismatch, shared by both calls.
- Thread: server; also called on the client from the creative screen and ClientPacketListener.java:1395.
- Already covered by: nobody. Lithium's `AbstractContainerMenuMixin` only touches `getRedstoneSignalFromContainer` (javap).
- Gain: small steady garbage cut; more with modded storage. Reasoned.
- Risk: low. Server-to-client packets stay the same in content and order. Mods inject into this method, so redirect `Suppliers.memoize` instead of overwriting: that keeps the shape but saves only one of the two objects.
- Proof: JFR allocation, idle player and an open large storage screen.
- Ports: 1.17+ (UNVERIFIED).

### T10 Entity tracker does full work for entities nobody can see
- Where: `ChunkMap.TrackedEntity#sendChanges` (server/level/ChunkMap.java:1458-1462), `ServerEntity#sendChanges` (server/level/ServerEntity.java:101-222)
- Problem: runs for every tracked entity in ticking range, even with an empty `seenBy`: position path, delta codec, packet objects sent to no one.
- Fix: only skip **building packets** when `seenBy` is empty; keep every state change (`tickCount`, `teleportDelay`, `lastSent*`, `positionCodec.setBase`, dirty-data clearing, `needsSync`, `syncPosition`, interpolation tracker). Skipping the whole call is not safe: a player who starts tracking later would get other values. `sendToTrackingPlayersAndSelf` (line 220) must still run for players.
- Thread: server.
- Already covered by: nobody. Lithium `alloc.entity_tracker` only swaps the `seenBy` set type (javap).
- Gain: small in singleplayer, where most ticking entities are close enough to be seen. Better on a hosted world. Reasoned.
- Risk: medium for a small gain. Integrated-server packets only; nothing the client sends changes.
- Proof: 1000 mobs beyond tracking range but inside simulation range, mspt A/B; packet dump on approach must match.
- Ports: all modern, different code.

### T11 Tracker allocations per entity: SectionPos, Vec3, passenger walk
- Where: `ChunkMap#tick` (server/level/ChunkMap.java:1200-1201), `#move` (1061-1071), `TrackedEntity#updatePlayer` (1410-1432), `#getEffectiveRange` (1439-1449)
- Problem: a new `SectionPos` per tracked entity per tick only to compare it. `move(player)` runs per movement packet (server/network/ServerGamePacketListenerImpl.java:1219) and walks the whole entity map, allocating a `Vec3` and walking passengers for each entity.
- Fix: compare section x/y/z as ints and allocate only on change; do the distance math on raw doubles; skip the passenger walk if there are none. Do not merge or delay the `move` calls: that would change when tracking packets go out.
- Thread: server.
- Already covered by: nobody seen (Lithium's `entity_tracker` is only the set, javap; its deep-passenger change is a list type).
- Gain: small, grows with entities x players. Reasoned.
- Risk: low.
- Proof: JFR allocation with 1000 entities and a moving player.
- Ports: 1.14+ similar (UNVERIFIED).

### T12 Mob counting for spawning runs even when mob spawning is off
- Where: `ServerChunkCache#tickChunks` (server/level/ServerChunkCache.java:364-375), `NaturalSpawner#createState` (world/level/NaturalSpawner.java:68-98)
- Problem: `createState` walks all entities, with a BlockPos, a capturing lambda, a chunk query and a positional attribute lookup (biome) per non-persistent mob, before `SPAWN_MOBS` is read. With the rule off, nothing but the debug getter uses the result.
- Fix: rule off: pass an empty state (keep the real one if the debug screen asks). Rule on: replace the capturing lambda with a direct loop. **The chunk shuffle at 383 uses the level RNG and must stay.**
- Thread: server.
- Already covered by: partly. Lithium's spawner mixin only changes how `getAllEntities` is iterated (javap); C2ME's `notickvd` filters by distance.
- Gain: rule off: the whole pass, useful for lobby, parkour and creative worlds. Rule on: small.
- Risk: low; mods reading `getLastSpawnState` need a non-null value.
- Proof: 1000 non-persistent mobs, rule off, mspt A/B.
- Ports: 1.16+ similar (UNVERIFIED).

### T13 Per-chunk mob cap maps and nearest-player lookups are rebuilt constantly
- Where: `LocalMobCapCalculator` (world/level/LocalMobCapCalculator.java:15-16, 24, 48), `ChunkMap#getPlayersCloseForSpawning` (server/level/ChunkMap.java:986-999), `NaturalSpawner#spawnCategoryForPosition` (world/level/NaturalSpawner.java:178, 301, 312)
- Problem: fresh maps each tick, an immutable player list per chunk, a nearest-player search per spawn attempt, and the spawn list (`mobsAt`) looked up twice per successful pick.
- Fix: reuse and clear the maps; with one player in the level use that player directly; pass the first `mobsAt` result on to the second check when position and state are the same.
- Thread: server.
- Already covered by: partly unverified (Lithium `MobSpawnSettings` collections, by name).
- Gain: small. Reasoned.
- Risk: medium for `mobsAt`: structure mods hook it. Zero RNG calls may be added or removed (263 is RNG-sensitive). Do the maps first, the rest only if a profile shows it.
- Proof: spark profile in a night-time plains world.
- Ports: 1.18+ (UNVERIFIED).

### T14 Loot-picking mobs search for items every tick
- Where: `Mob#aiStep` (world/entity/Mob.java:480-497)
- Problem: each mob with `canPickUpLoot` queries `ItemEntity` in a box each tick, mostly finding none.
- Fix: skip the query if no item entity exists in the entity sections the box touches (cheap per-section count). Do not search less often: that changes behaviour.
- Thread: server.
- Already covered by: Lithium's class-grouped entity lists make an empty query cheap (by name), so the rest may be tiny.
- Gain: small. Guess.
- Risk: low if the count is exact.
- Proof: 500 loot-picking zombies, profile share of the "looting" section before doing anything.
- Ports: all modern.

### T15 Profiler name references are allocated per entity on both sides
- Where: `ServerLevel#tickNonPassenger`/`#tickPassenger` (server/level/ServerLevel.java:832-860), `ClientLevel` (client/multiplayer/ClientLevel.java:456-461, 473-481)
- Problem: `profiler.push(entity.typeHolder()::getRegisteredName)` creates a capturing method reference per entity per tick even though the profiler is normally inactive.
- Fix: redirect `push` to skip building the reference when the profiler is `InactiveProfiler`, or cache one supplier per entity type.
- Thread: server and main.
- Already covered by: Lithium `profiler` only speeds up `Profiler.get()` (javap).
- Gain: very small; the JIT may already remove it (UNVERIFIED).
- Risk: very low.
- Proof: JFR allocation. If the class does not show up, drop this.
- Ports: 1.21+.

### T16 Inside-block check allocates and asks the debug system on each call
- Where: `Entity#checkInsideBlocks` (world/entity/Entity.java:1343-1415; 1352-1354, 1385)
- Problem: an `AtomicInteger`, a capturing lambda and two debug-subscriber map lookups per moving entity, and a `BooleanSupplier` per non-air block.
- Fix: plain counter in a small reusable visitor object; read "any debug subscriber" once per tick.
- Thread: server and main.
- Already covered by: partly. Lithium `block_effects` only touches `StepBasedCollector` (javap).
- Gain: small. Reasoned.
- Risk: medium: re-entrant calls (a block effect that moves an entity) must not share the reused object.
- Proof: JFR allocation, 1000 items on a conveyor.
- Ports: this form is recent (1.21.5+ guess, UNVERIFIED).

### T17 Dense crowds: push cost grows with the square of the crowd
- Where: `LivingEntity#pushEntities` (world/entity/LivingEntity.java:3224-3247)
- Problem: each mob gathers and pushes all others in its box, no early exit.
- Fix: no vanilla-identical shortcut found; the result depends on each push in order. Listed so nobody repeats the search. Lower the constant only: avoid the list copy.
- Thread: server.
- Already covered by: Lithium `unpushable_cramming` (by name) for entities that cannot be pushed.
- Gain: small constant only.
- Risk: high for anything smarter (cramming RNG at 3229, motion).
- Proof: n/a.
- Ports: all.

### T18 Neighbour updates: a BlockPos and a feature-flag check per neighbour
- Where: `CollectingNeighborUpdater` (world/level/redstone/CollectingNeighborUpdater.java:148-169; 150, 153)
- Problem: in a multi-neighbour update each of six steps allocates a position and evaluates `enabledFeatures().contains(REDSTONE_EXPERIMENTS)`.
- Fix: read the flag once per update object. The position must stay immutable because blocks may keep it.
- Thread: server.
- Already covered by: nobody. Our async mixin only wraps `addAndRun` in a lock.
- Gain: small, redstone-heavy worlds only. Guess.
- Risk: low.
- Proof: large clock machine, mspt A/B.
- Ports: 1.19+; the flag check 1.21.2+ (guess, UNVERIFIED).

### T19 Default redstone wire: big update fan-out
- Where: `DefaultRedstoneWireEvaluator#updatePowerStrength` (world/level/redstone/DefaultRedstoneWireEvaluator.java:18-38)
- Problem: each wire power step builds a `HashSet` of 7 positions and updates the neighbours of each: 42 updates per wire per level step.
- Fix: none that is vanilla-identical: the update order follows the set's iteration order and contraptions depend on it. Leave it.
- Thread: server.
- Already covered by: Lithium `block.redstone_wire` (by name) for the strength calculation.
- Gain: none available under rule 1.
- Risk: breaking contraptions.
- Proof: n/a.
- Ports: all.

### T20 Recipes are looked up again when taking a crafting result; failed lookups are never remembered
- Where: `CraftingMenu` (world/inventory/CraftingMenu.java:59, 81), `InventoryMenu` (world/inventory/InventoryMenu.java:95), `ResultSlot` (world/inventory/ResultSlot.java:80-87), `RecipeManager` (world/item/crafting/RecipeManager.java:105-120, 169-186), `AbstractFurnaceBlockEntity#serverTick` (world/level/block/entity/AbstractFurnaceBlockEntity.java:154-230)
- Problem: `findFirst` over all recipes of the type for each grid change, again on each take, and each tick for a **lit** furnace whose input matches no recipe. In a pack with thousands of recipes this is the costly part of shift-click crafting.
- Fix: (a) reuse the menu's found recipe in `ResultSlot` when the grid content is unchanged; (b) a small negative cache in `CachedCheck`, keyed by the input stack including components, cleared on recipe reload. Do not pass the last recipe as a general hint: with overlapping recipes that can pick a different one than vanilla.
- Thread: server.
- Already covered by: partly. Lithium sleeps **unlit** furnaces (javap). Nobody for the rest seen; recipe mods in the pack may replace this.
- Gain: medium for crafting in big packs, close to zero in vanilla. Reasoned.
- Risk: medium: modded recipes whose match depends on world, time or player must not be cached negatively. Restrict (b) to vanilla cooking recipe classes.
- Proof: Sunflower MC pack, shift-craft 64 x 9, server time; furnace room with leftover fuel burning.
- Ports: 1.20.1 and up, different code.

### T21 Player attributes and map scan every tick
- Where: `ServerPlayer#updatePlayerAttributes` (server/level/ServerPlayer.java:687-720), `#doTick` (748-753), `#synchronizeSpecialItemUpdates` (810-818)
- Problem: attribute modifiers are looked up and updated each tick although they only depend on the game mode and similar state; every slot is checked for a map id.
- Fix: remember the last inputs and skip when equal; for the scan, test "is the item a map" before the component lookup only if no mod puts `MAP_ID` on other items.
- Thread: server.
- Already covered by: nobody.
- Gain: tiny per player.
- Risk: low, but mods that remove these modifiers rely on them coming back next tick.
- Proof: profile; expect it to be invisible. Lowest priority.
- Ports: 1.20.5+.

### T22 Each entity reserves a 100-slot queue
- Where: `Entity` (world/entity/Entity.java:302, `new ArrayDeque<>(100)`)
- Problem: about 400 to 800 bytes per entity on both sides, for a movement list that is nearly always tiny. 2000 entities x 2 sides is roughly 2 MB, plus churn when items and orbs spawn in masses.
- Fix: smaller start size (it grows on demand; behaviour identical).
- Thread: any.
- Already covered by: nobody seen.
- Gain: small heap and allocation cut. Reasoned from the array size.
- Risk: very low. One-line `@ModifyArg`/`@Redirect` on the constructor.
- Proof: heap histogram of `Object[]` with 5000 items dropped.
- Ports: 26.x and recent 1.21.x (UNVERIFIED which).

### T23 Things that stay in memory longer than needed
- Where: `CombatTracker` (world/damagesource/CombatTracker.java:41, 147-158); `SavedDataStorage` (world/level/storage/SavedDataStorage.java:44, 78-81, 192-199); `Minecraft` (client/Minecraft.java:358-359, 2172-2225, 2232-2256, 3046-3053)
- Problem: (a) a mob that keeps taking damage without a pause never clears its combat entries. (b) Map data loaded once stays until the world closes. (c) After leaving a world, `hitResult` and `crosshairPickEntity` are never set to null: the only writer is `pick`, which does nothing without a camera entity. An entity target keeps its whole `ClientLevel` reachable on the title screen.
- Fix: (c) null both fields at the end of `disconnect` and `clearClientLevel`. (a) cap the list while keeping every entry that `getMostSignificantFall` (108-139) and the last hit can select. (b) leave alone: dirty-state and mod references make it risky.
- Thread: main (c), server (a).
- Already covered by: nobody; a search of our mod found no code that clears these fields outside test probes.
- Gain: (c) up to one client world of heap on the title screen, only if the last target was an entity. UNVERIFIED by heap dump. (a) only in long-running damage farms.
- Risk: (c) very low; readers already handle null. (a) death message text.
- Proof: look at a mob, leave, heap dump, path to `ClientLevel`.
- Ports: (c) all versions, verify each.

### T24 Weather file is written on every save
- Where: `WeatherData` setters (world/level/saveddata/WeatherData.java:43-81), called from `ServerLevel` (server/level/ServerLevel.java:755-800)
- Problem: each setter marks the data dirty without comparing.
- Fix: mark dirty only if the value changed. The countdown timers do change each tick while the weather cycle runs, so this helps only with the cycle off.
- Thread: server; the write is already async.
- Already covered by: nobody.
- Gain: one tiny file per save. Not worth its own patch.
- Risk: very low.
- Proof: n/a.
- Ports: 26.x.

### T25 Positional environment attributes are recomputed on each call
- Where: `EnvironmentAttributeSystem` (world/attribute/EnvironmentAttributeSystem.java:187-194, 316-327); per-mob caller `Mob#isSunBurnTick` (world/entity/Mob.java:518-519)
- Problem: values with a biome layer do a biome lookup per call; only non-positional ones are cached per tick. Undead that burn in daylight ask each tick, before the cheap light check.
- Fix: if an attribute has no positional layer in this dimension, use the per-tick cached value (vanilla may already do this for the plain case); else cache per quart position for the tick.
- Thread: server and main.
- Already covered by: Lithium for ambient particles only (javap, `biome_particles`).
- Gain: small. Reasoned.
- Risk: medium: a mod can add layers at runtime.
- Proof: 1000 zombies at night, profile share first.
- Ports: 26.x and 1.21.11 (guess).

### T26 Client: unchanged ticking sounds send a task every tick
- Where: `SoundEngine#tickInGameSound` (client/sounds/SoundEngine.java:226-301, 240-249)
- Problem: each ticking sound posts a Vec3, a lambda and a queue task per tick even if volume, pitch and position did not change.
- Fix: remember the last sent values per instance and skip when equal.
- Thread: main posts, sound thread runs.
- Already covered by: nobody.
- Gain: tiny; fewer wake-ups of the sound thread. Do it only together with T01.
- Risk: low. Our `dynamic_fps$updateVolume` sets the channel volume from outside, so it must reset the remembered value.
- Proof: count executor tasks per second near many minecarts or bees.
- Ports: 1.20.1+ similar (UNVERIFIED).

### T27 Client: random block animation looks up the same block twice
- Where: `ClientLevel#animateTick`/`#doAnimateTick` (client/multiplayer/ClientLevel.java:560-570, 584-625; 597, 599)
- Problem: 1334 samples per tick, each doing `getBlockState` and then `getFluidState` for the same position.
- Fix: take the fluid from the block state just read (`state.getFluidState()`).
- Thread: main.
- Already covered by: Lithium covers the ambient particle part only (javap).
- Gain: small, constant: up to 1334 chunk lookups per tick. Reasoned: well under 0.1 ms.
- Risk: very low. Client visuals only; same random sequence.
- Proof: microbench of `animateTick`.
- Ports: 1.17+ similar.

### T28 Small leftovers, only if an allocation profile shows them
- Where and problem: `SpreadingSnowyBlock` registry lookup per random tick (world/level/block/SpreadingSnowyBlock.java:44-48); `PersistentEntitySectionManager#updateChunkStatus` up to four stream passes per section (world/level/entity/PersistentEntitySectionManager.java:151-170); `ContextMap` builds two set differences (util/context/ContextMap.java:69-80); lit furnace assembles a result stack each tick (AbstractFurnaceBlockEntity.java:171-177); `ItemEntity` scans fluids twice per tick (world/entity/item/ItemEntity.java:181, first in Entity.java:551; the second can be skipped only if the position did not change); `LivingEntity#tickEffects` map lookup and lambda per effect (world/entity/LivingEntity.java:835-868).
- Fix: individual one-line changes.
- Thread: server.
- Already covered by: nobody seen.
- Gain: tiny each. Guess.
- Risk: low each.
- Proof: JFR allocation profile first.
- Ports: varies.

## Not worth touching (read and fine)

`Sensing`, `BinaryHeap`, `Sensor#tick`, `MusicManager`, `ParticleEngine#tick`, `ParticleGroup`, `Gui`/`Hud` tick, `Tutorial`, `BiomeAmbientSoundsHandler`, `GameRenderer#tick`, `ClientPacketListener#tick`, `LevelTicks`, `RandomState#garbageCollect`, `ServerWaypointManager`, `ServerDebugSubscribers`, telemetry manager tick, `PlayerChunkSender`.

`Hopper`, block entity sleeping, collisions, brains, random ticks, explosion rays: covered by Lithium (by name, bodies mostly unread).

**Do not touch:** `LocalPlayer#sendChanges` (client/player/LocalPlayer.java:283-361), the client tick-end packet (client/Minecraft.java:1865, 1912). Anything there is anti-ban relevant. No finding above changes what the client sends to a server.

## Check of web-7 claims against the 26.4 source

| ID | Verdict | Evidence |
|---|---|---|
| W7-01 inventory scan before listener check | CONFIRMED | InventoryChangeTrigger.java:27-44. See T04. |
| W7-02 loot context built too early | CONFIRMED | SimpleCriterionTrigger.java:24; building it draws no RNG. T05. |
| W7-03 memoize per slot | CONFIRMED | AbstractContainerMenu.java:200. Lithium does not fix it (javap). T09. |
| W7-04 registry lookup per random tick | CONFIRMED | SpreadingSnowyBlock.java:45-46. Tiny. T28. |
| W7-05 crafting ignores last recipe | CONFIRMED | CraftingMenu.java:59, 81; InventoryMenu.java:95; ResultSlot.java:81-85. The hint is only safe without overlapping recipes. T20. |
| W7-06 component map equals does a full compare | CONFIRMED | PatchedDataComponentMap.java:233-237. Prototype and patch are compared one after the other; real cost unverified. |
| W7-07 item-frame map work | CONFIRMED | ServerEntity.java:109-126: every 10 ticks, loops over **all** players in the level. Lithium has `framed_maps` mixins (by name). Limiting it to viewers would change what far players receive. |
| W7-08 CombatTracker leak | CONFIRMED as a mechanism | CombatTracker.java:41, 147-158. Grows only while damage never pauses. Not measured. T23. |
| W7-09 autosave freeze | CONFIRMED, vanilla part | MinecraftServer.java:1037-1048 (300 s), IntegratedServer.java:134-139 (each pause). C2ME spreads chunks only. T02, T03. |
| W7-10 map data never unloaded | CONFIRMED in the lines read | SavedDataStorage.java:44, 78-81; no removal in 30-215. |
| W7-11 DataFixerUpper | NOT CHECKED | Library, outside the game source. |
| W7-12 old world kept by crosshair target | CONFIRMED by reading | Minecraft.java:2172-2225, 2232-2256, 3046-3053: nothing clears the fields. No heap dump taken. T23. |
| W7-13 sign text cost | PARTLY, main point WRONG for signs | `SignText#getRenderMessages` (world/level/block/entity/SignText.java:104-116) already keeps the split lines, so "cache the laid-out lines" gains nothing. Per-frame submission cost and glow outline remain (AbstractSignRenderer.java:57-75). Name tags not checked. |
| W7-14 small allocations | CONFIRMED, all small | ContextMap.java:69-80; Identifier.java:127-129; AttributeMap.java:45-47 (Lithium touches AttributeMap, by name); ServerDebugSubscribers.java:26-35. |

## What I read and what I did not

**Read:** the tick paths of `MinecraftServer`, `IntegratedServer`, `ServerLevel`, `ServerChunkCache`, `ChunkMap`, `ServerEntity`, `PersistentEntitySectionManager`, `EntityStorage`, `NaturalSpawner`, `LocalMobCapCalculator`, `ServerPlayer`, movement in `ServerGamePacketListenerImpl`, `Entity`, `LivingEntity`, `Mob`, `GoalSelector`, `Brain`, `PathFinder`, `PathNavigation`, `ItemEntity`, `ExperienceOrb`, furnace, campfire, hopper (first half), neighbour updater, default redstone wire (first part), game events, explosions, triggers, advancements, stats, saved data, menus, recipes, environment attributes; client `Minecraft#tick`, `ClientLevel`, `LocalPlayer`, `SoundEngine`, `ChannelAccess`, `Channel`, `MusicManager`, particles, HUD, tutorial. Relevant parts, not every line.

**Not read:** `PoiManager`/`PoiSection`, `WalkNodeEvaluator`, `PathfindingContext`, brewing stand, crafter and sculk block entities, experimental redstone evaluator, `FlowingFluid`, `LivingEntity#travel`, individual sensors and goals, `Raids`, `ClientChunkCache` tick, telemetry events, `ProfileKeyPairManager`, chat signing. Bodies of most Lithium mixins, C2ME's `player_move` and chunk IO mixins, and all BadOptimizations mixins. The earlier `perf-2026-12` reports were only searched by keyword.

## Top 10

| # | ID | Gain | Risk | Effort |
|---|---|---|---|---|
| 1 | T01 decode music off the sound thread | removes main-thread stalls at sound start (size unmeasured) | low-medium | M |
| 2 | T02 player/stats/advancement/level.dat writes off the server thread | smaller autosave and pause spike (measure first) | medium (data safety) | M |
| 3 | T04 + T05 advancement item index, lazy context | medium per item pickup in big packs, less garbage | medium / very low | M |
| 4 | T03 spread entity autosave | smaller autosave spike in entity-heavy worlds | medium | M |
| 5 | T07 goal flags as bitmask | small-medium with hundreds of mobs | low-medium | S |
| 6 | T09 menu sync without per-slot suppliers | steady garbage cut, more with modded storage | low | S |
| 7 | T20 recipe reuse on take, negative cooking cache | medium in recipe-heavy packs | medium | M |
| 8 | T08 PathFinder arrays, reverse instead of insert | small-medium in villages and hordes | low | S |
| 9 | T12 no mob counting when spawning is off | whole pass, special worlds only | low | S |
| 10 | T23c clear crosshair target on leave | up to one world of heap on the title screen | very low | S |

Cheap extras to bundle: T11, T22, T27.

**Order of work:** measure T01 (max `join()` time) and T02/T03 (split of `saveEverything`) before writing any fix. If those numbers are small, start with T04/T05, T07 and T09 instead.
