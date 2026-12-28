# code-8: Threading model and async opportunities (Minecraft 26.4)

Agent C8, 2026-12-28. Read-only source study. **Nothing was built, run or measured.** Every gain below is reasoned or a guess unless it says otherwise.

Paths are relative to the decompiled tree `C:\Users\Administrator\lads-qa-ab\mcsrc\26.4\net\minecraft\` unless they start with `common/` or `v26_4/` (those are in `TheLadsCore\`). Line numbers are from the decompiled files, not Mojang's own.

## Short answer to "maybe some stuff can be async"

Yes, but mostly not the parts people expect.

- **The simulation cannot move.** Entity ticks, block ticks, RNG and block writes share unlocked state in a fixed order. Our own parallel entity tick shows the cost: it changes tick order and RNG order (see Part 6).
- **Disk writes can move.** Mojang already moved chunks, POI, entities and `SavedData`. It left player data, stats, advancements, `level.dat` and `options.txt` as blocking writes. This is the safest group.
- **Pure decoding can move.** Client chunk sections, language files, sprite and icon decoding turn bytes into objects nobody else can see yet.
- **Some waits are not work at all.** The game thread sits in `.join()` or `managedBlock` with no frames drawn. The fix there is to keep drawing, or not to wait.
- **Do not budget the client packet queue.** Vanilla drains it fully each frame. Spreading it would delay replies the server can see, which is an anti-ban problem.

What the player feels: server-thread fixes smooth mob and block updates in singleplayer, not FPS. Render-thread fixes smooth frame time. Few items here raise average FPS.

---

## Part 1. Threads and executors

| Thread / executor | Where | What runs on it | What it blocks on |
|---|---|---|---|
| Render thread (= client main thread) | `client/main/Main.java:271`, `client/Minecraft.java:924-928` (priority 10 if more than 4 CPUs) | Input, packets, client ticks, GUI, rendering, all GL/Vulkan calls, reload "apply" | See Part 2 |
| Server thread | `server/MinecraftServer.java:294-302` (priority 8 if more than 4 CPUs) | World ticks, server packets, commands, autosave | See Part 3 |
| `Worker-Main-N` (background executor) | `util/Util.java:102`, `194-231` | Worldgen, light, chunk encode, POI read, reload prepare, search trees, vanilla meshing | Some worldgen disk reads; `encodedData::join` is on IO, not here |
| `IO-Worker-N` | `Util.java:103`, `273-283` | Region files, `SavedData` writes, screenshots, metrics | Disk; `encodedData::join` (`server/level/ChunkMap.java:762`) |
| `Download-N` (`nonCriticalIoPool`) | `Util.java:104`, `264-266` | Profile lookup, skins, Realms, block list | HTTP |
| `ChunkMap` dispatchers, light, worldgen | `server/level/ChunkMap.java:180-185` (not re-checked) | Ordered queues on the background executor | Nothing by themselves |
| `IOWorker-<type>` | `world/level/chunk/storage/IOWorker.java:41` | One ordered queue per region folder, on the IO pool | Disk |
| `ServerChunkCache.MainThreadExecutor` | `server/level/ServerChunkCache.java:589-631` | Chunk completion tasks on the server thread | It is what `managedBlock` pumps |
| `PacketProcessor` (client and server) | `network/PacketProcessor.java:14-40` | FIFO packet queue, separate from the task queue | Nothing; no budget |
| `Netty NIO/Epoll/Kqueue IO #N`, `Netty Local IO #N` | `server/network/EventLoopGroupHolder.java` | Socket IO, compression, encryption, packet encode and decode | Socket |
| `Sound engine` | `client/sounds/ChannelAccess.java:28-60` | OpenAL calls and **music decoding** | OpenAL, ogg decode |
| `Server Connector #N` | `client/gui/screens/ConnectScreen.java:95-140` | DNS and TCP connect | DNS, TCP (`:140`) |
| `Server Pinger #N` (5, daemon) | `ServerSelectionList:63-70` | Server list pings and DNS | DNS, TCP |
| `server-list-io` queue | `client/multiplayer/ServerList.java:23` | Only `saveSingleServer` (`:162-172`) | Disk |
| `download-queue` | `DownloadQueue:40` | Server resource packs | HTTP, disk |
| `User Authenticator #N` | `ServerLoginPacketListenerImpl:210` | Session check on a hosting PC | HTTP |
| `Telemetry-Sender-#` (1, daemon) | `ClientTelemetryManager:28-30` | Telemetry | HTTP |
| `Friends List` scheduler, Realms tasks | `RemoteFriendListUpdateHandler:54-56`; Realms on `Download-N` | Social and Realms polling | HTTP |
| `LanServerDetector`, `LanServerPinger` (daemon) | `LanServerDetection:25-33`, `LanServerPinger:17-32` | LAN broadcast | UDP, sleep |
| Chat filter worker | `ServerTextFilter:41-48` | Dedicated servers with a filter only | HTTP |
| `Datafixer Bootstrap` (priority 1) | `DataFixers:454-455`, joined at `Main:244` | DFU optimisation at start | CPU |
| `World Upgrader #` | `WorldUpgrader:34` | "Optimize world" | Disk |
| `ServerWatchdog` | `ServerWatchdog:40-75` | Dedicated only; not in singleplayer | Sleep |
| `ClientShutdownWatchdog`, client shutdown hook | `ClientShutdownWatchdog:26-49`, `Main:254` | Exit safety | Sleep |
| `Timer hack thread` | `Util.java:969-985` | Sleeps forever; gives Windows a 1 ms timer | Nothing |
| Tracy | `TracingExecutor.java`, `Util.java:278` | Labels only | Nothing |

Facts that matter for new async work:

