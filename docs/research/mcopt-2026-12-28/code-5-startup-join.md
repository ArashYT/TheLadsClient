# C5: startup, resource loading, world join (Minecraft Java 26.4)

Source: decompiled 26.4 (Mojang names). Paths are relative to `mcsrc\26.4\net\minecraft\` unless they start with `com/`. Our code is relative to the worktree root; `V4/` = `TheLadsCore/v26_4/src/main/java/com/thelads/core/v26_2/`.

**I measured nothing.** This is code reading only. Every gain below is "reasoned" or "guess" unless a source is named. Old measurements quoted come from earlier work (web-3, inv-1, perf-2026-12 notes).

## 1. Anti-ban check: fast loading-screen close

### Verdict: REAL ISSUE

Our code changes **WHEN** the client sends packets. It does not change whether `ServerboundPlayerLoadedPacket` is sent, how often, or its content. It is active on **every server** and is **not gated** by `HypixelSafetyManager` or anything else.

| Question | Answer | Evidence |
|---|---|---|
| What does our code do? | `LevelLoadTracker.isLevelReady()` returns true as soon as `loadingPacketsReceived()` has run | `V4/mixin/LevelLoadTrackerFastCloseMixin.java:27-30`, `:32-37`; flag reset at `:22-25` |
| Is it active on 26.4? | Yes, registered | `TheLadsCore/v26_4/src/main/resources/theladscore.v26_2.mixins.json:208` |
| Vanilla rule for "ready" | After the server's `LEVEL_CHUNKS_LOAD_START` it also waits until the player's own chunk section is compiled. Exceptions: 30 s timeout, outside build height, spectator, dead | `client/multiplayer/LevelLoadTracker.java:54-63`, `:65-69`, `:135-145`, `:151-153`; timeout `:24` |
| Who uses `isLevelReady()`? | Two callers: the loading screen **and the packet sender** | `client/gui/screens/LevelLoadingScreen.java:86`; `client/multiplayer/ClientPacketListener.java:2726-2731` |
| When is the packet sent? | On the first client tick where `isLevelReady()` is true, once | `ClientPacketListener.java:2735-2740` |
| When does this happen? | Login, respawn, dimension change | `ClientPacketListener.java:478, 487` and `:1258-1259` |
| Knock-on effect | `LocalPlayer.tick()` and `sendChanges()` only run once the client counts as loaded, so input, movement, rotation and sprint packets also start earlier | `client/player/LocalPlayer.java:252`, `:284-299` |
| What does the server do with it? | Ignores player input, and keeps the player invulnerable, until loaded. Falls back by itself after 60 ticks | `server/network/ServerGamePacketListenerImpl.java:580-583`, `:2312-2314`, `:2332`; `server/level/ServerPlayer.java:1405` |
| Is it gated? | No. No server rule, module check, singleplayer check or kill switch in the mixin. The mixin plugin does not skip it. No hit for it in any `HypixelSafetyManager.java` | `V4/mixin/LevelLoadTrackerFastCloseMixin.java:17-38`; `MainMixinPlugin26.java:34-49` |

**How big is the change?** On servers it removes the wait for the first section compile. Its length was not measured. The 500 ms close delay is not involved there: multiplayer passes 0 (`client/gui/screens/ConnectScreen.java:164`, `ClientPacketListener.java:902, 1596`). The 500 ms applies only to newly created singleplayer worlds (`client/Minecraft.java:2079`).

**How likely is a ban?** UNVERIFIED. I found no evidence of a server flagging it. Vanilla also skips the wait when dead or in spectator mode, so an early packet is not impossible in vanilla. It still breaks the project rule and BRIEF rule 2 (no change to packet timing), and it makes the player vulnerable and movable before their own chunk is drawn.

**Fix (pick one):**
1. Safest: keep `isLevelReady()` vanilla for the caller in `ClientPacketListener.tick`. Change only the screen's own check (`LevelLoadingScreen.java:86`). No packet moves. Check that keyboard input behaves while the screen is gone but the client is not "loaded".
2. Keep the current behaviour only for the integrated server and servers whose rules allow it. Unknown server = off.

Either way add `-Dlads.fastClose=false`.

**Other versions:** the same mixin exists in `v26_3` and `v1_21_11` (same exposure if their vanilla code matches; not checked). `v1_21_1` (`ReceivingLevelScreenFastCloseMixin`, targets `LevelLoadStatusManager`, lines 15-28) and `v1_20_1` (targets `ReceivingLevelScreen.tick`, lines 14-28) are also ungated. Whether those old versions send a "loaded" packet is UNVERIFIED.

**Proof:** log the client tick of `LEVEL_CHUNKS_LOAD_START`, `ServerboundPlayerLoadedPacket` and the first movement packet on our own test server, mixin on and off. After the fix the two runs must match.

## 2. Where the time goes, in order

**Boot (main thread, before the window):**
- `client/main/Main.java`: natives (131), DataFixers (159), `Bootstrap` (163-166), join on the DataFixer thread (244), `new Minecraft` (273).
- `world/level/block/Blocks.java:5899-5911` fills every block state cache in one serial loop. Making it parallel is already ruled out (shape race).

**`Minecraft.<init>` (render thread):** options (440), window (528), pack discovery (578), critical shaders (712), pack open (725). The resource reload **starts only at 727-728**.

**Reload framework:**
- Every listener's `prepare` must finish before the first `apply` runs. After that applies run one by one (`server/packs/resources/SimpleReloadInstance.java:86-91`, `:105-113`).
- So the slowest `prepare` holds back all applies.
- Worker pool size is clamp(CPUs - 1, 1, `max.bg.threads`), default cap 255 (`util/Util.java:229-254`).
- Main-thread steps are drained once per rendered frame (`client/Minecraft.java:1221`).

### Reload listeners: which thread does the work

| Listener | Worker (`prepare`) | Render thread (`apply` or hop) | Finding |
|---|---|---|---|
| LanguageManager | nothing | **everything**: list, open, parse | C5-06 |
| ShaderManager | GLSL to SPIR-V | per-pipeline finish, GL compile and link | C5-02 |
| SoundManager | listing + `sounds.json` | register, then **open the audio device** | C5-08 |
| AtlasManager / SpriteLoader | decode, stitch, mipmaps | **upload of every sprite**, sprite maps | C5-01, C5-13 |
| FontManager | glyph providers | initial listing, then **full codepoint pass per font** | C5-07 |
| ModelManager | parse, group, bake | swaps only | C5-14 |
| EntityRenderDispatcher, BlockEntityRenderDispatcher | nothing | build all renderers | C5-18 |
| ParticleResources | listing + parse | not fully read | none |
| EquipmentAssetManager, SplashManager, CloudRenderer | all real work | trivial | nothing to do |
| PalettedTextureManager | reload method not read | lazy loads on use (`client/resources/palette/PalettedTextureManager.java:93-121`) | none |

Main thread blocks: `Main.java:244` (join), `WorldOpenFlows.java:249` (`managedBlock`), `RegistryDataCollector.java:99-102` (join).

## 3. web-3 claims checked against 26.4

| Claim | Result | Evidence |
|---|---|---|
| W3-01 fast close changes packet timing | **PARTLY**. Timing and missing gate are right. "500 ms skipped on servers" is wrong | Section 1 |
| W3-02 our Boost agent | Not vanilla, not checked | none |
| W3-03 entity renderers built eagerly | **CONFIRMED**, small gain | `client/renderer/entity/EntityRenderDispatcher.java:211-228`, `EntityRenderers.java:273-299` |
| W3-04 pack listings walked again and again | **CONFIRMED for the vanilla jar**. Folder and zip packs are already covered by us. Fabric mod-jar packs UNVERIFIED | C5-11 |
| W3-05 natives loaded serially | **CONFIRMED** | `com/mojang/blaze3d/platform/NativeLibrariesBootstrap.java:62-115` |
| W3-06 DataFixers cost at boot | **CONFIRMED**. Schema build is synchronous on main; only `optimize` is async, and main joins it | `util/datafix/DataFixers.java:450-459`, `:1706-1713`; `client/main/Main.java:159, 244` |
| W3-07 no shader disk cache | **CONFIRMED**. No Vulkan pipeline cache either | C5-02 |
| W3-08 models parsed every launch | **CONFIRMED** | `client/resources/model/ModelManager.java:101-195` |
| W3-09 JDK-level claim | Not checked | none |
| W3-10 which thread opens audio | **Answered: render thread**. Profile fetch is async (`client/Minecraft.java:419-430`). Authlib network blocking UNVERIFIED | C5-08 |
| W3-11 overlay fade times | **CONFIRMED**, but Quick Pack already removes them | `client/gui/screens/LoadingOverlay.java:71-82` |
| W3-12 spawn radius 3 wait | **CONFIRMED**, already covered by embedded Ksyxis. The part about recipes and loot being reload listeners is **PARTLY** wrong: they are datapack registries, parsed in parallel | `server/network/config/PrepareSpawnTask.java:143`; `resources/RegistryDataLoader.java:161-170` |
| W3-13 Sunflower pack | Not 26.4, not checked | none |
| W3-14 model and blockstate loading already parallel | **CONFIRMED** | `ModelManager.java:167-195`, `BlockStateModelLoader.java:36-97` |
| "No decompiled tree on this machine" | **WRONG** | It is the tree used here |

## 4. Findings, ranked

### C5-01 Atlas upload makes one GPU texture and one draw per sprite per mip
- Where: `TextureAtlas#uploadInitialContents` (`client/renderer/texture/TextureAtlas.java:157-214`), called from `AtlasManager#updateSpriteMaps` (`client/resources/model/sprite/AtlasManager.java:149-166, 200-204`)
- Problem: for each static sprite the render thread creates its own temporary texture (169-177), uploads each mip (180-183), creates one view per mip (182), then does two uniform binds and one draw per sprite per mip (194-202). Afterwards it destroys all of it (205-210). Cost is sprites x mips in driver calls.
- Fix: build one CPU image per atlas mip on a worker, then do one upload per mip. Mixin at `uploadInitialContents`. Must reproduce the sprite padding that the shader draws (`TextureAtlasSprite.java:106-121`). Leave animated sprites on the vanilla path (`uploadAnimationFrames`).
- Thread: assembly on workers; the uploads stay on the render thread because they use the graphics device.
- Already covered by: nobody in our code. `TextureAtlasAnimationMixin` only touches animation frames. Whether Sodium or Iris change this method is UNVERIFIED.
- Gain: reasoned, likely the largest single render-thread block in the reload. Size is a guess: tens to a few hundred ms, more with big packs.
- Risk: wrong padding shows as seams between blocks. More CPU memory during load. Iris may read atlas data differently.
- Proof: time around `uploadInitialContents` for all atlases, 10 cold launches each way, plus a pixel compare of every atlas mip.
- Ports: 26.4 read. 26.3 and older UNVERIFIED.

