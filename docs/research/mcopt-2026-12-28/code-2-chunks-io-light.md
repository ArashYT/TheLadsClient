# C2: chunk system, chunk IO, lighting, chunk data (Minecraft 26.4 source)

Read-only code review. Nothing was built, run or measured. Every "Gain" is reasoned or a guess unless it says otherwise.

- Source root for `file:line`: `C:\Users\Administrator\lads-qa-ab\mcsrc\26.4\net\minecraft\`. Lines are of the decompiled files there.
- Mod coverage was checked in: C2ME 0.4.2-alpha.0.159 (partial decompiled source, plus `javap` on module jars), Lithium 0.27.1 (decompiled), ScalableLux 0.3.0-alpha.0.10 (`javap`). Sodium 0.9.4 was **not** available locally (only 26.3 builds), so Sodium coverage is UNVERIFIED here.

## Main result

With our 26.4 mod set, most of the famous chunk problems are already gone. What stays vanilla:

1. Entity autosave: every loaded chunk's entities serialised on the server thread in one tick.
2. Region file format work: deflate only in singleplayer, plus a full 8 KB header write and a file delete call for every chunk saved.
3. Light arrays copied several times between server engine, packet and client engine.
4. Chunk packets built one per player on the server thread, and client chunk apply on the main thread.
5. The full chunk map clone whenever a full chunk is added or removed.

None of these looks like a steady FPS win. They are hitch, server tick and allocation wins.

## Coverage table

"C2ME" and "SLux" mean the versions above, with default config.

| Vanilla problem | 26.4 with our mods | Evidence |
|---|---|---|
| Compression on the single IO thread | Fixed by C2ME: compress and parse go to its executor | `C2MEStorageThread.writeChunk` / `scheduleChunkRead` use `supplyAsync` |
| DSYNC region writes | Fixed by C2ME: `sync` forced to system property `com.ishland.c2me.chunkio.syncDiskWrites`, default false | `MixinRegionBasedStorage.onPostInit` |
| Sync status read before saving a proto chunk (`ChunkMap.java:779-801`) | Skipped by C2ME | `MixinThreadedAnvilChunkStorage.alwaysSaveChunk` returns LEVELCHUNK |
| Old-chunk blending scan during worldgen | Bypassed by C2ME (`Blender.of` uses a flag on the proto chunk); the scan itself is also made parallel | `MixinBlender`, `MixinStorageIoWorker` |
| POI data never unloaded | Fixed by C2ME: `allowPOIUnloading` defaults to true | `MixinSerializingRegionBasedStorage.c2me$unloadPoi` |
| Autosave of chunks | Reduced: C2ME ENHANCED mode saves one chunk at a time in idle server time. The vanilla loop at `ChunkMap.java:429-436` was not seen to be removed | opts-scheduling `enhanced_autosave` |
| Lock object per PalettedContainer | Fixed by Lithium: field set to null at construction | `chunk/no_locking/PalettedContainerMixin` |
| Ticket purge scans every ticket each tick | Fixed by Lithium: only positions with expiring tickets | `minimal_nonvanilla.world.expiring_chunk_tickets=true` |
| Vanilla light engine, client and server | Replaced by SLux: `blockEngine` and `skyEngine` set to null, client engine redirected | `LevelLightEngineMixin`, `ClientChunkCacheMixin` |

Profile note, from `inv-1-our-code.md` section 6: C2ME and Lithium are on 26.4, 26.3, 1.21.11, 1.21.1 and 1.20.1. **ScalableLux is missing on 26.3 and 1.20.1.** The mod versions there were not opened, so coverage outside 26.4 is UNVERIFIED.

## Findings, ranked

### C2-01 Entity autosave writes every loaded chunk in one tick
- Where: `PersistentEntitySectionManager#autoSave` (world/level/entity/PersistentEntitySectionManager.java:261-270), `#getAllChunksToSave` (:247-259), `#storeChunkSections` (:180-204); `EntityStorage#storeEntities` (world/level/chunk/storage/EntityStorage.java:89-112). Called from server/level/ServerLevel.java:897. Autosave default is 6000 ticks (server/MinecraftServer.java:205), and pausing saves too (`web-6` W6-22).
- Problem: one loop serialises every saveable entity in every loaded chunk to NBT on the server thread (:98-104). No dirty check: unchanged item frames, armor stands and farm animals are rewritten each time. Chunk saving is staggered; this is not. Empty chunks still pay a stream and list allocation (:185-188), though they are written only once (:92).
- Fix: keep a queue of chunk keys at autosave and drain it over later ticks with a time budget (for example 1 ms). `saveAll()` (:272-285, used on flush and quit) must first clear the queue and then run as vanilla. Mixin: replace the `forEach` in `autoSave`. Do **not** try to skip "unchanged" entities at first: there is no reliable dirty flag. `-Dlads.spreadEntitySave=false`.
- Thread: server. `Entity.save` reads live state and must stay there. Compression and the write are already off-thread.
- Already covered by: nobody found. C2ME's mixins on this class are an accessor, a replaced pending-unload set, an unload rewrite, and shutdown handling. Lithium's only mixin on it is movement tracking.
- Gain: one long server tick per autosave becomes many short ones. Reasoned: large only in worlds with many entities. Unmeasured. It can hitch singleplayer indirectly.
- Risk: medium. On a crash, chunks and entities can be further apart in time, so a duped or lost item is slightly more likely. Vanilla already saves chunks at other times than entities. A chunk that unloads while queued is saved by its unload path; the queue must drop it.
- Proof: world with 3000+ entities, force autosave, compare max tick ms. Then save, kill, reload and compare entity counts.
- Ports: 1.17+ has the separate entity store; line-level match on older versions UNVERIFIED.

