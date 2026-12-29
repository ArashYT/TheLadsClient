# mcopt 2026-12-28: before / after results

Measured 2026-12-28, Minecraft 26.4 (Vulkan), default Lads Client mod set (Sodium, Lithium, C2ME, ScalableLux, Xaero ...), Lads Client 1.17.45.

- **before** = `main` at `182078d35`.
- **after** = branch `aihub/t88c14657-claude`. arash-pc: `after3` = `3c4ecdb4e` (waves 1-3). Legion final: `after6` = `369dbadde` (waves 1-3, Reflex setting, surface-rule fold opt-in). `after4` / `after5` = same game code as `after6` with the rule fold still on.
- Every variant ran from the same install, same world seed, same scripted flight, own class cache.

## Short version

| Area | Before | After | Verdict |
|---|---|---|---|
| NVIDIA Reflex, uncapped fps (arash-pc, RTX 4060 Ti) | 522-531 fps | **897-902 fps** (+70 %) | new setting, default Off |
| NVIDIA Reflex, 144 / 60 cap | 8.57 / 18.9 ms display latency | 8.58 / 18.7 ms | no change |
| Reflex On + Boost vs On | – | same fps as On | no extra gain measured |
| Chunks generated in a 150 s flight (Legion) | 29,316 (29.1-29.6k, 8 runs) | **29,987** (29.4-30.4k, 3 runs) | +2.3 % (+5.6 % with the opt-in rule fold) |
| Flight back over saved chunks, S3 (Legion) | 492.7 fps / 66.3 1 % low | **525.6 fps / 69.5** | +6.7 % |
| Flight generating new terrain, S2 (Legion) | 448.0 fps / 60.0 1 % low | 443.0 fps / 58.1 | no change (−1 %, inside the spread) |
| Fresh game start, 60 s flight (Legion): chunks in view at the end | 833 of 1057 | **1003 of 1057** | +20 % more of the world shown, at 216 vs 229 fps |
| Startup to title, warm (Legion) | 16.9 s (15.7-18.4) | 17.0 s (16.0-18.3) | no change |
| Rejoin a world (Legion) | 2.63 s (2.3-3.0) | 2.48 s (2.0-3.1) | inside noise |
| fps without Reflex (arash-pc, all scenes) | see table | within run-to-run noise | no change |
| Worldgen output | – | terrain hash identical, `differ=0` | bit-identical |

The plain truth: the only large gain is Reflex on the uncapped RTX 4060 Ti. On the 6-core laptop the Sodium hooks give about 7 % in a flight over saved terrain and keep the view filled after a fresh start. Everything else is correct and switchable, but inside run-to-run noise.

## arash-pc (i7-13700KF, RTX 4060 Ti, 1920x1080, PresentMon)

Scenes: `fly` = 120 s flight generating terrain, `stand` = 60 s standing, `stress` = 60 s entity/particle scene, `144` / `60` = same with an FPS cap. Values: avg fps / 1 % low / 0.1 % low / p99 frame ms. Command per run: `q.ps1` queue line `<variant>|<n>|gen260 260;cap144 144;cap60 60;stress 260`, table from `out-<variant>-<n>\ab.txt`.

