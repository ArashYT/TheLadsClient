# W8: memory waste, client networking, Mojang's own perf work (web + bytecode, 2026-12-28)

Method: Modrinth/GitHub APIs, Minecraft Wiki raw pages, Fabric blog, NeoForge primers. Vanilla facts come from `javap` on the 26.4 deobf jar in the Loom cache (the decompiled tree `lads-qa-ab\mcsrc\26.4` does not exist on this PC), so "Where" gives class#method and no line numbers. Nothing was run in game: every gain is an estimate unless it says measured.

## Headline
26.3 ships FerriteCore 9.0.0 and ModernFix-mVUS; 26.4 ships neither (`game-mods/26.4/client-mods.json`). `docs/releases/1.15.0.md:14` says they were waiting for 26.4 builds. Both now exist.

## A. Memory and data structures

### W8-01 Restore FerriteCore on 26.4
- Where: `TheLadsLauncher/game-mods/26.4/client-mods.json`; https://modrinth.com/mod/ferrite-core
- Problem: 26.4 is missing a mod that 26.3 has.
- Fix: add version `d5ddUdiB` (9.0.0-fabric, 2026-03-24, MIT, no dependencies). Tagged 26.1 to 26.4.1; the maintainer added 26.4 after https://github.com/malte0811/FerriteCore/issues/249 (a user's clean client test).
- What it still does in 9.0.0 (branch 26.1): `replaceNeighborLookup`, `replacePropertyMap`, `blockstateCacheDeduplication` (collision shape, face-sturdy), `dataComponentPatch` (empty patch maps shared, copy on write); opt-in `compactFastMap` and `useSmallThreadingDetector`. The threading detector mixin is marked Lithium-incompatible, so it stays off for us.
- Old numbers (model predicates, multipart, quad dedupe, NBT) do not apply: those options are gone. https://raw.githubusercontent.com/malte0811/FerriteCore/main/summary.md is 1.16-era. 26.4 `StateHolder` already uses `propertyKeys/propertyValues/neighbors` arrays, and `StateDefinition$StateCollection` shares neighbour arrays between sibling states.
- Thread: startup/reload only, plus component map writes on any thread.
- Already covered by: nobody on 26.4. 1.20.1 to 26.3 ship it.
- Gain: tens of MB at most with our mod set (reasoned). Much more in 300-mod packs (the 1.21.1 pack already has 7.0.3).
- Risk: low. No open Sodium or C2ME conflict found in a 2026 issue search. No network effect.
- Proof: heap after full GC, same world and RD, with and without (`jcmd GC.class_histogram`).
- Ports: 26.4.1.