### C2-02 LZ4 region files for singleplayer
- Where: world/level/chunk/storage/RegionFileVersion.java:29-33 (deflate, default level, 512-byte stream buffers, a new `Deflater`/`Inflater` per chunk), :35-39 (LZ4), :45-46 (default), :77 (`configure`). Only caller of `configure`: server/Main.java:114, the dedicated server.
- Problem: singleplayer can never leave deflate. This is the CPU-heavy part of a chunk save.
- Fix: two separate steps.
  - (a) Safe: keep deflate, same format, but use larger buffers (for example 8 KB) and a lower level such as 3 for region files only. Standard zlib data, readable by all tools.
  - (b) Opt-in: `RegionFileVersion.configure("lz4")` when the integrated server starts. `-Dlads.regionLz4=false`.
- Thread: worker. With C2ME, compression runs in parallel; without it, on the single IO executor, where it also delays reads.
- Already covered by: nobody. C2ME calls `RegionFileVersion.getSelected()`, `getId()` and `wrap()` while writing, so both steps should apply to it (bytecode read, not run).
- Gain: less background CPU while exploring and saving. Medium without C2ME, low-medium with it. Unmeasured.
- Risk: (a) low, slightly bigger files. (b) Bigger worlds, and external map tools or Minecraft versions without LZ4 cannot read those chunks. **Must stay off by default**: a player may open the world in another launcher or version. World content is identical in both.
- Proof: JFR CPU samples in `Deflater`/`Inflater` during a fixed flight; world size; load the world again in an unmodified client.
- Ports: (a) all modern versions. (b) versions with `region-file-compression` (web-1 says 1.20.5+).

### C2-03 Each chunk save rewrites the 8 KB header and asks the OS to delete a file
- Where: `RegionFile#write` (world/level/chunk/storage/RegionFile.java:286-316), `#writeHeader` (:337-340), delete at :305 and :312.
- Problem: only 8 header bytes change (one offset, one timestamp, :309-310), but all 8192 are written. `Files.deleteIfExists` for `c.x.z.mcc` runs after every ordinary write although such files exist only for oversized chunks (:295). On Windows every delete attempt is a path lookup that antivirus filters can slow.
- Fix: write the two changed 4-byte words at `index*4` and `4096+index*4`, after the data as today. Skip the delete unless the previous entry was external: check the external bit of the old chunk's version byte, or keep a per-region set listed once on open. `-Dlads.regionSmallHeader=false`.
- Thread: IO worker, inside `synchronized`. The order data, header, delete, free old sectors must stay, for crash safety.
- Already covered by: nobody. C2ME calls vanilla `RegionFile.write` through an invoker, so it still pays this.
- Gain: low with C2ME (no DSYNC; two extra system calls per chunk). Medium where DSYNC is on: the second synced write drops from 8 KB to 8 bytes, but it is still a synced write. Guess.
- Risk: low-medium. This is save-file code, so a bug destroys worlds. A stale `.mcc` left behind is harmless only while the header does not point to it.
- Proof: microbench of 10k writes; then a region integrity check, including oversized-chunk round trips.
- Ports: 1.15+ by general shape (UNVERIFIED line-level).

