# C4: entity, block entity, item, GUI and text rendering (26.4)

Static reading only. Nothing was built, run or measured, so **every gain below is reasoned or a guess**.
Paths are relative to `mcsrc/26.4/net/minecraft/client/` unless they start with `com/` or `net/`.
Paths starting with `V/` are ours: `TheLadsCore/v26_4/src/main/java/com/thelads/core/v26_2/`.
"Ports" was not checked: no other version's source was opened. Every port line is UNVERIFIED.

## Short version

1. Signs are the clearest waste. Each visible sign submits 8 text lines per frame, even when it is one-sided or blank. Both sides are submitted whichever way you look. The GPU then throws away the side facing away.
2. Text is laid out again every frame. Glowing sign text costs 9-10 layouts per line, and a normal name tag is laid out twice.
3. Every living entity with layers is animated twice per frame.
4. A player's name tag Component is rebuilt from scratch every frame, so a cache keyed on object identity cannot help name tags.
5. The HUD is mostly solved already by our HudTexture. GUI findings only matter on open screens and at the capped HUD rate.

## Web claims checked against the source

| Claim | Verdict | Evidence |
|---|---|---|
| Text is laid out every frame (W2-01, W7-13) | CONFIRMED | `renderer/feature/TextFeatureRenderer.java:49-63` calls `font.prepareText`; `gui/Font.java:113-125` builds a new builder each call. Sign line *wrapping* is cached (`net/minecraft/world/level/block/entity/SignText.java:104-116`); layout is not |
| Entity vertices are transformed on the CPU and uploaded every frame (W2-04) | CONFIRMED | `renderer/feature/ModelFeatureRenderer.java:38-39`, `model/geom/ModelPart.java:327-345`, `renderer/StagedVertexBuffer.java:121-163`. Sodium speeds up the vertex writing but does not remove it |
| `setupAnim` + `renderToBuffer` per submit (W2-09) | CONFIRMED | `ModelFeatureRenderer.java:38-39`, plus one more `setupAnim` at `renderer/entity/LivingEntityRenderer.java:102` |
| Unseen sign text and maps are still submitted (W2-06) | PARTLY | Seen from behind: CONFIRMED (`renderer/blockentity/AbstractSignRenderer.java:41-55`, `renderer/entity/ItemFrameRenderer.java:82-91`). Too far: signs do stop at the 64-block default (`renderer/blockentity/BlockEntityRenderer.java:34-40`), but text has no shorter limit of its own. Hidden map frames are already handled by our `mapframes` |
| New render state per visible block entity per frame (W2-08) | CONFIRMED | `renderer/blockentity/BlockEntityRenderDispatcher.java:86` |
| `GuiRenderer#prepare` sorts, rebuilds and uploads every frame | CONFIRMED | `gui/render/GuiRenderer.java:121-176`; our HudTexture avoids most of it for the HUD |
| Animated textures are GPU render passes | CONFIRMED | `renderer/texture/TextureAtlas.java:250-266`; off-screen sprites are covered by Sodium and our Kerria code |

## One frame: 100 entities + 50 signs + HUD + chat

Counts come from the code paths. They are not profiler output. Assumed: 100 plain humanoids in view with layers, no name tags, no armor; 50 non-glowing signs within 64 blocks.

| Work | Count per frame | Source |
|---|---|---|
| Sign text submits | 50 x 2 sides x 4 lines = **400** | `AbstractSignRenderer.java:41-55, 83-94` |
| `Matrix4f` copies for those | 400 | `renderer/SubmitNodeCollection.java:222` |
| Text layouts for those | 400 (blank lines included) | `TextFeatureRenderer.java:51` |
| `Font.width` for those, not cached | 400 | `AbstractSignRenderer.java:82` |
| Body `setupAnim` | **200** (one for layers, one at vertex build) | `LivingEntityRenderer.java:102`, `ModelFeatureRenderer.java:38` |
| Entity render states | 100 | `renderer/entity/EntityRenderer.java:157-162` |
| `Pose` + `Matrix4f` + `Matrix3f` | at least 100 sets, one more per layer model | `SubmitNodeCollection.java:254` |
| `ItemStack.copy()` | 0 here, up to 4 more per armored humanoid | `renderer/entity/HumanoidMobRenderer.java:90-99` |
| Block entity render states | 50 | `BlockEntityRenderDispatcher.java:86` |
| Name tag, if shown | 1 new Component, 1 bidi pass, 2 layouts each | C4-02, C4-05 |
| Chat | 2 passes over visible lines, layout repeated, wrapping cached | `gui/components/ChatComponent.java:90-236` |

