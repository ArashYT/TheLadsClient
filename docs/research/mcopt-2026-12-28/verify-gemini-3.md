# Verification of gemini-3-startup.md (26.4 startup and join)

Method: every cited file opened in the decompiled 26.4 source, plus `javap` on cached library jars (DFU 11.0.22, authlib 13.0.85: newest in the Gradle cache, not confirmed as the exact 26.4 versions). Nothing was built, run or timed.

**Gain numbers: none has a measurement behind it.** All are Gemini's own estimates; G3-03 only cites the 00-summary estimate. Do not add them up. Several of these stages overlap other work, so CPU time saved is not wall time saved.

Counts: CONFIRMED 2, PARTLY 10, WRONG 0. Several sub-claims inside the PARTLY items are wrong.

| ID | Claim | Verdict | Correct file:line | Fix safety | Duplicate of |
|---|---|---|---|---|---|
| G3-01 | Main thread joins Mojang auth calls before window | CONFIRMED | `Minecraft.java:419-430, 623, 2301-2303, 2655-2657`; `PlayerSocialManager.java:54-55` | NEEDS-CARE (ban screens, friends, telemetry state) | Gemini-only |
| G3-02 | DFU optimize joined at startup; skip no-op DFU | PARTLY | `Main.java:159, 244`; `DataFixers.java:450-459` | NEEDS-CARE (concurrent DFU use unverified) | C5-09; moving the join is Gemini-only |
| G3-03 | GLSL to SPIR-V recompiled every launch, no cache | PARTLY | `PipelineBuilder.java:59-71, 150-151`; `GlslCompiler.java:76-88, 93-182` | NEEDS-CARE (key; mutable modules) | C5-02 |
| G3-04 | Font glyph passes done twice, second on main | PARTLY | `FontManager.java:173-190, 205-224`; `FontSet.java:98-123` | NEEDS-CARE (lazy TTF loads) | C5-07; Unihex disk cache is Gemini-only |
| G3-05 | Entity and block-entity models baked on main | PARTLY | `EntityRenderDispatcher.java:211-228`; `EntityRenderers.java:273-299`; `BlockEntityRenderDispatcher.java:109-121` | NEEDS-CARE (mutable parts, mod hooks) | C5-18 |
| G3-06 | Language JSON parsed on main during apply | CONFIRMED | `LanguageManager.java:57-87`; `ClientLanguage.java:35-58` | NEEDS-CARE (small) | C5-06 |
| G3-07 | OpenAL device opened on main during apply | PARTLY | `SoundManager.java:111`; `SoundEngine.java:67, 85-112`; `Library.java:64-121, 274-283` | NEEDS-CARE (global context, dropped sounds) | C5-08 |
| G3-08 | Singleplayer join rebuilds registries it already has | PARTLY | `ClientConfigurationPacketListenerImpl.java:156-163`; `RegistryDataCollector.java:99-102` | NEEDS-CARE (**packet timing, in-memory only**) | C5-03 |
| G3-09 | World load reads tags and resources serially | PARTLY | `WorldLoader.java:32, 37-39, 80`; `TagLoader.java:126-128`; `ReloadableServerResources.java:46-49` | NEEDS-CARE; early `finalizeRecipeLoading` is **UNSAFE** | C5-04 (tags); parallel ctor is Gemini-only |
| G3-10 | Model apply has debug waste and serial bakes | PARTLY | `ModelManager.java:142-148, 225-227`; `LoadedBlockModels.java:42-57`; `ModelGroupCollector.java:25-60` | Debug guard SAFE; rest NEEDS-CARE | C5-14; `LoadedBlockModels.bake` is Gemini-only |
| G3-11 | LWJGL native bootstrap probes files and sleeps | PARTLY | `NativeLibrariesBootstrap.java:63-71, 81, 132-203` | NEEDS-CARE (loses diagnostics) | C5-18 (natives) |
| G3-12 | Spawn search, options save, usercache block threads | PARTLY | `MinecraftServer.java:514-531`; `Minecraft.java:417, 443-444, 814-815`; `CachedUserNameToIdResolver.java:51-55, 150-186` | Spawn prefetch **UNSAFE**; options NEEDS-CARE; usercache SAFE if joined before use | C5-19, C5-18 (options); usercache is Gemini-only |

