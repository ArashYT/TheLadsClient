# Chunk loading and its math: MC 26.4 research

Scope: research only, no code changed. Target: `TheLadsCore/v26_4` (Java package still `com.thelads.core.v26_2`).
Method: decompiled only the needed 26.4 classes with CFR 0.0.9 into `%TEMP%\lads-research-chunks` (no gradle genSources). Quotes come from that output (line numbers do not match the real source).
Legend: [V] = verified from decompiled code, [G] = guess / needs measurement.

## 0. Ground facts

- [V] 26.4 has a new client pipeline: `LevelExtractor` owns a `SectionUpdateTracker` backed by `RotatingSectionStorage`; `ClientChunkCache` double-buffers `LongOpenHashSet` tracking sets (`flipUpdateTrackingSets`); `ChunkPos.pack()` is used.
- [G] Sodium/Embeddium replace terrain meshing, so vanilla `SectionRenderDispatcher`, `SectionOcclusionGraph`, `ViewArea` are mostly moot on the client when they load. Our `SectionQueueMixin26` and the mesh half of `ChunkPriority26` are inactive then. C2ME also switches `ChunkPriority26` off (`OTHER_ENGINE` flag). Mod internals (Sodium, C2ME, Lithium) NOT read: no jars found locally.
- [V] Server load throttle: `DistanceManager` builds `new ThrottlingChunkTaskDispatcher(mainThreadTaskScheduler, executor, 4)`. A player-loading ticket is released only when the chunk reaches ENTITY_TICKING.
- [V] `PlayerChunkSender` batch size = `desiredChunksPerTick`, fed by the client's `ChunkBatchSizeCalculator`.

## 1. What we already ship (do not re-propose)

Read: `ChunkPriority26`, `PlayerChunkSenderMixin26`, `ChunkMapGuestViewMixin`, `ChunkMapAsyncMixin`, `ServerChunkCacheAsyncMixin`, `SectionDispatcherMixin26`, `SectionQueueMixin26`, `TheLadsLauncher/game-mods/26.4/client-mods.json`. They cover chunk send/mesh priority, guest view distance, async chunk-map work, section dispatch/queue ordering. Not read: `embedded/cushions/*` and other chunk mixins in v26_4/common, so duplicates there are possible.

## 2. Multiplayer client wins (internal only, anti-ban safe)

### C1. Light queue pacing, `ClientLevel.pollLightUpdates` [V]
```java
int lightUpdatesPerFrame = size < 1000 ? Math.max(10, size / 10) : size;
```
Waste: below 1000 queued, only ~10% drains per frame, so during a fast chunk stream light lags and sections mesh late or twice. Change: mixin on that expression; scale by a time budget (drain `max(size/3, 10)` while chunks arrive, vanilla when idle, nanoTime cap). Gain [G]: faster "fully lit" after join/teleport, fewer re-meshes. Risk low-medium (frame spikes without the time cap). Measure: join to "all visible sections non-dirty", frame-time p99, fixed path.

### C2. `LevelExtractor.setBlockDirty` 27 calls [V]
Triple loop -1..+1 around the block calling `setSectionDirty(blockToSectionCoord(x/y/z), playerChanged)` 27 times. Nearly all hit the same section. Change: compute distinct section coords per axis (max 2 each) and call 1-8 times. Gain [G]: low-medium, only in burst updates (multi-block change, explosions). Risk low (same set). Measure: replay of a 100k block-change burst.

### C3. `SectionUpdateTracker.hasAllNeighbors` [V]
```java
return this.doesChunkExistAt(level, SectionPos.offset(sectionNode, Direction.WEST)) && ... (8 neighbours)
```
Each `doesChunkExistAt` = `level.getChunk(x, z, ChunkStatus.FULL, false)` + `lightEngine.lightOnInColumn(getZeroNode(..))` (block and sky storage lookups). Repeated per section while waiting for neighbours. Change: per-column ready cache (long chunk key -> flag), invalidated on chunk add / light-on. Gain [G]: medium in the load storm; only matters with the vanilla mesher. Risk medium (stale = holes).

### C4. `ClientChunkCache$Storage.getIndex` [V]
```java
return Math.floorMod(chunkZ, this.viewRange) * this.viewRange + Math.floorMod(chunkX, this.viewRange);
```
Two integer divisions per lookup; `viewRange` is not a power of two so no mask. Option: precomputed mod table or last-hit cache. Gain tiny alone; fold into C3 if ever. Risk low.

### C5. Light array clone on receive, `ClientPacketListener.readSectionList` [V]
```java
lightEngine.queueSectionData(layer, SectionPos.of(chunkX, sectionY, chunkZ), haveData ? new DataLayer((byte[])updates.next().clone()) : new DataLayer());
```
Waste: `clone()` of each 2048-byte array (about 24 sections x 2 layers per chunk) on the main thread. Packet arrays are probably not reused [G: confirm no other holder]. Change: `@Redirect` the clone to identity. Gain [G]: ~50 KB less garbage per chunk, lower GC at 32+ chunks/s. Risk medium (aliasing).