### C5-02 Shaders are compiled from source on every launch, with no disk cache
- Where: `com/mojang/blaze3d/pipeline/PipelineBuilder.java:59-71`; `com/mojang/blaze3d/pipeline/GlslCompiler.java:93-182`; `com/mojang/blaze3d/pipeline/PipelineCache.java:31-44`; `client/renderer/ShaderManager.java:105-120`; `com/mojang/renderpearl/backend/opengl/GlPipelineRecompiler.java:52-133, 243-256, 295-354`; `com/mojang/renderpearl/backend/vulkan/VulkanRenderPipeline.java:360`
- Problem:
  - Each pipeline compiles each stage from GLSL to SPIR-V. A shader shared by several pipelines is compiled again each time.
  - On OpenGL the SPIR-V is then decompiled back to GLSL 330 and compiled by the driver.
  - `compileShader` asks for the compile status right after submitting (243-256), which stops the driver from working on several at once.
  - On Vulkan `vkCreateGraphicsPipelines` gets a pipeline cache of 0.
  - A pipeline missing from `PipelineCache` compiles synchronously on first use (`PipelineCache.java:31-44`), so it can also stutter in game.
- Fix, in steps:
  1. Submit all GL compiles and links first, read the status afterwards.
  2. Disk cache of the SPIR-V and decompiled GLSL. Key = hash of source, includes, defines, device flags and Minecraft version.
  3. Vulkan: a saved `VkPipelineCache`.
  4. Optional: GL program binaries keyed by driver version.
