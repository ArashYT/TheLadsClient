# verify-gemini-5: check of `gemini-5-threading-latency.md`

Checked by reading the 26.4 source and our mod. Nothing was built, run or timed, so **no millisecond figure in the Gemini report is supported**. "Our code" is `TheLadsCore/v26_4/src/main/java/com/thelads/core/v26_2/`.

Totals: **6 CONFIRMED, 5 PARTLY, 1 WRONG (moot)**. CONFIRMED means the code is there and does what is claimed. It does not mean the fix or the gain is right: see the safety column.

| ID | Claim | Verdict | Correct file:line | Fix safety | Duplicate of |
|---|---|---|---|---|---|
| G5-01 | No Reflex; input sampled early, then blocks | PARTLY | `Minecraft.java:943`, `1214-1258`, `1349-1377`; `VulkanCommandEncoder.java:306-334`; `VulkanFeatureSets.java:25-78`; `D3D12GpuSurface.java:405-408` | NEEDS-CARE | C9-01, C9-08 (DXGI) |
| G5-02 | Sound start joins thread that decodes music | CONFIRMED | `SoundEngine.java:391-399`, `425-428`; `ChannelAccess.java:28-60`; `Channel.java:126-159` | Dropping the join: **UNSAFE**. Decode ahead: NEEDS-CARE | C8-06, code-7 T01 |
| G5-03 | Screenshot pixel loop runs on render thread | CONFIRMED | `Screenshot.java:97-149` (loop `114-138`) | SAFE, with the four conditions below | C8-13 |
| G5-04 | Options save writes file on render thread | CONFIRMED (start line off) | `Options.java:1858-1928`, broadcast at `1927` | NEEDS-CARE | C8-04 |
| G5-05 | Player, stats, advancement saves block server thread | CONFIRMED | `IntegratedServer.java:134-138`; `PlayerDataStorage.java:33-47`; `ServerStatsCounter.java:80-90`; `PlayerAdvancements.java:129-164`; `LevelStorageSource.java:590-616` | File write: NEEDS-CARE. Pause cooldown and off-thread encode: **UNSAFE** | C8-01, C8-02, C8-03, W6-30, code-7 T02 |
| G5-06 | Client parses chunk packets on render thread | CONFIRMED | `ClientPacketListener.java:804-817`; `ClientChunkCache.java:100-120`; `LevelChunk.java:517-537`; `ClientboundLevelChunkPacketData.java:32-40` | Parse ahead: NEEDS-CARE. Late or reordered apply: **UNSAFE** | C8-05, C2-08, W6-25, W6-35 |
| G5-07 | Proto-chunk save joins on a disk read | WRONG (moot) | `ChunkMap.java:748-751`, `779-801` (join `786`); cache filled at `566`, `590`, `596` | NEEDS-CARE, no value | C8-16, code-7 T06 |
| G5-08 | Profile and properties joins can freeze client | CONFIRMED | `Minecraft.java:419-430`, `2301-2303`, `2655-2662`; `IntegratedServer.java:95` | Profile: NEEDS-CARE. `OFFLINE_PROPERTIES` fallback: **UNSAFE** | C8-09 |
| G5-09 | Pack downloads serial; sound reload blocks main | PARTLY | `DownloadQueue.java:40`, `49-100`; `SoundManager.java:111`; `SoundEngine.java:85-112` | Downloads: already done. `reload()` off-thread: **UNSAFE** | C5-08 (sound half) |
| G5-10 | DNS and SRV lookups sequential and uncached | PARTLY | `ServerNameResolver.java:24-36`; `ServerAddressResolver.java:16-24`; `ServerRedirectHandler.java:37-51`; `ServerSelectionList.java:63-70` | NEEDS-CARE | **Gemini-only** |
| G5-11 | Usercache write, SDL and draw-group allocations | PARTLY | `CachedUserNameToIdResolver.java:86-96`, `102-133`, `176-186`; `SDLEventHandler.java:37-94`, `119-181`; `LevelRenderer.java:833-924` | SDL: SAFE. Usercache: NEEDS-CARE | SDL: C9-14. Usercache: **Gemini-only** |
| G5-12 | Narrator speech may stall the render thread | PARTLY | `GameNarrator.java:68-70`, `108-112`; `NarratorWindows.say` in text2speech 1.19.12 | **UNSAFE** as written | **Gemini-only** |

`code-8` was written after the Gemini report and cites it, so a match with a C8 item is not independent proof. The rows above come from my own reading, except where a paragraph names another report.

## PARTLY, WRONG and UNSAFE items

**G5-01 (PARTLY).** The code and the missing Vulkan extensions are real. Three things are off.
- Queue depth is overstated. `submit()` signals index N, increments, then waits for `currentSubmitIndex - 2`, which is N-1, not N-2 (`VulkanCommandEncoder.java:309`, `321-322`). So the 15-35 ms gain has no basis.
- "Already covered by nobody" is wrong. Our `input/InputLatency26.java` already paces the input poll with a GPU fence on both backends, and is on by default. Any gain must be measured on top of it. The two must not both wait.
- The switch name `lads.reflex` is already used by that class (line 49).
- `setMaximumLatency` may do nothing: the swapchain flags hold only the tearing bit (`D3D12GpuSurface.java:405`). UNVERIFIED.

Pacing is client-only. It is fine for the anti-ban rule as long as ticks and input keep their order.

**G5-02 (join removal UNSAFE).** `play()` returns NOT_STARTED when no channel is free (`394-399`). It also fills plain, main-thread-owned maps and lists. Without the join the result is a guess, and stop or `isActive` calls can miss a sound whose handle is still pending. Keep `play()` and decode ahead on a worker instead. The decoder is stateful: allow one read in flight per stream, and close it only after that read ends. OpenAL calls stay on the sound thread.