- **Pool size** is `clamp(cpus - 1, 1, max)`, `max` from `-Dmax.bg.threads` (1..255, default 255): `Util.java:229-254`. FIFO `ForkJoinPool`, default priority.
- **The IO and download pools are unbounded** (`newCachedThreadPool`, `Util.java:273-283`). They give no ordering. Use a `ConsecutiveExecutor` on top.
- **At exit, background and IO pools get 3 seconds each; the download pool is not waited for** (`Util.java:268-271`). A write on `nonCriticalIoPool` can be lost. New save code must do its own join.
- **Client and integrated server share the static Netty groups** in `EventLoopGroupHolder`.
- **`managedBlock` waits by polling** every 100 microseconds (`BlockableEventLoop.java:137-154`). `schedule` also unparks the thread (`:92-95`).
- **`executeBlocking` is a plain `.join()`** when called from another thread (`BlockableEventLoop.java:83-89`).

---

## Part 2. Where the render thread blocks or does slow work

| Place | Where | What happens | Finding |
|---|---|---|---|
| Packet and task drain, every frame, no budget | `Minecraft.java:1217-1223`; `PacketProcessor.java:34-40`; `BlockableEventLoop.java:115-118` | Everything queued runs before the frame | C8-19 (leave it) |
| Chunk packet apply | `ClientPacketListener.java:804-817` to `LevelChunk.java:517-537` | Parses all sections, heightmaps, block entities | C8-05 |
| Light queue | `ClientLevel.java:284-296` | 10 or 10% per frame, all at 1000+ | C8-14 |
| Each sound started | `SoundEngine.java:391-393` | `.join()` on the sound thread | C8-06 |
| Sound device reopen | `SoundEngine.java:98-112`, `177-215` | OpenAL open on the main thread | C8-06 |
| `Options.save()` | `Options.java:1858-1928`, 18 call sites | Encode and write in place | C8-04 |
| `ServerList.save()/load()`, `HotbarManager` | `ServerList.java:33-82`, `HotbarManager.java:36-71` | Sync NBT file IO | C8-04 |
| Language load in reload apply | `LanguageManager.java:57-87` | Reads and parses all language JSON | C8-11 |
| World open, Create World | `WorldOpenFlows.java:249`, `CreateWorldScreen.java:191` | `managedBlock`, no frames | C8-08 |
| Profile and user properties | `Minecraft.java:2302`, `2656-2660`; `IntegratedServer.java:95` | `.join()` on HTTP started at launch | C8-09 |
| Block list | `PlayerSocialManager.java:108-115` | `.join()` on HTTP | C8-09 |
| Registry load on join | `RegistryDataCollector.java:98-102` | `.join()`, then the finish packet is sent | C8-19 (leave order alone) |
| Quit to title | `Minecraft.java:2205`, `IntegratedServer.java:405-412` | Waits for a server tick before the saving screen | C8-10 |
| `level.dat` on world load | `Minecraft.java:2085` | Sync gzip write | C8-01 |
| Screenshot copy | `Screenshot.java:107-145` | Per-pixel loop; PNG is already on IO (`:56-88`) | C8-13 |
| World list icons | `WorldSelectionList.java:762-775` | PNG read and decode per entry | C8-12 |
| Map textures | `MapTextureManager.java:100-115` | 16384 pixel writes and an upload per changed map | Our map frame path covers this area |
| Entity add | `ClientPacketListener.java:516-538` | Entity constructor, sound instance | Must stay |
| Command tree | `ClientCommonPacketListenerImpl.java:351-354`, `SuggestionBox.java:98-100` | `getRoot` builds the node tree. Bytes were already decoded on Netty | One-off on join, cost UNVERIFIED |
| Tags | `ClientPacketListener.java:1782-1792` | Applied on main | Must stay (rebinds shared registries) |
| Recipes, stats, player info | `ClientPacketListener.java:1663-1666`, `1686-1700`, `1959-1980` | Cheap | None |
| Advancements | `ClientPacketListener.java:1633-1636` | `advancements.update`; body not read | UNVERIFIED |
| Skins | `SkinManager.java:74`, `SkinTextureDownloader.java:51-65` | Already async | None |
| Disconnect | `Connection.java:404` | `awaitUninterruptibly` on close | Small, leave |

Checked and **fine**: `CommandSuggestions:149-151` and `AccountProfileKeyPairManager:58-62` only join when `isDone`. `FontManager:301` and the `ModelManager:101-164` joins run after `allOf` on workers.

---

## Part 3. Where the server thread blocks

| Place | Where | What happens | Finding |
|---|---|---|---|
| Player save | `PlayerList.java:295-306`; `PlayerDataStorage.java:33-47`; `NbtIo.java:27-29` | Encode, gzip and **SYNC** write per player | C8-01 |
| Stats | `ServerStatsCounter.java:80-90` | Pretty JSON straight onto the real file | C8-02 |
| Advancements | `PlayerAdvancements.java:129-141` | Same | C8-02 |
| `level.dat` | `MinecraftServer.java:613`; `LevelStorageSource.java:586-612` | Gzip, SYNC, replace | C8-01 |
| Autosave, every 300 s | `MinecraftServer.java:992-995`, `1021-1048` | `saveEverything` in one tick | C8-03 |
| Save on each pause | `IntegratedServer.java:130-139` | Same, on each ESC | C8-03 |
| Flush save on world open | `IntegratedServer.java:109` | Full flush before the world is ready | C8-10 |
| Entity autosave | `PersistentEntitySectionManager.java:261-270` | Encodes every loaded entity chunk in one tick | C8-03 |
| Entity chunk load | `EntityStorage.java:52-80` | DataFixer and entity creation | C8-15 |
| Chunk save | `ChunkMap.java:739-777` | `copyOf` on thread, encode on worker | None (good split) |
| Chunk save loop | `ChunkMap.java:429-436` | No per-tick cap, but mostly drained already by `saveChunksEagerly` (`:487-503`) | See C8-03 |
| Existing chunk check | `ChunkMap.java:786` | Disk read `.join()` | C8-16 |
| POI | `SectionStorage.java:184` | `.join()` if not prefetched | C8-16 |
| Sync `getChunk` | `ServerChunkCache.java:144-173` | `managedBlock` until the chunk is ready | Must stay: callers need the chunk now |
| Structure search | `StructureCheck.java:122-125` | Disk scan `.join()` per candidate | C8-07 |
| `SavedData` first use | `SavedDataStorage.java:77-103` | Sync read and DataFixer, once per file | Small |
| `SavedData` save | `SavedDataStorage.java:150-219` | Encode on thread, write on IO | C8-17 (safety hole) |
| Entity wait | `ServerLevel.java:1888-1901` | `managedBlock` | Rare |
| Respawn search | `ServerPlayer.java:451-455` | `managedBlock` | Rare |
| Chunk packets | `PlayerChunkSender.java:76-84` | Builds the packet per player | C8-18 |
| `/reload` | `MinecraftServer.java:1528-1577` | Pack open and tags on thread, `managedBlock` at `1572-1573` | Command only |
| Join load | `PlayerList.java:289-291`, `765-769`, `796-801` | Sync reads | Small, once per join |
| User cache, op and whitelist files | `CachedUserNameToIdResolver.java:176-182`; `StoredUserList.java:131-136` | Rewrites the file | Small, mostly dedicated |
| Structure templates | `StructureTemplateManager.java:87-107` | Sync read, cached once per template | None |

