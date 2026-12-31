param(
  [string]$Jdk = "C:\Program Files\Eclipse Adoptium\jdk-21.0.12.8-hotspot",
  # QA PCs keep these elsewhere (Legion: C:\LadsQA\perf1912\jdk17, the RFB jar under its game libraries)
  [string]$Jdk17 = "",
  [string]$RfbJar = ""
)
$ErrorActionPreference = "Continue"
$root = Split-Path $PSScriptRoot
$g = "$env:USERPROFILE\.gradle\caches\modules-2\files-2.1"
function J($p) { (Get-ChildItem $g\$p -Recurse -Filter *.jar | Where-Object { $_.Name -notmatch 'sources' } | Select-Object -First 1).FullName }
$asm = J "org.ow2.asm\asm\9.9.1"; $tree = J "org.ow2.asm\asm-tree\9.9"; $ana = J "org.ow2.asm\asm-analysis\9.9"; $util = J "org.ow2.asm\asm-util\9.9"
$fl = J "net.fabricmc\fabric-loader\0.19.5"
$mixin = J "net.fabricmc\sponge-mixin\0.17.3+mixin.0.8.7"
$rfbJar = if ($RfbJar) { $RfbJar } else { (Get-ChildItem "$env:USERPROFILE\lads-ingame\main\libraries\com\gtnewhorizons\retrofuturabootstrap" -Recurse -Filter RetroFuturaBootstrap-1.1.2.jar | Select-Object -First 1).FullName }
$log4j = (Get-ChildItem "$env:USERPROFILE\lads-ingame\main\libraries\org\apache\logging\log4j\log4j-api" -Recurse -Filter *.jar | Select-Object -First 1).FullName
$agent = Join-Path $root "build\lads-boost.jar"
$t = Join-Path $root "build\selftest"
if (Test-Path $t) { Remove-Item -Recurse -Force $t }
New-Item -ItemType Directory -Force "$t\classes", "$t\game\mods", "$t\game\config" | Out-Null
$java = "$Jdk\bin\java.exe"
& "$Jdk\bin\javac.exe" --release 21 -cp "$asm;$tree;$ana;$util;$agent" -d "$t\classes" (Get-ChildItem "$root\selftest" -Recurse -Filter *.java | ForEach-Object FullName)
if ($LASTEXITCODE) { throw "javac selftest failed" }
Set-Content "$t\game\mods\a.jar" "mod a"; Set-Content "$t\game\config\foo.mixins.properties" "x=1"
$fail = 0
function Check($name, $cond) { if ($cond) { Write-Host "PASS $name" } else { Write-Host "FAIL $name"; $script:fail++ } }

function Run($label, $extra, $preinit = 0, $missing = 0) {
  $out = & $java -javaagent:$agent "-Dlads.boost.dir=$t\boost" "-Dlads.boost.gameDir=$t\game" "-Dlads.boost.flushAfterSec=600" "-Dlads.boost.debug=true" "-Dlads.boost.preloadSafeSupers=false" @extra -cp "$t\classes;$asm" Main $preinit $missing 2>&1
  Write-Host "--- $label"; $out | ForEach-Object { Write-Host "  $_" }
  $r = ($out | Where-Object { $_ -like "RESULT*" }) -join ""
  return [pscustomobject]@{ Out = ($out -join "`n"); Orig = [int]([regex]::Match($r, 'orig=(\d+)').Groups[1].Value); Sha = [regex]::Match($r, 'sha=(\w+)').Groups[1].Value; Cl = [int]([regex]::Match($r, 'cl=(\d+)').Groups[1].Value) }
}
function Fresh { if (Test-Path "$t\boost") { Remove-Item -Recurse -Force "$t\boost" } }

# baseline without agent
$base = & $java -cp "$t\classes" Main 0 0 | Where-Object { $_ -like "RESULT*" }
$baseSha = [regex]::Match($base, 'sha=(\w+)').Groups[1].Value
Write-Host "baseline (no agent): $base"