### C6. Palette container read from packet [V read, G gain]
Per-section palette + `SimpleBitStorage` allocation and block count recompute are required by vanilla. Little to gain without a profile. Listed so nobody re-reads it.

### C7. Off-thread chunk packet pre-parse [G]
Vanilla applies the chunk-with-light packet on the main thread. Pre-parsing section data on the netty thread and swapping in on main is the larger win than micro-opts, but high risk (registries, block entity creation must stay on main). Only after C1/C5 are measured insufficient. Not packet-visible.

## 3. Integrated-server-only wins

### S1. Throttle `4` in `DistanceManager` [V]
`new ThrottlingChunkTaskDispatcher(mainThreadTaskScheduler, executor, 4)`: at most 4 load tasks in flight, and a player ticket only releases at ENTITY_TICKING. Change: `@ModifyConstant`/`@ModifyArg` raising to about `min(cores/2, 12)` for the integrated server only. Gain [G]: biggest single load-speed lever for singleplayer/LAN. Risk medium (main-thread backlog; keep the send cap). Measure: time to load radius 16 from fresh seed and from existing regions. Gate on the integrated server instance only.

### S2. `PlayerChunkSender.collectChunksToSend`, memory connection [V]
Decompiler shows `if (this.memoryConnection) ** GOTO lbl7`: takes all pending chunks and sorts them each tick. Change: keep an ordered structure, re-sort only when the set or player chunk changed. Extend `PlayerChunkSenderMixin26`. Gain [G]: small CPU, matters at view distance 32+. Risk low.

### S3. IO path, `IOWorker.loadAsync` / `RegionFile.getChunkDataInputStream` [V]
`loadAsync` runs `this.storage.read(pos)` in a consecutive-executor task, so all reads of a dimension are serialized on one thread, including inflate and `NbtIo.read`. `RegionFile.getChunkDataInputStream` is `synchronized` with `ByteBuffer.allocate` per read. Default compression DEFLATE (`RegionFileVersion`), LZ4 exists. Change: serialize only the raw byte read, run decompress + NBT parse on a worker pool; keep the pending-write lookup first. Gain [G]: large on NVMe cold loads. Risk medium-high. Skip if C2ME is loaded (it does this). Measure: JFR wall time on the IOWorker thread in a cold flight.

### S4. `SerializableChunkData.parse` [V]
Per section: `blockStatesCodec.parse((DynamicOps)NbtOps.INSTANCE, container).promotePartial(...).getOrThrow(ChunkReadException::new)`, same for `biomes` and `noise_biomes`. DFU codec parsing is allocation-heavy. Change: bit-exact hand-written fast path from `CompoundTag` palette + data into `PalettedContainer`, codec fallback on anything odd. Gain [G]: likely the biggest CPU cut after S3. Risk high; needs a differential test over thousands of real chunks.

### S5. Light apply in `SerializableChunkData.read` [V]
`queueSectionData` per layer and `retainData(pos, true)`: no clear waste. Skip.

## 4. Ranked by gain over risk

| # | Idea | Side | Gain [G] | Risk | Kind |
|---|------|------|----------|------|------|
| 1 | S1 raise throttle 4 | server | high | med | behaviour (host only) |
| 2 | C1 light queue pacing | client | med | low-med | internal |
| 3 | S3 parallel inflate+NBT (skip if C2ME) | server | high | med-high | internal |
| 4 | C2 setBlockDirty 27 -> <=8 | client | low-med | low | internal |
| 5 | S2 no per-tick full sort | server | low | low | internal |
| 6 | C5 drop light clone | client | med | med | internal |
| 7 | C3 column neighbour cache | client | med | med | internal |
| 8 | S4 NBT section fast path | server | high | high | internal |
| 9 | C7 off-thread packet pre-parse | client | high | high | internal |
| 10 | C4 getIndex modulo | client | tiny | low | internal |

## 5. Anti-ban review
All items are client-internal CPU/allocation work or integrated-server-only scheduling. None sends extra packets, alters packet content/timing toward a remote server, or reveals extra info. Cautions: gate S1/S2/S3/S4 on the integrated server instance, never remote play; do NOT alter what the client reports via `ChunkBatchSizeCalculator` (packet-visible value).

## 6. Not read / unverified
- Mod internals: Sodium, Embeddium, C2ME, Lithium (no jars locally); statements about them are [G].
- Not read: `ChunkHolder`, `ChunkStatusTasks`, `ChunkStep`, `ThreadedLevelLightEngine`, `TicketStorage`, `SectionPos`/`ChunkPos` packing, `LightEngine` family internals, `DataLayer`, rest of `RegionFile`, vanilla renderer classes (`LevelRenderer`, `SectionRenderDispatcher`, `SectionOcclusionGraph`, `ViewArea`), our `embedded/cushions/*`, other chunk mixins in v26_4/common.
- No measurements taken; all gains are estimates with a measurement method per row.