### C2-04 Light arrays are copied three times to send, then twice more to receive
- Where: network/protocol/game/ClientboundLightUpdatePacketData.java:64-70 (`data.copy().getData()`); client/multiplayer/ClientPacketListener.java:2520 (`updates.next().clone()`). ScalableLux adds two: `SWMRNibbleArray.toVanillaNibble()` clones the visible array, and `fromVanilla()` clones `getData()`.
- Problem: with ScalableLux, each non-empty section and layer costs a 2048-byte clone in the engine, a second in the packet builder, a write into the network buffer, a fresh array on decode, a clone in `readSectionList`, and one more in `fromVanilla`. The packet-builder copy is redundant when the engine already returned a private copy. The client clone is redundant when ScalableLux clones again.
- Fix: with ScalableLux loaded, skip the packet-builder `copy()` and the client `clone()`. Mixin: redirect each call to return the original. `-Dlads.lightCopy=false`.
- Thread: server for building, main for applying.
- Already covered by: nobody. The client clone alone is prior item C5 in `docs/research/perf-2026-12/01-chunk-loading*`; the server side and the ScalableLux double copy are new.
- Gain: about 4 KB less allocation per non-empty section and layer. For 15 such pairs per chunk and 200 chunks/s that is about 12 MB/s (reasoned). Fewer GC pauses while flying; no direct FPS claim.
- Risk: low on the server side **only** while ScalableLux is active: the vanilla engine returns its live array, so the copy is required there. On the client, first prove that ScalableLux's `loadLightDataHook` does not also hand the original to another holder. Wire bytes do not change.
- Proof: JFR allocation samples for `byte[]` during a fixed flight; light hash of loaded chunks before and after.
- Ports: 1.21.11 and 1.21.1 with ScalableLux. Not 1.20.1 or 26.3 (no ScalableLux).

### C2-05 The whole visible chunk map is cloned after any add or remove
- Where: `ChunkMap#promoteChunkMap` (server/level/ChunkMap.java:535-543), called while running distance updates (server/level/ServerChunkCache.java:280-290).
- Problem: one new holder clones the complete linked hash map: several arrays sized for all loaded chunks. At RD 32 that is a few hundred KB per clone (reasoned), repeated on most ticks while flying.
- Still happens with C2ME: its `ServerAccessible` status puts into and removes from the same map and sets the same dirty flag. Its overwritten getters no longer read the map, but vanilla loops such as :431 still do.
- Fix: delay the clone with C2ME present, promoting once per tick instead of on each task poll (`ServerChunkCache#pollTask` :621-629 also triggers updates). A persistent map is the wider option.
- Thread: server.
- Already covered by: nobody. C2ME lowers the entry count to full chunks only.
- Gain: low-medium allocation and some server time while flying. Reasoned.
- Risk: medium. Vanilla code expects a chunk to be visible right after promotion; that is why the once-per-tick form is only safe if C2ME really bypasses all such lookups. Iteration order must stay the same because it feeds chunk tick order.
- Proof: JFR allocation samples for `Long2ObjectLinkedOpenHashMap.clone`. **Measure before writing any code.**
- Ports: 1.14+ by general shape.

### C2-06 Chunk packets are rebuilt for every player on the server thread
- Where: `PlayerChunkSender#sendChunk` (server/network/PlayerChunkSender.java:76-84); constructor of `ClientboundLevelChunkPacketData` (network/protocol/game/ClientboundLevelChunkPacketData.java:46-56).
- Problem: heightmaps, all sections, block entity tags and light are serialised once per receiving player. Players standing together repeat identical work. In singleplayer, the memory connection ignores the batch size and sends everything pending in one go (:89-105), giving bursts.
- Fix: for LAN hosts, reuse a packet built for the same chunk in the same tick. Building off-thread is not safe without a snapshot.
- Thread: server.
- Already covered by: nobody for sharing. C2ME `notickvd` changes the memory-connection flag and the batch size in this class; what values it uses was not checked.
- Gain: none for a solo player. For N LAN players moving together, up to N-1 of N builds saved (reasoned).
- Risk: medium. It is server-to-client only, so no anti-ban issue, but Fabric mods may filter packet contents per player, and block entity tags must not be shared mutable objects.
- Proof: LAN with two clients on one elytra path; server time in `sendChunk`.
- Ports: 1.20.2+ (batched sender); older versions differ.