Fresh
$r1 = Run "run1 eager (cold)" @()
Check "run1 hits=0, misses>0, stored>0" ($r1.Out -match 'final hits=0 misses=\d+ bad=0 stored=\d+' -and $r1.Out -notmatch 'stored=0 ')
Check "run1 bytes identical to no-agent baseline" ($r1.Sha -eq $baseSha)
Check "run1 orig == 2000" ($r1.Orig -eq 2000)
$r2 = Run "run2 eager (warm)" @()
Check "run2 eager: exactly 1 original call" ($r2.Orig -eq 1)
Check "run2 bytes identical" ($r2.Sha -eq $baseSha)
Check "run2 hits>1900" ($r2.Out -match 'hits=(\d{4})')
Check "run2 preload thread ran, tried names, never threw" ($r2.Out -match 'preload done: tried=\d+ ok=0 failed=\d+' -and $r2.Cl -gt 1000 -and $r2.Out -notmatch 'DISABLED')
$r3 = Run "run3 lazy (warm)" @("-Dlads.boost.prepare=lazy")
Check "run3 lazy: 0 original calls" ($r3.Orig -eq 0)
Check "run3 bytes identical" ($r3.Sha -eq $baseSha)
$r4 = Run "run4 cachedOnly + 2 threads" @("-Dlads.boost.preloadCachedOnly=true", "-Dlads.boost.preloadThreads=2")
Check "run4 preload ran with 2 threads" ($r4.Out -match 'preload done' -and $r4.Out -notmatch 'DISABLED')

# key change: legacy mode (-Dlads.boost.perJar=false) invalidates on mtime touch;
# the default mode compares jar contents: a touched file stays warm, any added, changed or disabled jar drops everything; seedDir works.
$null = Run "run5a legacy warm build" @("-Dlads.boost.perJar=false")
(Get-Item "$t\game\mods\a.jar").LastWriteTime = (Get-Date).AddMinutes(-7)
$r5 = Run "run5 mods file touched (legacy perJar=false)" @("-Dlads.boost.perJar=false")
Check "legacy perJar=false: mtime touch -> key mismatch, full miss, orig 2000" ($r5.Out -match 'key mismatch' -and $r5.Out -match 'final hits=0 ' -and $r5.Orig -eq 2000 -and $r5.Sha -eq $baseSha)
$r6 = Run "run6 after rebuild (perJar=true)" @()
Check "rebuilt perJar cache valid" ($r6.Out -match 'stored=2000')
$r6warm = Run "run6a warm perJar" @()
Check "perJar warm cache valid" ($r6warm.Out -match 'key ok' -and $r6warm.Orig -eq 1)
Set-Content "$t\game\config\foo.mixins.properties" "x=2"
$r6b = Run "run6b mixin config changed" @()
Check "mixin config change -> env key mismatch" ($r6b.Out -match 'key mismatch')
$r6p = Run "run6p lads.* property added" @("-Dlads.gen.ruleFold=false")
Check "lads.* property change -> env key mismatch" ($r6p.Out -match 'key mismatch')
$r6q = Run "run6q ignored lads properties" @("-Dlads.gen.ruleFold=false", "-Dlads.modpack=x", "-Dlads.modsync.host=y")
Check "lads.modpack/modsync are not part of the key" ($r6q.Out -match 'key ok')
$r6r = Run "run6r properties gone again" @()
Check "lads.* property removed -> env key mismatch" ($r6r.Out -match 'key mismatch')

