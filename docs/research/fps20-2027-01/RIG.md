# F0 benchmark rig - implementation design (2027-01-01)

Target: 26.4.1, `TheLadsCore/v26_4`. Paths: V = `TheLadsCore/v26_4/src/main/java/com/thelads/core/v26_2`, C = `TheLadsCore/common/src/main/java/com/thelads/core`. Nothing here has been built or run. "verify" = not proven from code in this repo.

## 1. `bench` verb

### How the QA runner works today (`V/feature/QaProbe26.java`)
- Script path: `-Dthelads.qaScript`, else env `LADS_QA_SCRIPT` (49-57). Hooks: CLIENT_STARTED -> `begin` (70-81), START_CLIENT_TICK -> `tick` (83-105).
- `tick`: `QaHeap.sample(mc.getFps())` every tick (85); `<gameDir>/.lads-qa-stop` stops the game (86-94).
- `parse` (642-662): one step per line, `#` / `//` comments, double-quoted tokens, verb lower-cased.
- `script` (121-202): long-running `hudedit` / `sweep` flags are driven per tick (138-159); then `waitTicks` (160-163), pending shot (164-174), dispatch loop (175-194). One tick is inserted after every non-wait step (185-187). END line: `Lads qa script END: {} passed, {} failed` (195-201). Failures: `Lads 26.4 qa step FAILED:` (224-228).
- Dispatch: `run` switch (252-489), unknown verb throws (487).

| Verb | Where | Writes / does |
|---|---|---|
| `wait 3s\|500ms\|40` | 255, `duration` 621-626 | ticks (20/s) |
| `shot <name>` | 256, 593-619 | `<gameDir>/screenshots/<name>.png`; `artifacts/...` also copied to cwd |
| `jfr start\|stop <tag>` | 262, `C/client/qa/QaHeap.java:56-77` | `<gameDir>/lads-qa/<tag>.jfr`, "profile" settings |
| `fps start\|stop [tag]` | 263, `QaHeap.java:82-93` | LOG line only (`Lads qa fps <tag>: ...`), mean of `getFps()` per tick. No lows, no file |
| `cmd <command>` | 320-324 | `player.connection.sendCommand` |
| `hold tab` / `hold <key> [off]` | 330-335, `V/feature/QaTce1Ext26.java:39-49` | `KeyMapping.setDown` |
| `look <yaw> <pitch>` | 336 -> `QaTce1Ext26.java:50` | sets rotation |
| `lookat` | `QaTce1Ext26.java:51-56` | looks at the fake player only |
| `fakeplayer <dx> <dz>\|off` | `QaTce1Ext26.java:65-78` | ONE client-only `RemotePlayer` (id -7001), replaced on each call |
| `module <name> on\|off` | `QaTce1Ext26.java:31-37` | toggles a Lads module |
| `sweep` | 264, 149-159 | long-running, per tick |
| `spworld` | 456-468 | hard-coded world `qa_b1_sp` (superflat, peaceful, seed 135) |
| `world` | 469, gate 176-178 | blocks until player exists and `tickCount >= 20` |
| `rmspworld`, `quit` | 470-477, 478-486 | delete that world; stop game |

### Where `bench` goes
New file `V/feature/QaBench26.java` (state, scene driving, output). In `QaProbe26` only:
1. Field `private static boolean bench;` beside the flags (35-45).
2. `case "bench"` near 263: `QaBench26.start(rest)`; set `bench = true` for timed scenes.
3. Block beside `sweep` (149-159): `if (bench) { if (!QaBench26.tick(mc)) return; bench = false; }`.
4. `QaProgress.slowAfter(600_000)` (136): check a full run (about 7 min of scenes plus load) does not trip it.

Syntax:
```
bench open <folder>                  # mc.createWorldOpenFlows().openWorld(folder, () -> {}); follow with `world`
bench <scene> <seconds> [warmup=20]  # scene: stand fly entities crowd storage particles hud cave
bench build                          # one-time world build (section 2)
```
`spworld` cannot be reused (fixed name, superflat).

