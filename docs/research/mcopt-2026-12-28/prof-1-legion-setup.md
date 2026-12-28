# P1 profiling rig: arash-legion, S1 / S2 / S3 on 26.4

Job: inbox job `mcopt-p1-run`, PC arash-legion, started 15:18:37 on 2026-12-28. Results: `F:\LadsQA\work\mcopt\p1\out\`.

## What runs
Local copies of all scripts: `C:\Users\Administrator\lads-qa-ab\mcopt\` (`p1-capture.ps1`, `p1-build.ps1`, `p1-run.ps1`, `p1mod\`).
1. `p1-capture.ps1` (finished): real launcher (copy of `C:\LadsDev\app`, 1.17.42) installs and starts 26.4 in its own data folder; its java command line is saved.
2. `p1-run.ps1`: starts java with that same command line plus the flags below. Order: `warmup` (no JFR), `s1-nojfr` (control, no JFR), `s1-1..3` (JFR), `s23` (S2 then S3 in one process), then `jfr summary` and `jfr view` text files next to each `.jfr`.
3. Driver mod `mcoptprof` (extra jar in `mods` during the run): times by code, no mouse or keyboard.
   - S1: `sinceJvmStart` = JVM start to first frame with the title screen and no loading overlay; exits 5 s later. JVM start is slightly later than process start (use `processStart` in summary.txt for the exact gap).
   - S2: new world, seed 20261228, creative then spectator, normal difficulty, Y 150, RD 16, SD 8, 10 s settle, then +X at 64 blocks/s for 150 s (about 9600 blocks). Position is a function of time only, so the path is the same in every run.
   - S3: to title, wait for the server to stop, re-join, fly -X for 60 s (about 3840 blocks) from the saved position.

## Files in `out\`
- `summary.txt`: all headline numbers; last line `DONE`.
- `s1-1..3\startup.jfr` (JVM start to exit), `s23\s2.jfr` (create click to end of flight), `s23\s3.jfr` (join click to end of flight). JFR `profile` settings, stack depth 128.
- `s23\s2-frames.csv`, `s3-frames.csv` (every frame), `s23\seconds.csv` (fps, client/server X, client/server loaded chunks, average tick ms, heap MB).
- Per run: `gc.log` (GC + safepoints), `latest.log`, `events.log`, `stdout.log`, `stderr.log`.
- Chunks generated: `REGION afterS2 chunksOnDisk=` counts filled entries in the overworld region files. It includes partly generated border chunks, so it is an upper bound for full chunks.

## Limits, read before quoting numbers
- Everything runs from `F:`, a hard disk (C: had 27 GB free). The file cache is warm after the first runs. Disk-heavy numbers are not SSD numbers.
- Window is the launcher default (about 854x480), backend Vulkan, graphics "fancy": GPU load is light, FPS is mostly CPU side. Do not read it as 1080p FPS.
- Changed from shipped defaults: FPS cap and vsync off, `DynamicFPS` module off (it caps unfocused windows at 60), pause on lost focus off, SD 8 (default 12).
- 26 shipped mods. The owner's own install also has Iris and EuphoriaPatcher (28); a fresh install does not, so they are not in these runs.
- App is 1.17.42, not 1.17.43. The difference is a 1.21.1 Sunflower MC screen and version numbers, nothing for 26.4.
- Direct java start, so launcher time is not in S1. The 5 s before exit is in each S1 JFR.
- At 64 blocks/s generation cannot keep up: about 350 client chunks loaded early in S2, against roughly 1000 for a full RD 16 area. That is the intended worldgen load, but FPS is measured with a partly empty view.
- S2 and S3 are one run each: no spread known. `s1-nojfr` against `s1-1..3` shows the JFR cost at startup.

## JVM line used
Runtime: `F:\LadsQA\work\mcopt\p1\data\runtime\java-25\jdk-25.0.5.1+2\bin\java.exe`. `<gd>` = `F:\LadsQA\work\mcopt\p1\data\profiles\26.4`, `<n>` = `<gd>\versions\fabric-loader-0.20.1-26.4\natives`. Full line with class path: `F:\LadsQA\work\mcopt\p1\cmdline-redacted.txt`.

```
-XX:HeapDumpPath=MojangTricksIntelDriversForPerformance_javaw.exe_minecraft.exe.heapdump -XX:StackShadowPages=32 --enable-native-access=ALL-UNNAMED --add-exports java.base/jdk.internal.misc=ALL-UNNAMED -Djava.library.path=<n>/java -Djna.tmpdir=<n>/jna -Dorg.lwjgl.system.SharedLibraryExtractPath=<n>/lwjgl -Dio.netty.native.workdir=<n>/netty -Dminecraft.launcher.brand=minecraft-launcher -Dminecraft.launcher.version=2 -cp <cp> -XX:+UnlockDiagnosticVMOptions -XX:-UseBASE64Intrinsics "-DFabricMcEmu= net.minecraft.client.main.Main " -XX:+UnlockExperimentalVMOptions -XX:+UseG1GC -XX:G1NewSizePercent=20 -XX:G1ReservePercent=20 -XX:MaxGCPauseMillis=50 -XX:G1HeapRegionSize=16M -Dlog4j2.formatMsgNoLookups=true -XX:+DisableExplicitGC -XX:+DisableAttachMechanism -XX:+IgnoreUnrecognizedVMOptions -XX:+ParallelRefProcEnabled -XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40 -XX:ReservedCodeCacheSize=512m -XX:-UsePerfData -XX:+UseCompactObjectHeaders -Doshi.os.windows.eventlog= -javaagent:F:\LadsQA\work\mcopt\p1\app\boost\lads-boost.jar -Dlads.boost.dir=<gd>\.lads-boost -Dlads.boost.gameDir=<gd> "-XX:OnError=\"F:\LadsQA\work\mcopt\p1\app\TheLadsLauncher.exe\" --game-crashed" -Xmx6144m -Xms2048m -Dlog4j.configurationFile=<gd>\assets\log_configs\client-1.21.2.xml
```
Added for the rig: `-Dmcopt.mode=s1|s23 -Dmcopt.out=<run folder> -XX:FlightRecorderOptions=stackdepth=128 -Xlog:gc*,safepoint:file=gc.log:uptime,level,tags:filecount=0`, and for S1 `-XX:StartFlightRecording=filename=<run folder>\startup.jfr,settings=profile,dumponexit=true`.
Main class and game args: `net.fabricmc.loader.impl.launch.knot.KnotClient --username TestPlayer --version fabric-loader-0.20.1-26.4 --gameDir <gd> --assetsDir <gd>\assets --assetIndex 36 --accessToken <redacted> --versionType release`.

## Check and pull (PowerShell on arash-hp)
```
$pc="C:/Users/Administrator/.ai-hub/bin-rust/pc.exe"
& $pc arash-legion run "gc F:\LadsQA\work\mcopt\p1\out\summary.txt -tail 1"     # DONE = finished
& $pc arash-legion run "gc F:\LadsQA\work\mcopt\p1\out\summary.txt"             # all numbers
& $pc arash-legion run "gci F:\LadsQA\work\mcopt\p1\out -Recurse -File | select Length,FullName"
```

## Created on arash-legion (for cleanup)
- Folder `F:\LadsQA\work\mcopt\p1\` (`app`, `data`, `global`, `mod`, `out`, scripts, `cmdline.txt`). `data` may hold junctions made by the launcher: check before a recursive delete.
- `cmdline.txt` holds the offline test profile's token argument (no real account); use `cmdline-redacted.txt` for sharing.
- `C:\LadsQA\out\mcopt-p1-capture.*`, `mcopt-p1-run.*` and `C:\LadsQA\done\mcopt-p1-*.ps1`.
- Processes: one `java.exe` with `mcopt\p1` in its command line, only while the job runs. No scheduled tasks, no ports.
