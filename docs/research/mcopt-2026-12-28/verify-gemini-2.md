# Verification of gemini-2-rendering.md (Minecraft 26.4)

Read-only check against `lads-qa-ab\mcsrc\26.4`, our v26_4 mod source, and `javap` on the Sodium 0.9.4 and BadOptimizations 3.0.2 jars. Nothing was built, run or measured, so every performance statement is reasoning, not data.

Not checked: Iris 1.12.5. The jar at hand was 1.12.3, so "safe with Iris" below is a judgement, not a proof.

Paths: `render/` = `net/minecraft/client/renderer/`, `gui/` = `net/minecraft/client/gui/`, `front/`, `vk/`, `gl/` = `com/mojang/renderpearl/{frontend,backend/vulkan,backend/opengl}/`, `our/` = `TheLadsCore/v26_4/src/main/java/com/thelads/core/v26_2/`. "IF" = ImmediatelyFast.

**Tally, 10 findings: 1 CONFIRMED, 8 PARTLY, 1 WRONG. Async list, 6 items: 2 CONFIRMED, 2 PARTLY, 2 WRONG.** Line numbers are nearly all right this time. The errors are in mod coverage, sizes and two of the fixes.

| ID | Claim | Verdict | Correct file:line | Fix safety | Duplicate of |
|---|---|---|---|---|---|
| G2-01 | Same pipeline, uniforms and textures re-bound every draw | CONFIRMED (gain overstated) | `front/FrontendRenderPass.java:154-184`, 196-211, 228-241; `vk/VulkanRenderPass.java:124-140`, 210-246, 308-417; `gl/GlRenderPass.java:73-94`, 157-161; `gl/GlCommandEncoder.java:568-763` | NEEDS-CARE (frontend and backend must change together) | C3-02, C3-11 |
| G2-02 | Vulkan ring buffers map and unmap every write | PARTLY | `vk/VulkanGpuBuffer.java:63-71`, 130-197; `render/DynamicGpuDataStorageMapped.java:62-85` | Pointer cache: SAFE if lifetime kept. Frame-long view: NEEDS-CARE | Gemini-only (near C3-13) |
| G2-03 | GUI layer lookup scans all elements, quadratic | WRONG (moot: our embedded IF) | `gui/.../GuiRenderState.java:110-166`; `our/embedded/immediatelyfast/injection/mixins/fast_gui_layer_lookup/` | Not needed | C4-09 |
| G2-04a | Every glyph allocates matrix, texture setup, state | PARTLY | `gui/.../GlyphRenderState.java:20`, 30; `TextureSetup.java:29-33`; `BakedSheetGlyph.java:188-192` | Caching TextureSetup: SAFE if invalidated with the lightmap view | Gemini-only (near C4-02) |
| G2-04b | Every glyph vertex allocates vectors | PARTLY (3D part moot: Sodium) | `VertexConsumer.java:124-132`; `BlitRenderState.java:49-54` | SAFE for the 2D pose path | Gemini-only |
| G2-04c | Sort glyph states by texture | WRONG as a safe fix | `GuiRenderState.java:239-249` (sorts element states only) | UNSAFE (changes overlap order) | Gemini-only |
| G2-05a | putBakedQuad allocates five vectors per quad | PARTLY (moot on Sodium fast path) | `VertexConsumer.java:69-87` | Not needed | Gemini-only |
| G2-05b | Glint quads invert the matrices per quad | CONFIRMED, rare items only | `VertexConsumer.java:89-110` (94-95); `ItemFeatureRenderer.java:46`, 58-60 | NEEDS-CARE (our two mixins) | Gemini-only |
| G2-06a | ModelPart allocates a Quaternionf per part | WRONG (moot: Sodium) | `ModelPart.java:166-175` | Not needed | Gemini-only |
| G2-06b | Entity culling allocates boxes for every entity | PARTLY | `EntityRenderer.java:64-91`; `Frustum.java:86-95` | NEEDS-CARE (Sodium wraps this method) | Gemini-only |
| G2-06c | New render state per entity each frame | CONFIRMED | `EntityRenderer.java:157-162`; `BlockEntityRenderDispatcher.java:72-90`; `LevelRenderer.java:334` | UNSAFE as a blanket pool | C4-14 |
| G2-06d | Vanilla block entity loop is slow | PARTLY (cancelled by Sodium) | `LevelExtractor.java:322-375`; `BeaconRenderer.java:51` (trivial) | Not needed | Gemini-only |
| G2-07a | Pipeline cache allocates a key per draw | PARTLY (fix is wrong) | `PipelineCache.java:27-29`; `RenderSystem.java:107-129` | UNSAFE as proposed; SAFE if compared by `Subpass.equals` | Gemini-only |
| G2-07b | Render type prepared before duplicate lookup | CONFIRMED | `RenderTypeFeatureRenderer.java:102-115` | NEEDS-CARE (key must be complete) | C3-09, C4-06 |
| G2-07c | Index request loops over all groups | CONFIRMED | `RenderTypeFeatureRenderer.java:41-45` | SAFE | C3-05, C4-15 |
| G2-08a | Tab list and sidebar rebuilt every frame | CONFIRMED | `PlayerTabOverlay.java:96-98`, 114-252; `Hud.java:667-717` | NEEDS-CARE (invalidation) | C4-12 |
| G2-08b | F3 measures each line's width twice | PARTLY (moot: our width cache) | `DebugGroupContents.java:47`, 73; `our/mixin/FontWidthCacheMixin` | Not needed | Gemini-only |
| G2-08c | Signs submit both faces, outline eight passes | CONFIRMED | `AbstractSignRenderer.java:42-107`; `Font.java:61-84` | NEEDS-CARE (cull by text plane) | C4-01, C4-04 |
| G2-09 | Weather columns recomputed each frame, radius 20 | PARTLY (radius 20 impossible) | `WeatherEffectRenderer.java:72-146`, 203, 222-235; `Options.java:214-219` | UNSAFE as proposed; biome-only cache NEEDS-CARE | C3-01 |
| G2-10a | glGetError after every buffer and texture call | CONFIRMED, OpenGL only | `gl/GlCommandEncoder.java:310`, 327, 349, 381, 400, 411, 430, 461; `GlStateManager.java:282-285` | NEEDS-CARE (errors surface later) | C3-12 |
| G2-10b | Small arrays allocated in GL state calls | CONFIRMED, trivial | `DirectStateAccess.java:55-57`; `GlStateManager.java:268-280` | SAFE | Gemini-only |
| G2-10c | Measuring text width rasterizes the glyph | CONFIRMED (gain overstated) | `Font.java:44`; `FontSet.java:140-161`, 191-197, 218-220 | NEEDS-CARE (missing-glyph path) | Gemini-only |
| Async 1 | Rasterize glyphs on a worker | PARTLY | `TrueTypeGlyphProvider.java:91-105`, 138-149 | NEEDS-CARE | - |
| Async 2 | Font.split can run off-thread | WRONG | `FontSet.java:163-165` | UNSAFE | - |
| Async 3 | Shader compile already on workers | CONFIRMED | `ShaderManager.java:105-120`; `GlslCompiler.java:63-69` | Nothing to do | - |
| Async 4 | Build the cloud mesh on a worker | WRONG (moot: Sodium) | `CloudRenderer.java:174-190` | NEEDS-CARE (a frame late) | - |
| Async 5 | World icon screenshot already async | CONFIRMED | `GameRenderer.java:583-606` | Nothing to do | - |
| Async 6 | Entity visibility prefilter on snapshots | PARTLY | `EntityRenderer.java:64-91` | NEEDS-CARE | - |