### C2-07 Saving copies whole chunks and all structure data on the server thread
- Where: `SerializableChunkData#copyOf` (world/level/chunk/storage/SerializableChunkData.java:359-432), called at server/level/ChunkMap.java:760. Writing is already async (:761).
- Problem: copies all sections (:376), light arrays (:371-374), heightmaps (:400), block entity NBT (:383-388) and a full NBT build of structure starts (:407). A one-block change costs the same as a new chunk. A light change also marks the chunk unsaved (server/level/ChunkHolder.java:142-168).
- Fix: cache the packed structure tag per chunk while its starts and references are unchanged. Section copy-on-write is too invasive.
- Thread: server.
- Already covered by: partly. C2ME skips the section copy when a chunk is saved because it unloads (`avoidSectionCopyOnUnload`), and in idle time saves one chunk at a time. Structure packing was not seen in its mixin targets.
- Gain: low; only chunks with structures. Guess.
- Risk: medium. A missed invalidation saves stale structure data.
- Proof: JFR server-thread samples in `packStructureData` during autosave near villages. Drop the idea if under 1%.
- Ports: 1.21.2+ for this class; older versions use `ChunkSerializer`.

### C2-08 Client applies chunks on the main thread
- Where: client/multiplayer/ClientPacketListener.java:804-817, client/multiplayer/ClientChunkCache.java:100-120, world/level/chunk/LevelChunk.java:517-537.
- Problem: all sections are parsed, light sources are scanned (:527) and block entities are created during packet handling. `LevelChunkSection#readBiomes` (world/level/chunk/LevelChunkSection.java:175-179) allocates a new container each time.
- Fix: this is prior item C7. Parse sections into new `LevelChunkSection` objects on a worker, then swap them on main. Do not delay the packet itself.
- Thread: main. Block entities, map insert and render notifications must stay there.
- Already covered by: nobody seen in C2ME, Lithium or ScalableLux. Sodium 0.9.4 UNVERIFIED.
- Gain: the only item here that directly shortens frames while flying. Size unknown; measure the split first.
- Risk: high. Packet order, mod hooks, chunk reuse. **Anti-ban:** the batch acknowledgement (ClientPacketListener.java:2437-2440) must keep its timing and value.
- Proof: time spent in `replaceWithPacketData` per frame while flying, p99.
- Ports: 1.18+.

### C2-09 Section data is moved one long at a time
- Where: network/FriendlyByteBuf.java:262-266 and :286-292; used by world/level/chunk/PalettedContainer.java:206 (read) and :403 (write).
- Problem: a bounds-checked `readLong`/`writeLong` for every word of every section, including the in-memory singleplayer connection.
- Fix: when the buffer has one NIO buffer, copy through `nioBuffer(...).asLongBuffer()` with big-endian order and move the index. Otherwise use the vanilla loop. `-Dlads.bulkLongs=false`.
- Thread: main (read), server (write).
- Already covered by: nobody found.
- Gain: low; microseconds per chunk (reasoned).
- Risk: low. Bytes must stay identical; test random arrays against the vanilla loop. Exceptions on short input must match.
- Proof: JMH plus byte-equality test.
- Ports: 1.20.1+; other versions have a similar method (UNVERIFIED).

### C2-10 POI check walks 4096 positions through a stream when a chunk loads
- Where: world/entity/ai/village/poi/PoiManager.java:252-279, called per section from SerializableChunkData.java:262; sync join in world/level/chunk/storage/SectionStorage.java:125-142 and :173-188.
- Problem: any section whose palette may hold a POI block streams `BlockPos` objects for all 4096 blocks, on the server thread, on every load.
- Fix: replace the stream with a plain loop (x fastest, then y, then z) that tests the block state first and allocates a `BlockPos` only on a hit. Same visit order as `blocksInside()`. `-Dlads.poiScan=false`.
- Thread: server. It writes POI state.
- Already covered by: nobody for the loop body. C2ME wraps the call in `SerializableChunkData.read` and posts it back to the main thread (`MixinChunkSerializer.onPoiStorageInitForPalette`), so it still runs there in full. Lithium rewrites POI searches, not this scan.
- Gain: low-medium near villages and in worlds with many beds, workstations or beehives; none elsewhere. Reasoned.
- Risk: low if the order is kept: POI record order can influence villager choice.
- Proof: load a village area 20 times; server time in `updateFromSection`; identical POI output.
- Ports: 1.14+ by general shape.

