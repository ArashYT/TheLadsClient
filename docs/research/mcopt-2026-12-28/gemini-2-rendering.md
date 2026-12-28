# Minecraft 26.4 Client Rendering Research (`G2`)

Scope: `com.mojang.blaze3d`, `com.mojang.renderpearl`, `net.minecraft.client.renderer`, `net.minecraft.client.gui`, and `net.minecraft.client.model` in decompiled Minecraft 26.4 (`C:\Users\Administrator\lads-qa-ab\mcsrc\26.4\`), excluding chunk meshing/terrain/quad-particle/model-cube paths replaced by Sodium `0.9.4`, Iris `1.12.5`, BadOptimizations `3.0.2`, or already implemented in `TheLadsCore` (`FontWidthCache`, `HudTexture`, `ItemCull26`, `AnimationCopy26`, `MapFrameCache26`, `Ebe*`, `ParticleCore` mixins).

## Graphics Backends in Minecraft 26.4

Minecraft 26.4 introduces **RenderPearl** (`com.mojang.renderpearl`), replacing direct LWJGL GL calls with a frontend/backend split (`FrontendGpuDevice`, `FrontendCommandEncoder`, `FrontendRenderPass`) over two backends (`PreferredGraphicsApi.java:13-44`):

1. **Vulkan (`VulkanBackend`)** — `com.mojang.renderpearl.backend.vulkan.VulkanBackend` (`VulkanBackend.java:49`), using LWJGL Vulkan + VMA (`VulkanGpuBuffer.java:16-18`) and optional DXGI/D3D12 swapchain presentation on Windows (`D3D12GpuSurface`, `Options#preferDXGIPresent` at `Options.java:157`).
2. **OpenGL (`GlBackend`)** — `com.mojang.renderpearl.backend.opengl.GlBackend` (`GlDevice.java:48`), targeting OpenGL 3.3+ via SDL3 (`SDLVideo.SDL_GL_CreateContext` at `GlDevice.java:83`), `ARB_direct_state_access` / `ARB_buffer_storage` / `ARB_vertex_attrib_binding`, and SPIR-V -> GLSL 330 recompilation via Shaderc + SPIRV-Cross (`GlslCompiler.java:17`, `GlPipelineRecompiler.java:27`).

By default, `Options#preferredGraphicsBackend` is `PreferredGraphicsApi.DEFAULT` (`Options.java:135`), which tries **Vulkan first, then OpenGL** (`PreferredGraphicsApi.java:40-43`), unless overridden via `--graphicsBackend` (`Main.java:84`) or a mod (e.g., Iris) forces OpenGL.

## Already Covered by Shipped Mods (Skipped)

- **Terrain chunk meshing, `SectionOcclusionGraph`, `ModelPart.Cube#compile`, `QuadParticleRenderState#renderRotatedQuad` / `SingleQuadParticle#extract`, `BufferBuilder` `VertexBufferWriter`**: Covered by Sodium `0.9.4` and/or `TheLadsCore` (`QuadParticleRenderStateMixin`, `SingleQuadParticleMixin`).
- **Lightmap caching, sky color 216-sample caching, unused debug renderers, toast idle ticks, renderer-map lookups**: Covered by BadOptimizations `3.0.2`.
- **Animated sprite GPU blit -> copy (`TextureAtlas#uploadAnimationFrames`), item quad backface/LOD culling (`ItemFeatureRenderer`), GUI `Font.width(String/FormattedText)` cache, HUD target caching, static block entity baking**: Covered by `TheLadsCore` (`AnimationCopy26`, `ItemCull26`, `FontWidthCacheMixin`, `GuiRendererHudTextureMixin`, `Ebe*`).

---

## Findings

### G2-01 Redundant Pipeline, Uniform, Sampler, and Scissor Re-binding in RenderPearl Render Passes
- Where: `FrontendRenderPass#setPipeline` (`FrontendRenderPass.java:154-184`), `FrontendRenderPass#setUniform` (`FrontendRenderPass.java:196-241`), `GlRenderPass#setPipeline` (`GlRenderPass.java:73-94`), `GlCommandEncoder#setupDraw` (`GlCommandEncoder.java:568-763`), `VulkanRenderPass#setPipeline`/`disableScissor`/`setVertexBuffer`/`pushDescriptors` (`VulkanRenderPass.java:124-140, 210-243, 308-417`).
- Problem: Every `GuiRenderer#executeDraw` (`GuiRenderer.java:387`) and `PreparedRenderType#draw` (`PreparedRenderType.java:46`) calls `renderPass.setPipeline(...)` per draw call.
  1. In `FrontendRenderPass#setPipeline`, even when `this.boundPipeline == frontendPipeline` (same pipeline, different texture or scissor), it unconditionally calls `this.backend.setPipeline(...)` and `this.uniforms.forEach(this::setUniform)`—allocating a lambda, iterating every pass-level uniform (`Projection`, `Fog`, `Globals`, `Lighting`, `DynamicTransforms`) in a `HashMap`, re-putting each entry into the same map, and calling `backend.setUniform(...)` on every entry. `FrontendRenderPass#setUniform(String, GpuTextureView, GpuSampler)` (`FrontendRenderPass.java:202`) also allocates `new TextureViewAndSampler(...)` on every texture bind.
  2. In `GlRenderPass#setPipeline`, `vertexBufferDirty` and `indexBufferDirty` are unconditionally set `true` on every call (`GlRenderPass.java:91-92`), forcing `VertexArray#bind` and `glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ...)` per draw even when unchanged; and whenever `this.pipeline != pipeline`, all uniforms are marked dirty, forcing `GlCommandEncoder#setupDraw` (`GlCommandEncoder.java:684-716`) to execute untracked `GL33C.glBindSampler(...)` and two untracked `GL33C.glTexParameteri(target, 33084/33085, ...)` calls (mutating texture object state!) on every sampler bind.
  3. In `VulkanRenderPass`, `setPipeline` unconditionally calls `vkCmdBindPipeline` and sets `anyDescriptorDirty = true`, so `pushDescriptors()` allocates a fresh `VkDescriptorSet` from `DescriptorPool`, runs `MemoryStack.stackPush()`, fills `VkWriteDescriptorSet`, and calls `vkUpdateDescriptorSets` + `vkCmdBindDescriptorSets` on every draw after `setPipeline`. `disableScissor` (`VulkanRenderPass.java:210-216`) also pushes `MemoryStack` and calls `vkCmdSetScissor` on every non-scissored GUI draw (`GuiRenderer.java:383`), and `setVertexBuffer` pushes `MemoryStack` and calls `vkCmdBindVertexBuffers` even when the slice matches the last bound slot.
- Fix: Add a `-Dlads.renderpassStateCache=false` kill switch.
  1. In `FrontendRenderPass#setPipeline`, short-circuit if `this.boundPipeline == frontendPipeline` (skip `backend.setPipeline` and `uniforms.forEach`), and replace `uniforms.forEach(this::setUniform)` on pipeline change with an indexed loop over `frontendPipeline.uniforms()` without re-`put`ting into `this.uniforms`.
  2. Cache `TextureViewAndSampler` (e.g. a small per-`GpuTextureView` or per-pass cached slot array) to avoid allocating a record per `setUniform`.
  3. In `GlRenderPass` / `GlStateManager` / `VulkanRenderPass`, track the currently bound pipeline, VBO slice per slot, IBO, scissor state, `glBindSampler` ID per unit, and last `(baseMipLevel, maxMipLevel)` per GL texture ID so redundant GL/Vulkan state calls and `VkDescriptorSet` allocations are skipped.
- Thread: `render` (single-threaded RenderPass command recording; must stay on render thread).
- Already covered by: nobody (`com.mojang.renderpearl` is new in 26.4; ImmediatelyFast is not shipped on 26.4).
- Gain: 0.3–1.2 ms/frame in GUI/entity-heavy scenes (reasoned from eliminating per-draw `VkDescriptorSet` updates, `glBindSampler`/`glTexParameteri`, `VertexArray#bind`, and `HashMap#forEach` across 50–300+ draws/frame).
- Risk: Low-medium; must reset cached pass state on `nextSubpass()` (`GlCommandEncoder#beginSubpass` / `VulkanRenderPass#nextSubpass`) and ensure `glTexParameteri` mip-range cache invalidates if external code (Iris/mods) calls raw GL.
- Proof: A/B frame time (`frameTimeNs`) and GL/Vulkan API call count (RenderDoc / Nsight) in a chest/entity-dense scene and open inventory/F3 screen on both Vulkan and OpenGL backends.
- Ports: 26.4 only (`RenderPearl` architecture); older versions (`1.21.11` and earlier, UNVERIFIED) used `RenderSystem` / `GlStateManager` directly.

---

### G2-02 Per-Call `vmaMapMemory` / `vmaUnmapMemory` Churn in `VulkanGpuBuffer` and `DynamicGpuDataStorageMapped`
- Where: `VulkanGpuBuffer.Direct#Direct` & `#map` (`VulkanGpuBuffer.java:63-71, 130-197`), `DynamicGpuDataStorageMapped#writeData` (`DynamicGpuDataStorageMapped.java:62-85`), `GlBuffer.Direct#map` (`GlBuffer.java:141-158`).
- Problem: Every call to `RenderSystem.getDynamicUniforms().writeTransform(...)` (`RenderType#prepare`, `SkyRenderer`, `WeatherEffectRenderer`, `WorldBorderRenderer`, `GuiRenderer#draw`, `QuadParticleFeatureRenderer`) and `writeTerrainTransform(...)` executes `DynamicGpuDataStorageMapped#writeData`, which calls `this.ringBuffer.currentBuffer().slice(offset, this.blockSize).map(false, true)` and immediately closes the `MappedView` (`DynamicGpuDataStorageMapped.java:77-79`).
  1. On **Vulkan** (the default 26.4 backend), `VulkanGpuBuffer.Direct` creates host-visible buffers with `VMA_ALLOCATION_CREATE_HOST_ACCESS_SEQUENTIAL_WRITE_BIT` (`1024`) or `RANDOM_BIT` (`2048`), omitting `VMA_ALLOCATION_CREATE_MAPPED_BIT` (`4`). Consequently, **every single uniform/transform write** calls `MemoryStack.stackPush()`, `Vma.vmaMapMemory(...)`, allocates a `GpuBufferSlice.MappedView` + anonymous `Runnable`, and `close()` calls `Vma.vmaUnmapMemory(...)`—hundreds of VMA map/unmap JNI round-trips per frame.
  2. Even on **OpenGL** with persistent mapping (`GlBuffer.java:80-82`), every `map()` still allocates `GpuBufferSlice.MappedView`, an anonymous `Runnable`, and `MemoryUtil.memSlice(...)`.
- Fix: Gate with `-Dlads.persistentMappedRing=false`.
  1. In `VulkanGpuBuffer.Direct`, pass `VMA_ALLOCATION_CREATE_MAPPED_BIT` (`4`) and a `VmaAllocationInfo` struct at creation for host-visible buffers (`usage & 3 != 0`), caching the persistent `pMappedData` pointer (`MemoryUtil.memByteBuffer(pMappedData, size)`) just like `GlBuffer.Direct#mappedBuffer` (`GlBuffer.java:48, 80-82`), eliminating `vmaMapMemory`/`vmaUnmapMemory` during `map()`/`unmap()`.
  2. In `DynamicGpuDataStorageMapped`, keep one `ByteBuffer` view of the current `MappableRingBuffer` buffer open for the frame (rotating on `endFrame()`/`resizeBuffers()`), writing directly at `offset` with zero `MappedView`/`Runnable`/`memSlice` allocations per draw.
- Thread: `render` (main).
- Already covered by: nobody (`DynamicGpuDataStorageMapped` and `VulkanGpuBuffer` are 26.4 RenderPearl classes).
- Gain: 0.2–0.8 ms/frame CPU reduction on Vulkan (and reduced GC pressure on OpenGL) during entity/UI-heavy frames (reasoned).
- Risk: Low; VMA guarantees `VMA_ALLOCATION_CREATE_MAPPED_BIT` stays persistently mapped until `vmaDestroyBuffer` (`VulkanGpuBuffer.Direct#destroy`), and `MappableRingBuffer` already fences each of its 3 slots before reuse (`MappableRingBuffer.java:40-45`). Must ensure `vmaFlushAllocation` is called if non-coherent memory is ever returned (though `VulkanGpuBuffer.java:64` already sets `VK_MEMORY_PROPERTY_HOST_COHERENT_BIT` (`4`)).
- Proof: A/B `extract`+`render` CPU time in a 200-entity/chest scene on the default Vulkan backend with Tracy/JFR allocation & JNI profiling.
- Ports: 26.4 only (RenderPearl); `1.21.11` `MappableRingBuffer` / `DynamicUniformStorage` (UNVERIFIED) had similar OpenGL map/unmap patterns.

---

### G2-03 O(N^2) Layer-Overlap Scan in `GuiRenderState#navigateToAboveHighestElementWithIntersectingBounds`
- Where: `GuiRenderState#findAppropriateNode` & `#navigateToAboveHighestElementWithIntersectingBounds` (`GuiRenderState.java:110-166`), `GuiTextRenderState#bounds` (`GuiTextRenderState.java:63-67`).
- Problem: Every single GUI submission (`addItem`, `addText`, `addPicturesInPictureState`, `addGuiElement`) calls `findAppropriateNode(screenArea)`. Whenever the new element's bounds are not strictly inside `lastElementBounds`, `navigateToAboveHighestElementWithIntersectingBounds(bounds)` walks down the `Node` stack (`node = node.parent`) and linearly scans ALL `elementStates`, `itemStates`, `textStates`, and `picturesInPictureStates` in each `Node`, calling `hasIntersection(...)` (`GuiRenderState.java:136-139, 155-166`). With hundreds of HUD/screen elements (F3 debug overlay, 80-player tab list, chat history, inventory + item-view grids), this is **O(N^2)** `ScreenRectangle#intersects` calls per frame. In addition, calling `textState.bounds()` during `addText` eagerly invokes `GuiTextRenderState#ensurePrepared()` (`GuiTextRenderState.java:50-67`), triggering full `Font#prepareText` layout during extraction even for text that may not intersect anything.
- Fix: Gate with `-Dlads.guiLayerSpatialAccel=false`.
  1. Track a running union bounding box (`minX, minY, maxX, maxY`) on each `GuiRenderState.Node` (updated on every `add*`), and short-circuit `hasIntersection` on an entire `Node` in O(1) whenever the new `bounds` does not intersect that `Node`'s union box.
  2. For nodes whose union box *does* intersect (e.g., wide background panels or dense item grids), store elements in a coarse screen-space grid (e.g., 64x64 px bitmask/buckets) or check `elementStates` / `itemStates` in reverse insertion order with early exit, avoiding full linear scans.
- Thread: `render` (main, GUI extract phase).
- Already covered by: nobody (`GuiRenderState` layered tree was introduced in 1.21.6+/26.4; ImmediatelyFast is not shipped on 26.4).
- Gain: 0.2–1.0 ms/frame when F3, Tab list, Chat, or large container/item-browser screens are open (reasoned from eliminating thousands of `ScreenRectangle#intersects` calls per frame).
- Risk: Low; union-box rejection is strictly conservative (if the union box doesn't intersect `bounds`, no child in that `Node` can intersect `bounds`), preserving exact vanilla layering order. Must keep `GuiTextRenderState#ensurePrepared()` semantics or compute text bounds lazily only if needed.
- Proof: A/B `gui` extract time (`Profiler` `gui` zone) with F3 + Tab + Chat + Inventory open.
- Ports: 26.4 and `1.21.11` (UNVERIFIED, same `GuiRenderState` layering model); does not apply to `1.21.1`/`1.20.1`/`1.8.9`.

---

### G2-04 Per-Glyph `Matrix4f`, `TextureSetup`, `Vector3f`, and `GlyphInstance` Allocations in GUI Text & Blit Rendering
- Where: `GlyphRenderState#buildVertices` & `#textureSetup` (`GlyphRenderState.java:19-31`), `TextureSetup#singleTextureWithLightmap` (`TextureSetup.java:29-33`), `GuiRenderer#prepareText` (`GuiRenderer.java:243-258`), `Font.PreparedTextBuilder` (`Font.java:203-350`), `BakedSheetGlyph#createGlyph` (`BakedSheetGlyph.java:188-192`), `VertexConsumer#addVertex(Matrix4fc, ...)` & `#addVertexWith2DPose` (`VertexConsumer.java:124-132`).
- Problem: Every visible character in any GUI (HUD, F3, chat, scoreboard, tab list, tooltips, screens) triggers a cascade of per-glyph and per-vertex heap allocations every frame:
  1. `Font#prepareText` allocates a `PreparedTextBuilder`, an `ArrayList<TextRenderable.Styled>`, and one `BakedSheetGlyph.GlyphInstance` record per glyph (`BakedSheetGlyph.java:191`).
  2. `GuiRenderer#prepareText` allocates one anonymous `Font.GlyphVisitor` per text block and one `GlyphRenderState` record per glyph (`GuiRenderer.java:247-255`).
  3. `GlyphRenderState#textureSetup` (`GlyphRenderState.java:30`) calls `TextureSetup.singleTextureWithLightmap(...)`, allocating a `new TextureSetup(...)` per glyph during `GuiRenderer#addElementToMesh`.
  4. `GlyphRenderState#buildVertices` (`GlyphRenderState.java:20`) executes `new Matrix4f().mul(this.pose)` per glyph.
  5. `BakedSheetGlyph#render` (`BakedSheetGlyph.java:137-140`) calls `VertexConsumer#addVertex(Matrix4fc, x, y, z)`, which allocates `new Vector3f()` per vertex (`VertexConsumer.java:125`) — **4 `Vector3f`s per plain glyph, 8 with shadow, 16 with bold+shadow** (`BufferBuilder` does not override `addVertex(Matrix4fc, ...)`!). Similarly, `BlitRenderState#buildVertices` (`BlitRenderState.java:50-53`) calls `VertexConsumer#addVertexWith2DPose`, allocating `new Vector2f()` per vertex (`VertexConsumer.java:130`).
- Fix: Gate with `-Dlads.fastGuiTextAnd2d=false`.
  1. Cache the `TextureSetup` instance on `FontTexture` (invalidating only if `gameRenderer.lightmap()` `GpuTextureView` reference changes, since UI uses `uiLightmap` cleanly during GUI render at `GameRenderer.java:511-516`).
  2. Add a 2D `render2D(Matrix3x2fc, VertexConsumer, int packedLight)` method on `TextRenderable` / `BakedSheetGlyph` (or reuse a single scratch `Matrix4f` in `GuiRenderer`) to eliminate `new Matrix4f().mul(this.pose)` per glyph.
  3. Override `addVertex(Matrix4fc, float, float, float)` and `addVertexWith2DPose(Matrix3x2fc, float, float)` in `BufferBuilder` (or inline scalar `m00*x + m10*y + ...` into `MemoryUtil.memPutFloat`) to eliminate all per-vertex `Vector3f`/`Vector2f` allocations.
  4. Longer-term / higher-gain: batch/emit text quads directly from `GuiTextRenderState` into `BufferBuilder` without decomposing into per-character `GlyphRenderState` objects, and sort `node.glyphStates` by `TextureSetup` if mixed font pages occur (`GuiRenderState#sortElements` at `GuiRenderState.java:239-249` currently only sorts `elementStates`, leaving `glyphStates` unsorted!).
- Thread: `render` (main).
- Already covered by: `TheLadsCore` `HudTexture` only amortizes HUD redraws (`GuiRendererHudTextureMixin`), not open screens, tooltips, chat, or F3; `FontWidthCache` only caches `Font.width`. Sodium `0.9.4` optimizes `BufferVertexConsumer` for its own writers, while vanilla `GlyphRenderState` (`new Matrix4f()`, `new TextureSetup()`) and `VertexConsumer` default methods (`new Vector3f()`, `new Vector2f()`) remain unpatched when `ImmediatelyFast` is absent (`BRIEF.md:9`).
- Gain: 0.4–1.5 ms/frame + large TLAB/GC reduction with F3, chat, or dense text screens open (reasoned from eliminating ~7–18 allocations per character across 500–3,000 visible characters/frame).
- Risk: Low; pure scalar math equivalence for 2D/3D affine transforms. Keep fallback path if a mod wraps `VertexConsumer` outside `BufferBuilder`.
- Proof: A/B JFR allocation rate (MB/s) and `gui` `prepare`+`upload` time with F3 + Tab + Chat open.
- Ports: `GlyphRenderState`/`TextureSetup` apply to `1.21.11` (UNVERIFIED); `VertexConsumer#addVertex(Matrix4fc, ...)` / `BakedSheetGlyph` apply to `1.21.11`, `1.21.1`, `1.20.1` (UNVERIFIED).

---

### G2-05 Per-Quad `Vector3f` & Matrix Inverse Allocations in `VertexConsumer#putBakedQuad` / `putBakedQuadWithGlint` and `ItemStackRenderState`
- Where: `VertexConsumer#putBakedQuad` (`VertexConsumer.java:69-87`), `VertexConsumer#putBakedQuadWithGlint` (`VertexConsumer.java:89-110`), `ItemStackRenderState.LayerRenderState#submit` (`ItemStackRenderState.java:250`), `ItemFeatureRenderer#prepareMainSubmit` (`ItemFeatureRenderer.java:42-63`).
- Problem: `BufferBuilder` does not override `putBakedQuad` or `putBakedQuadWithGlint`, so every item in hand, dropped `ItemEntity` stack, armor-stand/item-frame item, GUI item atlas render, and `BlockModelFeatureRenderer` model falls back to `VertexConsumer`'s default methods:
  1. `putBakedQuad` allocates 1 `new Vector3f()` for the face normal (`VertexConsumer.java:72`) plus 4 `new Vector3f()`s inside the 4-vertex loop (`VertexConsumer.java:82`) = **5 `Vector3f`s per quad**.
  2. `putBakedQuadWithGlint` additionally executes `new Matrix4f(sheetedDecalPose.pose()).invert()` and `new Matrix3f(sheetedDecalPose.normal()).invert()` **per quad** (`VertexConsumer.java:94-95`) even though `sheetedDecalPose` is identical for every quad of the item (`ItemFeatureRenderer.java:46, 58`), plus 5 `Vector3f`s per quad!
  3. `ItemStackRenderState.LayerRenderState#submit` (`ItemStackRenderState.java:250`) calls `this.tintLayers.toArray(EMPTY_TINTS)` on every tinted layer every frame.
- Fix: Gate with `-Dlads.fastBakedQuad=false`.
  1. Override `putBakedQuad` and `putBakedQuadWithGlint` on `BufferBuilder` (or provide a zero-alloc helper called from `ItemFeatureRenderer`/`BlockModelFeatureRenderer` when `builder instanceof BufferBuilder`) using scalar math and direct `MemoryUtil` writes (respecting `BufferBuilder`'s `blockFormat`/`entityFormat` fast paths).
  2. Precompute the inverted `Matrix4f`/`Matrix3f` once per `ItemFeatureRenderer.Submit` (not per quad) when `foilType == SPECIAL`.
  3. Cache the `int[]` tint array inside `ItemStackRenderState.LayerRenderState` (invalidating on `clear()` / `tintLayers` mutation).
- Thread: `render` (main).
- Already covered by: `TheLadsCore` `ItemCull26` culls backfaces/LOD quads before calling `putBakedQuad`, reducing quad count but not eliminating allocations for all visible quads; `ImmediatelyFast` is not shipped on 26.4.
- Gain: 0.1–0.5 ms/frame + lower GC rate in item-heavy scenes (dropped item piles, armor stands, item frames, enchanted gear) (reasoned).
- Risk: Low; scalar transform must match JOML `Matrix4f.transformPosition` and `PoseStack.Pose.transformNormal` (including `trustedNormals` normalization check).
- Proof: A/B `prepareFeatures` time and JFR allocations with 200 dropped enchanted/tinted `ItemEntity` stacks in view.
- Ports: `1.21.11` (UNVERIFIED, same `ItemStackRenderState`/`ItemFeatureRenderer`); `1.21.1` and `1.20.1` have the same `VertexConsumer#putBakedQuad` `new Vector3f()` pattern (UNVERIFIED).

---

### G2-06 Per-Frame `EntityRenderState` / `BlockEntityRenderState` Allocations, `EntityRenderer#shouldRender` AABB Churn, and `ModelPart` Rotation `Quaternionf`
- Where: `EntityRenderer#createRenderState` & `#shouldRender` (`EntityRenderer.java:64-91, 157-162`), `BlockEntityRenderDispatcher#tryExtractRenderState` (`BlockEntityRenderDispatcher.java:72-90`), `BeaconRenderer#extract` (`BeaconRenderer.java:51`), `ModelPart#translateAndRotate` (`ModelPart.java:166-175`), `LevelExtractor#extractVisibleEntities` (`LevelExtractor.java:279-294`), `LevelExtractor#extractVisibleBlockEntities` (`LevelExtractor.java:322-375`).
- Problem:
  1. Every frame, `LevelExtractor#extractVisibleEntities` calls `EntityRenderer#createRenderState(entity, partialTicks)` (`EntityRenderer.java:157-162`) for every visible entity, allocating a new `EntityRenderState` (or `LivingEntityRenderState` / `AvatarRenderState` with nested `shadowPieces = new ArrayList<>()`, `ItemStackRenderState`s, `List`s) and discarding the previous frame's list (`levelRenderState.entityRenderStates.clear()` at `LevelRenderer.java:334`). Similarly, `BlockEntityRenderDispatcher#tryExtractRenderState` (`BlockEntityRenderDispatcher.java:86`) allocates a fresh `BlockEntityRenderState` for every visible block entity every frame (`BeaconRenderer#extract` also runs `.stream().map(...).toList()` at `BeaconRenderer.java:51`).
  2. For every entity in `level.entitiesForRendering()` (including off-screen/culled entities), `EntityRenderer#shouldRender` (`EntityRenderer.java:70-77`) calls `getBoundingBoxForCulling(entity, partialTicks).inflate(0.5)`, allocating 1–2 `AABB` objects per entity per frame just to pass to `Frustum#isVisible(AABB)`.
  3. `ModelPart#translateAndRotate` (`ModelPart.java:169`) allocates `new Quaternionf().rotationZYX(this.zRot, this.yRot, this.xRot)` on every rotated bone (head, limbs, armor, cape, held-item layer via `ItemInHandLayer` -> `translateToHand`, etc.).
- Fix: Gate with `-Dlads.reuseRenderStates=false` and `-Dlads.zeroAllocModelRotate=false`.
  1. Add a reusable `Frustum#isVisible(double minX, double minY, double minZ, double maxX, double maxY, double maxZ)` overload (expanding by `0.5` in scalars) so `EntityRenderer#shouldRender` allocates zero `AABB`s.
  2. Apply ZYX rotation directly onto `PoseStack.Pose` (`pose.rotateZYX(zRot, yRot, xRot)` using JOML `Matrix4f#rotateZYX` and `Matrix3f#rotateZYX`) in `ModelPart#translateAndRotate`, eliminating `new Quaternionf()`.
  3. Pool `EntityRenderState` and `BlockEntityRenderState` instances by `EntityType` / `BlockEntityType` (or attach a reusable state slot per client `Entity` / `BlockEntity` with a clean `reset()`), keeping compatibility with mods that store custom fields on render states by gating pooling to known vanilla/resettable state classes or clearing pooled instances conservatively.
- Thread: `main` (extraction) / `render` (`ModelPart` submit/render).
- Already covered by: `TheLadsCore` `Ebe*` skips rendering for baked block entities (chests, signs, beds, etc. when static), and Sodium `0.9.4` optimizes `ModelPart.Cube#compile`; neither stops `EntityRenderer#createRenderState`, `EntityRenderer#shouldRender` `AABB` allocations, non-EBE `BlockEntityRenderState` allocations, or `ModelPart#translateAndRotate` `new Quaternionf()` in layers (`ItemInHandLayer`, `CapeLayer`, etc.).
- Gain: 0.2–0.7 ms/frame + significant GC reduction in crowds, mob farms, and storage rooms (reasoned).
- Risk: Medium for render-state pooling if a mod/mixin adds fields to `EntityRenderState` subclasses without resetting them (mitigate by only pooling exact known state classes or resetting all fields via a `ResettableRenderState` hook); very low for `Frustum` scalar check and `PoseStack.Pose#rotateZYX`.
- Proof: A/B JFR allocation rate + `entities` / `blockEntities` extract time with 150 entities / 100 non-baked block entities.
- Ports: `EntityRenderState`/`BlockEntityRenderState` apply to `1.21.11` (and `1.21.1` for entities, UNVERIFIED); `ModelPart#translateAndRotate` `new Quaternionf()` applies to `1.21.11`, `1.21.1`, `1.20.1` (UNVERIFIED).

---

### G2-07 Per-Draw `PipelineCache.Key` Allocation and Wasteful `RenderType#prepare` in `RenderTypeFeatureRenderer`
- Where: `PipelineCache#get` (`PipelineCache.java:27-44`), `RenderTypeFeatureRenderer#prepareGroup` & `Group#getOrAddDraw` (`RenderTypeFeatureRenderer.java:36-48, 102-115`), `RenderType#prepare` (`RenderType.java:64-74`), `RenderSetup#prepareTextures` (`RenderSetup.java:90-115`).
- Problem:
  1. `RenderSystem#getCompiledPipeline(RenderPipeline, Subpass)` (`RenderSystem.java:107-129`) delegates to `PipelineCache#get(RenderPipeline, Subpass)` (`PipelineCache.java:27-29`), which allocates `new PipelineCache.Key(pipeline, subpass)` on **every single draw call** across `GuiRenderer`, `PreparedRenderType`, `QuadParticleFeatureRenderer`, `SkyRenderer`, `WeatherEffectRenderer`, and `WorldBorderRenderer`.
  2. In `RenderTypeFeatureRenderer.Group#getOrAddDraw` (`RenderTypeFeatureRenderer.java:103-114`), whenever `lastRenderType != renderType` (or `!canConsolidateConsecutiveGeometry`), it calls `renderType.prepare()` **before** checking if `drawRenderTypes` already contains it! `RenderType#prepare()` (`RenderType.java:64-74`) allocates a `List<PreparedRenderType.Texture>` (`ImmutableList.builderWithExpectedSize` + `PreparedRenderType.Texture` records via `TextureManager#getTexture`), copies the model-view matrix (`new Matrix4f`), writes a UBO slice to `DynamicGpuData`, and allocates a `new PreparedRenderType`. If `this.drawRenderTypes.indexOf(preparedRenderType)` hits at line 104, all of that work and the UBO slice are discarded.
  3. Furthermore, `RenderTypeFeatureRenderer#prepareGroup` (`RenderTypeFeatureRenderer.java:41-45`) loops over **all** `this.groups` accumulated in the frame so far instead of only `this.currentGroup`, causing O(G^2) `requestIndexCount` iterations when multiple translucent/ordered groups exist.
- Fix: Gate with `-Dlads.pipelineCacheFastLookup=false`.
  1. In `PipelineCache`, maintain an `IdentityHashMap<RenderPipeline, CompiledRenderPipeline[]>` (indexed by `subpass.index()`, typically 0..3), making `get(pipeline, subpass)` zero-allocation on cache hit.
  2. In `RenderTypeFeatureRenderer.Group`, check `RenderType` identity/equality (when `modelView` and `lightmap` haven't changed since the group started, which is true for the entire `FeatureRenderDispatcher#prepareFrame` pass except `GuiItemAtlas`) BEFORE calling `renderType.prepare()`.
  3. Fix the loop in `RenderTypeFeatureRenderer#prepareGroup` (`RenderTypeFeatureRenderer.java:41`) to iterate only `this.currentGroup.draws`.
- Thread: `render` (main).
- Already covered by: nobody (`PipelineCache`, `RenderTypeFeatureRenderer`, and `RenderSetup` are 26.4/RenderPearl-era code).
- Gain: 0.1–0.4 ms/frame + eliminated per-draw `Key` / `PreparedRenderType` garbage (reasoned).
- Risk: Very low; `RenderPipeline` instances are static singletons and `Subpass#index()` is small and fixed per `RenderPassLayout`. Must keep `PipelineCache#insert`/`clear` synchronized with the fast map.
- Proof: A/B `prepareFeatures` + `draw` CPU time and JFR object allocation count in an entity/GUI-heavy frame.
- Ports: 26.4 (`RenderTypeFeatureRenderer` / `PipelineCache` also exist in `1.21.11`+, UNVERIFIED).

---

### G2-08 Uncached Per-Frame Layout & Formatting in `PlayerTabOverlay`, `Hud` Scoreboard Sidebar, `DebugScreenOverlay`, and `AbstractSignRenderer`
- Where: `PlayerTabOverlay#getPlayerInfos` & `#extractContents` (`PlayerTabOverlay.java:96-98, 114-250`), `Hud#displayScoreboardSidebar` (`Hud.java:667-697`), `DebugGroupContents#extract` (`DebugGroupContents.java:35-105`), `AbstractSignRenderer#submitSignText` (`AbstractSignRenderer.java:57-96`), `Font#prepare8xTextOutline` (`Font.java:61-84`).
- Problem:
  1. **Tab List**: While TAB is held, `PlayerTabOverlay` streams and sorts all listed players every frame (`PlayerTabOverlay.java:97`), copies/allocates `Component`s via `getNameForDisplay` and `scoreInfo.formatValue` for up to 80 players, calls `font.width` 160+ times, AND re-wraps `header` and `footer` via `font.split(this.header, screenWidth - 50)` every frame (`PlayerTabOverlay.java:180-195`).
  2. **Scoreboard Sidebar**: `Hud#displayScoreboardSidebar` streams, filters, sorts, builds `PlayerTeam.formatNameForTeam` + `score.formatValue` components, and measures widths for up to 15 rows every frame even when the scoreboard has not changed (`Hud.java:675-696`).
  3. **F3 Debug Overlay**: `DebugGroupContents#extract` computes `font.width` on every fact name **twice** (`facts.stream().mapToInt(f -> font.width(f.getFirst()))` at `DebugGroupContents.java:47`, then `font.width(f.getFirst())` again at line 73).
  4. **Signs**: `AbstractSignRenderer#submitSignText` submits BOTH `frontText` and `backText` (`AbstractSignRenderer.java:42-54`) even for the face pointing away from the camera, calls `font.width(FormattedCharSequence)` (`AbstractSignRenderer.java:82`) which bypasses `TheLadsCore`'s `FontWidthCacheMixin` (which only hooks `String` and `FormattedText`), and for glowing signs within 16 blocks runs `Font#prepare8xTextOutline` (`Font.java:61-84`) emitting 8x character geometry (32 vertices/char) + 8 `float[]` allocations!
- Fix: Gate with `-Dlads.hudLayoutCache=false` and `-Dlads.signCullAndCache=false`.
  1. Cache `PlayerTabOverlay` sorted entries, formatted names/scores, max widths, and split `headerLines`/`footerLines` (invalidating on player info / team / score / screen-width / header-footer change).
  2. Cache `Hud#displayScoreboardSidebar` `DisplayEntry[]` and `biggestWidth` (invalidating on scoreboard mutation or client tick).
  3. Store the computed `factNameWidth` / per-fact width in `DebugGroupContents#extract` so `font.width` is called once per fact, and extend `FontWidthCacheMixin` to cache `Font#width(FormattedCharSequence)` (or cache line widths on `SignText` / `SignRenderState`).
  4. In `AbstractSignRenderer#submitSignText`, backface-cull sign text faces when the sign block's face normal points away from the camera (taking care with `HangingSignRenderer` / wall signs).
- Thread: `main` (extract) / `render`; tab-list sorting and `header`/`footer` splitting are pure on immutable snapshots and can also run on a worker or on-change.
- Already covered by: `TheLadsCore` `FontWidthCacheMixin` covers `Font.width(String)` and `Font.width(FormattedText)` (not `FormattedCharSequence`, and does not avoid `Stream.sorted`, `Component` copying, or `font.split`!). `HudTexture` throttles HUD redraws when enabled, not Tab/F3/signs.
- Gain: 0.2–1.0 ms/frame when Tab list (80 players), sidebar scoreboard, F3, or sign walls are visible (reasoned).
- Risk: Low; invalidation must hook scoreboard/team/tab packet updates or fall back to 1-tick/versioned dirty flags; sign backface culling must only skip when the face normal dot product with `(cameraPos - signCenter)` is strictly `< -epsilon` (accounting for sign width/angle).
- Proof: A/B `gui` extract time with 80-player Tab list + sidebar scoreboard + F3 open, and `prepareFeatures` time facing a wall of 100 glowing signs.
- Ports: Applies to `1.21.11`, `1.21.1`, `1.20.1`, `1.8.9` (exact line structure differs, UNVERIFIED, except `DebugGroupContents` which is `1.21.11`+/26.4).

---

### G2-09 `WeatherEffectRenderer` Per-Frame Heightmap/Biome Scan and Full Vertex Buffer Rebuild + Upload
- Where: `WeatherEffectRenderer#extractRenderState` (`WeatherEffectRenderer.java:72-106`) and `WeatherEffectRenderer#prepare` (`WeatherEffectRenderer.java:126-146`).
- Problem: Whenever it is raining or snowing (`rainLevel > 0`), `WeatherEffectRenderer#extractRenderState` scans `(2 * radius + 1)^2` columns around the player (441 columns at default `radius = 10`, up to 1,681 at `radius = 20`) **every frame**, calling `level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z)`, `level.getPrecipitationAt(...)` (biome lookup), `LightCoordsUtil.getLightCoords(...)`, and allocating `new WeatherEffectRenderer.ColumnInstance(...)` into `ArrayList`s. Then `WeatherEffectRenderer#prepare` allocates an off-heap `ByteBufferBuilder`, writes 4 vertices per column, builds `MeshData`, and calls `writeToBuffer(...)` (`WeatherEffectRenderer.java:129-138`) **every single frame**, even though the column grid (`x, z, bottomY, topY, lightCoords`) only changes when the player moves to a different block or a block/light update occurs nearby, while the only per-frame change is UV vertical scroll + sub-block camera offset!
- Fix: Gate with `-Dlads.weatherCache=false`.
  1. Cache the extracted `(x, z)` weather column grid (`terrainHeight`, `precipitation`, `lightCoords`) keyed by `(cameraBlockX, cameraBlockY, cameraBlockZ, weatherRadius)` and invalidate on chunk/light update or every ~5–10 ticks (for lighting/block changes), eliminating 441–1,681 biome + heightmap + light queries per frame when standing still or moving within a block.
  2. Pool `ColumnInstance` / use primitive parallel arrays instead of allocating 441 `ColumnInstance` records per frame.
  3. (Optional, shader-side or CPU-cached): keep the static column geometry in a persistent `ByteBuffer` and only update the `vOffset` / vertex buffer when `cameraBlockPos` or tick changes (note: `rain` speed varies per column via `blockPosRainSpeed`, so UV scroll still updates per frame unless encoded in a vertex attribute + uniform, OR simply update the small `ByteBuffer` in-place from a persistent scratch buffer without `ByteBufferBuilder` `memAlloc`/`memFree` every frame).
- Thread: `main` (world height/biome reads) / `render` (buffer upload).
- Already covered by: nobody (`TheLadsCore` `WeatherLevelMixin` and `WeatherPrecipitationMixin` only override `getRainLevel`/`getPrecipitationAt` for the WeatherChanger module).
- Gain: 0.1–0.4 ms/frame during rain/snow, especially at higher `weatherRadius` (reasoned).
- Risk: Low; invalidating the column cache on `(cameraBlockX, cameraBlockZ)` change + every 4 ticks (or on section dirty) keeps rain clipping against newly placed blocks/torches visually immediate.
- Proof: A/B `weather` extract + `prepareTranslucents` CPU time in a raining world at `weatherRadius = 10` and `20`.
- Ports: Applies to `1.21.11` (same `WeatherEffectRenderer` extract/prepare split, UNVERIFIED); `1.21.1`/`1.20.1`/`1.8.9` rebuild rain/snow tessellation every frame in `LevelRenderer#renderSnowAndRain` (UNVERIFIED).

---

### G2-10 Synchronous `glGetError()` Pipeline Stalls in `GlCommandEncoder`, Small Native-Call Array Allocations, and Eager Glyph Baking During Width Queries
- Where: `GlCommandEncoder#writeToTexture`, `#copyBufferToTexture`, `#copyTextureToBuffer`, `#copyTextureToTexture` (`GlCommandEncoder.java:310, 327, 349, 381, 400, 411, 430, 461`), `DirectStateAccess#bindFrameBufferTextures` (`DirectStateAccess.java:55-57`), `GlStateManager#_clearBuffer` (`GlStateManager.java:268-280`), `Font#Font` `StringSplitter` lambda (`Font.java:44`), `FontSet.Source#getGlyph` (`FontSet.java:218-220`).
- Problem:
  1. On OpenGL, `GlCommandEncoder` unconditionally runs `GlStateManager.clearGlErrors()` (a loop calling `GL33C.glGetError()`) AND a trailing `GL33C.glGetError()` check inside **every** `writeToTexture`, `copyBufferToTexture`, `copyTextureToBuffer`, and `copyTextureToTexture` call—even when `glDebugVerbosity == 0` and `checkGlErrors` is false! This hits every new glyph upload (`FontTexture#add` -> `glyph.upload`), dynamic texture update (maps, skins), and every animated sprite frame copied by `TheLadsCore`'s `AnimationCopy26` (`copyTextureToTexture`). Calling `glGetError()` forces driver synchronization checks.
  2. `DirectStateAccess#bindFrameBufferTextures(int, int, int, int, int, int)` (`DirectStateAccess.java:56`) allocates `new int[]{color}` and `new int[]{mipLevel}` on every FBO clear/blit (`clearColorTexture`, `clearDepthTexture`, `clearStencilTexture`, `presentTexture`). `GlStateManager#_clearBuffer` (`GlStateManager.java:269, 276`) allocates `new float[]{...}` per clear.
  3. `Font`'s `StringSplitter` (`Font.java:44`) calls `this.getGlyphSource(style.getFont()).getGlyph(codepoint).info().getAdvance(style.isBold())`, which invokes `FontSet.DelayedBake#get()` (`FontSet.java:191-197`) -> `unbaked.bake(stitcher)` -> `TrueTypeGlyphProvider` FreeType rasterization + `FontTexture#add` -> `glTexSubImage2D` + `glGetError()` synchronously on the render thread, even when the caller only wanted string width / line wrapping (`Font#width`, `StringSplitter#splitLines`) and never renders those glyphs (e.g., off-screen chat history, clipped tooltips, chat search).
- Fix: Gate with `-Dlads.noSyncGlErrorCheck=false` and `-Dlads.fontAdvanceOnly=false`.
  1. Skip `clearGlErrors()` / `glGetError()` in `GlCommandEncoder` texture transfer methods unless GL error checking or debug logging is explicitly enabled.
  2. Add a single-color overload `bindFrameBufferTexturesSingle(...)` in `DirectStateAccess` and `ThreadLocal<float[]>` / direct `FloatBuffer` scratch in `GlStateManager#_clearBuffer`.
  3. Add `getGlyphInfo(int codepoint)` on `FontSet` / `GlyphSource` returning `UnbakedGlyph.info()` (`FontSet.java:144-160`) without triggering `DelayedBake#get()` / `stitcher.stitch()`, and use it in `Font`'s `StringSplitter` width provider (`Font.java:44`).
- Thread: `render` (main).
- Already covered by: nobody (`GlCommandEncoder` and `DirectStateAccess` are 26.4 RenderPearl; `FontWidthCache` only caches whole-string widths after `Font.width` is called, not uncached strings or `StringSplitter#splitLines`).
- Gain: 0.05–0.3 ms/frame steady-state (plus avoids 1–5 ms micro-stalls when new Unicode/TTF glyphs are first measured or animated textures tick) (reasoned).
- Risk: Very low; `glGetError` removal only changes behavior if a texture upload fails silently (re-enable via `-Dlads.noSyncGlErrorCheck=false` or `--checkGlErrors`); `getGlyphInfo` must still match `hasFishyAdvance` selection logic (`FontSet.java:150-160`).
- Proof: A/B frame-time P99 spikes during chat spam with Unicode/TTF fonts and animated texture packs on OpenGL, and `copyTextureToTexture` CPU time with `AnimationCopy26` active.
- Ports: `GlCommandEncoder`/`DirectStateAccess` are 26.4 only; `StringSplitter` triggering glyph baking applies to `1.21.11` and `1.21.1` (UNVERIFIED).

---

## Ranked Top-10 Table

| Rank | ID | Summary | Est. Gain | Risk | Effort |
|---|---|---|---|---|---|
| 1 | **G2-01** | Skip redundant pipeline/uniform/VBO/IBO/scissor/descriptor binds in RenderPearl `FrontendRenderPass` / `GlRenderPass` / `VulkanRenderPass` | 0.3–1.2 ms/frame (and large draw-call CPU cut) | Low-Med | M |
| 2 | **G2-04** | Eliminate per-glyph `Matrix4f`, `TextureSetup`, `Vector3f`, and 2D blit `Vector2f` allocations in GUI text & 2D rendering | 0.4–1.5 ms/frame + big GC drop (F3/chat/UI) | Low | M |
| 3 | **G2-03** | Accelerate `GuiRenderState` layer overlap check with per-`Node` union AABB / spatial grid instead of O(N^2) scan | 0.2–1.0 ms/frame on dense UIs (F3/Tab/screens) | Low | M |
| 4 | **G2-02** | Persistently map host-visible `VulkanGpuBuffer` (`VMA_ALLOCATION_CREATE_MAPPED_BIT`) and keep frame-long view in `DynamicGpuDataStorageMapped` | 0.2–0.8 ms/frame on Vulkan + less GC on GL | Low | S |
| 5 | **G2-08** | Cache `PlayerTabOverlay`, `Hud` scoreboard sidebar, `DebugGroupContents` widths, and backface-cull/cache `AbstractSignRenderer` | 0.2–1.0 ms/frame when Tab/sidebar/signs/F3 active | Low | M |
| 6 | **G2-06** | Zero-alloc scalar `Frustum#isVisible`, `PoseStack.Pose#rotateZYX` in `ModelPart`, and pooled `EntityRenderState`/`BlockEntityRenderState` | 0.2–0.7 ms/frame + GC cut in entity/BE crowds | Med | L |
| 7 | **G2-07** | Zero-alloc `PipelineCache` (`IdentityHashMap` + array) & defer `RenderType#prepare` until after batch deduplication | 0.1–0.4 ms/frame + less UBO/collection churn | Low | S |
| 8 | **G2-05** | Zero-alloc `BufferBuilder#putBakedQuad` / `putBakedQuadWithGlint` & hoist glint inverse matrix out of per-quad loop | 0.1–0.5 ms/frame in item/glint-heavy scenes | Low | S |
| 9 | **G2-09** | Cache `WeatherEffectRenderer` column grid by `(cameraBlockX, cameraBlockZ)` & remove per-frame `ColumnInstance`/`ByteBufferBuilder` churn | 0.1–0.4 ms/frame during rain/snow | Low | S |
| 10 | **G2-10** | Gate `GlCommandEncoder` `glGetError()` sync checks, drop per-bind small arrays, and avoid baking glyphs during `StringSplitter` width queries | 0.05–0.3 ms/frame + removes TTF/GL micro-stalls | Low | S |

---

## Safe to Make Async (Off the Main / Render Thread)

These operations touch only immutable snapshots, pure CPU math/text/image data, or thread-safe GL/Vulkan staging memory and can run on worker threads before the render thread consumes them:

1. **FreeType / Bitmap Glyph Rasterization (`TrueTypeGlyphProvider.Glyph#bake` / `GlyphBitmap` generation)** — `TrueTypeGlyphProvider.java:107-200` already synchronizes per `FT_Face`; rasterizing upcoming/cached glyphs to CPU pixel buffers (`NativeImage`/byte arrays) can happen on a background worker, leaving only the `FontTexture` atlas slot insert + GPU upload on the render thread.
2. **Chat & Tab-List Line Wrapping / Text Formatting (`ChatComponent#addMessageToDisplayQueue`, `PlayerTabOverlay` header/footer `Font#split` & sorting)** — `Font#split` and `StringSplitter` only read glyph advance metadata (once `G2-10`'s advance-only path avoids `FontTexture` GPU uploads), so wrapping chat messages, tab headers/footers, and long tooltips can be computed off-thread on immutable `Component` snapshots.
3. **Shader Source Loading & SPIR-V Compilation (`ShaderManager#compilePipelines`, `GlslCompiler#compileToSpv`)** — `GlslCompiler` already pools `Shaderc` compilers with `synchronized` (`GlslCompiler.java:63-69`) and `ShaderManager` dispatches `compilePipeline` onto `taskExecutor` (`ShaderManager.java:115`), though `PipelineBuilder`/`GlPipelineRecompiler` (`Spvc`) and disk SPIR-V caching can be moved/extended further off-thread during startup/reloads (already noted in `00-summary.md` Tier 3).
4. **Cloud Mesh Cell Encoding (`CloudRenderer#buildMesh`)** — `CloudRenderer#texture` (`CloudRenderer.TextureData` `long[] cells`, `CloudRenderer.java:238-260`) is immutable after resource reload; when `cellX`/`cellZ`/`relativeCameraPos` changes, computing the 3-byte-per-face mesh into a reusable CPU `ByteBuffer` can run on a worker and copy into `utb` on the render thread.
5. **Auto-Screenshot Downscale & PNG Write (`GameRenderer#takeAutoScreenshot`)** — Already dispatches `NativeImage#resizeSubRectTo` + `writeToFile` onto `Util.ioPool()` (`GameRenderer.java:585-606`).
6. **Entity/Block-Entity Distance & Frustum Pre-Filtering (`LevelExtractor#extractVisibleEntities` / `extractVisibleBlockEntities`)** — *Only* if operating on an immutable snapshot of entity positions/AABBs and camera `Frustum` after tick/interpolation; direct `ClientLevel` entity list iteration must stay synchronized with tick/entity removal on the main thread.