## Notes per item

**G3-01 (confirmed, care).** The first join is in the `PlayerSocialManager` constructor, before critical shaders (712), the overlay (731) and `showWindow` (749). A slow or offline auth endpoint therefore delays the window. More joins: `Minecraft.java:750` via `ClientTelemetryManager.java:68`, `Gui.java:438, 449`, `TitleScreen.java:226, 231`. On a fast connection the request overlaps init work from line 419 to 623, so the saving can be zero.
Returning authlib's `OFFLINE_PROPERTIES` early is not vanilla-identical:
- chat, realms and servers count as allowed and the ban map is empty, so a restricted account briefly looks unrestricted;
- the friend flags are cached in the constructor and the updater starts only if enabled (`Minecraft.java:624-625`), so friends stay off;
- the telemetry sender is memoized (`ClientTelemetryManager.java:38`), so it stays disabled for the session.

Better: defer only the social-manager join and the telemetry send, refresh the flags and start the updater on completion, and keep the ban and name-change checks before the title. This touches Mojang HTTPS timing only, not game-server packets.

**G3-02 (partly).** The join is real, but bootstrap and argument parsing already overlap the single priority-1 worker. Only the remainder is waited for, and its size is unknown. The static schema build (`DataFixers.<clinit>`) stays on main either way. The "skip no-op DFU" half is **wrong**: `DataFixerUpper.update` already returns its input when the version is not older. A moved join must still happen before level-list reads.

**G3-03 (partly).** There is no SPIR-V cache, as claimed. Corrections:
- Stages already compile in parallel on `taskExecutor`, so summed compile time overstates the gain.
- `PipelineBuilder.java:150-151` changes each `SpvModule`'s bindings, and failure closes modules (171). Cache or share SPIR-V bytes only, never module objects.
- The key needs source, includes, defines, shader name (debug info is on), the device flags and the Shaderc version.
- On OpenGL (our default with Iris, per C5-02) SPIR-V is turned back into GLSL and the driver still compiles it. That cost stays.
- The main-thread bounce at `ShaderManager.java:81-93` is real but only builds a list. `finishCompile` (116) must stay on the render thread.

**G3-04 (partly).** The double pass is real, but the first is not pure waste. `TrueTypeGlyphProvider.java:86-105` loads glyph info lazily, so that pass warms FreeType off the main thread. A replacement worker pass must still touch every provider. "Reads one byte at a time" is misleading: `UnihexProvider.java:241` uses an 8 KB buffer and already runs on a worker. `resetTextures` must stay on the render thread.

**G3-05 (partly).** The code is as described, but the 80-200 ms is unsupported and contradicted by the figure quoted in C5-18 (5.6 ms down to 0.5 ms). `ModelPart` holds mutable pose state, so baked parts cannot be shared. EMF and 3D Skin Layers hook this area. Renderer constructors must stay on main. Low priority.

**G3-06 (confirmed, care).** Parse in prepare; keep `Language.inject`, the callback and the error screen in apply. Snapshot the language code. Our `LanguageManagerReloadMixin26` and Jade's `LanguageManagerMixin` target the same class, so check that both still fire.

**G3-07 (partly).** The main-thread init is real. **Wrong:** `SoundEngine.java:82` is not a device query; `currentDevices()` is a volatile field read. The query is the field initialiser at `SoundEngine.java:67` (`Library.java:275`), so deferring `lastSeenDevices` saves nothing. The OpenAL context is process-global and Voice Chat also uses OpenAL. Sounds requested before init finishes would be dropped unless queued.

