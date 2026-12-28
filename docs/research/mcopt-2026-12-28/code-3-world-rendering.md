# C3: client world rendering that Sodium leaves vanilla (26.4)

Agent C3. Static reading only: nothing was built, run or measured. **Every gain below is reasoned or a guess.** Paths are relative to the decompiled 26.4 tree `C:\Users\Administrator\lads-qa-ab\mcsrc\26.4\`.

Short names used: `render/` = `net/minecraft/client/renderer/`, `vk/` = `com/mojang/renderpearl/backend/vulkan/`, `gl/` = `com/mojang/renderpearl/backend/opengl/`, `front/` = `com/mojang/renderpearl/frontend/`.

## Summary

- **Vulkan is what our players normally run on 26.4.** Vanilla `PreferredGraphicsApi` DEFAULT tries Vulkan, then OpenGL, and our launcher default is also Vulkan (`TheLadsLauncher/LauncherSettings.cs:109`). Shaders on means OpenGL (`GraphicsRenderer.cs:33`). OpenGL-only fixes therefore help shader users and the fallback.
- The clearest CPU waste is redundant work per draw (C3-02), the biome lookup per weather column (C3-01), and a quadratic loop over render groups (C3-05).
- Sky, clouds, lightmap, world border and fog are already cheap. Do not spend time there.
- No synchronous GPU readback was found in the normal frame path that was read. The waits are the swapchain acquire and the two-frames-in-flight fence.

## Basis for "Already covered by"

- Sodium, Sodium Extra and BadOptimizations were checked with jar listings and `javap` on the **26.3 builds** (Sodium 0.9.2, Sodium Extra 0.9.4, BadOptimizations 2.4.1). The shipped 26.4 jars (0.9.4 / 0.9.9 / 3.0.2) were not on this PC. "Nobody" for these mods means "nobody on the 26.3 builds"; **recheck the 26.4 jars before coding: UNVERIFIED.**
- Our own code was checked by grep over `TheLadsCore/v26_4/src/main/java/com/thelads/core/v26_2` plus `inv-1-our-code.md`.
- Iris was not decompiled. Iris compatibility is UNVERIFIED throughout.
- Only 26.4 source was available, so every "Ports" line about another version is UNVERIFIED.

## One frame, start to swap

| Step | Where | Cost notes |
|---|---|---|
| Acquire swapchain image | `Minecraft.java:1309` | At the frame start, before update and extract. Vulkan blocks here with a 5 s timeout (`vk/VulkanGpuSurface.java:324`). |
| Update | `Minecraft.java:1318-1339` | GUI, level, camera, pick |
| Extract | `Minecraft.java:1342`, `GameRenderer.java:441-466` | Weather columns, particles and entities become render states |
| Render start | `GameRenderer.java:468-489` | Global uniform upload (476), lightmap (489) |
| Submit world features | `LevelRenderer.java:192`, `331-358` | Entities, block entities, breaking overlay, gizmos |
| `prepareFrame` | `LevelRenderer.java:194` | Builds and uploads feature vertices, before the frame graph |
| Frame graph | `LevelRenderer.java:197-329` | Water mask, sky, main pass, clouds, weather, OIT |
| Hand, screen effects | `GameRenderer.java:676-723` | Second projection upload (685), depth clear (688), two more `prepareFrame` calls |
| GUI, end of frame | `GameRenderer.java:513-518` | Pool recycling |
| Blit, submit, present | `Minecraft.java:1359`, `1374`, `1377` | Submit waits for the frame two submits back (`vk/VulkanCommandEncoder.java:306-334`) |
| Frame limiter | `Minecraft.java:1390` | |

`FeatureRenderDispatcher#prepareFrame` runs three times per world frame: world, hand, screen effects.

## Findings