### Per-frame hook
All existing frame hooks target `Minecraft.renderFrame`: `V/mcopt/reflex/mixin/ReflexFrameMixin26.java` (INVOKE `executePendingTasks`), `V/input/mixin/InputLatencyMixins26.java:37-42` (submit, `GpuSurface.present()` AFTER), `V/mixin/BetterF3GpuMixin.java:16`, `V/feature/dynamicfps/mixin/MinecraftMixin.java:44-53` (`@WrapMethod`, may skip the frame).
None is a free event, and the Reflex one can be switched off by its plugin. Add `BenchFrameMixin26`:
```java
@Inject(method = "renderFrame", at = @At("HEAD"))
private void lads$benchFrame(boolean advanceGameTime, CallbackInfo ci) { QaBench.frame(System.nanoTime()); }
```
Register it in an existing v26_4 mixin json. `fabric.mod.json` is claimed by chat t9be350a8, so avoid a new config file.
Frame time = difference between successive HEADs. When DynamicFPS skips a frame the HEAD does not run, so skipped frames stretch the next sample. The window must be focused or that module off.

### Stats (`C/client/qa/QaBench.java`, pure Java, unit-testable)
- `frame()`: return at once unless recording; else store the delta in a preallocated `long[1 << 20]` (120 s at 2000 fps = 240k). No allocation, no logging.
- Reuse the math of `tools/ladsbench/common/com/thelads/ladsbench/Bench.java:222-258` so numbers compare with older runs: 1 % low = 1000 / mean of slowest 1 % frame ms (same for 0.1 %); percentile = `sorted[floor(q*n)]`; avg fps = frames / total seconds; median fps = 1000 / p50 ms.
- GC: delta of count and time over all `GarbageCollectorMXBean`s (Bench.java:252-256; concurrent collectors report cycle time, not pause, verify).
- Alloc: `com.sun.management.ThreadMXBean.getThreadAllocatedBytes` for the render thread (precedent `common/src/test/java/com/thelads/core/HudPerformanceBenchmarkTest.java:88-93`), plus `getTotalThreadAllocatedBytes()` for the process. Write -1 if unsupported.
- Render-thread CPU: `ThreadMXBean.getCurrentThreadCpuTime()` delta (as in `C/perf/InputLatencyQa.java`).

Output in `<gameDir>/lads-qa/`:
- `bench.csv` (append): `tag,scene,frames,seconds,avg_fps,median_fps,low1_fps,low01_fps,p99_ms,max_ms,gc_count,gc_ms,alloc_mb_render,alloc_mb_total,cpu_ms_render,focused_share,width,height,max_fps,render_distance,start_epoch_ms,end_epoch_ms`
- `bench-<tag>-<scene>.frames.csv`: one frame time in ns per line, written after recording.
- Log line `Lads qa bench <scene>: ...`. Start/end epoch lets PresentMon data be cut per scene.
- Fail the step if no frames, focused share < 0.99, or framebuffer is not 1920x1080.
- `tag` = system property `lads.benchTag`; it fits the harness EXTRA_JVM regex (section 4).

### Warm-up
Teleport, wait until chunks are loaded and sections compiled (`levelRenderer.hasRenderedAllSections()` or 26.4 equivalent, verify), then `warmup` seconds, then record. Run `stand` once and discard it at the start of each launch for JIT warm-up. Take the screenshot before recording starts, never during.

### Camera path
Client side, as in `tools/ladsbench/mc26_3/src/main/java/com/thelads/ladsbench/v26/Game26.java:51-58`: `flying = true`, zero delta movement, `setPos`, `setYRot/setXRot/setYHeadRot`. No `/tp` per tick (command and packet noise).
- Static scenes: fixed pose, re-applied every tick.
- `fly`: 120 s closed loop. Position is a function of elapsed game ticks (16 blocks/s, as Bench.java:49), applied in the tick with old position set so partial ticks interpolate. Rectangle of 4 x 480 blocks = 1920 blocks = 120 s; yaw follows the leg.