Making all 50 signs glow in a colour adds an 8-pass outline to each line within 16 blocks.

## Findings, best first

### C4-01 Skip sign text that faces away, and blank sign lines
- Where: `AbstractSignRenderer#submit` / `submitSignText` (`renderer/blockentity/AbstractSignRenderer.java:41-55, 57-96`)
- Problem: both sides are submitted whenever they are non-null, and they always are: `SignBlockEntity` defaults both to `SignText.EMPTY` (`net/minecraft/world/level/block/entity/SignBlockEntity.java:49-50, 106-107`). A one-sided sign therefore pays for 8 lines, and a blank sign does too. `submitTextPart` has no empty check (`SubmitNodeCollection.java:190-230`). The text pipeline never turns culling off (`renderer/pipeline/RenderPipelines.java:867-900`) and the default is on (`com/mojang/blaze3d/pipeline/RenderPipeline.java:384`), so the GPU already discards the far side after the CPU has paid for it.
- Fix: in `submitSignText`, return before the loop when the camera is behind that side's text plane, and skip zero-length lines. Test against the text plane itself, which is offset from the sign centre (`StandingSignRenderer.java:26`, `HangingSignRenderer.java:26`), not the block centre.
- Thread: render. The test is a dot product, so there is no reason to move it.
- Already covered by: nobody active. Our embedded sign buffering is off (`experimental_sign_text_buffering=false`). FontWidthCache does not help: it hooks `width(String)` and `width(FormattedText)` (`V/mixin/FontWidthCacheMixin.java:40, 56`), while signs call the third overload, `width(FormattedCharSequence)`.
- Gain: at least half of all sign text work, and all of it for blank signs. High in sign-heavy lobbies, zero elsewhere. Reasoned.
- Risk: low. Iris shadow passes use a different camera, so skip the test there. Whether Iris keeps the same cull state for text is UNVERIFIED.
- Proof: 200-sign wall, seen from the front and from behind; frame time A/B plus a pixel compare at grazing angles.
- Ports: likely all with two-sided signs (1.20+); 1.8.9 signs have one side. UNVERIFIED.

### C4-02 Cache laid-out text for stable lines, and lay out name tags once
- Where: `TextFeatureRenderer#buildGroup` (`renderer/feature/TextFeatureRenderer.java:49-63`), `Font#prepareText` (`gui/Font.java:113-125, 239, 304`), `SubmitNodeCollection#submitNameTag` (`:124-158`)
- Problem: each call allocates a builder, a list and one glyph instance per character (`gui/font/glyphs/BakedSheetGlyph.java:187-192`). Signs pass the same `FormattedCharSequence` object every frame, and so do chat lines. A normal name tag submits the same text twice (NORMAL and SEE_THROUGH, `:146-151`), differing only in colours and display mode.
- Fix: same idea as W2-01, with the details the source settles. Weak map keyed on sequence identity + x, y, colour, shadow, background -> `PreparedText`. Never cache a sequence containing an obfuscated style, because the glyph is random per frame (`Font.java:93-96`). Clear on font reload and whenever `FontSet.resetTextures` runs (`gui/font/FontSet.java:90-96`), since glyphs hold atlas UVs. For name tags, share glyph positions between the two submits and vary only the colour. Also cache the sign line's centred x, which removes the uncached width call in C4-01.
- Thread: render; glyph baking needs it.
- Already covered by: nobody for layout. Embedded ImmediatelyFast `fast_text_lookup` only saves the per-glyph `getVertexBuilder` lookup.
- Gain: high for signs, medium for chat and text displays. **Name tags do not benefit from the identity cache** until C4-05 is done. Reasoned.
- Risk: stale glyphs after a font or pack reload; a mod that mutates a sequence. Lazily loaded glyphs that change after first use are UNVERIFIED.
- Proof: allocation rate and frame time on the sign wall and with 50 name tags; pixel compare including an obfuscated (`&k`) line and a pack reload.
- Ports: 26.3 likely the same; older versions use a different font path. UNVERIFIED.