- Thread: SPIR-V steps already run on workers. GL calls stay on the render thread.
- Already covered by: nobody in our code (no hits for `GlslCompiler`, `PipelineCache`, `ProgramBinary`). Our default is **OpenGL whenever Iris is installed** (`V4/feature/GraphicsCompatibility.java:7-8`, `V4/mixin/GraphicsCompatibilityMixin.java:10-14`), so the Vulkan step helps only players without Iris.
- Gain: reasoned, medium. The driver's own cache may already hide part of the GL cost (UNVERIFIED). Since `prepare` gates every apply, a slow shader step delays the whole reload.
- Risk: a stale cache gives wrong rendering, so the key must be strict and any error must fall back to a normal compile. Iris and Sodium replace shaders.
- Proof: time from `ShaderManager.reload` start to its last `finishCompile`, cold and warm, on both backends.
- Ports: the SPIR-V chain was seen in 26.4 only; others UNVERIFIED.

### C5-03 Singleplayer join parses all registries, then throws the result away
- Where: `ClientConfigurationPacketListenerImpl#handleConfigurationFinished` (`client/multiplayer/ClientConfigurationPacketListenerImpl.java:154-163`), `RegistryDataCollector.java:79-104, 157-180`
- Problem: the render thread opens a new resource manager and blocks on `collectGameRegistries`. That re-reads registry elements from the jar, builds tags and builds all item components. Three lines later, if an integrated server exists, only the **list of registry keys** is used and the contents come from the server:
  ```java
  if (localServer != null) {
      registries = filterRegistries(localServer.registryAccess(), registries.listRegistryKeys());
  }
  ```