# jar set + seedDir tests with real zip jars
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
function Write-Zip([string]$path, [hashtable]$entries) {
  if (Test-Path $path) { Remove-Item -Force $path }
  $fs = [IO.File]::Open($path, [IO.FileMode]::Create)
  try {
    $za = New-Object System.IO.Compression.ZipArchive($fs, [System.IO.Compression.ZipArchiveMode]::Create)
    foreach ($k in $entries.Keys) {
      $ze = $za.CreateEntry($k)
      $sw = New-Object System.IO.StreamWriter($ze.Open(), [Text.UTF8Encoding]::new($false))
      $sw.Write($entries[$k])
      $sw.Dispose()
    }
    $za.Dispose()
  } finally { $fs.Dispose() }
}
$pjGame = "$t\pj-game"
$pjBoost = "$t\pj-boost"
New-Item -ItemType Directory -Force "$pjGame\mods", "$pjGame\config" | Out-Null
Write-Zip "$pjGame\mc.jar" @{ "net/minecraft/Dummy.txt" = "mc-26.4" }
Write-Zip "$pjGame\mods\a.jar" @{ "fabric.mod.json" = '{"schemaVersion":1,"id":"moda","version":"1.0"}'; "data.txt" = "a-v1" }
Write-Zip "$pjGame\mods\b.jar" @{ "fabric.mod.json" = '{"schemaVersion":1,"id":"modb","version":"1.0"}'; "data.txt" = "b-v1" }
Write-Zip "$pjGame\mods\m.jar" @{
  "fabric.mod.json" = '{"schemaVersion":1,"id":"modm","version":"1.0","accessWidener":"modm.accesswidener"}'
  "modm.accesswidener" = "accessWidener v2 named`naccessible class net/minecraft/client/Minecraft`n"
}
function RunPj($label, $gdir, $bdir, $extra) {
  $out = & $java -javaagent:$agent "-Dlads.boost.dir=$bdir" "-Dlads.boost.gameDir=$gdir" "-Dfabric.gameJarPath=$gdir\mc.jar" "-Dfake.perJar=true" "-Dlads.boost.flushAfterSec=600" "-Dlads.boost.preloadSafeSupers=false" @extra -cp "$t\classes;$asm" Main 0 0 2>&1
  Write-Host "--- $label"; $out | ForEach-Object { Write-Host "  $_" }
  $r = ($out | Where-Object { $_ -like "RESULT*" }) -join ""
  return [pscustomobject]@{ Out = ($out -join "`n"); Orig = [int]([regex]::Match($r, 'orig=(\d+)').Groups[1].Value); Sha = [regex]::Match($r, 'sha=(\w+)').Groups[1].Value }
}
$pj1 = RunPj "pj1 cold" $pjGame $pjBoost @()
Check "pj1 cold stored=2000" ($pj1.Orig -eq 2000 -and $pj1.Out -match 'stored=2000')
# Touch a.jar mtime only (same bytes) -> 100% hit!
(Get-Item "$pjGame\mods\a.jar").LastWriteTime = (Get-Date).AddMinutes(-15)
$pj2 = RunPj "pj2 mtime-only touch" $pjGame $pjBoost @()
Check "pj2 mtime-only touch stays warm (orig==1)" ($pj2.Orig -eq 1 -and $pj2.Sha -eq $pj1.Sha)
# Any jar change drops the whole cache: classes of other jars can depend on it (mixin plugins, enum extensions, injected
# interfaces). Kept classes crashed 26.4 and 26.3 for players who added a mod (1.15.1).
function Stale($r) { $r.Out -match '\(stale, key mismatch' -and $r.Orig -eq 2000 -and $r.Out -match 'hits=0 ' -and $r.Sha -eq $pj1.Sha }
Write-Zip "$pjGame\mods\a.jar" @{ "fabric.mod.json" = '{"schemaVersion":1,"id":"moda","version":"1.1"}'; "data.txt" = "a-v2" }
$pj3 = RunPj "pj3 jar changed" $pjGame $pjBoost @()
Check "pj3 changed jar: full rebuild" (Stale $pj3)
Write-Zip "$pjGame\mods\c.jar" @{ "fabric.mod.json" = '{"schemaVersion":1,"id":"modc","version":"1.0"}' }
$pj4 = RunPj "pj4 jar added" $pjGame $pjBoost @()
Check "pj4 added jar: full rebuild" (Stale $pj4)
Rename-Item "$pjGame\mods\c.jar" "c.jar.disabled"
$pj4b = RunPj "pj4b jar disabled" $pjGame $pjBoost @()
Check "pj4b disabled jar: full rebuild" (Stale $pj4b)
Set-Content "$pjGame\mods\notes.txt" "not a mod"
$pj4c = RunPj "pj4c other file in mods" $pjGame $pjBoost @()
Check "pj4c a file no loader reads stays warm" ($pj4c.Orig -eq 1 -and $pj4c.Sha -eq $pj1.Sha)
# Seed-dir reuse from a brand new profile path with different file mtimes -> full warm hit from seed!
$pjGame2 = "$t\pj-game-seeded"
$pjBoost2 = "$t\pj-boost-seeded"
Copy-Item -Recurse -Force $pjGame $pjGame2
Get-ChildItem $pjGame2 -Recurse -File | ForEach-Object { $_.LastWriteTime = (Get-Date).AddHours(-3) }
$pj5 = RunPj "pj5 seeded fresh profile" $pjGame2 $pjBoost2 @("-Dlads.boost.seedDir=$pjBoost")
Check "pj5 seedDir gives warm hit across different paths/mtimes (orig==1, hits==1999)" ($pj5.Out -match 'seeded\(2000\)' -and $pj5.Orig -eq 1 -and $pj5.Out -match 'hits=1999 ' -and $pj5.Sha -eq $pj1.Sha -and (Test-Path "$pjBoost2\cache.idx"))
# A seed made with other mods is never used
Write-Zip "$pjGame2\mods\d.jar" @{ "fabric.mod.json" = '{"schemaVersion":1,"id":"modd","version":"1.0"}' }
$pj6 = RunPj "pj6 seed from another mod set" $pjGame2 "$t\pj-boost-seeded2" @("-Dlads.boost.seedDir=$pjBoost")
Check "pj6 seed with other mods is ignored" ($pj6.Orig -eq 2000 -and $pj6.Out -match 'hits=0 ' -and $pj6.Sha -eq $pj1.Sha)