`ServerFunctionLibrary` (command functions) was not opened. It is part of `loadResources`, which runs on the executor (`MinecraftServer.java:1541-1550`).

---

## Part 4. Singleplayer coupling

**Client waits for server**
1. Opening a world: waits until the server is ready and the overlay is gone, about 60 frames per second (`Minecraft.java:2107-2118`). The window stays alive.
2. Quitting: `server.halt(false)` runs **before** the "Saving world" screen is set (`Minecraft.java:2205-2206`). `IntegratedServer.halt` uses `executeBlocking`, so the client hangs until the server thread reaches its task queue (`IntegratedServer.java:405-412`). FastQuit does not remove this wait.
3. Then the `while (!server.isShutdown())` loop (`Minecraft.java:2210-2213`). FastQuit skips this one.
4. `publishServer` runs on the client thread and touches server state (`IntegratedServer.java:252-270`).

**Server follows client**
1. `isPaused()` is read across threads each tick (`IntegratedServer.java:132`). The pause edge triggers a full save (`:134-139`).
2. Render distance and other options are read across threads (`:149-160`).
3. Our `SmoothServerMixin26` shifts `nextTickTimeNanos` to line up with the client tick, singleplayer only and not when published. I read the mixin, not the phase maths.

**Packets inside one game are still fully encoded and decoded.** `LocalFrameEncoder.java:7-10` and `LocalFrameDecoder.java:17-20` only wrap the buffer; the normal packet encoder and decoder stay in the pipeline. That work is on Netty Local threads, so it costs CPU but not frame time. The memory connection has no chunk batch cap (`PlayerChunkSender.java:89`), so a singleplayer join or teleport arrives as one burst on the render thread. That makes C8-05 most useful in singleplayer.

---

## Part 5. Verdicts on web-6 claims about vanilla

| web-6 claim | Verdict | Evidence |
|---|---|---|
| `PlayerList#save` is synchronous | CONFIRMED, and worse: writes use `SYNC` | `PlayerList:295-306`, `NbtIo:27-29` |
| `level.dat` save is synchronous | CONFIRMED | `MinecraftServer:613`, `LevelStorageSource:586-612` |
| Autosave and pause save run on the server thread | CONFIRMED | `IntegratedServer:134-139`, `MinecraftServer:1021-1029` |
| `SavedDataStorage` is async, `saveAndJoin` blocks | PARTLY: with nothing dirty it does not wait for an earlier write | `SavedDataStorage:155-156`, `221-223` |
| Worker pool is `cpus - 1`, FIFO | CONFIRMED | `Util:194-254` |
| GLFW window and event calls | WRONG for 26.4: it uses SDL | `Minecraft:943`, `2211` |
| Skins download off-thread | CONFIRMED | `SkinTextureDownloader:55-64` |
| Screenshot PNG off-thread | CONFIRMED, pixel copy still on the render thread | `Screenshot:56`, `107-145` |
| World list loads async | CONFIRMED, icons do not | `LevelStorageSource:278`, `WorldSelectionList:762-775` |
| Chunk bytes on Netty, sections on main | CONFIRMED | `ClientboundLevelChunkPacketData:32-40`, `LevelChunk:517-537` |
| Chunk snapshot on server thread, encode on worker | CONFIRMED | `ChunkMap:760-762` |
| `IOWorker` off-thread and ordered | CONFIRMED | `IOWorker:41`, `125-236` |
| `syncWrites` on by default on Windows | CONFIRMED | `Options:1563`. Region writes only, off-thread. C2ME also hooks this |
| Model, texture, font prepare on workers | CONFIRMED | `ModelManager:101-164`, `TextureManager:83-99`, `FontManager:93-101` |
| Languages load on main in apply | CONFIRMED | `LanguageManager:57-87` |
| Sounds prepare async, apply on main and reopen the device | CONFIRMED | `SoundManager:57`, `92-111` |
| `ParticleEngine#tick` is single-threaded | CONFIRMED (no executor in the file) | `ParticleEngine:82` |
| Light updates apply on main | CONFIRMED | `ClientLevel:284-296` |
| Structure search waits on disk | CONFIRMED | `StructureCheck:125` |

---

## Part 6. Review of our own parallel features

### Parallel entity ticking: keep off
`v26_4/.../feature/async/`. It applies only on a client with no `async` and no `c2me` (`AsyncMixinPlugin.java:22-30`), so it is inactive in the shipped 26.4 set. **If C2ME is missing it is on by default.** Problems when it runs:

1. **Not vanilla-identical.** Sequential entities tick first, then four checkerboard phases (`AsyncTicking.java:201-242`). Order differs from vanilla.
2. **Level RNG order depends on thread timing.** `ServerLevelAsyncMixin.java:36-39` swaps `level.random` for a thread-safe one in the constructor, even when the parallel path is not used. Loot sequences are locked but their order is not fixed (`SharedStateAsyncMixins.java:46-56`).
3. **Two runs differ.** A self-check picks the path by measured time (`AsyncTicking.java:140-165`).
4. Section moves wait until the phase ends (`EntitySectionCallbackAsyncMixin.java:22-37`), so other entities see old positions.
5. Block writes are locked, reads are not (`LevelAsyncMixin.java:19-32`). Only region spacing protects them.
6. An exception leaves an entity half-ticked (`AsyncTicking.java:223-224`).
7. **Possible deadlock:** the server thread waits in `invokeAll` (`:230`). `getChunk` is intercepted (`ServerChunkCacheAsyncMixin.java:21-35`), `getChunkFuture` is not. A mod that joins the server executor from a worker would hang. Reasoned, not seen.

This breaks hard rule 1 of the brief. See C8-20. For the same reason I do not support web-6's W6-38 (making it run next to C2ME).

### FlushBatching: correct, but may rarely turn on
`v26_4/.../mixin/ConnectionActivityMixin.java:44-55`, `common/.../perf/FlushBatching.java`.
- Packet order and content do not change. TCP grouping does, by up to one event-loop pass. A server could see that, so the gate is needed.
- The address is chosen at `channelActive`. `getCurrentServer()` reads the play listener (`Minecraft.java:2631-2633`), which does not exist yet on a fresh connect. The code then falls back to the resolved socket host (`FlushBatching.java:44`).
- With an SRV record that host may not be a name the safety list knows. It then fails closed, which is safe, but the feature would be silently off on our own server. UNVERIFIED; the next connect log can settle it.
- The decision is not repeated if rules change during the session.
- The neighbouring Connection Tuning is **not** gated by server rules: `ConnectionTuning.java:16` checks only its own switches. C9-12 covers that; I confirm it.

### Budgeted light poll: safe, one weak spot
`common/.../perf/LightPollBudget.java:62-90`. Order is kept and it is client-only. But the floor is a fixed 10 updates, while vanilla's is 10% of the queue. With slow updates and a queue of 900, vanilla runs 90 and ours may stop near 10. The queue can then reach 1000 and flush all at once (`:67-76`). See C8-14.

### FastQuit: no bug found
It skips the `isShutdown` loop, tracks the server thread and waits before the world is opened again. Kill switch `lads.fastquit`. Any new save writer must be joined **on the server thread before `storageSource.close()`**. FastQuit's thread tracking then covers it too.

---

## Part 7. Ranked findings

Coverage notes come from mixin lists and method names in C2ME 0.4.2-alpha.0.89 **for 26.3**, Lithium 0.26.6 for 26.3 and Sodium 0.9.2 for 26.3. The 26.4 jars were not available, so "covered by" is UNVERIFIED for the exact shipped builds.

### C8-01 Write player data and level.dat off the server thread
- Where: `PlayerDataStorage#save` (`world/level/storage/PlayerDataStorage.java:33-47`); `LevelStorageAccess#saveDataTag` (`LevelStorageSource.java:586-612`); options at `nbt/NbtIo.java:27-29`; caller `PlayerList.java:295-306`
- Problem: the server thread gzips and writes with `StandardOpenOption.SYNC`, so it waits for the disk itself. Then it renames files with up to 10 retries (`Util.java:878-914`). This happens on each autosave and each pause.
- Fix: build the tag on the server thread. Hand it to one ordered writer per world (`ConsecutiveExecutor` on `Util.ioPool()`) that does gzip, temp file and `safeReplaceFile`. Kill switch `-Dlads.asyncPlayerSave=false`.
- Thread: server; the encode stays because it reads the live player. The write can move.
  - Data: the finished tag, owned only by the writer. `CompoundTag.CODEC` copies on encode (`CompoundTag.java:28-37`), so custom data is detached. Modded tags put in by reference are UNVERIFIED; a `copy()` closes that gap cheaply.
  - Order: single writer, so last save wins as in vanilla.
  - Must join: `stopServer` before `storageSource.close()` (`MinecraftServer.java:643-698`), any flush save, a load of the same UUID, and world backup.
  - Crash: the temp file and rename stay, so a crash leaves the old or the new file. The new risk is losing a save that was queued milliseconds before. Vanilla already has that gap between player and chunk files, because chunks go through `IOWorker`.
- Already covered by: nobody found (C2ME has no player or `level.dat` mixin in its list).
- Gain: about 5-50 ms off the server tick on pause and autosave, more on a hard drive. Guess.
- Risk: medium, because it is save data. No determinism or anti-ban impact. Mods that read `playerdata` right after a save would need the join.
- Proof: tick time on 20 pauses and on `/save-all`, SSD and HDD. Kill the process in a loop during saves, then check that every file loads. Quit and rejoin fast 50 times.
- Ports: 1.21.11, 1.21.1 and 1.20.1 have the same shape by memory (UNVERIFIED). 1.8.9 differs.

### C8-02 Stats and advancements: safe replace, off-thread, skip when unchanged
- Where: `ServerStatsCounter#save` (`stats/ServerStatsCounter.java:80-90`); `PlayerAdvancements#save` (`server/PlayerAdvancements.java:129-141`)
- Problem: both write pretty JSON directly over the real file, on the server thread, even when nothing changed. A crash mid-write leaves a broken file. **This is a data-safety bug as well as a speed one.**
- Fix: encode on the server thread. The C8-01 writer builds the string, writes a temp file and renames it. Skip if the encoded result equals the last one written. Same kill switch.
- Thread: server; the encode must stay, because `asData` shares live progress objects (`PlayerAdvancements.java:156-164`). JSON text and IO can move.
- Already covered by: nobody found.
- Gain: a few ms per save; more with modded advancement lists. Guess. The crash safety is certain by reading.
- Risk: low. File content must stay byte-compatible.
- Proof: compare JSON before and after. Kill during save in a loop.
- Ports: likely all modern versions (UNVERIFIED).