- Fix: when `getSingleplayerServer() != null` and the connection is a memory connection, work out the same key set and skip the parse and component build.
- Thread: render thread today; the work disappears instead of moving.
- Already covered by: nobody in our code. Other mods not opened.
- Gain: reasoned, medium for every singleplayer join. A guess is tens to a few hundred ms. Vanilla logs a debug timing at `RegistryDataCollector.java:104`.
- Risk: the key set must match exactly. Fabric API may hook this path for registry sync (UNVERIFIED). A broken datapack that vanilla would report here must still fail. No remote server involved; packet content and order stay the same.
- Proof: time `handleConfigurationFinished` in singleplayer; dump the resulting registry keys and tags both ways and compare.
- Ports: 26.4 read, others UNVERIFIED.

### C5-04 World open: all tags load in one serial task before anything else
- Where: `WorldLoader#load` (`server/WorldLoader.java:37-39`), `TagLoader#loadTagsForExistingRegistries` (`tags/TagLoader.java:126-128`, body 48-74), wait at `client/gui/screens/worldselection/WorldOpenFlows.java:241-253`
- Problem: tags of every static registry are listed, parsed and resolved one after another on a single worker. World registries, dimension registries and server resources wait for it, and the render thread waits for the whole chain.
- Fix: one task per registry, joined in the original registry order. Second option: start reading the vanilla datapack while the player is on the world list.
- Thread: workers. The final apply stays on the main executor (`WorldLoader.java:79-82`).
- Already covered by: nobody in our code. Vanilla already parses registry **elements** in parallel (`resources/ResourceManagerRegistryLoadTask.java:42-74`), so nothing is left there.
- Gain: reasoned, small to medium. Vanilla logs "World resource load blocked for {} ms" at debug level (`WorldOpenFlows.java:251`).
- Risk: output order must stay identical, because tag order can reach random picks. Pre-warming must be dropped if datapacks change.
- Proof: that debug line, 10 opens of the same world each way; compare tag contents including order.
- Ports: 26.4 read, others UNVERIFIED.

