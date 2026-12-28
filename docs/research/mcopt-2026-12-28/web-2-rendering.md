# W2: rendering performance, community knowledge vs what we ship (26.4)

Date 2026-12-28. No builds, no game runs, nothing measured by us.

Method: the decompiled tree named in the brief is not on this machine. Vanilla facts were checked with `javap -c -p` on the unobfuscated Loom jar `minecraft-merged-deobf-26.4.jar`, so they cite class#method, not file:line. Mod facts come from the Modrinth API, the jar mixin lists (Sodium 0.9.4, BadOptimizations 3.0.2, Sodium Extra, Particle Core, ImmediatelyFast), READMEs/wikis and our source.

## Coverage map (not findings)

### State of vanilla 26.x

| Area | 26.4 vanilla | Still on the CPU every frame |
|---|---|---|
| Backends | `com.mojang.renderpearl` with OpenGL and Vulkan. Announced 2026-02-18; OpenGL to be removed later, no date ([article](https://gamingonlinux.com/2026/02/minecraft-java-is-switching-from-opengl-to-vulkan-for-the-vibrant-visuals-update)). No independent Vulkan vs GL benchmark found. | |
| Terrain | `LevelRenderer#prepareChunkRendersIndirect` uses multidraw indirect when available (`glMultiDrawElementsIndirect` in `GlCommandEncoder`) | Replaced by Sodium |
| Animated textures | GPU render passes (`TextureAtlas#uploadAnimationFrames`) | Small; Sodium animates only visible sprites, our Kerria remake copies plain frames |
| Lightmap | `Lightmap#render` is one small GPU pass | Little left to cache |
| Particles | `QuadParticleGroup#extractRenderState` already frustum-culls | Tick and light lookups |
| Entities / block entities | Render states, then submit nodes, then feature renderers | `ModelFeatureRenderer#prepareModel` runs `Model#setupAnim` and `renderToBuffer` per submit |
| GUI | Retained `GuiRenderState`, `GuiItemAtlas` for items | `GuiRenderer#prepare` sorts and rebuilds all meshes, uploads, then resets the state |
| Text | Feature-rendered | Laid out again each frame (W2-01) |

### What each mod covers

| Mod | Replaces or adds | Leaves vanilla | 26.4 / licence | Us |
|---|---|---|---|---|
| Sodium 0.9.4 | Terrain meshing, culling, draw; intrinsic vertex writing (`CubeMixin`, `ModelPartMixin`, `BakedGlyphMixin`, `QuadParticleRenderStateMixin`); cloud and sky mixins; visible-only sprite animation; translucency sorting of terrain | Text layout, GUI batching, signs, maps, weather, block entity renderers, entity instancing | yes / Polyform Shield | shipped |
| ImmediatelyFast ([repo](https://github.com/RaphiMC/ImmediatelyFast)) | Feature batching, map atlas, font atlas resize, text/GUI lookups, experimental sign text buffering | Text layout, weather | 1.18.1+26.4.1 / LGPL-3.0 | embedded remake in TheLadsCore, same mixin set |
| BadOptimizations 3.0.2 ([repo](https://github.com/imthosea/BadOptimizations/)) | Caches: lightmap update check, entity renderer lookup, block entity renderer lookup, FOV (player); skips: debug renderers, debug HUD, toasts, tutorial; particle engine tweak. Sky colour caching only up to 1.21.10. Own benchmark about +4% at 1400 to 2000 FPS | Everything heavy | yes / ISC | shipped |
| Sodium Extra | Toggles (animations, particles, fog, sky, clouds, frames, paintings, beacons, pistons), light updates | Does not speed up what stays on | yes | shipped |
| EntityCulling ([repo](https://github.com/tr7zw/EntityCulling)) | Async line-of-sight culling of entities and block entities, tick culling | No published numbers | yes / tr7zw licence | own embedded version |
| Enhanced Block Entities | Chests etc. as baked block models | Other block entities | dead, last 1.21.4 / LGPL-3.0 | own `ebe` remake (chests, pots) |
| Particle Core | Particle culling, limits, cached light, async tick | | yes / MIT | parts embedded |
| Exordium | HUD/screens at lower FPS | | max 26.1.2, unmaintained / GPL-3.0 | covered by `HudFrameCap` for the HUD |
| Flerovium / Kerria / Dynamic FPS | Item quad culling / animation upload / background throttling | | | own remakes |
| Nvidium 0.4.5-beta1 | NVIDIA mesh-shader terrain | All else | yes / LGPL-3.0 | not shipped, optional for users |
| VulkanMod | Own Vulkan renderer | | max 26.1.2 / LGPL-3.0 | irrelevant now that vanilla has Vulkan |
| Distant Horizons / Voxy / Bobby | LOD / LOD / client chunk cache | | DH yes (LGPL-3.0), Voxy max 26.3 (ARR), Bobby yes (LGPL-3.0) | a view-distance feature, not an FPS fix; Bobby and LOD show terrain the server no longer sends, so anti-ban review first |

Already handled or not worth a finding:

- **NVIDIA Threaded Optimizations** (crashes and stutter with Sodium, [wiki](https://github.com/CaffeineMC/sodium/wiki/Driver-Compatibility)). Sodium's `NvidiaWorkarounds` rewrites the process command line on Windows, sets `__GL_THREADED_OPTIMIZATIONS=0` on Linux and uses `GL_DEBUG_OUTPUT_SYNCHRONOUS`. Shipped, so nothing to add on 26.4. The wiki page is older than that code and still tells Windows users to change launcher. Profiles without Sodium (1.8.9) keep the driver behaviour.
- **Shader/pipeline disk cache.** `PipelineCache` is in memory only, the Vulkan backend calls no `vkCreatePipelineCache`, and a miss compiles synchronously in `PipelineCache#get`. Already listed in perf-2026-12 Tier 3; FoxOPT claims to do it on 26.3 ([README](https://raw.githubusercontent.com/Ma7eyka/FoxOPT/main/README.md), unverified).
- **GC pauses, mipmaps, light polling, flush batching:** done or ruled out in perf-2026-12.

## Findings

### W2-01 Cache text layout (signs, name tags, text displays)
- Where: `net.minecraft.client.renderer.feature.TextFeatureRenderer#buildGroup` -> `renderText` -> `Font#prepareText` + `PreparedText#visit`; glowing text also `prepare8xTextOutline`. `AbstractSignRenderer#submitSignText` calls `Font#width` per line.
- Problem: glyph layout is redone for every text submit every frame although sign and name text rarely changes. No cache in the class. Sodium only speeds glyph vertex writing; our `FontWidthCache` caches widths only.
- Fix: mixin on `TextFeatureRenderer` caching the `PreparedText` in a bounded map keyed by sequence identity, position, colour, shadow, outline and background. Bypass obfuscated text, clear on font/resource reload. `-Dlads.textLayoutCache=false`.
- Thread: render. Font providers bake glyphs lazily on the GPU, so no async.
- Already covered by: nobody we ship. Caxton and ModernUI replace the font engine ([Caxton](https://gitlab.com/Kyarei/caxton), [ModernUI-MC](https://github.com/BloCamLimb/ModernUI-MC), numbers self-reported).
- Gain: a large share of text CPU time in sign-heavy lobbies and shops; near zero elsewhere. Reasoned, unmeasured. Hit rate depends on sequences being the same object between frames: UNVERIFIED, count first.
- Risk: stale glyphs after reload; conflicts with font mods (stand down). No network or determinism effect.
- Proof: 200 to 500 signs (half glowing) and 100 named entities, fixed camera; frame time and allocation rate, A/B on the switch.
- Ports: 26.x feature renderers; same idea on 1.21.x/1.20.1 at `Font#drawInBatch`.

### W2-02 Turn on and validate the sign text buffering we already embed
- Where: `theladscore.embedded.immediatelyfast` mixins `sign_text_buffering` (`MixinAbstractSignRenderer`, `MixinSignText`); `experimental_sign_text_buffering=false` in `ImmediatelyFastConfig`.
- Problem: each sign's text is redrawn as glyph quads (up to 8x for glowing) every frame.
- Fix: draw each sign's text once into an atlas and render one quad. Code exists; test it, then enable behind `-Dlads.signTextBuffering=false`.
- Thread: render.
- Already covered by: our remake holds it, switched off. Upstream also ships it as experimental.
- Gain: upstream claims about 2x FPS in a 200-sign scene, measured on 1.19.3 (old, self-reported). Expect less on 26.4.
- Risk: blurry or missing text, atlas overflow, resource pack and Iris interaction. It is experimental for a reason. Overlaps W2-01; measure both, keep one if the other adds nothing.
- Proof: same sign scene, with screenshot comparison near and far.
- Ports: embedded IF exists per version; check each config.

### W2-03 Cache weather columns
- Where: `net.minecraft.client.renderer.WeatherEffectRenderer#extractRenderState` and `#prepare`.
- Problem: while raining or snowing, every frame loops all columns in `weatherRadius` doing `ClientLevel#getHeight`, `getPrecipitationAt`, `LightCoordsUtil#getLightCoords`, `RandomSource#setSeed` and `List#add`; `prepare` builds a new exactly-sized buffer and uploads it. About 441 columns at radius 10 (arithmetic, count not verified in game).
- Fix: cache height, precipitation type and light per column, refreshed once per client tick or when the camera changes block; compute only the scroll offset per frame; reuse the builder. `-Dlads.weatherColumnCache=false`.
- Thread: render. Level reads stay where they are.
- Already covered by: nobody (no Sodium 0.9.4 weather mixin; BadOptimizations and Sodium Extra do not cache it). No public mod found that does.
- Gain: guess 0.1 to 1 ms per frame in rain. Profile first.
- Risk: visual only, up to one tick late after a block change. Seeds from x/z stay as vanilla, game RNG untouched. Iris weather pass must be checked. Our `WeatherPrecipitationMixin` (weather changer) must still apply.
- Proof: `/weather rain`, open plain, uncapped; frame time and allocations on/off.
- Ports: all profiles have the per-frame loop (1.21.1 in `LevelRenderer#renderSnowAndRain`; UNVERIFIED per version).

### W2-04 Cache entity and block entity vertices on the GPU (instancing or compute)
- Where: `net.minecraft.client.renderer.feature.ModelFeatureRenderer#prepareModel` (`Model#setupAnim`, `Model#renderToBuffer`, then `ModelPart$Cube#compile`).
- Problem: every vertex of every visible entity is transformed on the render thread and uploaded again each frame.
- Fix: keep untransformed meshes in GPU buffers and upload bone matrices only, through instancing or compute. Reference: [Accelerated Rendering](https://github.com/Argon4W/AcceleratedRendering) (MIT, compute shaders, needs GL 4.6).
- Thread: render; `setupAnim` must stay (mods and EMF hook it).
- Already covered by: nobody on 26.4 (our Rentities reports not available there). Sodium only makes the CPU path cheaper. Accelerated Rendering has Fabric ports for 1.20.1 and 1.21.1 only ([Modrinth](https://modrinth.com/mod/hKeZP11p)).
- Gain: large in farms, mob crowds and the Sunflower pack. IF's batching alone claimed 16 to 60 FPS on 1000 cows in 2023; no readable numbers for Accelerated Rendering.
- Risk: high. Iris, EMF/ETF, capes, cosmetics, GL and Vulkan backends.
- Proof: 1000 mobs, fixed camera, frame time and render-thread profile.
- Ports: 1.21.1 (Sunflower MC) and 1.20.1 can test the existing ports before we write anything; check licence of each port.

### W2-05 Skip non-essential detail in the Iris shadow pass
- Where: submits made while `IrisApi#isRenderingShadowPass()` is true (we already query it in `ItemCull26`).
- Problem: shader shadow passes draw geometry a second time, including detail that casts no useful shadow (sign text, banner patterns, glint).
- Fix: drop those submits during the shadow pass. `-Dlads.shadowDetailSkip=false`.
- Thread: render.
- Already covered by: nobody we ship. Third-party: [Faster Iris Shadow Mapper](https://www.curseforge.com/minecraft/mc-mods/faster-iris-shadow-mapper), Shadow Reuse.
- Gain: author reports about +10% in one small base (anecdotal). Zero without shaders.
- Risk: some packs light from emissive geometry in the shadow pass; verify per bundled pack. Iris internals change between releases.
- Proof: shaders on, sign and banner wall, frame time and screenshots.
- Ports: 1.21.x and 1.20.1 with Iris/Oculus.

### W2-06 Far-away map, sign and item-frame culling
- Where: `ItemFrameRenderer` (`MapRenderer#submit`), sign text submit.
- Problem: maps and sign text are submitted when seen from behind or too far to read.
- Fix: skip the map quad when the camera is behind the frame plane; skip sign text for the back side and beyond a distance. `-Dlads.faceTextCull=false`.
- Thread: render.
- Already covered by: partly. Our `MapFrames` skips interior map-wall frame models and needless map re-uploads; EntityCulling handles occlusion; Flerovium culls item quads. Upstream: [More Culling](https://github.com/fxmorin/moreculling) (GPL-3.0, has 26.4 beta; do not copy code).
- Gain: More Culling measured 210 to 1040 FPS standing behind 100 maps and 45 to 55 FPS with 7350 item frames plus Sodium ([wiki](https://github.com/fxmorin/MoreCulling/wiki/Item-Frame-Culling), old version). Normal play: small. Vanilla 26.4 culling of these cases UNVERIFIED; check before building.
- Risk: low; wrong plane test hides visible maps.
- Proof: map wall seen from behind.
- Ports: all.

### W2-07 Leaf face culling
- Where: Sodium's block face culling for leaves (mod side).
- Problem: fancy leaves emit many hidden inner faces; forests are GPU and meshing heavy.
- Fix: cull inner faces below a depth, through Sodium's culling hook.
- Thread: chunk build workers.
- Already covered by: nobody we ship. [Cull Leaves](https://modrinth.com/mod/cull-leaves) (MIT, 4.1.2+26.4), More Culling.
- Gain: forests on weak GPUs; no number verified here.
- Risk: visible change to foliage and slightly more see-through; make it an option, not silent. Never affects collision.
- Proof: dense jungle, GPU time and chunk mesh size.
- Ports: all.

### W2-08 Reuse block entity render states
- Where: `BlockEntityRenderDispatcher#tryExtractRenderState` -> `BlockEntityRenderer#createRenderState`.
- Problem: a new render state object per visible block entity per frame.
- Fix: pool per block entity, reset before extraction.
- Thread: render.
- Already covered by: nobody (BadOptimizations caches the renderer lookup only).
- Gain: less young-gen allocation; FPS effect probably unmeasurable (guess). Profile before building.
- Risk: medium: stale fields, mods that keep a reference. EMF/ETF attach data to states.
- Proof: storage hall, allocation rate in JFR.
- Ports: 1.21.11 and 26.x.

### W2-09 Animation level of detail for distant entities
- Where: `ModelFeatureRenderer#prepareModel`; EMF animation evaluation in our embedded `emf`.
- Problem: full animation, including EMF expression evaluation with resource packs, at any distance. No published ETF/EMF cost measurement found.
- Fix: evaluate EMF animation expressions less often beyond a distance. Vanilla `setupAnim` must still run per submit because models are shared.
- Thread: render.
- Already covered by: Player LOD covers players only.
- Gain: only with animation packs and many mobs; guess.
- Risk: choppy motion, wrong variables in stateful EMF animations.
- Proof: animation pack, 300 mobs, profiler share of EMF first.
- Ports: all EMF versions.

### W2-10 Async particle tick
- Where: `ParticleEngine#tick`.
- Problem: particle spikes (farms, explosions) tick on the client thread.
- Fix: tick particle groups on a worker, as Particle Core and [AsyncParticles](https://github.com/Harveykang/AsyncParticles) (LGPL-3.0, 26.4 alpha) do.
- Thread: worker, joined before extraction; spawning stays on-thread.
- Already covered by: nobody as far as our mixin list shows; culling and light caching are already in our Particle Core parts.
- Gain: spike scenes only; no number verified.
- Risk: high: modded particles are not thread safe, particle RNG order changes (visual only), level reads off-thread.
- Proof: particle stress command, 1% low frame time.
- Ports: all.

Not listed as findings: menu blur (`GameRenderer#processBlurEffect`, full-screen multipass each frame) is only felt in menus and already has a vanilla slider; general GUI retention would be a large rewrite for screens where FPS matters little.

## Top 10

| Rank | ID | Gain | Risk | Effort |
|---|---|---|---|---|
| 1 | W2-01 text layout cache | High in lobbies (reasoned) | Low-Med | M |
| 2 | W2-02 enable sign text buffering | Up to 2x in sign scenes (old claim) | Med | S |
| 3 | W2-03 weather column cache | Med in rain (guess) | Low | S |
| 4 | W2-04 GPU entity transforms | Very high in crowds | High | L |
| 5 | W2-06 map/sign culling | High in edge scenes (measured by More Culling) | Low | S |
| 6 | W2-05 shadow pass detail skip | About 10% with shaders (anecdotal) | Med | S |
| 7 | W2-07 leaf culling | Med in forests (unverified) | Low-Med, visual | M |
| 8 | W2-10 async particles | Spikes only | High | M |
| 9 | W2-09 entity animation LOD | Low-Med (guess) | Med | M |
| 10 | W2-08 block entity state reuse | Low (guess) | Med | S |