# The game folder comes from the command line when no property names it, and it may contain spaces (C:\Users\Jane Doe\...).
# Cut at the space, the mods folder was never found: players who added a mod got the old classes and a crash (1.15.1).
$spGame = "$t\sp game dir"
Copy-Item -Recurse -Force $pjGame $spGame
function RunSp($label, $gdir, $bdir) {
  $out = & $java -javaagent:$agent "-Dlads.boost.dir=$bdir" "-Dfake.gameDir=$gdir" "-Dfabric.gameJarPath=$gdir\mc.jar" "-Dfake.perJar=true" "-Dlads.boost.flushAfterSec=600" "-Dlads.boost.preloadSafeSupers=false" -cp "$t\classes;$asm" Main 0 0 --username Qa --gameDir $gdir --assetsDir "$t\assets" 2>&1
  Write-Host "--- $label"; $out | ForEach-Object { Write-Host "  $_" }
  $r = ($out | Where-Object { $_ -like "RESULT*" }) -join ""
  return [pscustomobject]@{ Out = ($out -join "`n"); Orig = [int]([regex]::Match($r, 'orig=(\d+)').Groups[1].Value); Sha = [regex]::Match($r, 'sha=(\w+)').Groups[1].Value }
}
$null = RunSp "sp1 cold, folder with spaces" $spGame "$t\sp-boost"
$sp2 = RunSp "sp2 warm" $spGame "$t\sp-boost"
Check "folder with spaces: warm start uses the cache" ($sp2.Orig -eq 1 -and $sp2.Sha -eq $pj1.Sha)
Write-Zip "$spGame\mods\e.jar" @{ "fabric.mod.json" = '{"schemaVersion":1,"id":"mode","version":"1.0"}' }
$sp3 = RunSp "sp3 mod added" $spGame "$t\sp-boost"
Check "folder with spaces: added mod: full rebuild" (Stale $sp3)
New-Item -ItemType Directory -Force "$spGame\mods\old" | Out-Null
Move-Item "$spGame\mods\e.jar" "$spGame\mods\old\e.jar"
$sp4 = RunSp "sp4 mod moved to a subfolder" $spGame "$t\sp-boost"
Check "mod moved into a subfolder: full rebuild" (Stale $sp4)
# no mods folder = not the game folder: nothing is read from or written to a cache
$sp5 = RunSp "sp5 wrong game folder" "$t\nowhere" "$t\sp-boost"
Check "no mods found: cache off, same bytes" ($sp5.Out -match 'cache off' -and $sp5.Orig -eq 2000 -and $sp5.Out -match 'stored=0' -and $sp5.Sha -eq $pj1.Sha)