### C5-05 The resource reload starts late
- Where: `Minecraft.<init>` (`client/Minecraft.java:578, 712, 725, 727-728`)
- Problem: worker threads are mostly idle until 727. Window, renderers and critical shaders all run first on the render thread, although many `prepare` steps need no graphics device (model JSON, `sounds.json`, sprite decoding).
- Fix: once pack selection is known (after 578), start background work that only warms data: read and index the vanilla jar and mod assets, and hand the results to the later listeners. Do not start the reload itself early.
- Thread: workers.
- Already covered by: partly. The zip index and pack discovery caches cover pack files, not early overlap.
- Gain: guess, up to a few hundred ms on many-core PCs, near zero on 4 cores where the main thread already competes for CPU.
- Risk: mods register listeners and packs in their client init, so anything keyed on the pack list must be checked again at 727.
- Proof: launch to title, 10 runs each way, on a fast and a slow PC.
- Ports: likely all; UNVERIFIED.

### C5-06 Language files are fully loaded on the render thread
- Where: `LanguageManager#onResourceManagerReload` (`client/resources/language/LanguageManager.java:57-87`), `ClientLanguage.java:35-75`
- Problem: `LanguageManager` is a `ResourceManagerReloadListener`, so it has no background phase. It reads the language section of every pack's metadata (41-54), then opens and parses `en_us` and the chosen language for every namespace in every pack. More mods means more files.
- Fix: parse in a background phase and keep only `Language.inject` and the callback on the render thread. Keep the same override order.
- Thread: worker for parsing, render for the swap.
- Already covered by: only pack **swaps** (`V4/mixin/LanguageManagerReloadMixin26.java:23-28` skips when no language file changed). Cold start is not covered.
- Gain: reasoned, small to medium; grows with mod count. Guess 20-150 ms.
- Risk: other mods hook this method. Our mixin and `ServerKeyLangMixin` need moving too.
- Proof: time the method at cold start with the full mod set.
- Ports: the same listener type is likely in older versions; UNVERIFIED.

### C5-07 Fonts: every codepoint walked again on the render thread
- Where: `FontManager#apply` (`client/gui/font/FontManager.java:205-224`), `FontSet#selectProviders` (`client/gui/font/FontSet.java:98-123`), earlier pass at `FontManager.java:173-190`
- Problem: a background pass already asks for every glyph of every font. `apply` then loops over all codepoints and providers again on the render thread to find which providers are used and to build `glyphsByWidth`, which only `getRandomGlyph` (obfuscated text) reads (167-170). `FontManager.java:107` also lists font files synchronously before going async.
- Fix: compute the used providers and `glyphsByWidth` in the background pass and pass the result to `apply`, or build `glyphsByWidth` on first use.
- Thread: worker. `resetTextures` (90-96) stays on the render thread.
- Already covered by: nobody in our code. Our font width cache is separate.
- Gain: reasoned, small to medium; Unicode fonts have the most codepoints. Guess 10-80 ms.
- Risk: the filter depends on font options (`updateOptions` 226-235), so the result needs those options as key.
- Proof: time `FontManager.apply`; compare the provider lists and width maps.
- Ports: UNVERIFIED.

### C5-08 The audio device is opened on the render thread, and reopened on reloads
- Where: `SoundManager#apply` (`client/sounds/SoundManager.java:92-112`), `SoundEngine#reload` and `loadLibrary` (`client/sounds/SoundEngine.java:85-112`)
- Problem: `reload()` destroys the audio library and opens it again (94-95, 103) during `apply`. Opening a device depends on the driver and can be slow, for example with Bluetooth. Reloads that our mask does not skip repeat it even if the device is unchanged.
- Fix: open the device on a worker early in boot and join in `apply`. On later reloads keep the open device if device name and directional audio are unchanged, and only clear buffers.
- Thread: device open can probably move if all later calls stay on the sound thread. OpenAL context ownership must be checked first (UNVERIFIED).
- Already covered by: pack swaps without sound changes only (PackAssetMask).
- Gain: guess. Unknown on normal PCs, possibly 50-300 ms, more with slow devices.
- Risk: lost sound, device-change handling, sound mods that hook `loadLibrary`.
- Proof: time `library.init` on three PCs, including one with a Bluetooth headset.
- Ports: likely all; UNVERIFIED.