### C4-03 Animate living entities once instead of twice
- Where: `LivingEntityRenderer#submit` (`renderer/entity/LivingEntityRenderer.java:101-107`)
- Problem: when a renderer has layers it calls `model.setupAnim(state)` immediately, and `ModelFeatureRenderer` calls it again when the vertices are built. The first call exists so layers can read the parent pose, e.g. `ItemInHandLayer.java:44`. Many entities hold and wear nothing. With EMF, custom animation expressions probably run both times (UNVERIFIED).
- Fix: skip the early call only for an allow-list of vanilla layer classes proven not to read the parent pose for this state (say, the item layer with an empty hand). Any unknown or modded layer keeps the vanilla call.
- Thread: render; the models are shared mutable objects.
- Already covered by: nobody found. PlayerLod only reduces distant players.
- Gain: up to half of the animation cost per mob; medium in crowds. Reasoned, unmeasured.
- Risk: medium. 3D Skin Layers, our cape and emote code and EMF may rely on the early pose. Wrong allow-listing shows as misplaced items or capes.
- Proof: 200 zombies and 100 players, time in `setupAnim`; pixel compare with held items, capes, heads and emotes.
- Ports: 26.3 likely; versions without the submit pipeline do not have the second call. UNVERIFIED.

### C4-04 Glowing text outline: 8 traversals become 1
- Where: `Font#prepare8xTextOutline` (`gui/Font.java:61-84`), called from `TextFeatureRenderer.java:56-57`
- Problem: the string is walked 8 times, once per offset. Each glyph allocates a recoloured `Style` (`:76`) and a glyph instance, then the normal text is laid out again.
- Fix: walk once, look up each glyph and advance once, then emit 8 offset instances in the original order. Keep the order exactly, because the glyphs blend. C4-02 then caches the result.
- Thread: render.
- Already covered by: nobody.
- Gain: large per glowing line, but only for nearby glowing signs (16 blocks, or black text at any distance: `AbstractSignRenderer.java:66-75`). Low on average. Reasoned.
- Risk: low if order is kept. An obfuscated style currently picks a glyph separately in each pass; keep the vanilla path for it.
- Proof: wall of glowing signs, pixel compare plus frame time.
- Ports: likely 1.17+ (glow ink). UNVERIFIED.

### C4-05 Cache the player name tag Component
- Where: `EntityRenderer#extractRenderState` (`renderer/entity/EntityRenderer.java:143-145`) -> `Player#getDisplayName` (`net/minecraft/world/entity/player/Player.java:1683-1693`)
- Problem: every call builds a new Component with team decoration, click event, hover event and insertion. Visual order is cached per Component object (`net/minecraft/network/chat/MutableComponent.java:93-101`), so a new object means a full ICU bidi pass each frame (`resources/language/FormattedBidiReorder.java:17-30`).
- Fix: at the render call site only, keep the last Component per entity. Key: name, team object, team prefix, suffix, colour and custom name. Do not change `getDisplayName()` itself, because game logic and chat use it.
- Thread: render.
- Already covered by: nobody found.
- Gain: medium with many visible name tags, and it is what lets C4-02 work for them. Reasoned.
- Risk: stale names if a key part is missed; other mods inject into `getDisplayName`, and their changes would be frozen. Compare against a fresh build every few ticks to bound that.
- Proof: 50 players with team prefixes that change on a timer; check for a stale name, measure allocation.
- Ports: likely all modern versions. UNVERIFIED.

### C4-06 Find the existing draw before preparing the render type
- Where: `RenderTypeFeatureRenderer.Group#getOrAddDraw` (`renderer/feature/RenderTypeFeatureRenderer.java:102-115`), `RenderType#prepare` (`renderer/rendertype/RenderType.java:64-83`)
- Problem: on every render type switch it rebuilds the texture list, copies the model-view matrix, writes or compares a uniform, then does a linear `indexOf`. There is also a merge miss: `writeTransform` only de-duplicates against the *last* value written (`renderer/DynamicGpuDataStorageMapped.java:63-64`). `PreparedRenderType.equals` includes the uniform slice (`renderer/rendertype/PreparedRenderType.java:19-24`), so A, then a type with another texture matrix (glint, layering offset), then A again gives a different slice. The draw is not merged.
- Fix: per group, an identity map `RenderType` -> draw, checked before `prepare()`, under the same two conditions vanilla requires (`canReorder` and `canConsolidateConsecutiveGeometry`).
- Thread: render.
- Already covered by: partly. Embedded `fast_text_lookup` skips consecutive repeats for glyphs only.
- Gain: low-medium CPU, plus fewer draw calls in mixed item/glint scenes. How often the merge miss happens is not measured.
- Risk: the model-view matrix or a texture changing inside a group would break it (UNVERIFIED, looks unlikely). ETF swaps render types per entity; identity keys handle that. The extra merging reorders draws, which vanilla already permits for these groups.
- Proof: count draws and `prepare()` calls per frame in a room of enchanted items and mixed mobs; pixel compare.
- Ports: 26.3 likely; not older. UNVERIFIED.