| run | fly | stand | stress | fly144 | fly60 |
|---|---|---|---|---|---|
| base-1 (1.17.44 release) | 531.0 / 170.8 / 95.9 / 4.89 | 417.9 / 177.7 / 125.4 / 5.01 | 521.2 / 190.9 / 142.3 / 4.63 | 139.7 / 89.2 / 46.5 / 8.83 | – |
| before-1 | 522.1 / 168.8 / 89.5 / 4.87 | 409.8 / 171.0 / 125.7 / 5.24 | 521.9 / 186.7 / 148.2 / 4.79 | 139.7 / 90.7 / 50.9 / 8.81 | 59.9 / 42.7 / 33.7 / 19.72 |
| before-2 | 530.9 / 166.6 / 80.6 / 4.84 | 397.0 / 173.5 / 130.1 / 5.20 | 505.0 / 184.8 / 138.7 / 4.81 | 139.7 / 89.8 / 54.2 / 9.43 | 60.0 / 43.8 / 33.8 / 19.79 |
| after-1 (waves 1+2) | 536.2 / 171.2 / 100.7 / 4.95 | 409.2 / 170.7 / 124.7 / 5.25 | 513.9 / 189.0 / 137.8 / 4.64 | 139.9 / 89.8 / 50.7 / 8.87 | 60.0 / 42.2 / 30.8 / 19.90 |
| after3-1 (waves 1-3) | 517.3 / 166.5 / 90.5 / 4.90 | 398.3 / 140.9 / 57.4 / 5.41 | 519.9 / 187.6 / 133.0 / 4.65 | 139.8 / 84.2 / 44.0 / 9.50 | 60.0 / 43.4 / 28.4 / 19.61 |
| nosod-1 (after3, Sodium hooks off) | 517.2 / 169.9 / 94.3 / 4.85 | 397.4 / 171.9 / 130.9 / 5.27 | – | – | – |
| **rfon-1 (Reflex On, `-Dlads.reflex=on`)** | **897.4 / 213.7 / 85.2 / 3.39** | **684.7 / 244.9 / 146.5 / 3.49** | **923.9 / 199.6 / 78.6 / 3.48** | – | – |
| rfon-2 (Reflex On, capped) | – | – | – | 139.3 / 72.9 / 38.6 / 9.73 | 59.9 / 44.4 / 29.4 / 19.35 |
| **rfcfg-1 (Reflex On through the in-game setting)** | **899.3 / 207.6 / 80.2 / 3.44** | **680.0 / 233.2 / 131.4 / 3.52** | – | – | – |
| rfboost-1 (Reflex On + Boost) | 901.9 / 200.6 / 72.4 / 3.54 | 700.9 / 241.2 / 142.2 / 3.52 | 921.5 / 200.1 / 58.6 / 3.24 | – | – |

Every run's QA script ended clean, e.g. `out-rfcfg-1 gen260 [20:50:43] [Render thread/INFO]: Lads 26.4 qa script END: 85 passed, 0 failed`, `out-rfon-1 stress [20:20:59] ... 402 passed, 0 failed`.

Reflex details (PresentMon columns):

| run | render-thread CPU per frame | GPU latency | display latency |
|---|---|---|---|
| before-1 fly | 1.81 ms | 1.16 ms | 3.06 ms |
| rfon-1 fly | 1.01 ms | 1.87 ms | 3.03 ms |
| rfboost-1 fly | 1.00 ms | 1.93 ms | 3.07 ms |
| before-1 fly144 | 7.00 ms | 1.17 ms | 8.57 ms |
| rfon-2 fly144 | 7.02 ms | 1.15 ms | 8.58 ms |
| before-1 fly60 | 16.52 ms | 1.77 ms | 18.92 ms |
| rfon-2 fly60 | 16.52 ms | 1.61 ms | 18.72 ms |

- Reflex log line in the game: `[20:44:56] [Render thread/INFO]: [Lads Reflex] active mode=on minIntervalUs=16666` (the interval is the menu cap at the moment of the first frame; it follows the FPS limit).
- Uncapped, Reflex shows 70 % more frames (frame time 1.9 ms → 1.1 ms). PresentMon's display latency stays at 3.0 ms, so the measured gain is frame rate, not a shorter present-to-screen path. With a cap the game is already not GPU-queued and nothing changes.
- 0.1 % lows with Reflex are equal or lower in `stress` (78.6 / 58.6 vs 133-148 fps): a few frames over 50 ms (2-3 per 60 s). 1 % lows are higher.
- No click-to-photon hardware here, so "input delay lower" is not proven by a direct measurement. That is why the setting ships Off by default.

Not comparable, left out: three `asyncon` stress runs (364-382 fps). They ran as the only leg, so the stress scene loaded in a fresh world at spawn (`logged in ... at (-8.5, 85.0, -0.5)`) and not in the flown-out world (`at (1377.4, 160.0, 0.5)`) the other stress legs use. The Async module also does not run on this install: `[Lads] skipped inert mixin config theladscore.async.mixins.json (c2me loaded)`.

GC in the `gen260` leg (G1, pauses / total ms): before-1 178 / 1443, after3-1 177 / 1387, rfon-1 199 / 1480. Earlier flag tests (`nofp`, G1 120 ms target, ZGC) gave no gain or worse lows, so the JVM flags stay as they are.

## arash-legion (i7-9750H 6C/12T, GTX 1660 Ti, 854x480, uncapped)

Scenes: `title` = process start to title screen (first value = class cache rebuild, rest warm). `S2` = new world, 150 s flight generating terrain. `S3` = rejoin, 60 s flight back (mostly saved chunks). `cold` = fresh game start, rejoin, same 60 s flight. Values: avg fps / 1 % low. `chunks` = chunks on disk after S2. `view` = chunks the client holds at the end of the cold flight (1057 = full view at render distance 16). Queue line per run: `run|<variant>|<n>|s1-1,s1-2,s23,s4`, numbers from `out-<variant>-<n>\summary.txt`. All 45 runs: game `exit=0`.