### C5-09 DataFixers are built on the main thread at every launch
- Where: `util/datafix/DataFixers.java:450-459, 1706-1713`; `client/main/Main.java:159, 244`
- Problem: calling `DataFixers.optimize` first runs the class initialiser, which builds every schema and fixer on the main thread. The optimize step then runs on one thread at priority 1, and main waits for it at 244.
- Fix: trigger the class initialiser on its own thread at the top of `Main`, and use normal priority for the optimize thread. Fully lazy loading is riskier because options and `level.dat` need it early.
- Thread: separate thread. The joining point stays.
- Already covered by: Boost speeds up class loading only (as described in inv-1).
- Gain: about 0.7 s was measured earlier for DataFixers on 26.3 on Legion. How much of that overlap would recover is a guess, 0.2-0.5 s, less on 4 cores.
- Risk: class-init deadlock if both threads touch the same classes. `Bootstrap` and the fixers must be checked for shared static init.
- Proof: launch to title, 10 runs each way, plus time spent in the join at 244.
- Ports: likely all; UNVERIFIED.

### C5-10 Joining a server rebuilds packs, registries and components on the render thread
- Where: `ClientConfigurationPacketListenerImpl.java:101-109, 154-159`; `KnownPacksManager.java:20-32`; `RegistryDataCollector.java:79-104, 157-180`; `core/component/DataComponentInitializers.java:52-81`
- Problem: each connection creates a new pack repository and scans it before answering `SelectKnownPacks`. When the configuration ends, the registry load is joined on the render thread and all item components are rebuilt. Switching servers through a proxy that reconfigures repeats the second part.
- Fix: keep one `KnownPacksManager` per session, since the vanilla packs do not change. Cache parsed known-pack registry elements.
- Thread: render today. **Do not make the handlers async**: packet order must stay.
- Already covered by: nobody in our code.
- Gain: guess, tens of ms up to ~200 ms per join.
- Risk: **NETWORK TIMING FLAG.** Content and order stay the same, but the replies go out sooner. That looks like a faster PC, but a strict reading of BRIEF rule 2 forbids it. The owner's rule decides. C5-03 has no such problem.
- Proof: time both handlers on our own network; compare the packet log.
- Ports: UNVERIFIED.

### C5-11 Files in the vanilla jar are found by walking the jar for each listing
- Where: `FixedPathPackResources#listResources` (`server/packs/FixedPathPackResources.java:78-105`) into `PathPackResources#listPath` (`server/packs/PathPackResources.java:100-117`); `getResource` does an exists check per path (`FixedPathPackResources.java:108-124`)
- Problem: each listener that lists a directory runs `Files.find` over the zip file system again. The vanilla jar cannot change while the game runs.
- Fix: one sorted index per root, built once, answering `listResources` and `getResource`. Also make our own folder index use a prefix search: `PathPackResourcesMixin26` scans the whole namespace list per call (lines 121-128).
- Thread: workers.
- Already covered by: **not** by us for vanilla. Our mixin targets `PathPackResources`, and I confirmed `FixedPathPackResources` is a separate class that calls the static `listPath`. Folder and zip packs are covered. Fabric's mod-jar class UNVERIFIED.
- Gain: reasoned, small to medium; background time, so it only shows if it is on the slowest `prepare` path.
- Risk: the listing order must match, or the winner between duplicates could change.
- Proof: total time in `listPath` for one cold launch; compare the full listing output.
- Ports: UNVERIFIED.

### C5-12 Main-thread reload steps advance once per frame
- Where: `client/Minecraft.java:1201-1278` (drain at 1221), `SimpleReloadInstance.java:105-113`
- Problem: applies are chained. If one becomes runnable just after the drain, it waits for the next rendered frame, which can be up to one refresh interval with vsync on.
- Fix: while the loading overlay is up, drain tasks again after rendering and skip vsync and the frame limiter.
- Thread: render.
- Already covered by: Quick Pack removes the fades, not this wait, as far as I read.
- Gain: reasoned, upper bound is chained hops x 16.7 ms at 60 Hz. The real number is lower because ready tasks run together. Guess 20-150 ms.
- Risk: low. High GPU use for a few seconds. Must not touch the frame limiter in game.
- Proof: count frames between the first and last apply; compare the total.
- Ports: likely all; UNVERIFIED.