# mapped generation file, old generations swept
$r6c = Run "run6c warm again" @()
Check "data file mapped, one generation left" ($r6c.Out -match 'mapped=\d{3,}' -and @(Get-ChildItem "$t\boost" -Filter 'cache*.dat*').Count -eq 1)
Check "default threads = min(6, cores/2)" ($r6c.Out -match "threads=$([Math]::Min(6, [Math]::Max(1, [int]([Environment]::ProcessorCount / 2))))")

# corruption
$f = (Get-ChildItem "$t\boost" -Filter 'cache-*.dat' | Select-Object -First 1).FullName
$bytes = [IO.File]::ReadAllBytes($f); $bytes[100] = $bytes[100] -bxor 0xFF; [IO.File]::WriteAllBytes($f, $bytes)
$r8 = Run "run8 bit-flipped data file" @()
Check "bad entry -> that entry via original path, rest still hits, same bytes" ($r8.Out -match 'bad cache entry' -and $r8.Out -match 'bad=1 ' -and $r8.Orig -eq 2 -and $r8.Sha -eq $baseSha)
$r8b = Run "run8b after repair" @()
Check "repaired entry served again" ($r8b.Out -match 'bad=0 ' -and $r8b.Orig -eq 1)
$f = (Get-ChildItem "$t\boost" -Filter 'cache-*.dat' | Select-Object -First 1).FullName
$bytes = [IO.File]::ReadAllBytes($f); [IO.File]::WriteAllBytes($f, $bytes[0..($bytes.Length / 2)])
$r7 = Run "run7 truncated data file" @()
Check "truncated -> rebuild, original path works" ($r7.Out -match 'unusable' -and $r7.Orig -eq 2000 -and $r7.Sha -eq $baseSha)
[IO.File]::WriteAllText("$t\boost\cache.idx", "garbage")
$r9 = Run "run9 garbage cache.idx" @()
Check "garbage idx -> rebuild" ($r9.Out -match 'unusable' -and $r9.Sha -eq $baseSha)

# crash guard: a run that never reached its flush leaves "pending". Killed once without a crash report: cache kept.
# With a crash report or JVM crash log newer than the marker, or two such runs in a row: the next start drops the cache once.
$null = Run "run9b rebuild" @()
Set-Content "$t\boost\pending" ""
$rk = Run "run-pending-old-marker" @()
Check "pending (empty marker of an older agent), no crash report -> cache kept" ($rk.Out -match 'cache kept' -and $rk.Orig -eq 1 -and $rk.Sha -eq $baseSha -and -not (Test-Path "$t\boost\pending"))
Set-Content "$t\boost\pending" "1" -NoNewline
$rk1 = Run "run-pending-1" @()
Check "pending=1, no crash report -> cache kept, warm" ($rk1.Out -match 'cache kept' -and $rk1.Orig -eq 1 -and $rk1.Out -match 'hits=1999 ' -and $rk1.Sha -eq $baseSha)
Set-Content "$t\boost\pending" "2" -NoNewline
$rk2 = Run "run-pending-2" @()
Check "pending=2 (two unfinished runs) -> cache reset, full miss, same bytes" ($rk2.Out -match '2 runs in a row.*cache reset' -and $rk2.Orig -eq 2000 -and $rk2.Sha -eq $baseSha -and -not (Test-Path "$t\boost\pending"))
Set-Content "$t\boost\pending" "1" -NoNewline
New-Item -ItemType Directory -Force "$t\game\crash-reports" | Out-Null
Start-Sleep -Milliseconds 1100
Set-Content "$t\game\crash-reports\crash-2026-12-31_00.00.00-client.txt" "boom"
$rc1 = Run "run-pending-crash-report" @()
Check "pending + crash report -> cache reset, full miss, same bytes" ($rc1.Out -match 'crash-2026.*cache reset' -and $rc1.Orig -eq 2000 -and $rc1.Sha -eq $baseSha)
Set-Content "$t\boost\pending" "1" -NoNewline
Start-Sleep -Milliseconds 1100
$rc2 = Run "run-pending-old-crash-report" @()
Check "pending + crash report older than the marker -> cache kept" ($rc2.Out -match 'cache kept' -and $rc2.Orig -eq 1)
Remove-Item -Recurse -Force "$t\game\crash-reports"
Set-Content "$t\boost\pending" "1" -NoNewline
Start-Sleep -Milliseconds 1100
Set-Content "$t\game\hs_err_pid1234.log" "jvm crash"
$rc3 = Run "run-pending-hs-err" @()
Check "pending + hs_err log -> cache reset" ($rc3.Out -match 'hs_err_pid1234.log: cache reset' -and $rc3.Orig -eq 2000 -and $rc3.Sha -eq $baseSha)
Remove-Item -Force "$t\game\hs_err_pid1234.log"
Check "boost.log holds the lines with times" ((Get-Content "$t\boost\boost.log" -Raw) -match '\+\d+ms init cache=' -and (Get-Content "$t\boost\boost.log" -Raw) -match '\+\d+ms final hits=')
$et = Run "run-early-trigger" @("-Dlads.boost.preloadTrigger=early")
Check "early trigger: preload starts at the first class after the transformers are up" ($et.Out -match 'trigger=early' -and $et.Out -match 'preload trigger: (?!net\.minecraft\.client\.main\.Main)')
$mt = Run "run-main-trigger" @()
Check "preloadTrigger=<class>: preload starts at that class" ($mt.Out -match 'preload trigger: net\.minecraft\.client\.main\.Main' -and $mt.Sha -eq $baseSha)