### C3-01 Weather: cache the biome lookup per column
- Where: `WeatherEffectRenderer#extractRenderState` (`render/WeatherEffectRenderer.java:72-106`), called from `LevelExtractor.java:206-207`; `ClientLevel#getPrecipitationAt` (`net/minecraft/client/multiplayer/ClientLevel.java:404-411`)
- Problem: while it rains, every frame loops over (2r+1)^2 columns (82-83), 441 at radius 10. A column with visible height does a heightmap read (84), a full biome lookup (88), a reseed (91), a light lookup (93) and a new record (94-100). The biome answer for a fixed position changes only when biomes or loaded chunks change. No frustum test. The vertex buffer is rebuilt and uploaded each frame (113-146).
- Fix: `@WrapOperation` on the `getPrecipitationAt` call in `extractRenderState`, backed by a small direct-mapped array keyed by x, camera Y, z. Keep height and light live, so nothing goes stale. Clear on level change, chunk load/unload, biome packet and any Weather Changer setting change. Second step: skip columns outside the frustum, with a conservative box. `-Dlads.weatherColumnCache=false`.
- Thread: main (extract). No async needed.
- Already covered by: nobody. Our `WeatherPrecipitationMixin` changes the answer inside `ClientLevel#getPrecipitationAt`; it caches nothing. The cache must sit outside it and clear with it.
- Gain: medium in rain or snow, zero in clear weather. Reasoned; the biome share of the loop is unmeasured.
- Risk: low. Stale result if an invalidation is missed (`hasChunk` false returns NONE, so chunk load must clear). Season mods that change temperature over time need a stand-down. No network effect.
- Proof: `/weather rain`, fixed camera on a biome border, radius 10. Compare extract time, allocation rate and screenshots.
- Ports: the same idea fits older `LevelRenderer#renderSnowAndRain`. UNVERIFIED.

### C3-02 Skip redundant pipeline, uniform and descriptor work per draw
- Where: `VulkanRenderPass#setPipeline`, `#setUniform`, `#pushDescriptors` (`vk/VulkanRenderPass.java:124-140`, `308-417`); vertex and index binds (`219-252`); `FrontendRenderPass#setPipeline` (`front/FrontendRenderPass.java:154-184`)
- Problem: `setPipeline` has no same-pipeline check. It always binds, clears the uniforms and marks descriptors dirty (124-134). `setUniform` marks dirty without comparing (137-140). The next draw then allocates a descriptor set (310), writes all uniforms, and updates and binds the set (397-398). The frontend re-sends every uniform on each call (178).
- Fix: in the frontend, return early when the pipeline is already bound in this subpass. In the backend, compare the new uniform, vertex and index values with the current ones before marking dirty. Do both together, because the backend clears its uniforms on `setPipeline`. Leave a per-pass descriptor-set cache for later. `-Dlads.vkStateFilter=false`.
- Thread: render. Recording stays on-thread.
- Already covered by: nobody. Same finding as G2-01, reached independently; implement once.
- Gain: medium CPU in scenes with many small draws; little where the transform slice differs per draw, because the set then really changes. Reasoned. Count skippable calls first.
- Risk: medium. State must reset on subpass change, pass end and closed buffers. A wrong skip shows as wrong textures.
- Proof: counters for descriptor sets per frame and skipped calls; then render CPU time with 200 mixed entities and chests on Vulkan.
- Ports: 26.x versions with this backend.

### C3-03 Merge the full GPU barrier after every small upload
- Where: `VulkanCommandEncoder#memoryBarrier` (`vk/VulkanCommandEncoder.java:262-271`); called after `writeToBuffer` (`598-609`), `copyToBuffer` (`637`), texture writes (`684`, `737`, `781`, `828`), clears (`499`, `524`, `548`, `579`) and each render pass (`420-452`)
- Problem: the barrier covers all commands and all memory access. Back-to-back uploads, such as the vertex and index copies in `render/StagedVertexBuffer.java:159-162`, each get their own.
- Fix: after a buffer copy, set a "barrier pending" flag and emit one barrier before the next command that is not an independent buffer copy. Flush before render passes, clears, texture copies, overlapping writes and the end of the command buffer. `-Dlads.vkBarrierBatch=false`.
- Thread: render, command recording only.
- Already covered by: nobody.
- Gain: small on the GPU. A guess: only about ten uploads per world frame were seen, and barriers between copies on an idle queue are cheap.
- Risk: high for its size. A missed flush gives driver-dependent corruption. Needs Vulkan validation layers with synchronization validation.
- Proof: GPU timestamps and barrier count, on NVIDIA, AMD and Intel.
- Ports: 26.x Vulkan only.