### C5-13 Sprite lookup maps are built on the render thread
- Where: `client/resources/model/sprite/AtlasManager.java:149-166, 223-227`
- Problem: after the uploads, the render thread fills two large hash maps with a new `SpriteId` per sprite.
- Fix: build both maps in the background from the stitch results and swap them in.
- Thread: worker, then a swap on render.
- Already covered by: nobody in our code.
- Gain: guess, 2-20 ms. Best done together with C5-01.
- Risk: duplicate handling must keep the same winner.
- Proof: time `updateSpriteMaps` without the upload part.
- Ports: UNVERIFIED.

### C5-14 Model loading has serial steps between its parallel ones
- Where: `client/resources/model/ModelManager.java:120-139, 197-212, 243-262`; `ModelGroupCollector.java:25-60`; `BlockStateModelLoader.java:84-94`
- Problem: parsing and baking are parallel, but dependency discovery, grouping and the blockstate-to-model table are single tasks. Baking also waits for both the block and item atlases. In addition, `LOGGER.debug` arguments for unreferenced models are built even with debug off (142-148).
- Fix: guard the debug block with `isDebugEnabled()`. Split the dispatch table per block. Leave the rest until a profile shows it matters.
- Thread: workers.
- Already covered by: parallel mipmaps shorten the atlas wait.
- Gain: guess, 10-100 ms, only if this is the slowest `prepare`.
- Risk: Fabric's model API hooks this class. Group numbers must stay consistent.
- Proof: timestamps for each stage in one cold launch.
- Ports: UNVERIFIED.

### C5-15 The recipe book is built twice on join, before anyone opens it
- Where: `ClientPacketListener.java:1703-1722, 1740-1750`; `client/multiplayer/SessionSearchTrees.java:55-82, 84-123`
- Problem: the settings packet and the add packet each rebuild the collections on the render thread and start a search tree build. `cancel(true)` does not stop a supplier that is already running, so both can use workers while chunks are loading. The tree is only needed when the player searches.
- Fix: mark it dirty, rebuild once at the end of the tick, and start the search tree on first use or after a few idle seconds.
- Thread: render for the collections, worker for the tree.
- Already covered by: nobody in our code.
- Gain: guess, 5-50 ms on render plus freed worker time during join. Grows with unlocked recipes.
- Risk: the first search could wait. Recipe viewer mods may read the collections early.
- Proof: count the rebuilds per join and time them with all recipes unlocked.
- Ports: UNVERIFIED.

### C5-16 A pack change during a reload causes a second full reload
- Where: `client/Minecraft.java:1053-1093, 1207-1211`
- Problem: a reload requested while one is running is queued and then runs in full. Pack scanning also runs on the render thread (1062-1063).
- Fix: when the queued request ends with the same pack list and nothing changed on disk, complete it without reloading.
- Thread: render.
- Already covered by: partly. Same-SHA skip and PackAssetMask shrink the second reload.
- Gain: reasoned: up to one full reload (2-3 s measured earlier on 26.3), but only when it happens. How often is unknown.
- Risk: a user who pressed F3+T wants a real reload, so that must never be skipped.
- Proof: count queued reloads while joining servers that send packs.
- Ports: UNVERIFIED.

### C5-17 Singleplayer server is reported ready one tick late
- Where: `server/MinecraftServer.java:556-579, 763-782`; client loop `client/Minecraft.java:2107-2118`
- Problem: `isReady` becomes true only after the first full tick **including its wait** for the next tick, so the client can wait up to about 50 ms longer than needed.
- Fix: set the ready flag after the tick's work and before the wait.
- Thread: server.
- Already covered by: Ksyxis covers the spawn-chunk waits, not this one, as far as I read.
- Gain: reasoned, 0-50 ms per world open.
- Risk: low; integrated server only. Tick order does not change.
- Proof: time from the end of the first tick's work to the memory connect.
- Ports: UNVERIFIED.