### Determinism
Apply once at build time and again after every `bench open`:
```
gamerule advance_time false
gamerule advance_weather false
time set noon
weather clear
gamerule spawn_mobs false
gamerule spawn_monsters false
gamerule spawn_phantoms false
gamerule mob_drops false
gamerule random_tick_speed 0
gamerule show_death_messages false
gamerule announce_advancements false
difficulty easy
gamemode creative @a
```
Evidence for snake_case names: `TheLadsCore/v1_21_11/src/main/java/com/thelads/core/v1_21_11/showcase/ShowcaseDirector12111.java:107-114` and `V/social/SocialBridge26.java:187-197` (doDaylightCycle -> ADVANCE_TIME etc.). `random_tick_speed` and `mob_drops` are not proven on 26.4 (verify). Fixed seed, NoAI mobs, fresh world copy per launch.
Consider `/tick freeze` (verify): it removes server noise but also removes tick and entity cost, so leave it off for scenes meant to include them.

## 2. Test world recipe

One NORMAL-preset world, structures on, fixed seed (suggest 135, as QA worlds), created as in Game26.java:39-44. NORMAL rather than flat because `fly` needs real terrain and `cave` needs rock below. Scene pads 1024 blocks apart at y=150 so one scene never renders another at render distance 12.
Build with `bench build` (server-thread `performPrefixedCommand`, Game26.java:46-49) rather than a datapack: loops are trivial in Java and chunks must be loaded first (teleport, wait, place). If a datapack is preferred, use `data/<ns>/function/*.mcfunction` (singular folder, as `LadsSMP/src/main/resources/data/farmhouse_decorations/function/`).
Then: fly the `fly` loop once slowly, `save-all flush`, quit, zip the folder (`lads_bench.zip`, not committed). The rig script unzips a fresh copy before every launch.

All command syntax below: verify in game. `/fill` has a block limit per call, so split large fills.

| Scene | Pad (x,z) | Contents | Count |
|---|---|---|---|
| stand | 0,0 | `place structure minecraft:village_plains` on natural ground near 0,0; camera 12 above centre, pitch 25 | 1 village, villagers NoAI |
| fly | loop from 2048,0 | natural terrain, pre-generated, camera y=140 | 1920 blocks |
| entities | 0,1024 | 20x10 armor stands; 10x10 NoAI mobs (cow, sheep, pig, zombie, villager, 20 each); 10x5 item frames on a wall; 100 dropped items | 450 entities |
| crowd | 0,2048 | 60 client-side fake players (15x4, 2 blocks apart), 4 stone walls hiding the back 30 | 60 |
| storage | 0,3072 | 100 single chests, 50 shulker boxes, 50 barrels; 60 signs with 4 lines; 40 banners with patterns; 20 lit campfires | 200 containers + 120 |
| particles | 0,4096 | 25 repeating command blocks; `weather rain` (rain biome required) | 25 emitters |
| hud | 0,5120 | plain platform; all HUD modules on; 20 chat lines; sidebar; bossbar; tab held | - |
| cave | 0,0 at y=20 | sealed 32x8x32 stone-shelled air room under the village, 20 torches | 1 room |

Sample lines:
```
fill -16 149 1008 16 149 1040 minecraft:smooth_stone
summon minecraft:armor_stand X 150 Z {NoGravity:1b}
summon minecraft:cow X 150 Z {NoAI:1b,Silent:1b,PersistenceRequired:1b}
summon minecraft:item_frame X Y Z {Facing:3b,Fixed:1b,Item:{id:"minecraft:clock",count:1}}
summon minecraft:item X 150 Z {Item:{id:"minecraft:diamond",count:1},Age:-32768s,PickupDelay:32767s}
setblock X 150 Z minecraft:oak_sign{front_text:{messages:["Lads","bench","row","text"]}}
setblock X 150 Z minecraft:campfire[lit=true]
setblock X 149 Z minecraft:repeating_command_block{auto:1b,Command:"particle minecraft:flame ~ ~3 ~ 1 1 1 0.02 40 force"}
scoreboard objectives add ladsqa dummy
scoreboard objectives setdisplay sidebar ladsqa
bossbar add lads:qa {"text":"Lads QA boss"}
bossbar set lads:qa players @a
tellraw @a {"text":"bench chat line"}
fill -16 19 -16 16 28 16 minecraft:stone hollow
```
Scoreboard, bossbar and tellraw forms come from `C/client/hud/HudTextQa.java:139-196`.
Traps: command blocks may be gated by a gamerule or server setting on 26.x; dropped items merge unless spaced or distinct; `force` particles still obey the client particle option, so pin it.