## Notes on PARTLY, WRONG and UNSAFE items

**Header claim, WRONG in effect.** Gemini says IF is not shipped on 26.4. It is not a separate jar, but its features are embedded in our mod and on by default (`our/embedded/immediatelyfast/feature/core/ImmediatelyFastConfig.java:25`, 35). Every "already covered by: nobody" in that report has to be read with this in mind.

**G2-01 (caveats).** The missing checks are real. `PreparedRenderType.draw` (43-58) sets DynamicTransforms again for each draw, so many descriptor updates are real changes and the saving is a guess. `setPipeline` also clears backend uniforms and resets `constantsPushed`; an early return in the frontend alone could leave stale state. A cache of GL texture parameters breaks if Iris or another mod makes raw GL calls.

**G2-02.** The code is as described: the buffers lack the persistent-mapped flag, so each write calls `vmaMapMemory` and `vmaUnmapMemory` and allocates a view. "Hundreds of round trips" is overstated. `writeData` skips a value equal to the last one (63-64), batch writes map once, and VMA counts maps per memory block, so an already mapped block should cost a JNI call and a lock, not a driver map. Keep only the pointer cache. A view held for the whole frame has to respect `resizeBuffers` and the fence wait in `MappableRingBuffer.java:39-48`; `close()` throws while a mapping is open.

**G2-03.** Vanilla does scan linearly, but our embedded IF replaces those lists with a quadtree (`MixinGuiRenderState`, `MixinGuiRenderState_Node`, registered in `theladscore.embedded.immediatelyfast.mixins.json:16-17`, default on). A second grid would duplicate it. The "eager text layout" is mostly not wasted, since `GuiRenderer.prepareText` (243-258) needs the same layout.