**G3-08 (partly).** The registry rebuild and blocking join are real. **Wrong:** `ClientPacketListener.handleUpdateTags` (1782-1792) is not on the join path. Its only play-phase sender is `PlayerList.java:858` (`/reload`); join tags go through the configuration phase. The search-tree update there must stay. The `KnownPacksManager` repository reload sits in `handleSelectKnownPacks` (104), so this fix does not remove it.
**Packet-timing flag:** `ServerboundFinishConfigurationPacket` (190) would go out earlier. That is acceptable only over the in-memory connection to our own integrated server. Gate on `localServer != null` and `isMemoryConnection()`. The fix must also produce the same key set and keep the `updateComponents` step (`RegistryDataCollector.java:180`).

**G3-09 (partly, one part UNSAFE).** Serial tag loading is real; keep the collection order.
- **Early `finalizeRecipeLoading` is UNSAFE.** Vanilla runs it at `MinecraftServer.java:354`, after tags and components are bound (`WorldLoader.java:80`), and it reads them (`RecipeManager.java:62-103`).
- **Moving `createResourceManager` off main saves about nothing.** The main thread is only waiting (`WorldOpenFlows.java:248-249`), and the call changes the PackRepository.
- **Parallel constructors** look possible for recipes, commands and advancements. Functions need `commands`. Mod command registration would then run on another thread, which is a compatibility risk.

**G3-10 (partly).** `Sets.difference` is lazy and cheap. The waste is the sorted, joined string built even when debug logging is off; guarding it is SAFE. The `LoadedBlockModels.bake` loop is serial and chained after bakery, but nobody has shown that every `Unbaked.bake` is thread-safe. The `List.of()` reuse idea is mostly moot, since the empty list is already shared. Our `EbeModelManagerMixin` touches `ModelManager`.

**G3-11 (partly).** The timer starts at line 63, before the probes, so "Library load time" already includes them. Probes run only when their path property is set, and the 10 ms sleep only when the lock is contended. **Wrong:** this does not need the Boost agent. Knot sets up mixins before calling `Main.main`, so a client mixin can target this class. Skipping the probes loses the early error for a blocked natives folder, and the LWJGL log in crash reports.

**G3-12 (partly, one part UNSAFE).** The search can visit up to 121 chunks but stops at the first valid one (517-519), so the usual case loads one chunk.
- **Prefetching 3x3 is UNSAFE as written:** it can generate up to 8 chunks vanilla would not, changes generation order and slows the usual case.
- **Options save:** `startedCleanly` is a crash marker. Its first write must reach disk before risky init, so an async flush weakens it.
- **`usercache.json`:** async load is fine only if joined before any `get`, `add` or `save`. Otherwise `save()` can overwrite the file with a partial cache. Probably a few ms.

## Gemini-only findings worth keeping

1. **G3-01, auth joins before the window.** The best one: a network wait on the main thread. Measure the join at `PlayerSocialManager.java:54` first, on normal, slow and offline connections. Use the deferred variant, not `OFFLINE_PROPERTIES`.
2. **G3-02, later DFU join.** Log the wait at `Main.java:244`; if it is near zero, drop it.
3. **G3-10, parallel `LoadedBlockModels.bake`.** Only after auditing the `Unbaked` types, and only if it is on the reload's critical path.
4. **G3-09, parallel `ReloadableServerResources` parts.** Helps world open, not title time. Mod command registration is the main risk.
5. **G3-04, Unihex disk cache.** Already off-thread, so useful only if fonts hold up the prepare stage.
6. **G3-12, async usercache load.** Minor.

## Not checked

- Gemini's totals in its trace sections ("22 listeners", "5125 schemas", "35+ registries", "~60 tag registries") and "~100+ pipelines" were not counted.
- Its claim that our `*ReloadMixin26` classes only skip pack-switch reloads, not first launch, was not checked. Our mixins were matched by file name, not read. Check them before building G3-04, G3-06 or G3-07.
