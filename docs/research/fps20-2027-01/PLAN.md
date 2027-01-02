# FPS +20 % plan (chat tb2e1bb7d, 2027-01-01)

Owner: at least +20 % fps with the same graphics settings and nothing taken off the screen (culling of unseen things is allowed), a test world, every Lads Client function proven still working, checkpoints, launcher + code + modules optimized. Starts after the Lads Speed chat (t9be350a8, Antimatter methods, phase 1) is done. Plan only until then: nothing built, no game started.

Inputs: `AUDIT-frame-cost.md` (top 30 + never-done list), `FUNCTION-MATRIX.md` (231 modules, 136 without a behaviour check), `gemini-launcher-audit.txt` (items 9-20 kept, 1-8 lost in transfer: re-run), `../mcopt-2026-12-28/` (measured shares).

## What is known (measured 12-28, not today)

- Only large gain so far: Reflex, 525 to 900 fps uncapped on the RTX 4060 Ti. Ships Off. No change on the GTX 1660 Ti.
- Legion render thread: Xaero maps 26 %, Fabric events 16.7 %, Sodium 14.6 %, our hooks 10.1 %. Own-player extraction 10-21 % of render Java samples. 500-600 MB/s allocation, GC in 56 of 58 frames over 33 ms.
- Audit verdict: trimming our own hooks alone gives an estimated +3 to +8 %. The +20 % has to come from Xaero, Fabric events, player extraction, allocation, culling, pacing, and the Lads Speed phases 2-4 (entity / GUI / text batching, terrain renderer).
- Bench rigs of 12-28 are deleted everywhere (scripts, driver mod, PresentMon). Rebuild needed.
- QA PCs: arash-legion (i7-9750H, GTX 1660 Ti) first, cyrax-pc (i3-7100, Intel HD 630) second. arash-pc is banned for QA, so the strong-GPU case cannot be re-measured unless the owner opens it.

## Target (how "+20 %" is judged)

- Baseline B0 = `main` right after Lads Speed phase 1 lands. Also shown against the 1.17.65 release.
- 26.4.1, launcher default settings, default mod set, 1920x1080, uncapped and 144 cap.
- Pass = median avg fps over the scene set up 20 % or more on Legion, 1 % low not lower in any scene, cyrax not lower in any scene, pixel compare of fixed screenshots equal (except culled-unseen), function pass green.
- 3 runs per variant, variants interleaved, own class-cache salt per variant, JFR only in separate runs.

## Test world + scenes (F0)

One saved world (fixed seed, pre-generated 64x64 chunks, shipped as a zip to the rig), built by script so it can be rebuilt:

| Scene | Content | Stresses |
|---|---|---|
| stand | village centre, day | baseline frame |
| fly | 120 s scripted flight over saved chunks | chunk meshing, upload |
| entities | 200 armor stands, 100 NoAI mobs, 50 item frames, drops | entity extract / draw |
| crowd | 60 fake players, capes, cosmetics, name tags, half behind walls | player extract, culling |
| storage | 200 chests, shulkers, signs, banners, campfires | block entities, text |
| particles | command-block emitters, rain | particle path |
| hud | every HUD module on, chat open, scoreboard, tab, minimap | GUI, text, Xaero |
| cave | closed room under the village | occlusion |

Driver: new `bench` verb in `QaProbe26` (teleport, flight path, scene setup, frame-time CSV, counters) instead of the lost external mod; PresentMon 2.x beside it on Legion.

## Function pass (F1)

- Before any change: full snapshot on B0: `sweep`, all probes, fixed screenshots per module group, config JSON, packet trace (`ladstrace`) for the anti-ban check.
- Close the gaps first: ~40 HUD modules (all on + `hudcheck` + screenshot compare), visual modules (screenshot pairs), input modules (scripted keys + state asserts), culling / LOD / HUD cache (A/B pictures).
- Launcher: existing tests (1573) + UIA page walk on Legion.
- Other versions (26.3, 1.21.11, 1.21.1, 1.20.1, 1.8.9): boot + probe sweep per checkpoint that touches common code.

## Checkpoints

Each batch = one commit on this branch, tag `fps20-cpN`, a row in `RESULTS.md` (scene table before / after, function pass line, screenshot diff). A batch that loses fps, lowers a 1 % low, changes a pixel it should not, or fails a function check is reverted or put behind its `-Dlads.*` switch, default off. Every change gets a kill switch.