### C3-04 Keep spare staging and vertex buffers for a few frames
- Where: `StagedVertexBuffer.GpuBufferPool#acquire`, `#endFrame` (`render/StagedVertexBuffer.java:318-329`, `349-362`)
- Problem: `endFrame` closes every buffer that was not used this frame (356-359), and only then recycles the finished ones (361). In perfectly steady play each frame frees and takes one set, so nothing is lost. When fences finish in bunches or draw sizes jump, spares are destroyed and created again soon after.
- Fix: give each spare an age and close it after about 60 unused frames, with a total size cap. `-Dlads.stagingPoolKeep=false`.
- Thread: render.
- Already covered by: nobody. Sodium's `StagedVertexBufferMixin` only touches quad sorting. Same as C4-16.
- Gain: fewer frame spikes, no average FPS. **Guess: the churn was not observed.**
- Risk: low; a few MB more memory.
- Proof: log `createBuffer` calls per second from line 322 while walking and fighting. If near zero, drop this.
- Ports: 26.3 likely, UNVERIFIED.

### C3-05 Remove a quadratic loop over render groups
- Where: `RenderTypeFeatureRenderer#prepareGroup` (`render/feature/RenderTypeFeatureRenderer.java:35-49`)
- Problem: after building one group, the code loops over **all** groups so far and calls `requestIndexCount` for each of their draws (41-45). With G groups that is about G^2/2 passes. Earlier groups were already requested when they were added, and `StagedVertexBuffer#upload` sizes the shared index buffer again (`render/StagedVertexBuffer.java:105-108`).
- Fix: loop only over the current group's draws. `-Dlads.groupIndexRequest=false`.
- Thread: render.
- Already covered by: nobody. Our `MixinRenderTypeFeatureRenderer_Group` changes reordering, not this loop.
- Gain: tiny with few groups, growing quadratically with many ordered groups. Reasoned; the real group count is unknown.
- Risk: very low. A request only raises a stored maximum (`com/mojang/blaze3d/systems/RenderSystem.java:434-436`), so repeating it changes nothing.
- Proof: log groups and inner iterations per frame at a mob farm; compare `prepareFrame` time.
- Ports: 26.x feature renderers, UNVERIFIED.

### C3-06 Skip the water mask clear when there is no mask
- Where: `LevelRenderer#render` (`render/LevelRenderer.java:201-204`), `#addMainPass` (`480`, `518-521`), `#executeWaterMask` (`774-781`)
- Problem: a full-screen R32_FLOAT target with a clear colour is created and used every frame. It holds data only when `featureFrame.hasAnyWaterMask()` is true, which is known at line 194. The terrain shader reads it only under `CHECK_WATER_MASK` (`assets/minecraft/shaders/core/terrain.fsh:94-96`), set from the same condition (`RenderPipelines.java:595-596`). Otherwise the clear is wasted: about 8 MB at 1080p and 33 MB at 4K before any driver compression.
- Fix: when there is no mask, pass a descriptor with a null clear colour, same size and format. The pool compares the whole descriptor (`CrossFrameResourcePool.java:39-51`), so the two cases can briefly hold two textures. `-Dlads.skipWaterMaskClear=false`.
- Thread: render.
- Already covered by: nobody.
- Gain: small GPU saving plus one barrier, mostly on integrated GPUs at high resolution. Drivers often make clears nearly free. Guess.
- Risk: low to medium. Confirm that Sodium's terrain shader and Iris do not sample the target without a mask. UNVERIFIED.
- Proof: GPU time at 4K on an integrated GPU, with and without a boat in view; screenshots with a boat in water.
- Ports: 26.x only, UNVERIFIED.