Crowd is client-only, so `QaBench26` spawns it itself: extend the `QaTce1Ext26.java:65-78` approach to 60 `RemotePlayer`s with distinct negative ids and names, remove at scene end. How to give them capes and cosmetics is open.

## 3. Existing script examples and `bench-all.qa`

- `LadsClientAPI/qa/scripts/ladsapi-26.3.txt` (also 1.20.1 and 1.8.9 files): `wait 3s`, `shot artifacts/verification/ladsapi/shots/chk02_toast`, `ladsapi chk02-toast`, `wait 5s`, `settings Fullbright`, `screen none`, `#` comments.
- `TheLadsLauncher.Verification/Program.cs:174`: `LADS_VERIFY_SCRIPT_TEXT="wait 40;cmd /time set day;shot a"`.
- `docs/research/fps20-2027-01/FUNCTION-MATRIX.md:295-308` lists the verbs.
- Prior rig: `tools/ladsbench` (26.3 and 1.20.1 only): `bench.ps1`, `report.py`, `sandbox.py`. Reuse `report.py` ideas for interleaved A/B tables.

Draft `tools/bench26/bench-all.qa`:
```
# F0: all scenes, one launch. World lads_bench unzipped into saves beforehand.
wait 3s
bench open lads_bench
world
wait 5s
bench stand 30 30      # warm-up run, excluded by report (first row per tag)
bench stand 60
bench fly 120
bench entities 60
bench crowd 60
bench storage 60
bench particles 60
bench hud 60
bench cave 60
quit
```
Scene setup (pose, rain, HUD modules, tab held, fake players) lives inside `bench <scene>` so the script stays short and each scene restores state when it ends. Check whether `quit` still lets the `Lads qa script END` line print; the harness requires it. If not, drop `quit` and let the harness stop the game.

## 4. Launch line

Source: `TheLadsLauncher.Verification/Program.cs`. Args: `<version> <repo root> [--title|--settings|--pack-smoke]` (121-130), `--dir <name>` (88-96), `--join` (97-105), `--script <file>` (106-113). 26.4.1 is supported (1890). The script is copied into the sandbox and passed as `-Dthelads.qaScript` (947-953); the END line is required (612, 617, 1530).