| run | title s | S2 | S3 | chunks | rejoin s | cold | view |
|---|---|---|---|---|---|---|---|
| before-1 | 23.0 / 16.7 / 16.2 / 15.7 | 434.7 / 61.2 | 510.9 / 71.3 | 29552 | 2.52 | – | – |
| before-2 | 22.1 / 17.3 / 16.6 | 449.8 / 59.7 | 488.6 / 69.6 | 29112 | 2.60 | – | – |
| before-3 | 22.6 / 16.7 / 17.0 | 449.7 / 60.1 | 488.9 / 66.0 | 29406 | 2.52 | – | – |
| before-4 | 23.7 / 18.4 | 449.6 / 59.6 | 508.9 / 67.0 | 29453 | 2.85 | 246.5 / 39.0 | 845 |
| before-5 | 22.7 / 16.3 / 16.5 / 17.3 / 17.0 | 450.8 / 62.4 | 482.0 / 63.5 | 29389 | 3.02 | 241.2 / 38.7 | 787 |
| before-6 | 23.5 / 17.5 | 439.3 / 57.7 | 493.3 / 64.0 | 29166 | 2.31 | 237.6 / 41.1 | 804 |
| before-7 | 22.9 / 17.2 | 461.6 / 61.1 | 498.5 / 65.8 | 29135 | 2.66 | 207.5 / 27.7 | 880 |
| before-8 | 22.7 / 17.8 | 448.9 / 58.6 | 470.6 / 63.2 | 29313 | 2.53 | 210.8 / 28.6 | 849 |
| **before mean** | 16.9 warm | **448.0 / 60.0** | **492.7 / 66.3** | **29316** | **2.63** | **228.8 / 35.0** | **833** |
| after6-1 | 22.1 / 16.0 / 18.3 / 17.9 | 458.3 / 60.0 | 539.1 / 73.3 | 30131 | 2.03 | 230.2 / 40.1 | 1019 |
| after6-2 | 22.9 / 16.2 | 444.8 / 58.7 | 534.4 / 71.0 | 30402 | 2.28 | 213.6 / 28.6 | 1042 |
| after6-3 | 23.1 / 16.7 | 426.0 / 55.5 | 503.4 / 64.3 | 29429 | 3.13 | 205.0 / 25.8 | 949 |
| **after mean** | 17.0 warm | **443.0 / 58.1** | **525.6 / 69.5** | **29987** | **2.48** | **216.3 / 31.5** | **1003** |
| alloff-1 (after6 jar, every switch off) | 22.5 / 16.7 | 443.1 / 56.6 | 488.6 / 63.6 | 29300 | 2.45 | 239.9 / 44.6 | 881 |

The control run `alloff-1` lands on the "before" numbers in every column: the differences come from the switchable hooks, not from the jar.

### Flight over saved chunks: +6.7 %

S3 before 470.6-510.9, after 503.4-539.1. With the Sodium hooks off it is back at the "before" level (`nosod-1` 492.6, `nosod4-1` 491.3, `alloff-1` 488.6), so the gain is the lazy biome copy in Sodium's section builder. JFR in the cold flight: chunk-mesher threads use 25 % less CPU (thread CPU sums 158.7 / 160.3 before, 118.2 / 121.2 after).

### Fresh start: the view stays filled

After a fresh game start the laptop is CPU-bound in this flight (machine CPU 88-92 %, JIT compiler threads the largest consumer). Before, chunk loading falls behind: at the end of the flight the client holds 787-880 of 1057 chunks. After: 949-1042 (all seven runs with the hooks on: six at 1011-1057, one at 949). The uncapped frame rate in that flight is 216 vs 229 fps on average, with ranges that overlap (205-230 vs 208-247); JFR shows the extra work is chunk handling (chunk packet samples 33-38 → 53-69), i.e. drawing about 20 % more world. Both sets have slow runs (1 % low 26-29 instead of 39-41), before and after alike.

### Surface-rule fold: now opt-in