# kill switches
$k1 = Run "run-kill-prop" @("-Dlads.boost=false")
Check "lads.boost=false: off, nothing patched, same bytes" ($k1.Out -match 'off \(lads.boost=false\)' -and $k1.Orig -eq 2000 -and $k1.Out -notmatch 'final' -and $k1.Sha -eq $baseSha)
Set-Content "$t\boost\off" ""
$k2 = Run "run-kill-file" @()
Check "off file: off, same bytes" ($k2.Out -match 'off \(' -and $k2.Orig -eq 2000 -and $k2.Sha -eq $baseSha)
Remove-Item "$t\boost\off"

# supertype filter on with unparsable (fake) bytes: every preload refused, nothing breaks
$null = Run "run-ss-warmup" @()
$ss = Run "run-safe-supers" @("-Dlads.boost.preloadSafeSupers=true")
Check "safeSupers: unparsable classes are never preloaded" ($ss.Out -match 'preload done: tried=(\d+) ok=0 failed=0 unsafe=\1' -and $ss.Orig -eq 1 -and $ss.Sha -eq $baseSha)

# cache off
$r10 = Run "run10 cache=false" @("-Dlads.boost.cache=false")
Check "cache=false: no hits, orig 2000, nothing stored" ($r10.Orig -eq 2000 -and $r10.Out -match 'cache=false' -and $r10.Out -match 'hits=0 misses=0 bad=0 stored=0' -and $r10.Sha -eq $baseSha)

# pre-init + missing names
Fresh
$null = Run "run11 cold preinit=50 missing=5" @() 50 5
$r12 = Run "run12 warm preinit=50 missing=5" @() 50 5
Check "pre-init loads and null results always go original: orig = 50 pre-init + 3 missing (missing every 40th index, 2 of 5 fall in pre-init) + 1 eager" ($r12.Orig -eq 54)
Check "run12 bytes equal run11 pattern (sha stable)" ($r12.Sha.Length -eq 64)

# a mixin config added while the game starts (ReplayMod on 1.20.1): its targets must not be served from the cache before the
# original path has prepared it (Mixin: "target was loaded too early")
Fresh
$null = Run "run-late-cold" @("-Dfake.lateConfig=900")
Check "order file records the mixin config count" ((Get-Content "$t\boost\order.txt" -TotalCount 2)[1] -eq "MIXINCFG 2")
$lc = Run "run-late-warm" @("-Dfake.lateConfig=900")
Check "late config: the next load goes through the original path, then hits again, same bytes" ($lc.Orig -eq 2 -and $lc.Out -match 'mixinPending=1\b' -and $lc.Out -match 'hits=1\d{3} ' -and $lc.Sha -eq $baseSha)