### C2-11 Uniform light arrays stay 2048 bytes
- Where: world/level/chunk/DataLayer.java:24-30 (never collapses), :86-95 (`getData` allocates for good), :133-143.
- Problem: vanilla has a compact form for uniform light but loses it as soon as data comes from disk or a packet. ScalableLux has the same gap: `fromVanilla` recognises only null and empty, and its states have no "all 15" form.
- Fix: share one immutable full-bright array inside ScalableLux until the first write. This would be a mixin into ScalableLux, better offered upstream.
- Thread: any light thread.
- Already covered by: nobody.
- Gain: 2 KB per all-15 section, memory only. ScalableLux keeps no array for sections far above terrain, so the count may be small. Guess: single-digit MB.
- Risk: medium. Writing into a shared array corrupts light across the world.
- Proof: heap histogram of `byte[2048]` and the share that is all 0xFF at RD 32. **Do this first.**
- Ports: all with ScalableLux.

### C2-12 Vanilla light engine clones its section map on every light run (26.3 and 1.20.1 only)
- Where: `LayerLightSectionStorage#swapSectionMap` (world/level/lighting/LayerLightSectionStorage.java:267-285, copy at :269); SkyLightSectionStorage.java:153-154; driven each frame by client/multiplayer/ClientLevel.java:500-502.
- Problem: while chunks stream in, the client copies the complete section map per layer, up to MB-sized arrays at high render distance (reasoned).
- Fix: ship ScalableLux for 26.3 and 1.20.1 if compatible builds exist (not checked). Do not write our own.
- Thread: main on the client, light thread on the server.
- Already covered by: ScalableLux on 26.4, 1.21.11 and 1.21.1. Nobody on 26.3 and 1.20.1.
- Gain: medium on those two profiles while flying (reasoned).
- Risk: mod compatibility only.
- Proof: JFR allocation samples in `swapSectionMap`.
- Ports: the finding is only about ports.

### C2-13 DSYNC region writes on Windows where C2ME is absent
- Where: RegionFile.java:65-66; client/Options.java:1563 (true on Windows); client/server/IntegratedServer.java:459-460.
- Problem: data and header are each a synced write, so every save waits for the disk twice.
- Fix: nothing for profiles with C2ME. For others, do not disable it silently: it protects worlds in a power loss. C2-03 reduces the cost safely.
- Thread: IO worker.
- Already covered by: C2ME on 26.4 (default off).
- Gain: none on 26.4.
- Risk: note for the owner: our 26.4 players already run without DSYNC because of C2ME. That is a durability trade that already shipped.
- Proof: not needed. Ports: n/a.

### C2-14 Entity tracking does per-move and per-tick loops over all tracked entities
- Where: `ChunkMap#move` (server/level/ChunkMap.java:1061-1071) runs over every tracked entity for each player move; the tick loop is at :1188-1221.
- Problem: cost is moves per tick times tracked entities, plus a `SectionPos` per entity in the tick loop.
- Fix: none proposed. Pairing order and timing are visible to the client.
- Thread: server.
- Already covered by: Lithium and C2ME were not checked for this path (UNVERIFIED).
- Gain: low in singleplayer. Risk: medium. Proof: profile with 2000 entities first. Ports: all.

### C2-15 One main-thread task per light-changed section
- Where: server/level/ServerChunkCache.java:461-468.
- Problem: each changed light section posts its own task to the server main thread.
- Fix: collect section keys in a concurrent set and post one drain task.
- Thread: light thread to server.
- Already covered by: UNVERIFIED. ScalableLux replaces the engine, but its bytecode was not checked for how it notifies the server.
- Gain: low (guess). Risk: low-medium: broadcast order. Proof: count tasks during a flight before doing anything. Ports: 1.14+ by general shape.

## Claims checked from the web reports