## Work order

| # | Batch | Items (audit #) | Expected | Risk |
|---|---|---|---|---|
| F0 | Rig + world + `bench` verb, B0 numbers on Legion and cyrax | - | proof | - |
| F1 | Function snapshot + gap checks | - | proof | - |
| F2 | Attribution by JFR: Fabric events per listener, `extractPlayerState` per mixin, allocation sites | 1, 2 | decides F3-F6 | none |
| F3 | Xaero: bit-array reuse, minimap redraw cap | 3 | up to 26 % of render thread (share, not gain) | medium |
| F4 | Own hooks: HUD loops + lookups + HudTexture A/B, FontWidthCache, ETF/EMF idle flag, ChatHeads, per-frame lambdas, per-tick waste | 5-14, 17-21, 25-29 | est. +3 to +8 % | low |
| F5 | Culling of the unseen: hidden players (name tags as vanilla), reach 64 to 128, particles in hidden sections, capes / cosmetics of culled players | 15, 16, 22-24 | scene dependent (crowd, storage) | medium |
| F6 | Allocation + GC: sites from F2, FerriteCore, ScalableLux bump | 30 | 1 % lows on Legion | medium |
| F7 | Pacing: Reflex default on NVIDIA if the latency check passes, acquire-before-input, Anti-Lag measured | 4 | large on strong NVIDIA, none on 1660 Ti | medium; overlaps Lads Speed S7: take only what that chat left |
| F8 | Lads Speed phases 2-4 measured on this rig; whatever phase is unclaimed is built here | - | largest lever | high |
| F9 | Launcher: Gemini's list (timers while hidden, progress flood, UI-thread work on Play, bitmap caches, downloader) + re-run for items 1-8 | - | Play-to-game time, idle CPU, memory | low |
| F10 | Ports to the other versions, release per checkpoint group (note + media), dev launcher to Legion + arash-pc, rig clean-up, memory | - | - | - |

Stop rule: +20 % reached AND every remaining candidate is measured under 1 % or rejected with a number.

## Lanes

- Claude sonnet agents: one batch item each (edit + unit test), never waiting on builds. Opus: reviews, QA verdicts, merges. Haiku: log and CSV reading.
- Gemini: launcher items and bounded single-file edits; its numbers are checked against the rig before use.
- Legion builds and runs are started by the main session only.

## Open points for the owner

- arash-pc stays banned: the Reflex / strong-GPU gain is then judged from the 12-28 numbers only.
- If +20 % on Legion is reached only with Lads Speed phases 2-4, the release rhythm of that chat (one update per phase) decides when it ships.

## Changes after the Gemini review (2027-01-01, `gemini-plan-review.txt`)

Measuring:
- Pass number = geometric mean of per-scene frame-time ratios (variant / B0), not the median of averages. Each heavy scene (entities, crowd, fly, storage) is also shown alone and may not get slower.
- One scene per launch segment: 20 s warm-up in the same scene before the timed part, 30 s idle between scenes; scene order rotates per run so heat does not always hit the same scene. GPU temperature logged per scene.
- Scenes must reach the hooks they judge: crowd players carry capes, wearables and real skins; storage shulkers are filled; half of the mobs keep AI.
- `bench` times the frame on the CPU side; PresentMon gives the shown-frame numbers. Both are in the CSV. Borderless full screen at the panel's native size, DPI scale checked.
- Harness JVM flags = the launcher's player flags on 26.4 (harness change in F0). The 144 fps pass is judged by frame time and 1 % low, not average fps.

Added candidates for F4 (per frame, to be confirmed by F2 allocation profile):
- `MixinPlayerInfo` / `PlayerHandler`: new skin + texture objects on every `getSkin()`.
- `@WrapOperation` boxing on hot paths with the feature off: `PvpGlintMixin26`, `FoodHudMixin`, `HudTweaksMixin26`, `SectionQueueMixin26`, `ItemPhysicsRenderMixin` + `OldAnimationsDroppedItemMixin`, `OldAnimationsHeldItemMixin`.
- `NativeOldAnimations.sink` / `NativeItemPhysics.submit`: new Sink + Quaternionf per dropped item per frame.
- `NativeRenderScale.beginFrame`: module lookup + new settings record per frame at 100 % scale.
- `MinimapIntegration.size()`: three reflective calls per HUD build.
- A/B: ImmediatelyFast `sign_text_buffering`.