PowerShell on arash-legion (started hidden, per the no-visible-window rule):
```powershell
$env:LADS_VERIFY_OPTIONS   = "maxFps:260,renderDistance:12,simulationDistance:8"   # 1233-1258
$env:LADS_SHOWCASE_WINDOW  = "1920x1080"        # 878-883
$env:LADS_VERIFY_NO_RESIZE = "1"                # QaWindowGuard.cs:47, no tiling
$env:LADS_VERIFY_FOCUS     = "1"                # QaWindowGuard.cs:40
$env:LADS_VERIFY_QABAR     = "0"                # 11-16
$env:LADS_VERIFY_MAX_RAM   = "4096"             # 884-885, default 2048
$env:LADS_VERIFY_MIN_RAM   = "4096"
$env:LADS_VERIFY_TIMEOUT_SEC = "1500"           # 1307-1308, title default 540
$env:LADS_VERIFY_EXTRA_JVM = "-Dlads.benchTag=b0-run1"   # 958-960
dotnet run -c Release --project TheLadsLauncher.Verification -- 26.4.1 <repo> --title --dir bench-b0 --script <repo>\tools\bench26\bench-all.qa
```
- Vsync off is already forced; default `maxFps` is 120 (1210-1216), so 260 (Unlimited) is required. The 144-cap pass uses `maxFps:144`.
- options.txt is rewritten each run (853-863); keep `LADS_VERIFY_KEEP_OPTIONS`, `LADS_VERIFY_OPTIONS_SYNC`, `LADS_VERIFY_PLAYING` (60 fps cap) unset.
- `--title` without `LADS_VERIFY_AUTO_WORLD` keeps the world probes out (1009-1030 add `verify*` flags with auto-world).
- `LADS_VERIFY_EXTRA_JVM`: `;`-separated, only `-Dlads.<name up to 40>=<value up to 40, [A-Za-z0-9._-]>`.
- Class cache: only with `LADS_VERIFY_BOOST_JAR`; give each variant its own `LADS_VERIFY_BOOST_DIR` (`QaShared.cs:29-33`).
- Other: `LADS_VERIFY_FRESH_WORLD` deletes only `LadsQA-*` saves (730-731); `LADS_VERIFY_FULLSCREEN=1` (876-878) is the alternative route to native 1080p.
- Not launcher defaults: the harness applies the launcher's JVM flags only for the 1.8.9 perf run (895-896) and adds `-XX:+DisableExplicitGC`, `-XX:+DisableAttachMechanism` (922-934). B0 needs `LaunchService.EnsureSecurityJvmArguments` (`TheLadsLauncher/Services/LaunchService.cs:522`) applied for 26.4, as a harness change.

## 5. Kill switches

Pattern: one `static final` read once, default on, property `lads.<camelName>` (up to 40 chars so EXTRA_JVM accepts it).
- `V/feature/HudTexture.java:44`: `ENABLED = Boolean.parseBoolean(System.getProperty("lads.hudTexture", "true"))`
- `C/perf/FlushBatching.java:19`: `PROPERTY_ON = !"false".equalsIgnoreCase(System.getProperty("lads.flushBatch"))`
- `V/mcopt/frame/FrameMixinPlugin.java:15-16`: `lads.particleNoBox`, `lads.entityCullFast` at mixin-plugin level (off = mixin not applied; best for zero-cost A/B)

Others: `lads.xaeroSlice` (`V/mcopt/xaero/XaeroSlice.java:15-16`), `lads.onePacer` (`V/mcopt/pace/FrameCap.java:16`), `lads.reflex` (`V/mcopt/reflex/ReflexMixinPlugin.java:16-18`), `lads.memoryGuard` (`C/perf/MemoryGuard.java:29`), `lads.playerlod` with auto step-aside (`C/perf/PlayerLod.java:44`).

## 6. Open questions / verify in game

1. Syntax on 26.4: `random_tick_speed`, `mob_drops`, sign/item-frame/item NBT, `place structure`, command-block enablement, `/tick freeze`.
2. Does `LADS_SHOWCASE_WINDOW` + `NO_RESIZE` give a real 1920x1080 framebuffer on Legion (and what is Legion's scaling)?
3. Dynamic FPS: is `LADS_VERIFY_FOCUS=1` enough? Exact module name for `module ... off` not checked.
4. Where the sandbox `saves` folder really is (it is a link into the harness shared root): needed by the unzip step.
5. "Launcher default settings": which render distance, simulation distance, heap and GC flags define B0? 12 / 8 / 4096 above are assumptions. The launcher's fallback heap is 4096 MB (`LaunchService.cs:196`).
6. "All HUD modules on" and "chat open": need a module iteration in Java and a `ChatScreen` opened by the scene; chat open may block movement keys only, confirm no effect on the other steps.
7. Fake players: capes, cosmetics and name tags need skin/cape data; does the cosmetics layer apply to unknown UUIDs?
8. Noise check before trusting +20 %: run B0 three times, require median fps spread under about 3 % per scene.
9. PresentMon 2.x beside the run on Legion (PLAN.md): needs elevation, verify.