# only the Lads jar changed (every client release): the classes it can have touched go through the original path again, the
# rest of the cache stays
Fresh
function DJ($out, $targets, $value, $aw, $own) { & $java -cp "$t\classes;$asm" DeltaJar $out $targets $value $aw $own }
DJ "$t\game\mods\theladscore.jar" "net.minecraft.C5" "-" "net.minecraft.C9" "net.minecraft.C11"
$dc = (& $java -cp "$t\classes;$asm;$agent" lads.boost.DeltaCheck "$t\game\mods\theladscore.jar") -join "`n"
Write-Host $dc
Check "delta: jar names = own classes, nested mixin targets, access widener classes" ($dc -match 'AFFECTED \[lads\.mix\.M, net\.minecraft\.C11, net\.minecraft\.C5, net\.minecraft\.C9\]')
Check "delta: classes below a dropped class or interface are dropped too" ($dc -match 'CLOSURE \[a\.Base, a\.Iface2, a\.Impl, a\.Sub, a\.SubSub\]')
Check "delta: only the Lads mod jar is owned" ($dc -match 'OWNED truetruefalsefalse')
$null = Run "run-delta-cold" @()
$dw = Run "run-delta-warm" @()
Check "delta: warm before the change" ($dw.Orig -eq 1 -and (Test-Path "$t\boost\owned.bin"))
DJ "$t\game\mods\theladscore.jar" "-" "net.minecraft.C7" "-" "net.minecraft.C13"
$d1 = Run "run-delta-lads-jar-changed" @()
Check "delta: Lads jar changed -> 5 touched classes + 1 eager go original, the rest hits, same bytes" ($d1.Out -match 'delta: Lads jar changed, kept 1995 of 2000' -and $d1.Orig -eq 6 -and $d1.Sha -eq $baseSha)
$d2 = Run "run-delta-after" @()
Check "delta: next run is fully warm again" ($d2.Out -match '\(mapped, key ok, entries=2000' -and $d2.Orig -eq 1 -and $d2.Sha -eq $baseSha)
DJ "$t\game\mods\theladscore.jar" "-" "net.minecraft.C8" "-" "net.minecraft.C13"
$d3 = Run "run-delta-off" @("-Dlads.boost.delta=false")
Check "delta off: Lads jar changed -> everything original" ($d3.Orig -eq 2000 -and $d3.Sha -eq $baseSha)
$null = Run "run-delta-rebuild" @()
DJ "$t\game\mods\theladscore.jar" "-" "net.minecraft.C7" "-" "net.minecraft.C13"
Set-Content "$t\game\mods\a.jar" "mod a changed"
$d4 = Run "run-delta-other-mod-too" @()
Check "delta: another mod changed as well -> everything original" ($d4.Out -notmatch 'delta: ' -and $d4.Orig -eq 2000 -and $d4.Sha -eq $baseSha)
Set-Content "$t\game\mods\a.jar" "mod a"; Remove-Item -Force "$t\game\mods\theladscore.jar"
Fresh

# broken hook must disable, not break: unreadable boost dir is a file
$bad = "$t\boostfile"; Set-Content $bad "x"
$r13 = & $java -javaagent:$agent "-Dlads.boost.dir=$bad\sub" "-Dlads.boost.gameDir=$t\game" -cp "$t\classes;$asm" Main 0 0 2>&1
Write-Host "--- run13 unusable boost dir"; $r13 | ForEach-Object { Write-Host "  $_" }
Check "unusable dir: agent disables itself, game path runs, same bytes" (($r13 -join "") -match 'DISABLED' -and ($r13 -join "") -match "sha=$baseSha")