### C4-07 Cache the item bounding box for dropped items
- Where: `ItemStackRenderState#getModelBoundingBox` (`renderer/item/ItemStackRenderState.java:93-109, 119-129`), used at `renderer/entity/ItemEntityRenderer.java:49`
- Problem: the box is computed over all model vertices and cached inside the state, but the state is new each frame, so the cache never hits.
- Fix: cache per layer on the baked model's vertex array (weak identity key) plus the layer transform.
- Thread: render.
- Already covered by: nobody found. Flerovium only culls item faces.
- Gain: medium in item piles and mob farms, zero elsewhere. Reasoned.
- Risk: special-model layers supply their own extents; leave those uncached.
- Proof: 500 dropped items of mixed types, frame time A/B; bob height must match.
- Ports: 26.3 and 1.21.11 possibly. UNVERIFIED.

### C4-08 Banners: reuse flag geometry across pattern layers
- Where: `BannerRenderer#submitPatterns` (`renderer/blockentity/BannerRenderer.java:162-219`)
- Problem: pole, flag, base and up to 16 patterns are separate `submitModel` calls. Every flag layer has the same pose and wave phase, but each re-runs `setupAnim` and transforms every vertex again.
- Fix: transform the flag once per banner, then write the same positions with each layer's sprite UVs and colour.
- Thread: render.
- Already covered by: nobody. Our `ebe` bakes chests; whether it covers banners is UNVERIFIED.
- Gain: large per patterned banner, low in a normal world. Reasoned.
- Risk: layer order must stay; EMF banner models need the vanilla path.
- Proof: 100 banners with 6 patterns, frame time and pixel compare.
- Ports: the layered design is old, but the code differs. UNVERIFIED.

### C4-09 `GuiRenderState` overlap search is quadratic
- Where: `GuiRenderState#findAppropriateNode` / `hasIntersection` (`renderer/state/gui/GuiRenderState.java:110-166`)
- Problem: each added element is compared with the existing elements in a node. Large screens (creative inventory, JEI-style lists, big modpack menus, our own menus) can grow quadratically. The tree is also dropped and reallocated each frame (`:273-281`).
- Fix: keep a running union rectangle per node and skip the scan when the new element does not touch it; optionally add a coarse grid. The answer stays the same.
- Thread: render.
- Already covered by: nobody found. HudTexture bypasses it for most HUD frames only.
- Gain: medium on busy screens, none in normal play. The union check does little when a node covers the whole screen. Guess.
- Risk: low; it must return the exact same node.
- Proof: creative inventory with a full item list, time in `findAppropriateNode`; assert the same node choice in a debug run.
- Ports: likely 1.21.6+. UNVERIFIED.

### C4-10 Avoid four `ItemStack.copy()` calls per armored humanoid
- Where: `HumanoidMobRenderer#getEquipmentIfRenderable` (`renderer/entity/HumanoidMobRenderer.java:90-99`)
- Problem: each worn armor piece is copied for each humanoid every frame.
- Fix: reuse the previous copy while the source stack is the same object with an unchanged count and components. Do not hand out the live stack; the render state is meant to be a snapshot.
- Thread: render.
- Already covered by: nobody found.
- Gain: low; less garbage in PvP and lobbies. Reasoned.
- Risk: component changes made in place must be detected.
- Proof: 100 armored players, allocation rate.
- Ports: likely 1.21.2+. UNVERIFIED.

### C4-11 Cache armor layer and trim lookups
- Where: `EquipmentLayerRenderer` (`renderer/entity/layers/EquipmentLayerRenderer.java:68, 85, 95, 124`)
- Problem: each layer and trimmed piece builds a key and hashes it per frame. The trim key holds a whole `EquipmentClientInfo`, a record (`resources/model/EquipmentClientInfo.java:28`) with no custom `hashCode` found, so its nested contents are probably hashed every time.
- Fix: cache the hash, or key on the identity of the `EquipmentClientInfo` instance. Clear on resource reload.
- Thread: render.
- Already covered by: nobody found.
- Gain: low-medium for crowds in trimmed armor. Reasoned.
- Risk: low. ETF changes armor textures after this lookup; order UNVERIFIED.
- Proof: 100 players in trimmed netherite, time in this class.
- Ports: likely 1.21.4+. UNVERIFIED.