### C3-07 Particle removal costs O(n) per dead particle
- Where: `ParticleGroup#tickParticles` (`net/minecraft/client/particle/ParticleGroup.java:21`, `31-44`)
- Problem: live particles sit in an `ArrayDeque` of up to 16384. `iterator.remove()` shifts the shorter side of the array for each death, so many deaths in one tick approach quadratic work.
- Fix: replace the loop with `particles.removeIf(...)`, running the same tick, alive check and limit update in the predicate. It visits each element once in order and compacts once. New particles go to a separate queue, so the deque is not changed during the loop. `-Dlads.particleRemoveIf=false`.
- Thread: main (client tick).
- Already covered by: nobody found. Our particlecore mixins do not touch it. BadOptimizations has a particle manager mixin whose effect was not decompiled: UNVERIFIED.
- Gain: lower tick spikes with thousands of particles; nothing in normal play. Reasoned.
- Risk: low. If a particle tick throws, the deque state differs, but vanilla crashes there anyway. A mod that edits the deque during the tick would throw in both versions.
- Proof: 16k particles with random lifetimes; compare p99 client tick time.
- Ports: older `ParticleEngine#tickParticleList` probably has the same pattern, UNVERIFIED.

### C3-08 Save the Vulkan pipeline cache to disk
- Where: `VulkanRenderPipeline` (`vk/VulkanRenderPipeline.java:360`); `PipelineCache#get` (`com/mojang/blaze3d/pipeline/PipelineCache.java:16`, `31-44`)
- Problem: `vkCreateGraphicsPipelines` is called with `0L` as the pipeline cache, and nothing in the backend creates one. An in-memory miss compiles on the calling thread (36). Required pipelines are precompiled asynchronously at reload (71-116).
- Fix: create one `VkPipelineCache` at device creation, load its bytes from disk, pass it at line 360 and save it at shutdown. Key the file on vendor, device, driver version and cache UUID; on any mismatch start empty. `-Dlads.vkPipelineCache=false`.
- Thread: Vulkan allows concurrent use of the cache by default. File work can run on a worker.
- Already covered by: drivers often keep their own shader cache, so repeat launches may already be warm. Listed as Tier 3 in perf-2026-12, not implemented.
- Gain: first-use hitches and some start-up time. Unmeasured.
- Risk: medium. Corrupt files can crash weak drivers, so write atomically and drop the cache after a crash.
- Proof: total pipeline creation time over a cold and a warm launch, driver cache on and off.
- Ports: 26.x Vulkan. The GL backend has no `glProgramBinary` use either.

### C3-09 Look for an existing draw before preparing the render type
- Where: `RenderTypeFeatureRenderer#getOrAddDraw` (`render/feature/RenderTypeFeatureRenderer.java:102-116`); `RenderType#prepare` (`64-83`)
- Problem: each render type switch calls `prepare()`, which builds the texture list, copies a matrix, writes a transform uniform and creates a record. Only then does a linear `indexOf` search for a match.
- Fix: remember prepared types per group in an identity map keyed by `RenderType`, valid only while the model-view matrix is unchanged. `-Dlads.renderTypePrepareCache=false`.
- Thread: render.
- Already covered by: nobody. Same as C4-06 and G2-07. Our forced reordering makes the search longer.
- Gain: small to medium with many mixed entities. Reasoned.
- Risk: low to medium. Texture views can change during a reload; keep the map for one group only.
- Proof: count `prepare` calls and hits; 200 mixed entities.
- Ports: 26.x, UNVERIFIED.