**G2-04.** Sodium's `BakedGlyphMixin` cancels `BakedSheetGlyph.render`, and its `VertexConsumerMixin` overwrites `addVertex(Matrix4fc,...)` without allocating. That removes the per-vertex Vector3f part. Left over: one Matrix4f, one TextureSetup and the state objects per glyph, plus a Vector2f per vertex in 2D blits. Sorting glyphs by texture is UNSAFE: they are kept in submission order today, and shadows, bold and overlapping text depend on it.

**G2-05.** Sodium's `BufferBuilderMixin` replaces `putBakedQuad` for the block and entity formats. It does not replace the glint version, so the per-quad inverse is real, but only for `FoilType.SPECIAL` (compass, clock). Normal enchanted gear uses `putBakedQuad`, so "enchanted gear" is wrong. `ItemFeatureRendererCullMixin` and `PvpGlintMixin26` in our mod touch this path; keep the method signature.

**G2-06.** The report says Sodium does not cover `translateAndRotate`. It does: `features.render.entity.ModelPartMixin` overwrites that method. The box claim applies only to entities that pass the distance check and are affected by culling, and Sodium's `EntityRendererMixin` wraps calls in `shouldRender`, so a scalar rewrite could drop its hook for a tiny gain. Pooling render states is UNSAFE in general, because mods add fields to them or keep references. The cited block entity loop does not run with Sodium, which cancels `extractVisibleBlockEntities`.

**G2-07.** The proposed array indexed by `subpass.index()` is UNSAFE. Subpass equality includes the render pass layout (`RenderPassLayout.java:421-430`), so two layouts can share an index; the cache would return an incompatible pipeline and `FrontendRenderPass` (156-173) would throw. A short per-pipeline list compared with `equals` is correct. The JIT may already remove the key allocation; measure first. For 07b, "very low risk" is too kind: the key needs the model-view matrix, texture transform (glint moves with time) and lightmap and overlay views, and must work with embedded IF `enhanced_batching` and its Iris compat mixin.

**G2-08.** "Once per tick" caching can show team, score or number-format changes late; invalidate on change instead. The F3 double width is already cheap through `FontWidthCacheMixin`. For signs, cull against the text plane, not the sign centre, and skip the cull in Iris' shadow pass. Gemini missed the embedded IF sign text buffering, but it is off by default (`ImmediatelyFastConfig.java:40`), so the sign finding stands.

**G2-09.** The option range is 3 to 10, so the "1,681 columns at radius 20" figure and the "test at 20" step are impossible. The most is 441 columns. "Only the vertical UV scrolls" is also false: snow changes its U offset (203), and alpha and position follow the camera (222-235). Refreshing height and light every 4 to 10 ticks is visible, so it fails the identical-output rule. Caching only the biome lookup (C3-01) is the usable part.

**G2-10.** The error checks do not affect the default Vulkan backend. Removing them on OpenGL moves an out-of-memory error to a later call. For the glyph item, most measured text is drawn soon after, so the hitch mostly moves; real savings are for text that is measured but never drawn. `loadGlyph` (107-127) still calls FreeType for the advance.

**Async 1.** The per-font lock is at line 95 only, not over 107-200, and `close()` uses a different lock. A worker needs its own lifetime handling on resource reload, and atlas upload stays on the render thread.

**Async 2.** UNSAFE. Measuring text calls `computeIfAbsent` on an unsynchronized glyph map, and the baked glyph field is not volatile. This stays true even with the advance-only change from G2-10c.

**Async 4.** Sodium overwrites `buildMesh`, and the mesh is rebuilt only when the cell, height or status changes. A worker would show the new mesh at least a frame late.

**Async 6.** Correct only with copied positions, as Gemini says. The copy probably costs about as much as the test it replaces.

## Gemini-only findings worth keeping

1. **G2-02, cached mapped pointer for Vulkan uniform buffers.** Best new find: default backend, on the per-draw path, small change. Count maps per frame first.
2. **G2-10c, read the advance without baking the glyph.** `UnbakedGlyph.info()` already exists. Must use the same missing-glyph fallback and leave other `GlyphSource` types alone.
3. **G2-04a, cache TextureSetup and share the pose matrix per glyph run.** Fewer allocations in text-heavy screens. No sorting.
4. **G2-07a, remove the pipeline key allocation**, only with the `Subpass.equals` fix, and only if a profile shows it.
5. **G2-05b, compute the special-glint inverse once per item.** Correct but tiny.

Drop: G2-03, G2-04c, G2-05a, G2-06a, G2-06d, G2-08b, async 2, async 4.