### C4-12 Sidebar and tab list are rebuilt on each HUD render
- Where: `Hud#displayScoreboardSidebar` (`gui/Hud.java:667-717`), `PlayerTabOverlay` (`gui/components/PlayerTabOverlay.java:96-98, 123-148, 181, 190`)
- Problem: the sidebar streams, filters, sorts and formats up to 15 rows. The tab list sorts all players by string, builds up to 80 names and re-wraps header and footer.
- Fix: cache rows and rebuild on scoreboard, team or player-info change; for the tab list, cache the header/footer split by Component identity and width.
- Thread: render.
- Already covered by: mostly. HudTexture and the HUD cap limit how often it runs.
- Gain: low; only at the capped rate, or when the HUD cache stands down. Reasoned.
- Risk: missed invalidation shows a stale score.
- Proof: animated sidebar server and an 80-player tab list, with HudTexture on and off.
- Ports: same idea on all versions. UNVERIFIED.

### C4-13 Do not resolve the item model for frames holding a map
- Where: `ItemFrameRenderer#extractRenderState` (`renderer/entity/ItemFrameRenderer.java:124-148`; drawn at `:82` vs `:92`)
- Problem: the item model is resolved at `:128` even when the frame shows a map, and that result is never drawn.
- Fix: check for a map first; skip the resolve and leave the item state empty.
- Thread: render.
- Already covered by: hidden frames only (our `mapframes`).
- Gain: low, but it scales with map walls. Reasoned.
- Risk: low. Another mod could read `state.item` on map frames.
- Proof: 20x10 map wall, frame time.
- Ports: likely 1.21.4+. UNVERIFIED.

### C4-14 Reuse render states
- Where: `EntityRenderer.java:157-162`, `BlockEntityRenderDispatcher.java:86`
- Problem: one new state per entity and block entity per frame, with nested item states, layers and matrices (`ItemStackRenderState.java:34, 167`).
- Fix: pool per renderer and frame. Try block entities first, since their states are simpler.
- Thread: render.
- Already covered by: nobody.
- Gain: low; short-lived objects are cheap for the GC. Guess.
- Risk: **medium-high for small gain**. Flashback, Iris or 3D Skin Layers may keep a state after the frame, and a missed field reset leaks one entity's look onto another. Not recommended before allocation is shown to matter.
- Proof: GC pause and allocation profile before writing any code.
- Ports: 1.21.2+ for entities. UNVERIFIED.

### C4-15 Small vanilla fixes to bundle
- Where / Problem / Fix:
  - `RenderTypeFeatureRenderer.java:41-45`: after each group, the index-count loop revisits all earlier groups. Loop over the current one. Each step is only a `Math.max`, so the gain is tiny.
  - `renderer/extract/LevelExtractor.java:337-339`: destruction-progress lookup per block entity; skip when the map is empty.
  - `LivingEntityRenderer.java:303-307`: two attribute lookups before the cheaper name check; reorder only if neither has side effects.
  - `renderer/MapRenderer.java:88-106`: decoration states are built even for those not drawn on frames. Filter at extraction only when the caller is a frame.
- Thread: render.
- Already covered by: nobody found.
- Gain: low each. Reasoned.
- Risk: low.
- Proof: microbenchmarks; not visible in FPS alone.
- Ports: UNVERIFIED.

### C4-16 Staging buffer pool may close and recreate buffers
- Where: `StagedVertexBuffer.GpuBufferPool#endFrame` (`renderer/StagedVertexBuffer.java:292-362`)
- Problem: spare buffers not used this frame are closed before newly fenced ones are recycled. If two fences complete together, one buffer may be closed and soon recreated.
- Fix: keep one or two spares for a few frames.
- Thread: render.
- Already covered by: nobody found.
- Gain: possible fix for small frame spikes. **Guess: the churn was never observed.** Count creations first.
- Risk: a little more VRAM.
- Proof: log buffer creations per second in steady play. If near zero, drop this.
- Ports: 26.3 possibly. UNVERIFIED.

## Our own overhead in these paths