### C3-10 Reuse the last particle layer
- Where: `QuadParticleRenderState#add` (`render/state/level/QuadParticleRenderState.java:40-43`)
- Problem: `computeIfAbsent(layer, ...)` hashes the layer record for each particle in each frame, though neighbours usually share a layer.
- Fix: keep the last layer and its storage in two fields, compare by identity, and clear them with the map. `-Dlads.particleLayerMemo=false`.
- Thread: main (extract).
- Already covered by: nobody. Sodium's and our mixins on this class cover the quad maths.
- Gain: small, only with thousands of particles. Reasoned.
- Risk: very low, if the fields are cleared with the map.
- Proof: extract time with 16k particles.
- Ports: 26.x, UNVERIFIED.

### C3-11 OpenGL: filter sampler, vertex and uniform binds
- Where: `GlRenderPass#setPipeline`, `#setUniform` (`gl/GlRenderPass.java:73-101`); `GlCommandEncoder#setupDraw` (`gl/GlCommandEncoder.java:568-763`)
- Problem: vertex and index state become dirty on every `setPipeline` (91-92), and all uniforms on a pipeline change. Each dirty sampler costs one `glBindSampler` (710) and two untracked `glTexParameteri` calls (711-712).
- Fix: compare before marking dirty. Track the sampler per unit; track the mip range per texture and drop it on texture deletion. `-Dlads.glStateFilter=false`.
- Thread: render.
- Already covered by: partly. `GlStateManager` caches texture binds, Sodium skips redundant viewports, and our ImmediatelyFast code removes some framebuffer switches.
- Gain: small to medium CPU, only for shader users and the OpenGL fallback. Reasoned.
- Risk: medium. Iris or other mods calling raw GL make the cache wrong. Stand down while an Iris pack is active, which removes much of the benefit.
- Proof: GL call count and render time on OpenGL.
- Ports: 26.x.

### C3-12 OpenGL: no `glGetError` after each texture upload
- Where: `gl/GlCommandEncoder.java:299-331`, `334-385`, `430`, `461`
- Problem: each texture write or copy checks `glGetError`, which can force a threaded driver to synchronise.
- Fix: skip the check unless GL debugging is on. `-Dlads.glSkipErrorCheck=false`.
- Thread: render.
- Already covered by: nobody in our ImmediatelyFast mixins. Sodium already limits NVIDIA threaded optimisation, which lowers the gain. Also in G2-10.
- Gain: small, during texture-heavy moments on OpenGL. Guess.
- Risk: low to medium. On an error the code throws `IllegalStateException`; without the check a failed upload would show as a broken texture instead of a crash.
- Proof: glyph and map upload burst on OpenGL.
- Ports: 26.x, UNVERIFIED.

### C3-13 Write small per-frame uniforms through the existing ring
- Where: `GlobalSettingsUniform` (`render/GlobalSettingsUniform.java:44`), `ProjectionMatrixBuffer` (`render/ProjectionMatrixBuffer.java:54`), callers `GameRenderer.java:476`, `666`, `685`
- Problem: each small uniform goes through `writeToBuffer`. On Vulkan that is a staging copy plus a full barrier (C3-03). Dynamic transforms already use a mapped ring (`render/MappableRingBuffer.java:39-57`).
- Fix: put these blocks in a `MappableRingBuffer`, one slice per write. Also skip a projection write when the bytes are unchanged. `-Dlads.uniformRing=false`.
- Thread: render.
- Already covered by: nobody.
- Gain: small. Removes about three copies and barriers per frame, and is safer than C3-03. Reasoned.
- Risk: low to medium. Several projection writes per frame need separate slices. Iris may hold the old buffer: UNVERIFIED.
- Proof: barrier count and GPU time on Vulkan.
- Ports: 26.x.

### C3-14 Vulkan: reuse texel buffer views
- Where: `VulkanRenderPass#pushDescriptors` (`vk/VulkanRenderPass.java`, about `352-372`)
- Problem: each dirty push with a texel buffer calls `vkCreateBufferView` and queues the view for destruction, even for the same slice.
- Fix: cache the view by buffer, offset, size and format; destroy it with the buffer. `-Dlads.vkBufferViewCache=false`.
- Thread: render.
- Already covered by: nobody. C3-02 removes part of it.
- Gain: small. Which draws use texel buffers was not checked: UNVERIFIED. Count first.
- Risk: medium. A view must not outlive its buffer.
- Proof: count of view creations per frame.
- Ports: 26.x Vulkan.