**G5-05 (two parts UNSAFE).**
- *Pause cooldown:* ESC is a save point players rely on. Skipping it makes a crash lose more play time.
- *Encoding off-thread:* `PlayerAdvancements.asData()` (`156-164`) puts the live, mutable progress objects in the new map. Encoding on `ioPool` races with `award` and `revoke`, which can write torn data. The stats JSON also reads a live map. Encode both on the server thread.
- *What can move:* gzip and the file write, on one ordered writer per world. The finished tag must share nothing mutable with the player; a `copy()` closes any doubt about modded tags.
- *Must wait for the writer:* `stopServer` before `storageSource.close()` releases the lock (`MinecraftServer.java:694`), flush saves, FastQuit, backup, and any read of the same player's files.
- `Util.shutdownExecutors` waits only 3 seconds, so it is not a safety net.
- Stats and advancements are written in place today. Temp file plus rename is a real safety gain.

**G5-06 (late apply UNSAFE).** The packet bytes are private, so parsing them on a worker is fine. Applying the chunk later is not. Block updates, light and forget packets behind it assume the chunk exists. The chunk batch reply also reports client timing to the server, so its place in the handler order must stay (anti-ban). Only safe shape: parse into unattached sections, then use them when that packet's own turn comes. Registry access must match the connection, and a respawn must drop pending work.

**G5-07 (WRONG, moot).** The join exists. But vanilla already fills `chunkTypeCache` on every chunk load, including missing and failed chunks (`566`, `590`, `596`). That is the alternative fix Gemini proposes. C8-16 also reports that C2ME redirects this check inside `ChunkMap.save`, read from C2ME's 26.3 build. I had no 26.4 C2ME jar to confirm it. Skip this item.

**G5-08 (properties fallback UNSAFE).** The joins are real and cost nothing when Mojang is fast. `OFFLINE_PROPERTIES` also feeds the multiplayer, chat, ban and telemetry checks (`Minecraft.java:2310-2424`, `2962`), so a fallback there can report wrong permissions. A time limit on the profile alone is possible, but the host's skin may be missing in singleplayer and LAN.

**G5-09 (PARTLY).** The download half is already shipped: `feature/packs/mixin/DownloadQueueParallelMixin.java` runs up to four at once (`lads.parallelpacks`). Gemini said "nobody". The sound half is real, and partly covered by `SoundManagerReloadMixin26`, as Gemini says. Moving `reload()` off-thread is UNSAFE: it touches main-owned maps, the `loaded` flag and the OpenAL context. C5-08 has the better plan.

**G5-10 (PARTLY).** The lookups are sequential, but "no cache" is too strong: the JVM caches address lookups for 30 s by default. Only the SRV lookup has no cache in this code, and it runs only for port 25565.
- Cache successful SRV answers only, for a short time, keyed by host. Refresh and a retry of a failed join must bypass it.
- The block-list check runs before the SRV lookup today. Running both in parallel sends an extra DNS query for blocked hosts. No game packet changes.
- Our `AddressResolverMixin` (fast IP ping) patches the address lookup and must still run.

**G5-11 (PARTLY).**
- *Usercache:* real. `save()` rewrites the whole file in place on each add. The writer needs one ordered lane, temp file plus rename, and a flush on server stop. The caller usually just waited for a web request, so the write is probably the smaller cost.
- *SDL:* real, and events run inline on the render thread, so one reused struct is safe. Free it only after the last poll.
- *`LevelRenderer`:* likely moot, because Sodium replaces terrain drawing. Gemini says so itself, yet still lists it as part of the fix.

**G5-12 (PARTLY, fix UNSAFE as written).** The call sites are real, but the premise fails on Windows. The library's bytecode calls SAPI `Speak` with flags 17, which is `SPF_ASYNC` plus `SPF_IS_NOT_XML`, so `say()` queues the text and does not wait for the speech. The voice is also a COM object made after `CoInitialize` on the creating thread. Calling it from another thread breaks COM's threading rules. A narrator thread would have to create, use and destroy it, including the `clear()` that our `NativeNarrator.tick()` sends. First-use start-up could still cost time, but our wrapper already delays it until narration is allowed. macOS and Linux were not checked. Skip unless a trace shows a stall.

## Conditions for the other fixes

- **G5-03:** read the format's block size before the hand-off. Close the mapped buffer on every path. Reserve the file name so two quick shots cannot collide. Many of our capture classes use `takeScreenshot`, and its callback runs on the render thread today, so move only the F2 path or audit each caller.
- **G5-04:** build the text on the render thread, then write it with temp file plus rename on one ordered writer. `broadcastOptions()` stays where it is, because it can send a packet. The `startedCleanly=false` save at `Minecraft.java:444` is the crash detector and must stay synchronous. `load()` and game close must wait for the writer. Three of our mixins hook `save`: `ServerOptionsSaveMixin`, `ServerKeysOptionsMixin` and the dynamicfps `OptionsMixin`. The snapshot must be taken inside their scope.

## Gemini-only findings worth keeping

1. **G5-10, SRV part only.** A short success-only SRV cache, and the address and SRV lookups in parallel. It helps the server list when DNS is slow. Low risk with the conditions above. Measure a 20-server list first.
2. **G5-11, usercache part only.** Low value alone. Add it if the shared ordered writer (code-8, Part 8) gets built.

G5-12 is also Gemini-only but not worth keeping. G5-03 and G5-04 are good finds that code-8 now covers.
