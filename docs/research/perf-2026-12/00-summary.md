# Perf research, Minecraft 26.4 — ranked summary (2026-12-09)

Six reports in this folder (01 chunk loading, 02 game launch, 03 resource packs, 04 world generation, 05 our modules, 06 cross-check).
Nothing was measured: every gain is an estimate until it is A/B tested on arash-legion. 06 overrides 01/02/05 where they disagree.

## Tier 1 — cheap, low risk, do first

| # | Change | Area | Est. gain | Source |
|---|---|---|---|---|
| 1 | `-Doshi.os.windows.eventlog=` JVM arg in `LaunchService` | Launch | 1.9-4.3 s (measured on 26.3) | 02 #2, 06 #1 |
| 2 | Ship ScalableLux for 26.4 | Worldgen (host) | 15-30 % of generation | 04 W1 |
| 3 | Epoch cache for `Module.isEnabled()` + option getters | Frame time | 0.1-0.5 ms/frame | 05 #1-2, 06 #2 |
| 4 | Parallel mipmaps in `SpriteLoader.stitch` | Launch + pack reload | 0.2-0.8 s, 1-4 s on HD packs | 03 R1, 06 #4 |
| 5 | Gate dead 26.4 mixins (Rentities, ChunkPriority26, Async, cushions/particlecore under Sodium) | Startup | small | 05 #3, 06 #8 |
| 6 | `PlayerLod.standDownReason()` volatile, `EntityCulling.exempt()` cache, `MemoryGuard` live-set check | Frame time | small each | 05 #4, #5, #7 |

## Tier 2 — real work, good payoff

| # | Change | Area | Est. gain | Source |
|---|---|---|---|---|
| 7 | Boost cache per jar, seeded at install | Launch after update | ~8 s on the first launch after each update | 02 #1 |
| 8 | `PackAssetMask` for server packs + lang/font/model, fix `post_effect/` and `items/` | Pack switch, server join | 0.8-3 s | 03 R2 |
| 9 | Same-SHA-1 short-circuit on proxy server switch | Server pack reload | 2-8 s per switch | 03 R5 |
| 10 | Time-budgeted `ClientLevel.pollLightUpdates` | Multiplayer chunk load | faster lit chunks | 01 C1 |
| 11 | Cache `structuresByStep` in `applyBiomeDecoration`, pool `MaterialRuleContext` buffers, section-skip `Heightmap.primeHeightmaps` | Worldgen (host) | 10-25 % of FEATURES, less GC | 04 W2, W3a, W5 |
| 12 | `FontWidthCache` coverage, `MapFrameCache26` opaque cache | Frame time | small-medium | 06 #9-10 |
| 13 | Pack discovery metadata cache, zip index | Pack screen, reload | 0.1-1 s | 03 R6, R7 |

## Tier 3 — big but risky, prototype first

- Persistent shader cache (SPIR-V + `VkPipelineCache`): 0.5-2 s warm launch (06 #3).
- Per-atlas dirty skipping across the 12 atlases, CPU-composited atlas upload, disk cache of stitched atlases (03 R3, R4, R9).
- Drop the light-array clone in `readSectionList` (01 C5): needs the aliasing proof.
- Parallel native library load (02 #3): LWJGL thread safety unchecked.

## Dropped

- 01 C2, C3: Sodium 0.9.4 already replaces them. 01 S3: C2ME already does it. 01 S1: C2ME mostly covers it.
- 05 HUD framebuffer: already exists (`HudTexture.java`). ImmediatelyFast overlap: none.
- 02 #4 parallel `Blocks` `initCache`: `VoxelShape.faces` race, collision desync risk. Do not ship.
- Own density-function compiler, Vector API, `Math.fma` in worldgen: breaks same-seed-same-world.
- Heap/GC flags, ModernFix tuning, AOT cache: measured earlier, no win over Boost.

## Anti-ban

- `FlushBatching` (`ConnectionActivityMixin.java:44-52`) runs on all remote servers without a `HypixelSafetyManager` gate. Packets and order are unchanged, but timing is coalesced. Needs a gating decision.
- The epoch cache (#3) must reset on every input the safety gating reads (server change, policy packet, bypass toggle).
- #9 must never spoof resource-pack acks.
- Everything else is client-internal or integrated-server only.