### C3-15 Skip empty work in the three `prepareFrame` calls
- Where: `FeatureRenderDispatcher#prepareFrame` (`render/feature/FeatureRenderDispatcher.java:66-116`); gizmos (`render/LevelRenderer.java:345-347`, `1463-1473`)
- Problem: all 12 feature renderers begin and finish in each call, also when nothing was submitted. Gizmos are collected and submitted each frame even when empty.
- Fix: return early for an empty submit collection and an empty gizmo list, keeping any state reset the begin/finish pair does. `-Dlads.skipEmptyFeatures=false`.
- Thread: render.
- Already covered by: nobody.
- Gain: very small and constant. Reasoned.
- Risk: low, but a skipped reset could leave old data.
- Proof: microbenchmark or profiler samples in an empty world; drop if invisible.
- Ports: 26.x, UNVERIFIED.

### C3-16 Block-breaking overlay collects model parts every frame
- Where: `LevelRenderer#submitBlockDestroyAnimation` (`render/LevelRenderer.java:1143-1167`)
- Problem: each breaking block in view runs `collectParts` and `List.copyOf` each frame. The parts depend only on state and position.
- Fix: cache the immutable list by position and state, limited to current breaking blocks; clear on model reload. `-Dlads.breakingPartsCache=false`.
- Thread: render.
- Already covered by: nobody.
- Gain: near zero alone; visible only with many players mining. Reasoned.
- Risk: low. Models from other mods may depend on more than state and seed; limit it to vanilla model classes.
- Proof: 30 blocks breaking at once.
- Ports: 26.x, UNVERIFIED.

### C3-17 Profiles without Sodium: vanilla terrain draw lists
- Where: `LevelRenderer#extractSectionDrawGroups` (`render/LevelRenderer.java:833-924`), `#prepareChunkRenders` (`926-976`)
- Problem: each visible section clones a `values()` array (855) and creates records (886, 914), and each draw creates a lambda and an object. The section builder pool reserves about 9 MB per builder.
- Fix: none recommended. Shipping Sodium already fixes it.
- Thread: render.
- Already covered by: Sodium replaces the terrain path and the builder pool.
- Gain: zero in our profile.
- Risk: conflicts with Sodium if done anyway.
- Proof: not needed.
- Ports: not applicable.

## Checked and ruled out

| Idea | Why not |
|---|---|
| Sky, cloud, world border caching | Static or rebuild-on-change buffers already: `SkyRenderer.java:88-108`, `CloudRenderer.java:174-201`, `WorldBorderRenderer.java:227-233` |
| Lightmap caching | Updates at most 20 times per second (`LightmapRenderStateExtractor.java:34-48`); one small pass |
| End-of-frame post effect lookup | Runs each frame (`GameRenderer.java:522-550`), but vanilla has no such effect file, so nothing is drawn |
| Render validation cost | Strict validation is on only inside an IDE (`Minecraft.java:491-498`) |
| Animated texture uploads | Covered by Sodium's visible-only animation and our Kerria code |
| `GlTransientMemory` growth | The CPU allocation path has no callers |
| Section builder pool | Covered by Sodium |

## Check of `web-2-rendering.md`