| Hook | Cost seen | Rating |
|---|---|---|
| ETF `ModelPart.render` HEAD + RETURN + `ModifyVariable` (`V/embedded/etf/mixin/mixins/MixinModelPart.java`) | Static depth counter and type checks for **every part**, with no "nothing to do" gate visible in the mixin. A Sodium variant exists as `MixinModelPartSodium` | Medium in crowds. Best own fix: do not apply, or exit early, when no pack uses ETF features |
| EMF `ModelPart.render` HEAD (`V/embedded/emf/mixin/mixins/MixinModelPart.java:29-38`) | One static boolean check per part | Low |
| `FarBlockEntitiesMixin` | Two module lookups by string per block entity distance check, even when off | Low-medium with many block entities. Cache both once per frame |
| `FontWidthCacheMixin` | `ThreadLocal` remove/set per `FormattedText` width call; does not cover `FormattedCharSequence` | Low. The gap matters for signs, see C4-01 |
| `NametagShadowDepthMixin` | Runs per glyph (from inv-1) | Low, not measured |
| Stacked `EntityRenderDispatcher.shouldRender` injectors | 3+ per entity (from inv-1) | Low; already in the 2026-12 plan |

## Checked and not worth work

- Glyph lookup is already array-based (`gui/font/FontSet.java:163-165`), and `PoseStack` already pools its poses.
- Entity and block entity renderer lookups are cached by BadOptimizations.
- GUI items are kept in an atlas and redrawn only when empty or animated (`gui/render/GuiItemAtlas.java:78-97`).
- Picture-in-picture views re-render each frame by default (`gui/render/pip/PictureInPictureRenderer.java`, `textureIsReadyToBlit` returns false), but few are on screen at once.
- Animated sprites: covered by Sodium and Kerria.

## What was read

- **Read:** submit pipeline and the model, text, item and shadow feature renderers; `EntityRenderer`, `LivingEntityRenderer`, `HumanoidMobRenderer`, armor layers; block entity dispatcher, sign base class, chest, banner; item frames, `MapRenderer`; item model resolver and state; `ModelPart`; `Font`, `FontSet`, sheet glyphs; `GuiRenderer`, `GuiRenderState`, `GuiTextRenderState`; HUD sidebar, tab list, chat; `TextureAtlas`; `LevelExtractor`.
- **Partly read:** `GuiItemAtlas`, `PictureInPictureRenderer`, standing and hanging sign renderers, `RenderPipelines`, `DynamicGpuData` and its storage classes, our ETF, EMF, FontWidthCache and FarBlockEntities mixins.
- **Not read:** `StringSplitter`, boss bars, toasts, debug screen, `GuiGraphicsExtractor`, skulls, beacons, shelves, display entities, XP orbs, `AvatarRenderer`, flame, leash and block-model feature renderers, `CustomHeadLayer`, select/range item models, `DynamicTexture`, skin textures, individual entity models. Other coverage by Sodium, Iris and similar mods comes from `web-2-rendering.md`, not from their source.

## Top 10

Ranked by gain against risk and effort.

| Rank | ID | Gain | Risk | Effort |
|---|---|---|---|---|
| 1 | C4-01 skip far-side and blank sign text | High in sign areas | Low | S |
| 2 | C4-02 text layout cache | High for signs, medium for chat | Low-Med | M |
| 3 | C4-05 name tag Component cache | Medium with many players | Med | S |
| 4 | C4-03 animate once | Medium in crowds | Med | M |
| 5 | C4-06 draw lookup before prepare | Low-Med | Low-Med | S |
| 6 | C4-07 item bounding box cache | Medium in item piles | Low | S |
| 7 | C4-04 one-pass glowing outline | High per glowing line, rare | Low | S |
| 8 | C4-09 GUI overlap search | Medium on busy screens (guess) | Low | S |
| 9 | C4-08 banner geometry reuse | High per banner, rare | Low-Med | M |
| 10 | C4-11 armor trim key | Low-Med in crowds | Low | S |

None of these changes what the client sends to a server, world generation or game logic. Suggested switches: `-Dlads.signTextCull`, `lads.textLayoutCache`, `lads.nameTagCache`, `lads.singleSetupAnim`, `lads.drawLookup`, `lads.itemBounds`, `lads.textOutline`, `lads.guiNodeBounds`, `lads.bannerReuse`, `lads.armorKeyCache`, each `=false` to turn off.