| rule fold | biome zoom | S2 fps / 1 % low | chunks |
|---|---|---|---|
| off | off | 454.7 / 61.4, 449.0 / 58.9 | 29821, 30064 |
| off | on | 453.1 / 58.6, 458.3 / 60.0, 444.8 / 58.7, 426.0 / 55.5 | 30159, 30131, 30402, 29429 |
| on | off | 406.5 / 53.2 | 30982 |
| on | on | 415.1 / 55.8, 413.7 / 54.4, 416.8 / 55.6 | 31009, 30903, 31348 |

Over every run of the night: fold on 406.5-437.5 fps (18 runs, mean 419.2), fold off 426.0-461.6 fps (17 runs, mean 447.1). With the fold on, about 3 % more chunks come out of the flight (30957 vs 29994 with the other hooks on), but the frame rate while generating is about 6 % lower on this laptop. Terrain is bit-identical either way. It is therefore off by default (`-Dlads.gen.ruleFold=true` turns it on, commit `369dbadde`). The biome zoom fast path is neutral and stays on.

### Reflex on the GTX 1660 Ti

- `rfcfg2-1` (On + Boost, through the setting): S2 420.4 / 58.2, S3 545.8 / 73.2. Same as without Reflex on the same jar (`after4`: 413.7-416.8, 530.9-555.5). No gain, no loss.
- Window test `rfcfg-rz2` (Reflex On): two rounds of 4 resizes, maximize, restore, minimize, restore, focus away, focus back while flying. `22:24:08 rz done alive=True`, `s23 exit=0 killed=False`, log `[Lads Reflex] active mode=on minIntervalUs=16666`. The only swapchain lines are the game's own INFO messages for a minimized window (`Couldn't configure surface ... max(0 x 0)`), same as without Reflex.
- Setting changed outside the game (`rfsync-1`): start 1 logs `[Lads Reflex] setting changed outside the game (1): the class cache follows on the next start`, starts 2 and 3 log `[Lads Reflex] active mode=on`. Unit test `EnumValuesRewriterTest`: `test exit 0`, `BUILD SUCCESSFUL in 19s`.

### Other variants (one or two runs each)

| run | S2 | S3 | chunks | cold | view |
|---|---|---|---|---|---|
| after3-2 (waves 1-3, rule fold on) | 425.3 / 57.9 | 529.9 / 66.5 | 31028 | 216.8 / 39.1 | 1057 |
| after4-1 / -2 / -3 (rule fold on) | 415.1 / 413.7 / 416.8 | 547.6 / 530.9 / 555.5 | 31009 / 30903 / 31348 | 219.6 / 225.0 / – | 1011 / 1048 / – |
| after5-2 | 417.6 / 55.5 | 537.8 / 66.8 | 30640 | 220.9 / 39.8 | 1044 |
| nosod4-1 (Sodium hooks off) | 410.1 / 55.7 | 491.3 / 65.9 | 29973 | 201.9 / 35.1 | 902 |
| noxa-1 (Xaero slice off) | 433.7 / 59.7 | 529.5 / 64.6 | 31062 | 193.5 / 25.5 | 1042 |
| nopacer-1 / -2 (two limiters as before) | 425.2 / 415.1 | 549.6 / 539.3, max frame 454.6 / 241.6 ms | 31508 / 31323 | – / 197.4 / 25.0 | – / 1042 |
| fsleep-1 (fence wait by timer sleep) | 413.9 / 53.8, 12 frames over 50 ms | 586.2 / 72.5 | 31007 | – | – |
| now1-1 (particle + cull hooks off) | 445.2 / 57.0 | 508.3 / 63.4 | 29911 | 225.4 / 41.4 | 886 |
| noio-1 (I/O + start hooks off) | 441.6 / 60.0 | 500.8 / 64.5 | 30036 | 212.5 / 38.8 | 933 |

Worldgen identity (hash logging on): `offA vs on .txt.terrain: common=18664 differ=0`, `offB vs on: common=18954 differ=0`, `offA vs offB: common=18367 differ=0`.

GC (G1): pause totals equal, S2+S3 5.7-6.8 s, cold flight 1.9-2.1 s, before and after.

## What changed, item by item

Every item has its own kill switch (`-Dlads.<name>=false` in the launcher's JVM arguments) and is off the network path: nothing here changes what or when the client sends to a server.

| # | Change | Switch | Measured | Verdict |
|---|---|---|---|---|
| I1 | Particle hook without boxing, entity cull fast path | `lads.particleNoBox`, `lads.entityCullFast` | fps inside noise on both PCs (`stress` 505-522 before, 514-520 after) | kept, no visible gain |
| I2 | One frame limiter instead of two stacked ones | `lads.onePacer` | capped: 139.7-139.9 / 60.0 fps both ways; off: one long frame in S3 in both Legion runs (454.6 and 241.6 ms; on: 51.6-83.1 ms) | kept |
| I2 | GPU fence wait by timer sleep | `lads.pacerFenceSleep=true` | Legion S2: 12 frames over 50 ms vs 0-4 | **not kept as default**, opt-in |
| I3 | NVIDIA Reflex (`VK_NV_low_latency2`): Off / On / On + Boost | Low Latency module → "NVIDIA Reflex" (`-Dlads.reflex=on\|boost\|off` wins) | RTX 4060 Ti uncapped +70 % fps; capped no change; GTX 1660 Ti no change | new setting, **default Off** |
| I3 | AMD Anti-Lag 2 | `-Dlads.antilag=on` | no AMD card on the QA PCs | off, unmeasured |
| I4 | Xaero Patreon check off the main thread, sodium-extra config flush skipped when unchanged | `lads.xaeroPatreonAsync`, `lads.configFlushSkip` | title warm 16.2-17.3 s before, 16.0-18.1 s after | kept, no measurable gain |
| I5 | `session.lock` without fsync, `level.dat` open skip | `lads.sessionLockNoSync`, `lads.levelDatOpenSkip` | rejoin 2.3-3.0 s before, 2.0-3.1 s after; fresh start 4.4-5.8 s before, 4.1-5.3 s after | kept, inside noise |
| I6 | Sodium: lazy biome copy, sorted section-cache sweep; Xaero map work in a frame slice | `lads.sodiumBiomeFast`, `lads.sodiumCacheSweep`, `lads.xaeroSlice` | Legion S3 with hooks off 488.6-492.6 fps, on 503-539; mesher CPU −25 %; view after a fresh start 833 → 1003 chunks | **kept, the Legion gains come from here** |
| I7 | Worldgen: surface-rule fold, biome zoom fast path, identity checker | `lads.gen.ruleFold`, `lads.gen.biomeZoom`, `lads.genHash` | terrain hash `differ=0`; rule fold: +3 % chunks, −6 % fps while generating; biome zoom: neutral | biome zoom kept; **rule fold opt-in** (`=true`) |
| I8 | GC flags | – | G1 pause totals equal (1443 vs 1387 ms); 120 ms target, no-frame-pointer, ZGC: no gain or worse lows | flags unchanged |
| I9 | Parallel entity tick (Async) is opt-in, light poll floor, EnumValuesHook switch | Async module, `lads.enumValuesHook` | Async does not run next to C2ME (default install), so no fps effect | kept as safety |

## Findings on the way

- **The launcher's class cache hid every switch.** TheLadsBoost keyed its cache on the jars only, so `-Dlads.*` kill switches, Reflex by JVM argument and the Async toggle were silently ignored after the first start. First "after" variants on the rigs were no-ops because of it. Fixed: the key now covers `lads.*` properties and `config/thelads-mixin-gates.properties` (`fb519345f`); boost selftest `SELFTEST ALL PASS`, launcher tests `Passed! - Failed: 0, Passed: 25`.
- **Gate file rules.** The game writes `async=` / `reflex=` there when a setting that decides mixins is saved. No file while both are at their defaults, so an update costs one cache rebuild, not two (`5d808d6e0`). A config changed outside the game is picked up at the next start and applies one start later (`a4b5d2bee`).
- **Async never ran in these measurements.** With C2ME loaded the module stands down: `[Lads] skipped inert mixin config theladscore.async.mixins.json (c2me loaded)`.
- **Full-chunk hashes are not deterministic in vanilla.** Two runs with all hooks off differ in 10414 of 14902 common chunks (structures / features placed in a different thread order). The terrain hash (noise + surface) is stable, so identity is judged on that.
- **Reflex gain is a property of the PC, not of the game.** On the RTX 4060 Ti the render thread sat 43-53 % of the time in the swapchain image wait, and with Reflex its CPU time per frame drops from 1.81 to 1.00 ms. The GTX 1660 Ti laptop shows no change in either direction.
- **What did not pay off:** startup and rejoin items (I4, I5) and the own-code frame costs (I1) are correct but too small to measure on either PC. The surface-rule fold costs more frame rate than it gives chunks on the laptop, so it is opt-in.
- **The fresh-start flight is a noisy scene.** Same build, same world seed: 207-247 fps before. Judge it by the chunks in view, not by one fps number.