| Claim | Verdict | Evidence |
|---|---|---|
| W1-06: singleplayer always writes deflate | CONFIRMED, line numbers wrong | RegionFileVersion.java:29-33, :35-39, :45-46, :77; only caller server/Main.java:114 |
| W1-06: C2ME honors the chosen format (was UNVERIFIED) | CONFIRMED in bytecode, not run | `C2MEStorageThread.writeChunk` uses `getSelected`, `getId`, `wrap` |
| W1-07: longs copied one at a time | CONFIRMED | FriendlyByteBuf.java:262-266, :286-292 |
| W1-09: proto chunks stay referenced | NOT CONFIRMED | Vanilla swaps earlier futures to the imposter (server/level/GenerationChunkHolder.java:104-119). C2ME replaces the system. Needs a heap dump |
| W6-22: `syncWrites` true on Windows, cost on the IO thread | CONFIRMED for vanilla, PARTLY for us | Options.java:1563. C2ME turns it off on 26.4 |
| W6-24: client light runs on main | CONFIRMED | ClientLevel.java:500-502 |
| W6-25 / W6-35: sections parsed on main | CONFIRMED | ClientChunkCache.java:100-120, LevelChunk.java:517-537 |
| Chunk save split: copy on server, write off-thread | CONFIRMED | ChunkMap.java:760-761 |
| W8-05: lock objects per container, 5 to 25 MB to win | Existence CONFIRMED, gain **WRONG for us** | util/ThreadingDetector.java:20-21. Lithium 0.27.1 sets the field to null, so nothing is retained. **Drop it** |
| W8-06: full-bright arrays stay 2048 bytes | CONFIRMED for vanilla; same gap in ScalableLux | DataLayer.java:24-30; `SWMRNibbleArray.fromVanilla` |
| W8-07: do not touch the chunk batch report | AGREED | ClientPacketListener.java:2437-2440 |

## What was read

- **Read in full:** RegionFile, RegionFileVersion, IOWorker, SerializableChunkData, EntityStorage, PalettedContainer, LevelChunkSection, DataLayer, ThreadingDetector, ChunkMap, ServerChunkCache, ChunkHolder, GenerationChunkHolder, ChunkGenerationTask, ChunkTaskDispatcher, ChunkTaskPriorityQueue, DistanceManager, TicketStorage, ThreadedLevelLightEngine, LayerLightSectionStorage, SkyLightEngine, PlayerChunkSender, ClientboundLevelChunkPacketData.
- **Read in part:** SectionStorage, PoiManager, PersistentEntitySectionManager, LevelChunk, LightEngine, ClientChunkCache, ClientLevel, ClientPacketListener, RegionFileStorage, FriendlyByteBuf, HashMapPalette, MinecraftServer (save paths only).
- **Not read:** ChunkAccess, ProtoChunk, ImposterProtoChunk, SimpleBitStorage, ZeroBitStorage, the other palettes, Strategy, Configuration, ChunkTrackingView, BlockLightEngine, the chunk level trackers and LeveledPriorityQueue, ThrottlingChunkTaskDispatcher, ChunkPyramid, ChunkStep, ChunkStatusTasks, EntitySectionStorage.
- **Not checked:** other Minecraft versions' source, so every "Ports" line is from general knowledge unless it cites the mod list. Sodium 0.9.4. Mod-to-mod behaviour in a running game.

## Top 10

| Rank | ID | Gain | Risk | Effort |
|---|---|---|---|---|
| 1 | C2-01 spread entity autosave | Medium: removes a server tick spike in entity-heavy worlds (reasoned) | Medium | M |
| 2 | C2-04 drop redundant light copies | Low-medium: less garbage while flying (reasoned) | Low-medium | S |
| 3 | C2-02 cheaper region compression | Low-medium with C2ME, medium without (unmeasured) | Low (a), medium (b, opt-in) | S |
| 4 | C2-12 ScalableLux on 26.3 and 1.20.1 | Medium on those profiles (reasoned) | Low-medium | S if builds exist |
| 5 | C2-08 parse chunks off the main thread | Possibly the largest for frames, size unknown | High | L |
| 6 | C2-10 POI scan without a stream | Low-medium near villages (reasoned) | Low | S |
| 7 | C2-05 fewer chunk map clones | Low-medium while flying (reasoned) | Medium | M |
| 8 | C2-03 small region header writes | Low with C2ME (guess) | Low-medium, save files | S-M |
| 9 | C2-09 bulk long copy | Low (reasoned) | Low | S |
| 10 | C2-06 share chunk packets between LAN players | None solo, medium on LAN (reasoned) | Medium | M |

Measure first, using one JFR recording of a fixed elytra flight plus one forced autosave: C2-01, C2-04, C2-05, C2-08 and C2-10 can all be confirmed or dropped from it.