### C8-03 Spread the entity autosave, and make pause saves cheap
- Where: `PersistentEntitySectionManager#autoSave` (`world/level/entity/PersistentEntitySectionManager.java:261-270`); `EntityStorage#storeEntities` (`EntityStorage.java:89-112`); pause at `IntegratedServer.java:134-139`
- Problem: every loaded chunk with entities is encoded to NBT in one tick. There is no "changed" check and no time budget. Each ESC press does it again.
- Fix: for the timed autosave only, take the chunk list once and store a slice per tick. For pause, keep the full save (it is the player's safety net) but do the slices in the paused ticks. A quit, unload or flush finishes the rest at once. Kill switch `-Dlads.spreadEntitySave=false`.
- Thread: server; the encode must stay because entities are live. It is batched, not async. The file write is already on `IOWorker`.
- Already covered by: partly. C2ME has its own shutdown flush in this class and an idle-time **chunk** autosave (`c2me$runOneChunkAutoSave`). I found nothing for the timed **entity** autosave. Same target as C2-01; treat as one job.
- Gain: removes one spike per 300 s and per pause. Size depends on entity count, maybe 5-100 ms in farm worlds. Guess.
- Risk: medium. If an entity moves between chunks mid-pass, a crash could save it twice or not at all. Vanilla has the same kind of window between files, but spreading makes it longer. Keep the pass short, about 20 ticks.
- Proof: max tick time around autosave with 2000 mobs. Entity count and UUID set before and after quit, and after a kill.
- Ports: 1.21.11, 1.21.1, 1.20.1 likely (UNVERIFIED).

### C8-04 options.txt and servers.dat: snapshot, then one ordered writer
- Where: `Options#save` (`client/Options.java:1858-1928`); `ServerList#save/load` (`client/multiplayer/ServerList.java:33-82`); `HotbarManager#save` (`client/HotbarManager.java:57-71`)
- Problem:
  - `options.txt` is truncated and rewritten in place on the render thread. A crash mid-write loses settings.
  - `saveSingleServer` does load, change, save on a worker (`ServerList.java:162-172`) while the main thread may call `save()` directly. One can overwrite the other.
- Fix: write options into a string on the main thread, then hand it to one ordered writer with temp file and rename. Keep `broadcastOptions()` where it is, because it can send a packet. Put all `ServerList` saves on that same queue. Join at `Minecraft.close`. Kill switch `-Dlads.asyncOptionsSave=false`.
- Thread: render; reading the options must stay, the file write can move. A reload of options must join first.
- Already covered by: nobody for the write. Our `ServerListSharedMixin` locks and merges the **shared** list, which likely covers the `servers.dat` race when shared content is on; without it the race remains.
- Gain: 1-10 ms per save, more with antivirus. Guess. Safety is the main reason.
- Risk: low to medium. **Three of our mixins wrap `Options.save`**: `ServerOptionsSaveMixin`, dynamicfps `OptionsMixin` and this one. The snapshot must be taken inside their scope. Another process may read `options.txt` right after a save.
- Proof: file identical before and after. Kill during a settings-change loop. Frame spike on F11.
- Ports: all versions (UNVERIFIED line numbers).

### C8-05 Parse chunk sections before the render thread needs them
- Where: `ClientPacketListener#handleLevelChunkWithLight` (`client/multiplayer/ClientPacketListener.java:804-817`); `LevelChunk#replaceWithPacketData` (`world/level/chunk/LevelChunk.java:517-537`); raw bytes at `ClientboundLevelChunkPacketData.java:32-40`
- Problem: Netty only copies a byte array. The render thread parses every section, block palettes and biomes.
- Fix: start parsing into **new, unattached** sections on a worker when the packet arrives. The handler keeps its exact place in the queue. When its turn comes it takes the parsed sections, or parses them itself if they are not ready. It never waits longer than vanilla would work. Kill switch `-Dlads.asyncChunkDecode=false`.
- Thread: render. The parse can move, because the bytes are private and the sections are not visible yet. These must stay: putting the sections into the chunk, heightmaps, light sources, block entities, `onChunkLoaded`, and packet order.
- Already covered by: nobody found. Sodium's chunk mixins in that area hook the chunk cache and listener for map tracking; Lithium changes the palette classes, not the thread. 26.4 builds UNVERIFIED. Same idea as C2-08.
- Gain: smaller frame spikes while flying or on singleplayer join. Tenths of a ms per chunk, times the burst. Guess; profile first.
- Risk: medium-high.
  - Replacing section objects instead of reading into them breaks code that caches section references (Sodium, Lithium's section tracking). Copying the parsed containers into the existing section is safer.
  - Registry access must be the one for this connection. A respawn or dimension change must drop pending results.
  - Flashback and mods that hook `replaceWithPacketData` need a check.
  - Anti-ban: nothing sent changes, and chunk batch replies still go out from the same handler.
- Proof: 99th percentile frame time on a fixed elytra path and on singleplayer join. Block-by-block hash of the client world, on and off.
- Ports: 1.21.11, 1.21.1, 1.20.1 likely (UNVERIFIED).

### C8-06 Starting a sound should not wait for music decoding
- Where: `SoundEngine#play` (`client/sounds/SoundEngine.java:391-393`); `ChannelAccess.java:28-60`; `Channel.java:126-159`
- Problem: each sound posts a task to the sound thread and the render thread waits in `.join()`. The same thread decodes ogg music (`updateStream`, `pumpBuffers`), and a new stream decodes four buffers. A sound that starts then makes the frame wait for the decode.
- Fix: move stream **decoding** to a separate ordered worker per stream. The sound thread only queues ready buffers. The `.join()` stays but is short, so `PlayResult` and `isActive` keep their meaning. Kill switch `-Dlads.asyncMusicDecode=false`.
- Thread: decoding can move. OpenAL calls must stay on the sound thread. I advise against removing the `.join()` as G5-02 proposes: `play` returns NOT_STARTED when no channel is free (`:394-399`) and later code expects the handle in `instanceToChannel`.
- Already covered by: nobody. I read `SoundManagerReloadMixin26` (skips unchanged reloads), `SoundEngineQolMixin26` (volume and pitch) and the dynamicfps mixin (volume); none touch this. `AudioEngineMixin26` was not read.
- Gain: removes rare 1-10 ms frame spikes while music plays. Guess; measure the join first, it may be tiny.
- Risk: low to medium. Buffer underruns, stop and seek, closing the stream while it decodes. Voice Chat has its own OpenAL use.
- Proof: histogram of time spent in the join, with and without music, in a TNT or mob-farm scene.
- Ports: 1.21.11, 1.21.1, 1.20.1 likely (UNVERIFIED).
- Also here: reopening the device on the render thread (`:98-112`, `212-215`). See C5-08.

### C8-07 Prefetch structure scans for locate, maps and eyes of ender
- Where: `StructureCheck#tryLoadFromStorage` (`world/level/levelgen/structure/StructureCheck.java:122-142`, join at 125)
- Problem: a structure search checks candidate chunks one at a time. Each one not cached waits for a disk scan on the server thread. This is the known freeze with `/locate`, treasure maps and dolphins.
- Fix: when a search starts on a ring, request the scans for all its candidates at once. Then run the unchanged vanilla loop in the vanilla order; each join is then nearly done. Kill switch `-Dlads.structurePrefetch=false`.
- Thread: only the reads run ahead. Decisions, caches and order stay on the server thread, so the result is the same.
- Already covered by: C2ME has a thread-safety fix in this class, not a prefetch, by its method names. 26.4 UNVERIFIED.
- Gain: large when the area is generated and scans dominate. None when time goes to `canCreateStructure` (`:104-120`), which is CPU work. Split UNVERIFIED; profile first.
- Risk: low to medium. Wasted reads if the first candidate matches, so cap the batch. `IOWorker` answers from pending writes, so data stays current.
- Proof: time 20 `/locate` calls in one pre-explored world. Positions must match.
- Ports: 1.21.11, 1.21.1, 1.20.1 likely (UNVERIFIED). Useful for Sunflower MC, which has many structures (reasoned).

### C8-08 Keep drawing while a world's datapacks load
- Where: `WorldOpenFlows#loadWorldDataBlocking` (`client/gui/screens/worldselection/WorldOpenFlows.java:249`); `CreateWorldScreen.java:191`
- Problem: `managedBlock` waits for the load with no frames and no window events. With many mods Windows shows "Not responding".
- Fix: wait in the same place, but pump window events and draw a loading screen between task polls, as vanilla does when quitting (`Minecraft.java:2210-2213`). Kill switch `-Dlads.worldLoadFrames=false`.
- Thread: render. The work is already on workers; only the wait changes.
- Already covered by: nobody found in our mod; Remove-loading-screen style mods not checked.
- Gain: no time saved. It removes a frozen window for the length of the load. Seconds in a 300-mod pack is a guess.
- Risk: medium. Drawing inside a call that expected none can re-enter screens, so input must be ignored. C5-03 and C5-04 attack the load time itself and come first.
- Proof: longest gap between frames when opening a world, 26.4 and the pack.
- Ports: 1.21.11, 1.21.1, 1.20.1 likely (UNVERIFIED).

### C8-09 HTTP waits on the render thread
- Where: `Minecraft.java:2302`, `2656-2660`, reached from `IntegratedServer.java:95`; `PlayerSocialManager.java:108-115`, reached from `ChatListener.java:116`, `164`, `216`
- Problem: the futures start early, so the join is usually free. With slow or blocked Mojang servers, the first world open or the first chat line can freeze the game until the request ends.
- Fix:
  - Profile: give the wait a time limit and fall back to the profile the launcher already gave. Whether that loses skin properties in singleplayer needs a check.
  - Block list: hold only chat lines from other players in a small ordered queue until the list is there. **Never show a line before the list is known.**
  - Kill switch `-Dlads.noHttpJoin=false`.
- Thread: requests already run on `nonCriticalIoPool`. Only the wait changes.
- Already covered by: nobody found.
- Gain: zero normally. Avoids multi-second freezes when Mojang is slow. Reasoned.
- Risk: low for the profile, medium for chat. Delaying chat must not delay signed-message acknowledgements, which are visible to the server. Do the profile part first.
- Proof: block the Mojang hosts on a test PC, then open a world and receive chat.
- Ports: names differ per version (UNVERIFIED).

### C8-10 Quit and open: two avoidable waits
- Where: `IntegratedServer#halt` (`client/server/IntegratedServer.java:405-415`) and `Minecraft.java:2205-2206`; `IntegratedServer#initServer` (`:102-111`)
- Problem:
  - On quit the client waits for the server to run one task, before the saving screen shows. If the server is inside a long tick or the pause save, the old frame stays frozen.
  - On open, `saveEverything(false, true, true)` does a full flush save of a world that was just loaded.
- Fix: show the saving screen first, then halt. For open, make only the flush lazy; keep the write itself, because it marks the world as opened by this version. Kill switches `-Dlads.quitScreenFirst=false`, `-Dlads.lazyOpenFlush=false`.
- Thread: guest removal must stay on the server thread and finish before the halt.
- Already covered by: FastQuit covers the later loop, not this wait.
- Gain: quit feels instant after a pause. Up to the length of one server tick or save. Guess. The open part is UNVERIFIED.
- Risk: low for the screen order. Medium for the flush change: leave it out unless a profile shows it matters.
- Proof: time from click to the saving screen, right after pressing ESC in a heavy world.
- Ports: quit part 1.21.x likely (UNVERIFIED).

### C8-11 Parse language files in the prepare step
- Where: `LanguageManager#onResourceManagerReload` (`client/resources/language/LanguageManager.java:57-87`); `ClientLanguage.java:35-75`
- Problem: it is a "do it all in apply" listener, so all packs' language JSON is read and parsed on the render thread at each reload.
- Fix: turn it into a prepare/apply pair. Prepare reads metadata and builds the map; apply does `Language.inject` and the callback. Kill switch `-Dlads.asyncLanguage=false`.
- Thread: the parse can move, because it builds a new map. Inject must stay on main and in the same listener order.
- Already covered by: partly. `LanguageManagerReloadMixin26` skips reloads that change no language file. First load and real changes are not covered. **Same as C5-06**; do it once.
- Gain: tens of ms vanilla, more with 300 mods. Guess.
- Risk: low. The error screen (`:76-82`) must open from apply. Jade also has a mixin on this class (`LanguageManagerMixin`).
- Proof: time spent in the listener at start, and an equal translation map.
- Ports: 1.21.11, 1.21.1, 1.20.1 likely (UNVERIFIED).

### C8-12 Decode world list icons off-thread
- Where: `WorldSelectionList.java:457`, `762-775`
- Problem: each world entry reads and decodes its icon PNG on the render thread.
- Fix: decode on `Util.ioPool()`, upload on main when ready, show the default icon until then. Kill switch `-Dlads.asyncWorldIcons=false`.
- Thread: read and decode can move, the upload stays.
- Already covered by: nobody found.
- Gain: under 1 ms per world, felt only with many worlds. Guess.
- Risk: low. Close the image if the entry is gone before it finishes.
- Proof: longest frame when opening the list with 50 worlds.
- Ports: likely all modern versions (UNVERIFIED).

### C8-13 Screenshot pixel copy
- Where: `Screenshot.java:107-145`
- Problem: PNG encoding is off-thread, but the per-pixel copy from the GPU buffer runs on the render thread.
- Fix: one bulk memory copy on the render thread, then swizzle and flip on the IO pool. Kill switch `-Dlads.asyncScreenshot=false`.
- Thread: mapping and closing the GPU buffer must stay; the pixel work can move.
- Already covered by: nobody. Our `ScreenshotMixin` and `GlobalScreenshotMixin` change the chat link and the folder only. Same as G5-03.
- Gain: a few ms to about 25 ms per F2 at high resolution. Guess.
- Risk: low. The auto world icon uses the same path.
- Proof: frame time on F2 at 1440p; image bytes equal.
- Ports: only versions with the 26.x readback path (UNVERIFIED).

### C8-14 Give our light budget vanilla's 10% floor
- Where: `common/.../perf/LightPollBudget.java:67-90`; vanilla `ClientLevel.java:284-296`
- Problem: under slow updates ours can drain fewer than vanilla, reach 1000 and flush everything in one frame.
- Fix: `minFloor = max(10, size / 10)`, one line. Ours then never does less than vanilla. The existing switch `-Dlads.budgetedLightPoll=false` stays.
- Thread: render; must stay, light data and section dirty flags are main-thread state.
- Already covered by: it is our code.
- Gain: avoids a rare large spike. Reasoned.
- Risk: very low.
- Proof: unit test with a slow fake clock (the method already takes one), then a max queue size counter in elytra flight.
- Ports: every version that uses the helper.

### C8-15 Run the DataFixer for entity chunks off-thread
- Where: `EntityStorage#loadEntities` (`world/level/chunk/storage/EntityStorage.java:52-80`, upgrade at 68)
- Problem: upgrading old entity data runs on the server thread, together with creating the entities.
- Fix: put the upgrade in a worker step after the read, then keep the vanilla main-thread step for creation. Kill switch `-Dlads.asyncEntityDfu=false`.
- Thread: the upgrade is tag in, tag out, so it can move. Entity creation must stay (level, RNG, ids).
- Already covered by: C2ME hooks `loadEntities` in this class (`MixinEntityChunkDataAccess`, task scheduling). What it changes is UNVERIFIED; check first.
- Gain: only in worlds from an older version, while exploring old chunks. Zero otherwise. Reasoned.
- Risk: low to medium. The position check and error reports before it (`:57-66`) must keep their thread.
- Proof: tick time flying over a 1.21.1 world opened in 26.4.
- Ports: 1.21.11, 1.21.1, 1.20.1 likely (UNVERIFIED).

### C8-16 Remaining disk joins in chunk save and POI
- Where: `ChunkMap#isExistingChunkFull` (`server/level/ChunkMap.java:779-801`, join at 786); `SectionStorage#unpackChunk` (`SectionStorage.java:173-188`, join at 184)
- Problem: saving a half-generated chunk reads the old one from disk on the server thread. POI does the same when it was not prefetched.
- Fix: none on the shipped set. For profiles without C2ME, prefetch the type before the save.
- Thread: server.
- Already covered by: **C2ME, most likely.** In its 26.3 build a redirect inside `ChunkMap.save` returns `LEVELCHUNK` for `getChunkType`, so the disk check is skipped. This answers the open question in G5-07. It also changes the POI storage executor.
- Gain: none with C2ME.
- Risk: conflict with C2ME for no benefit.
- Proof: a counter on `isExistingChunkFull` with C2ME loaded should read zero.
- Ports: only profiles without C2ME.

### C8-17 `SavedData` can close before its last write ends
- Where: `SavedDataStorage.java:150-156`, `221-233`
- Problem: `scheduleSave` returns a finished future when nothing is dirty, even if an earlier write still runs. `saveAndJoin` and `close` then return early. The world is unlocked while a file is still being written. That write goes straight onto the real file (`:210-219`).
- Fix: `saveAndJoin` also joins `pendingWriteFuture`; write to a temp file and rename. Kill switch `-Dlads.savedDataJoin=false`.
- Thread: server waits a little longer, only when a write is pending.
- Already covered by: nobody found.
- Gain: no speed. Closes a small window for a torn file, for example with a fast reopen, a world backup or our `AutoBackup` at the end of `stopServer`. The window is by reading, never seen in practice.
- Risk: very low.
- Proof: unit test with a slowed writer.
- Ports: versions where `SavedData` is async (UNVERIFIED which).

### C8-18 Chunk packets are built on the server thread for each player
- Where: `PlayerChunkSender.java:50-84`; `ClientboundLevelChunkPacketData.java:45-57`
- Problem: the server copies section data once per chunk per player.
- Fix: share one packet between players who get the same chunk in the same tick. Do not move the copy off-thread: the chunk may change meanwhile, and block updates would then arrive in the wrong order. Kill switch `-Dlads.shareChunkPacket=false`.
- Thread: server; must stay.
- Already covered by: nobody for sharing. C2ME hooks this class for batch size. Same as C2-06.
- Gain: none in singleplayer. Some when hosting friends close together. Guess.
- Risk: medium. Mods that change packets per player would break sharing.
- Proof: tick time with two players teleporting together.
- Ports: 1.21.11, 1.21.1 likely (UNVERIFIED).

### C8-19 Do not budget or reorder client packet handling
- Where: `Minecraft.java:1217-1223`; `PacketProcessor.java:34-40`; `RegistryDataCollector.java:98-102`; `ClientConfigurationPacketListenerImpl.java:154-190`
- Problem: the full drain looks like an easy win for frame time.
- Fix: none. Leave it. Teleport confirms, keepalives handled on main, container and chunk batch replies all follow handling time. Delay is visible to the server, and handling out of order breaks state. For the join wait, drawing frames is acceptable; moving the finish packet is not.
- Thread: render; must stay.
- Already covered by: not applicable.
- Gain: none; listed so nobody proposes it again.
- Risk: anti-ban, high, if ignored.
- Proof: not needed.
- Ports: all.

### C8-20 Parallel entity tick: default off where C2ME is missing
- Where: `v26_4/.../feature/async/AsyncMixinPlugin.java:22-30`; details in Part 6
- Problem: if C2ME is removed or a profile lacks it, a mode that changes tick and RNG order turns on by itself.
- Fix: default `savedEnabled` to false, and do not swap `level.random` unless the module is on.
- Thread: server and workers. It cannot be made vanilla-identical without giving up the speed.
- Already covered by: C2ME presence hides it today.
- Gain: correctness. Costs speed in heavy worlds for users who have it on without C2ME.
- Risk: none for the change itself.
- Proof: same seed and same inputs twice, compare entity state after 10,000 ticks.
- Ports: any version module that carries the same feature (not checked).

---

## Part 8. One shared writer, not six

C8-01, 02, 04 and 17 need the same small piece. Build it once:

1. A `ConsecutiveExecutor` on `Util.ioPool()`: one for the client, one per open world.
2. Submit takes a path and a finished, private object. It writes a temp file, then `safeReplaceFile`.
3. `join()` for quit, flush, backup, and before reading the same path.
4. If a write fails, log it and keep the old file, as vanilla does.
5. **Do not rely on `Util.shutdownExecutors`**: it waits 3 seconds and then gives up.

## Part 9. What I read and what I did not

**Read (whole or the relevant methods):** `Util`, the event loop and consecutive executor classes, `PacketProcessor`, `Connection`, local frame codecs, `Minecraft` main loop, load, quit and close, `IntegratedServer`, `MinecraftServer` loop, save and reload, `ServerLevel` save, `ServerChunkCache`, `ChunkMap` save and load, `PlayerList`, player, stats and advancement saves, `LevelStorageSource` saves, `SavedDataStorage`, `IOWorker`, region, entity, POI and structure storage, `PlayerChunkSender`, the client chunk, light and join handlers, sound engine, reload listeners, options, server list, world screens, social manager. Ours: async ticking, FlushBatching, LightPollBudget, FastQuit, the sound, options, language and screenshot mixins.

**Not read:** `ServerFunctionLibrary`, `GenerationChunkHolder`, `ClientAdvancements.update`, `ModelManager` and `FontManager` apply bodies, narrator, clipboard, `DynamicTexture`, our `lazyai`, `AsyncChat` and `AudioEngineMixin26`, `SmoothSingleplayer` maths, bodies of the C2ME, Lithium and Sodium mixins, Iris, Voice Chat and Flashback code, and the source of any other Minecraft version.

**UNVERIFIED overall:** every ms figure; every "Ports" line; mod coverage on the exact 26.4 jars; whether FlushBatching turns on at our server; the disk versus CPU split in structure search; how long the sound join really takes.

## Top 10

Ranked by value for the risk, not by gain alone.

| Rank | ID | Gain | Risk | Effort |
|---|---|---|---|---|
| 1 | C8-02 Stats and advancements: safe and off-thread | Few ms per save, plus crash safety | Low | S |
| 2 | C8-01 Player data and `level.dat` off the server thread | 5-50 ms per pause or autosave (guess) | Medium | M |
| 3 | C8-03 Spread the entity autosave | 5-100 ms spike in entity-heavy worlds (guess) | Medium | M |
| 4 | C8-14 Light budget floor | Avoids a rare large frame spike | Very low | S |
| 5 | C8-04 `options.txt` and `servers.dat` writer | 1-10 ms per save, plus crash safety | Low-medium | S |
| 6 | C8-05 Chunk section parse off-thread | Smaller spikes in flight and on join | Medium-high | L |
| 7 | C8-07 Structure scan prefetch | Possibly large for locate and maps | Low-medium | M |
| 8 | C8-11 Language parse in prepare | Tens of ms per real reload (guess) | Low | S |
| 9 | C8-06 Music decode off the sound thread | Rare 1-10 ms spikes (guess) | Low-medium | M |
| 10 | C8-20 Parallel entity tick default off without C2ME | Correctness | None | S |

C8-17 (join the pending `SavedData` write) should ride along with C8-01. It is a few lines and pure safety.

Measure before building: C8-05, C8-06 and C8-07. For those three I know the wait exists, not how long it is.