### W8-02 Restore ModernFix (mVUS fork) on 26.4
- Where: same file; https://modrinth.com/mod/modernfix-mvus
- Problem: upstream ModernFix (LGPL-3.0) has no Fabric build for 26.x (26.1.2 is NeoForge only). The fork we already ship on 26.3 now has a 26.4 build.
- Fix: version `YwmIRr00` (5.29.1-build.2+mc26.4.1, 2026-12-25, 26.4 and 26.4.1, needs Fabric API). Copy the 26.3 `configureddefaults/config/modernfix-mixins.properties` (keeps `dynamic_resources=false`). Keep `remove_chat_signing` and `remove_telemetry` off (they change what is sent).
- Memory options present: `compact_bit_storage`, `compact_mojang_registries`, `compact_entity_models`, `compact_imposterprotochunks`, `attribute_supplier_dedup`, `deduplicate_wall_shapes`, `ingredient_item_deduplication`, `release_protochunks`, `clear_mixin_classinfo`, `compress_unihex_font`, `encoder_cache_leak`, `dynamic_resources`.
- Thread: mixed; mostly load time.
- Already covered by: `encoder_cache_leak` is also our `VanillaGameBridge26.java:863` (check they do not fight). Some load options overlap our class cache and model/atlas tweaks: A/B them.
- Gain: UNVERIFIED on 26.4.
- Risk: medium. A 28-star third-party fork (pin the hash, sha1 `eaa5b5b0740f20ec8cb42c10b98ace5f05753e18`), released 3 days ago. Its tracker had crashes with Sodium 0.9.4 on 26.3 (#72), 26.4 mixin apply (#71), Flashback (#40), server resource packs with dynamic resources. `flat_climate_search`, `optimize_surface_rules`, `worldgen_allocation`, `skip_enclosed_water_ticks` need a bit-identical / vanilla-logic check or must be forced off.
- Proof: boot + join + pack switch smoke test, load time, heap, worldgen hash.
- Ports: 26.3 (`ePSrE1Ng`), 26.2, 26.1, 1.21.11.

### W8-03 CPU copies of every atlas sprite stay in native memory
- Where: `net.minecraft.client.renderer.texture.SpriteContents` (`originalImage`, `byMipLevel` NativeImage[], freed only in `close()`)
- Problem: pixels live in RAM as well as VRAM, with all mip levels.
- Fix: after upload, free mip levels of static sprites and rebuild on demand. First list every reader (transparency tests, Sodium, map colour samplers, mipmap option change).
- Thread: render (free after upload).
- Already covered by: nobody found (UNVERIFIED for Sodium).
- Gain: about 85 MB per 4096x4096 atlas-equivalent with mips (reasoned).
- Risk: high for use-after-free crashes and HD/CIT mods. No network effect. `-Dlads.spritefree=false`.
- Proof: process private bytes after join with a 128x pack.
- Ports: all modern versions.

### W8-04 Decoded sounds are never evicted
- Where: `net.minecraft.client.sounds.SoundBufferLibrary` (`Map<Identifier, CompletableFuture<SoundBuffer>>`, only `clear()`)
- Problem: each non-streamed sound played stays decoded until reload.
- Fix: LRU with a byte cap; delete the AL buffer only when no source uses it.
- Thread: sound executor. Decode stays async.
- Already covered by: nobody found (UNVERIFIED).
- Gain: tens of MB in long modded sessions (guess; measure first).
- Risk: medium (deleting a playing buffer). No network effect.
- Proof: AL buffer bytes after a 1 h session.
- Ports: all.

### W8-05 A ThreadingDetector per PalettedContainer
- Where: `net.minecraft.world.level.chunk.PalettedContainer#threadingDetector`; `net.minecraft.util.ThreadingDetector` (Semaphore, ReentrantLock, fields)
- Problem: about 130 B of lock objects per container, two containers per section.
- Fix: leave the field null when Lithium's no-locking path is active. Confirm in Lithium's source that nothing else reads it (UNVERIFIED).
- Thread: all chunk threads; C2ME interaction is the hard part.
- Already covered by: FerriteCore has an opt-in version but disables it with Lithium.
- Gain: about 25 MB at RD 32, about 5 MB at RD 12 (reasoned).
- Risk: medium: hides real races; FerriteCore calls its version a source of rare crashes.
- Proof: class histogram at RD 32.
- Ports: all modern versions.

### W8-06 Full-bright light arrays stored as 2048 bytes
- Where: `net.minecraft.world.level.chunk.DataLayer` (has `defaultValue`, `isDefinitelyFilledWith`)
- Problem: a received all-0xFF sky array stays materialised (UNVERIFIED for ScalableLux's client `SWMRNibbleArray`, which may be the real store).
- Fix: on client receipt, collapse uniform arrays to `new DataLayer(15)` or the ScalableLux equivalent.
- Thread: main, or before the main-thread hop.
- Already covered by: UNVERIFIED (read ScalableLux first).
- Gain: single-digit to tens of MB (guess).
- Risk: low to medium. Client storage only, nothing sent.
- Proof: count of `byte[2048]` in a histogram, before and after.
- Ports: all modern versions.

### Checked, not findings
- Chat history is capped at 100 (`ChatComponent`). Debug charts are fixed at 240 samples (`LocalSampleLogger`).
- `SynchedEntityData` is a plain array; `assignValues` is cheap.
- `DataComponents.ENCODER_CACHE` (512) leak: already invalidated by us.
- MemoryLeakFix (LGPL-2.1, https://modrinth.com/mod/memoryleakfix): stops at 1.20.4. Saturn: Forge/NeoForge up to 1.21.1. Put-A-Plug-In-it (LGPL-3.0): 1.21.1 / 1.20.1 Fabric only by the builds listed. Hydrogen: discontinued (UNVERIFIED). AllTheLeaks: not found on Modrinth (UNVERIFIED).
- Our own known open leak: item/recipe data on world reopen in the 1.21.1 pack.

## B. Client networking

Nothing here is a clear gain. All items below are either invisible but small, or visible to the server.

| Topic | Finding |
|---|---|
| Krypton 0.3.3 (`2nI9XGAq`, 26.4, LGPL-3.0, https://modrinth.com/mod/krypton) | Do not add to 26.4 for speed. Its velocity-native jar has natives for Linux x86_64/aarch64 and macOS arm64 only, no Windows DLL, so Windows falls back to Java zlib/cipher. What is left (VarInt, UTF write, frame decoder) is tiny. It also swaps the outbound encoder. |
| Netty | `Connection$1#initChannel` already sets `TCP_NODELAY`; `EventLoopGroupHolder` uses NIO on Windows. No IP_TOS. Nothing to do. |
| RunningOnDifferentThreadException | Preallocated, no stack trace. Cost negligible. |
| Bundles, tags, registry join | Applied on the main thread by design. Creative/recipe search trees already build on `Util.backgroundExecutor` (`SessionSearchTrees`). Configuration-end registry build is on main (load screen). |
| Metadata decode, FriendlyByteBuf | Chunk data is copied into a `byte[]` once; small. |
| Compression threshold | Chosen by the server. Leave alone. |
| Resource pack apply | `DownloadedPackSource` ends in a full client reload. Covered by perf-2026-12 (same-SHA-1 short-circuit). Never spoof acks. |
| Flush consolidation | Ours (FlushBatching) is the open question from the last round: it changes send timing on remote servers without a `HypixelSafetyManager` gate. |

### W8-07 Chunk batch rate and the packet queue (measure only, do not change)
- Where: `ClientPacketListener#handleChunkBatchFinished` (runs on the Netty thread), `ChunkBatchSizeCalculator`, `PacketProcessor#processQueuedPackets`, server `PlayerChunkSender`
- Problem: the client reports `7,000,000 / avg ns per chunk` (7 ms budget, starts at 2 ms per chunk, samples clamped to 3x). The time measured is arrival/decode, not main-thread apply. A fast link asks for many chunks (server clamps 0.01 to 64 per tick, 10 batches unacknowledged), and `processQueuedPackets` drains the whole queue in one frame.
- Fix: none recommended. Changing the reported number is faking a serverbound value. Time-slicing the queue delays main-thread replies (ping, teleport confirm), a timing pattern anti-cheats watch.
- Thread: main.
- Already covered by: nobody.
- Gain: smoother joins, unproven. Allowed at most on the integrated server.
- Risk: high (anti-ban) on remote servers.
- Proof: frame-time p99 while flying, chunk packets per frame.
- Ports: 1.20.2+.

### W8-08 Native inflate for inbound packets on Windows
- Where: `net.minecraft.network.CompressionDecoder` (JDK `Inflater`, per-packet `allocateDirect` if the buffer is not NIO-backed)
- Problem: chunk inflate uses zlib, not libdeflate.
- Fix: inbound-only libdeflate DLL. Outbound encoder untouched.
- Thread: Netty.
- Already covered by: Krypton, but not on Windows.
- Gain: little or no FPS (separate thread); slightly faster chunk arrival (guess).
- Risk: native crash. It also shortens decode time, which raises the chunk rate the client honestly reports (same as a faster PC).
- Proof: Netty thread CPU time in JFR during a join.
- Ports: all.

### W8-09 Side check: 26.4 `minecraft:mod_list` payload (anti-ban, not perf)
- Where: https://minecraft.wiki/w/Java_Edition_26.4 (Network Protocol)
- Problem: the client now sends a `mod_list` payload in configuration. Vanilla sends it empty; "3rd-party modding platforms" are expected to fill it. Whether Fabric Loader/API lists our mods there is UNVERIFIED.
- Fix: capture the packet on a local server. If our modules are listed, decide under the Anti-Ban rule. Do not fake it without an owner decision.
- Thread: Netty/configuration. Already covered by: UNKNOWN. Gain: none. Risk: a server could read the module mods. Proof: server-side log of the payload. Ports: 26.4+.

### W8-10 Generated Fabric event invokers for our hot events
- Where: https://fabricmc.net/2026/12/08/264.html
- Problem: looped invokers are megamorphic when an event has several listeners.
- Fix: use the new generated invokers for any `static final` event we own that fires per frame or per entity. Fabric's own events need no work from us.
- Thread: any. Already covered by: Fabric API (their events). Gain: small; "many times faster" refers to the invoker alone (vendor claim). Risk: low. Proof: JMH or JFR inlining log. Ports: 26.4+.

## C. Mojang's own performance work, 1.21.2 to 26.4

| Version (date) | What changed | Source |
|---|---|---|
| 1.21.2 (2024-10-22) | "Improved server performance when render distance is high", cheaper chunk load/gen, better FPS at high RD, much cheaper camera turning, redstone wire work; "Reduce FPS when" setting; entity render states begin | https://minecraft.wiki/w/Java_Edition_1.21.2 , https://fabricmc.net/2024/10/14/1212.html |
| 1.21.4 (2024-12-03) | No performance section found | https://minecraft.wiki/w/Java_Edition_1.21.4 |
| 1.21.5 (2025-03-25) | Random ticks follow simulation distance; no perf section. Ticket system rework UNVERIFIED | https://minecraft.wiki/w/Java_Edition_1.21.5 |
| 1.21.6 (2025-06-17) | Extract/render split now covers chunks, GUI and HUD (goal: draw one frame while extracting the next; not done) | https://fabricmc.net/2025/06/15/1216.html |
| 1.21.9 (2025-09-30) | Spawn chunks removed; world rendering moved to a submit queue that batches; entity render order "significantly better performance"; off-view particles not rendered | https://minecraft.wiki/w/Java_Edition_1.21.9 , https://fabricmc.net/2025/09/23/1219.html |
| 1.21.11 (2025-12-09) | Sprite animation moved to the GPU; "Client FPS is expected to be higher for most players"; occluded leaf faces culled; chunk fade option; KQueue on macOS; last obfuscated, last Java 21 | https://minecraft.wiki/w/Java_Edition_1.21.11 |
| 26.1 (2026-03-24) | Unobfuscated; Java 25; chunk geometry GPU storage and draw rewritten; default JVM 4 GB, ZGC where compatible, compact object headers, AlwaysPreTouch, string dedup; data component initializers applied on reload | https://minecraft.wiki/w/Java_Edition_26.1 , https://docs.neoforged.net/primer/docs/26.1/ |
| 26.2 (2026-06-16) | Experimental Vulkan backend; faster upgrade of old worlds; random particle thinning at the limit | https://minecraft.wiki/w/Java_Edition_26.2 |
| 26.3 (2026-09-15) | Terrain uses MultiDrawIndirect where supported; faster chunk generation; faster `/locate` | https://minecraft.wiki/w/Java_Edition_26.3 , https://github.com/neoforged/.github/blob/main/primers/26.3/index.md |
| 26.4 (2026-12-08) | Vulkan is the default backend, no longer experimental; simpler order-independent transparency; new terrain vertex packing; launcher sets heap up to 25% of RAM, max 4 GB | https://minecraft.wiki/w/Java_Edition_26.4 |

What this means for us:
- Do not redo: render states, entity batch sorting, GPU sprite animation, particle frustum culling, terrain multi-draw.
- Open (not verified as unfinished in bytecode): parallel extract and render; the main-thread packet drain.
- Check: any OpenGL-only code or QA of ours must also run on Vulkan, which is now the default. Our launcher stays on G1 (heap/GC flags were ruled out earlier).

## Ranked top 10

| Rank | ID | Gain | Risk | Effort |
|---|---|---|---|---|
| 1 | W8-01 FerriteCore on 26.4 | tens of MB | low | S |
| 2 | W8-02 ModernFix-mVUS on 26.4 | memory and load time, unmeasured | medium | S (QA M) |
| 3 | W8-09 check `mod_list` payload | anti-ban safety | none to check | S |
| 4 | W8-03 sprite CPU copies | ~85 MB per 4096 atlas | high | L |
| 5 | W8-05 threading detector | 5 to 25 MB | medium | M |
| 6 | W8-04 sound buffer LRU | tens of MB (guess) | medium | M |
| 7 | W8-06 uniform light arrays | up to tens of MB (guess) | low-medium | M |
| 8 | W8-10 generated invokers | small CPU | low | S |
| 9 | W8-08 native inflate | chunk arrival only | medium | M |
| 10 | W8-07 packet queue | joins, unproven | high (anti-ban) | measure only |