| Claim | Verdict | Evidence |
|---|---|---|
| Two backends, OpenGL and Vulkan | CONFIRMED | Vulkan is tried first by default |
| Terrain uses multidraw indirect when available | CONFIRMED | `LevelRenderer.java:171-172`, `265-271`, `1013-1078`; `GlCommandEncoder.java:561-564` |
| Animated textures use GPU passes | CONFIRMED | `TextureAtlas.java:250-267`, one pass per mip level |
| Lightmap is one small pass, little to cache | CONFIRMED | `Lightmap.java:63-93` |
| Particles are already frustum-culled | CONFIRMED | `QuadParticleGroup.java:25-26` |
| Models animate and render per submit | CONFIRMED | `ModelFeatureRenderer.java`, about 29-40 |
| W2-01: text laid out every frame, no cache in the class | CONFIRMED | `TextFeatureRenderer.java:21-65` |
| W2-03: weather columns extracted every frame | CONFIRMED | `WeatherEffectRenderer.java:72-106` |
| W2-03: new exact-size buffer and upload every frame | PARTLY | The CPU builder is new each frame (`129-134`). The GPU buffer is reused unless too small (`115-120`), then rewritten (`123`). |
| W2-10: particles tick on the client thread | CONFIRMED | `Minecraft.java:1907`, `ParticleEngine.java:82-109` |
| Pipeline cache in memory only, synchronous compile on a miss | CONFIRMED | `PipelineCache.java:16`, `31-44`; `VulkanRenderPipeline.java:360` |
| Menu blur is a full-screen multi-pass effect | CONFIRMED | `GameRenderer.java:249-254`; 6 passes in `assets/minecraft/post_effect/blur.json`; only when a screen requests it |

The GUI, sign, map, block entity and Iris shadow claims (W2-02, W2-04 to W2-09) are outside this scope and were not checked.

## What was read, and what was not

**Read, fully or in the parts that matter:** `Minecraft#renderFrame`, `GameRenderer`, `LevelRenderer`, `WeatherEffectRenderer`, `SkyRenderer`, `CloudRenderer`, `WorldBorderRenderer`, `Lightmap` and its extractor, `FogRenderer`, `StagedVertexBuffer`, `MappableRingBuffer`, dynamic and global uniforms, particle engine, groups and quad state, the feature dispatcher with its render type, model, text, quad and gizmo renderers, `PipelineCache`, `TextureAtlas`, `GlCommandEncoder`, `GlRenderPass`, `VulkanRenderPass`, `VulkanCommandEncoder`, `DescriptorPool`.

**Partly read:** `RenderPipelines`, `RenderBuffers`, `SectionBufferBuilderPool`, `LevelExtractor`, `GlDevice`, `VulkanGpuSurface`, `VulkanTransientMemory`, `VulkanRenderPipeline`, `FrontendRenderPass`.

**Not reached:** `PostChain`/`PostPass`, `BufferBuilder`/`MeshData` internals, `SubmitNodeStorage`, `ScreenEffectRenderer`, `DebugRenderer`, the fog environment classes, `FrameGraphBuilder` internals, `SectionRenderDispatcher`/`SectionCompiler`, `ViewArea`/`SectionOcclusionGraph`, GL direct state access, D3D12 surface code, `VulkanQueue`.

## Top 10

Ranked by expected value against risk, not by measured gain.

| Rank | ID | Gain | Risk | Effort |
|---|---|---|---|---|
| 1 | C3-02 Redundant state and descriptor filter | Medium CPU, many-draw scenes | Medium | M |
| 2 | C3-01 Weather biome cache | Medium, rain and snow only | Low | S |
| 3 | C3-09 Prepare render types once per group | Small to medium, entity scenes | Low to medium | S |
| 4 | C3-05 Quadratic group loop | Small, grows with group count | Very low | S |
| 5 | C3-07 Particle removal | Tick spikes with mass particles | Low | S |
| 6 | C3-08 Pipeline cache on disk | First-use hitches, maybe start-up | Medium | M |
| 7 | C3-04 Keep spare buffers | Spikes, if churn is real | Low | S |
| 8 | C3-13 Uniforms through the ring | Small GPU | Low to medium | M |
| 9 | C3-06 Skip water mask clear | Small GPU, high resolution | Low to medium | S |
| 10 | C3-10 Last particle layer | Small, mass particles | Very low | S |

**Before coding:** add temporary counters for descriptor sets, `RenderType#prepare` calls, groups per frame and `createBuffer` calls. One counting run decides whether C3-02, C3-04, C3-05 and C3-09 are worth building.
