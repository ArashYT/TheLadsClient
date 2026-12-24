# Runs the sweep and restarts the game after every crash/hang. Must run in the desktop session (drop a one-line .ps1 into
# C:\LadsQA\inbox that calls this). Status: <Root>\out\status.txt. Stop: create <Root>\out\stop.
#   -Source  a game dir whose mods/config/options.txt are tested (the sweep jar is added to the copy)
#   -Only    text file, one id or key per line (cobbledex:cobbledex_item, items:minecraft:bow, ...) for a quick re-check
param(
    [string]$Root = 'F:\LadsQA\work\rylqa\sweep',
    [string]$Source = 'F:\LadsQA\work\rel1173\lq\base\instances\arash-ryleigh-1.21.1-dev\minecraft',
    [string]$Run = 'full',
    [int]$Shards = 1,
    [string]$Heap = '6500m',
    [string]$Only = '',
    [string]$Phases = '',
    [string]$TickRate = '',
    [switch]$Resume,
    [string]$Java = 'F:\LadsQA\from-C\perf1912\jdk21\bin\java.exe',
    [string]$ArgsFile = 'F:\LadsQA\work\ryl\scripts\args.txt'
)
$ErrorActionPreference = 'Continue'
$out = "$Root\out\$Run"
$sweepJar = "$Root\ladsqa-sweep.jar"
if (-not (Test-Path $sweepJar)) { "missing $sweepJar"; exit 2 }
if (-not $Resume) { Remove-Item $out -Recurse -Force -EA 0 }
New-Item -ItemType Directory -Force $out, "$Root\tmp", "$Root\out" | Out-Null
Remove-Item "$Root\out\stop" -Force -EA 0
function Say([string]$t) { Add-Content "$out\watchdog.log" ("{0:HH:mm:ss} {1}" -f (Get-Date), $t); $t }
function FreeMB { [int]((Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory / 1KB) }

function Prepare($i) {
    $g = "$Root\inst\$Run-s$i"
    New-Item -ItemType Directory -Force "$g\mods" | Out-Null
    foreach ($d in 'mods', 'config', 'resourcepacks', 'shaderpacks') {
        if (Test-Path "$Source\$d") { robocopy "$Source\$d" "$g\$d" /MIR /NFL /NDL /NJH /NJS /NP /R:1 /W:1 | Out-Null }
    }
    Copy-Item $sweepJar "$g\mods\zz-ladsqa-sweep.jar" -Force
    if (-not $Resume) { Remove-Item "$g\ladsqa", "$g\saves", "$g\crash-reports", "$g\logs" -Recurse -Force -EA 0 }
    $set = [ordered]@{ soundCategory_master = '0.0'; fullscreen = 'false'; onboardAccessibility = 'false'; pauseOnLostFocus = 'false'
        enableVsync = 'false'; maxFps = '120'; renderDistance = '3'; simulationDistance = '5'; skipMultiplayerWarning = 'true'
        tutorialStep = 'none'; joinedFirstServer = 'true'; rawMouseInput = 'false' }
    $lines = @(Get-Content "$Source\options.txt" | Where-Object { -not $set.Contains(($_ -split ':')[0]) })
    foreach ($k in $set.Keys) { $lines += "${k}:$($set[$k])" }
    [IO.File]::WriteAllLines("$g\options.txt", [string[]]$lines)
    New-Item -ItemType Directory -Force "$g\ladsqa" | Out-Null
    return $g
}

function Launch($s) {
    $g = $s.dir
    Remove-Item "$g\saves\ladsqa-sweep" -Recurse -Force -EA 0     # a crasher left in the inventory must not come back
    Remove-Item "$g\ladsqa\finished" -Force -EA 0
    $a = (Get-Content $ArgsFile -Raw).Trim()
    $a = $a -replace '--gameDir \S+', "--gameDir $g" -replace '--username \S+', "--username QaSweep$($s.i)" `
        -replace '--uuid \S+', "--uuid 5b1d7c1a-1211-3f0a-9a51-0c2b6f9e121$($s.i)" `
        -replace '-XX:\+DisableAttachMechanism', '' -replace '-Xm[sx]\S+', ''
    $p = "-Dfabric.noGui=true -Xms1024m -Xmx$Heap -Djava.io.tmpdir=$Root\tmp -Dladsqa.sweep=1 -Dladsqa.shard=$($s.i)/$Shards"
    if ($Only) { $p += " -Dladsqa.only=$Only" }
    if ($Phases) { $p += " -Dladsqa.phases=$Phases" }
    if ($TickRate) { $p += " -Dladsqa.tickrate=$TickRate" }
    $s.launches++
    $s.started = Get-Date
    $s.badSize = if (Test-Path "$g\ladsqa\bad.txt") { (Get-Item "$g\ladsqa\bad.txt").Length } else { 0 }
    $s.proc = Start-Process $Java -ArgumentList "$p $a" -WorkingDirectory $g -PassThru `
        -RedirectStandardOutput "$out\s$($s.i)-stdout.log" -RedirectStandardError "$out\s$($s.i)-stderr.log"
    $null = $s.proc.Handle
    Say "shard $($s.i) launch $($s.launches) pid $($s.proc.Id) free=$(FreeMB)MB"
}

function LastStep($s) {
    $f = "$($s.dir)\ladsqa\progress.txt"
    if (-not (Test-Path $f) -or (Get-Item $f).LastWriteTime -lt $s.started) { return $null }
    $t = (Get-Content $f -Tail 1) -split "`t"
    return @{ key = $t[1]; step = $t[2]; at = (Get-Item $f).LastWriteTime }
}

function Collect($s, $kind, $last) {
    $g = $s.dir
    $key = 'startup'; $step = '-'
    if ($last) { $key = $last.key; $step = $last.step }
    $s.crashes++
    $d = "$out\crashes\s$($s.i)-$($s.crashes.ToString('000'))-$($key -replace '[^A-Za-z0-9_.#-]', '_')"
    New-Item -ItemType Directory -Force $d | Out-Null
    Set-Content "$d\info.txt" "key=$key`nstep=$step`nkind=$kind`ntime=$(Get-Date -f s)"
    Get-ChildItem "$g\crash-reports\*.txt" -EA 0 | Where-Object LastWriteTime -ge $s.started | Move-Item -Destination $d -Force
    Get-ChildItem "$g\hs_err_pid*.log" -EA 0 | Move-Item -Destination $d -Force
    if (Test-Path "$g\logs\latest.log") { Get-Content "$g\logs\latest.log" -Tail 400 | Set-Content "$d\latest-tail.log" }
    Get-Content "$out\s$($s.i)-stdout.log" -Tail 150 -EA 0 | Set-Content "$d\stdout-tail.log"
    Say "shard $($s.i) $kind at [$key] $step"
    # a batch crash: the culprit comes from the mod (bad.txt) or the crash report, else the batch is halved
    if ($key -like 'bulk:*') {
        $named = (Test-Path "$g\ladsqa\bad.txt") -and (Get-Item "$g\ladsqa\bad.txt").Length -gt $s.badSize
        $report = Get-ChildItem $d -Filter crash-*.txt | Select-Object -First 1
        if (-not $named -and $report) {
            $m = Select-String -Path $report.FullName -Pattern 'Item Type: ([a-z0-9_.-]+:[a-z0-9_./-]+)|Block: Block\{([a-z0-9_.-]+:[a-z0-9_./-]+)\}' | Select-Object -First 1
            if ($m) { $id = "$($m.Matches[0].Groups[1].Value)$($m.Matches[0].Groups[2].Value)"; Add-Content "$g\ladsqa\bad.txt" $id; $named = $true }
        }
        if (-not $named) { Add-Content "$g\ladsqa\split.txt" $key }
        $culprit = if ($named) { Get-Content "$g\ladsqa\bad.txt" -Tail 1 } else { '(halving)' }
        Add-Content "$d\info.txt" "culprit=$culprit"
        Add-Content "$out\skip.txt" "$key`t$kind`t$culprit"
        $s.startFails = 0
        return
    }
    if ($key -in 'startup', 'finished') { $s.startFails++ }
    else {
        Add-Content "$g\ladsqa\skip.txt" $key
        Add-Content "$out\skip.txt" "$key`t$kind`t$step"
        $s.startFails = 0
    }
}

$lock = "$env:USERPROFILE\lads-ingame.lock"
$w0 = Get-Date
while ($true) {
    try { New-Item -ItemType File -Path $lock -Value 't0d3230d5 pack sweep' -ErrorAction Stop | Out-Null; break } catch {}
    if (((Get-Date) - $w0).TotalMinutes -gt 45) { Say "lock busy: $(Get-Content $lock -EA 0)"; exit 5 }
    Start-Sleep 10
}
try {
    $list = @()
    for ($i = 0; $i -lt $Shards; $i++) {
        $list += @{ i = $i; dir = (Prepare $i); proc = $null; badSize = 0; launches = 0; crashes = 0; startFails = 0; done = $false; started = $null }
    }
    $t0 = Get-Date
    Say "run $Run shards=$Shards heap=$Heap source=$Source mods=$((Get-ChildItem "$($list[0].dir)\mods" -Filter *.jar).Count)"
    $tick = 0
    while (@($list | Where-Object { -not $_.done }).Count -gt 0 -and -not (Test-Path "$Root\out\stop")) {
        foreach ($s in $list) {
            if ($s.done) { continue }
            if (-not $s.proc) {
                # stagger: the next game starts when the earlier ones are past loading
                $loading = @($list | Where-Object { $_.proc -and $_.i -ne $s.i } | Where-Object { $l = LastStep $_; -not $l -or $l.key -eq 'startup' })
                if ($loading.Count -eq 0) { Launch $s }
                continue
            }
            $last = LastStep $s
            if ($s.proc.HasExited) {
                if (Test-Path "$($s.dir)\ladsqa\finished") { $s.done = $true; Say "shard $($s.i) finished" }
                else { Collect $s "exit $($s.proc.ExitCode)" $last }
                $s.proc = $null
            }
            else {
                $limit = 200
                if (-not $last -or $last.key -eq 'startup') { $limit = 900 }
                elseif ($last.key -like 'tab:*' -or $last.key -like 'dim:*') { $limit = 300 }
                $since = $s.started
                if ($last) { $since = $last.at }
                if (((Get-Date) - $since).TotalSeconds -gt $limit) {
                    $stack = & (Join-Path (Split-Path $Java) 'jstack.exe') $s.proc.Id 2>&1
                    Stop-Process -Id $s.proc.Id -Force
                    $null = $s.proc.WaitForExit(30000)
                    Collect $s "hang ${limit}s" $last
                    $d = Get-ChildItem "$out\crashes" -Directory | Where-Object Name -like "s$($s.i)-*" | Sort-Object Name | Select-Object -Last 1
                    $stack | Set-Content "$($d.FullName)\jstack.txt"
                    $s.proc = $null
                }
            }
            if ($s.startFails -ge 3 -or $s.launches -ge 250) { $s.done = $true; Say "shard $($s.i) GIVING UP (startFails=$($s.startFails) launches=$($s.launches))" }
        }
        if ($tick++ % 6 -eq 0) {
            $status = @("$(Get-Date -f HH:mm:ss) elapsed=$([int]((Get-Date) - $t0).TotalMinutes)min free=$(FreeMB)MB")
            foreach ($s in $list) {
                $done = @(Get-Content "$($s.dir)\ladsqa\done.txt" -EA 0).Count
                $total = $null
                $ev = "$($s.dir)\ladsqa\events.txt"
                if (Test-Path $ev) { $m = Select-String -Path $ev -Pattern 'total=(\d+)' | Select-Object -Last 1; if ($m) { $total = $m.Matches[0].Groups[1].Value } }
                $l = LastStep $s
                $ws = 0
                if ($s.proc) { $s.proc.Refresh(); $ws = [math]::Round($s.proc.WorkingSet64 / 1GB, 1) }
                $status += "shard $($s.i) done=$done/$total crashes=$($s.crashes) launches=$($s.launches) rssGB=$ws finished=$($s.done) now=$($l.key) $($l.step)"
            }
            $status | Set-Content "$out\status.txt"
        }
        Start-Sleep 5
    }
    Say "end elapsed=$([int]((Get-Date) - $t0).TotalMinutes)min stop=$(Test-Path "$Root\out\stop")"
}
finally {
    foreach ($s in $list) { if ($s.proc -and -not $s.proc.HasExited) { Stop-Process -Id $s.proc.Id -Force } }
    foreach ($s in $list) {
        Copy-Item "$($s.dir)\ladsqa\events.txt" "$out\s$($s.i)-events.txt" -Force -EA 0
        Copy-Item "$($s.dir)\ladsqa\done.txt" "$out\s$($s.i)-done.txt" -Force -EA 0
    }
    Remove-Item $lock -Force -EA 0
    & "$PSScriptRoot\report.ps1" -Root $Root -Run $Run
}