### C5-18 Small items
All unmeasured, each likely a few ms. Do them only when already editing that file.
- **Natives:** loaded serially with write probes in temp folders (`com/mojang/blaze3d/platform/NativeLibrariesBootstrap.java:62-115, 132-140`). Vanilla logs the total at debug level (114). Loading in parallel is not worth the crash risk.
- **Entity renderers:** all built eagerly, player renderers twice for players and mannequins (`EntityRenderDispatcher.java:226-227`). Web-3's author numbers are 5.6 ms to 0.5 ms.
- **Options:** saved right after loading and again later (`client/Minecraft.java:444, 815`).
- **Player data:** read from disk twice on singleplayer join (`PrepareSpawnTask.java:49-52, 185-188`).
- **Loot validation:** `VanillaRegistries.validateLootData` runs serially (`server/ReloadableServerRegistries.java:41`). It throws on errors, so it may run alongside other work but must not be removed.

### C5-19 New world: spawn search loads chunks one at a time
- Where: `server/MinecraftServer.java:486-542`; `server/level/PlayerSpawnFinder.java:72-89, 116-140`
- Problem: up to 121 candidate chunks are checked in a spiral, each loaded synchronously before the next.
- Fix: request the next few chunks in the spiral ahead of time, while still checking them in the same order.
- Thread: server, with chunk work on workers.
- Already covered by: C2ME speeds up each chunk, not the one-by-one search, as far as known (UNVERIFIED).
- Gain: guess. Zero when the first candidate is good, seconds for ocean spawns.
- Risk: **determinism.** The result must be bit-identical. Extra chunks would be generated and saved, which vanilla would not do. Low priority for that reason.
- Proof: 50 seeds, compare spawn position and creation time.
- Ports: UNVERIFIED.

## 5. Looked at, nothing to propose
- **Loading overlay fades:** removed by Quick Pack.
- **Spawn chunk radius, entity wait, 500 ms new-world delay:** covered by embedded Ksyxis.
- **`getNamespaces` called twice per pack:** covered by `MultiPackResourceManagerMixin26`.
- **Registry elements, recipes, loot, advancements:** already parsed in parallel per element by vanilla.
- **Parallel `Blocks` cache, GC and heap flags, AOT cache:** ruled out by earlier work.

## 6. What I did not get to
- **Not opened:** `Items`, `VulkanDevice` beyond `compilePipeline`, `Stitcher` internals, `GameLoadTimesEvent`, the body of `Commands.createVanilla`, the rest of `PalettedTextureManager` and `ParticleResources`.
- **Not checked, other code:** authlib network calls, Fabric API's pack and registry hooks, Sodium and Iris internals. "Nobody" above therefore means "nobody in our code", not "no shipped mod".
- **Not checked, other versions:** I read only the 26.4 game code. Every "Ports" line is a guess unless it says otherwise.
- **Not measured:** everything.

## 7. Top 10

The anti-ban fix in section 1 comes before all of these. The order weighs expected gain against risk.

| # | ID | What | Gain (not measured by me) | Risk | Effort |
|---|---|---|---|---|---|
| 1 | C5-03 | Singleplayer: skip the registry parse that is thrown away | medium, every singleplayer join | low-medium | M |
| 2 | C5-01 | Atlas: one upload per mip, not one draw per sprite | medium-large, every launch and pack change | medium | M |
| 3 | C5-02 | Shaders: batch GL compiles, then a disk cache | medium, more on slow CPUs | medium-high (Iris) | L (batching alone: M) |
| 4 | C5-09 | DataFixers built off the main thread | 0.2-0.5 s guess, from ~0.7 s measured earlier | medium | S |
| 5 | C5-06 | Language files parsed in the background | small-medium, grows with mods | low | S |
| 6 | C5-08 | Audio device opened early, kept across reloads | unknown, depends on device | medium | M |
| 7 | C5-07 | Font codepoint pass in the background | small-medium | low | S |
| 8 | C5-04 | Tags loaded per registry in parallel | small-medium, every world open | medium (order) | S-M |
| 9 | C5-12 | Drain reload tasks without waiting for vsync | 20-150 ms guess | low | S |
| 10 | C5-11 | Index of the vanilla jar | small-medium | low-medium | M |

**Suggested first step:** add timers for C5-01, 02, 03, 06, 07 and 08 in one build and take 10 cold launches. That settles the order before any fix is written.