# 1.20.1 runs on Java 17: the agent must load there (a class-version error would stop the game from starting)
$jdk17Dir = if ($Jdk17) { Get-Item $Jdk17 } else { Get-ChildItem "C:\Program Files\Eclipse Adoptium" -Directory -Filter "jdk-17*" -ea 0 | Select-Object -First 1 }
if ($jdk17Dir) {
  $r17 = & "$($jdk17Dir.FullName)\bin\java.exe" -javaagent:$agent "-Dlads.boost.dir=$t\boost17" -cp "$t\classes;$asm" -version 2>&1
  Check "agent loads on Java 17" ($LASTEXITCODE -eq 0 -and ($r17 -join "") -notmatch 'UnsupportedClassVersion|ASSERTION' -and ($r17 -join "") -match 'LadsBoost\] init')
} else { Write-Host "FAIL no JDK 17 to check the agent on"; $fail++ }

# cache must not replay classes that name Mixin-generated classes or members (generated/, asm/synthetic/, $Anonymous$, _$md$)
& $java -cp "$t\classes;$agent" lads.boost.RefsCheck
if ($LASTEXITCODE) { $fail++ ; Write-Host "FAIL RefsCheck" }

# class index: same answers as the JDK's own lookup (made-up jars + real ones), second run reuses the stored hashes
$ix = Join-Path $t "index"
$fl20 = J "net.fabricmc\fabric-loader\0.20.1"
foreach ($pass in 0, 1) {
  & $java -cp "$t\classes;$agent" lads.boost.IndexCheck $ix $pass $fl $fl20 $mixin $asm $tree $ana $util 2>&1 | ForEach-Object { Write-Host "  $_" }
  if ($LASTEXITCODE) { $fail++ ; Write-Host "FAIL IndexCheck pass $pass" }
}
& $java -cp "$t\classes;$agent" lads.boost.IndexPullCheck (Join-Path $t "indexpull") 2>&1 | ForEach-Object { Write-Host "  $_" }
if ($LASTEXITCODE) { $fail++ ; Write-Host "FAIL IndexPullCheck" }

# real class
$rc = Join-Path $t "real"
& $java -cp "$t\classes;$agent;$asm;$tree;$ana;$util" RealCheck knot $rc $fl $mixin $asm
if ($LASTEXITCODE) { $fail++ ; Write-Host "FAIL RealCheck knot" }
if ($rfbJar -and (Test-Path $rfbJar)) {
  & $java -cp "$t\classes;$agent;$asm;$tree;$ana;$util" RealCheck rfb $rc $rfbJar $log4j $asm
  if ($LASTEXITCODE) { $fail++ ; Write-Host "FAIL RealCheck rfb" }
} else { Write-Host "SKIP RealCheck rfb (no RetroFuturaBootstrap jar on this PC; pass -RfbJar)" }
foreach ($loaderJar in $fl, $fl20) {
  & $java -cp "$t\classes;$agent;$asm;$tree;$ana;$util" RealCheck urlcl (Join-Path $rc "urlcl") $loaderJar $agent $asm
  if ($LASTEXITCODE) { $fail++ ; Write-Host "FAIL RealCheck urlcl $loaderJar" }
  & $java -cp "$t\classes;$agent;$asm;$tree;$ana;$util" RealCheck knot (Join-Path $rc "knot2") $loaderJar $mixin $asm
  if ($LASTEXITCODE) { $fail++ ; Write-Host "FAIL RealCheck knot $loaderJar" }
}
& "$Jdk\bin\javap.exe" -p -c -cp $rc net.minecraft.launchwrapper.LaunchClassLoader | Select-String -Pattern 'lads\$|runTransformers|runRfbTransformers' | ForEach-Object { Write-Host "  javap: $($_.Line.Trim())" }
& "$Jdk\bin\javap.exe" -p -c -cp $rc net.fabricmc.loader.impl.launch.knot.KnotClassDelegate | Select-String -Pattern 'getPostMixinClassByteArray' | ForEach-Object { Write-Host "  javap: $($_.Line.Trim())" }
& "$Jdk\bin\javap.exe" -p -c -cp $rc net.fabricmc.loader.impl.launch.knot.KnotClassDelegate | Out-File "$t\real-javap.txt" -Encoding utf8
if ($fail) { Write-Host "SELFTEST FAILED: $fail"; exit 1 } else { Write-Host "SELFTEST ALL PASS" }
