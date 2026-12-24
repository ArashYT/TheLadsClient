# Writes <Root>\out\<Run>\report.txt from the shards' events and the collected crashes. Safe to run while the sweep runs.
param([string]$Root = 'F:\LadsQA\work\rylqa\sweep', [string]$Run = 'full')
$out = "$Root\out\$Run"
$r = New-Object System.Collections.Generic.List[string]
$events = @()
$done = @()
foreach ($g in Get-ChildItem "$Root\inst" -Directory -Filter "$Run-s*") {
    $events += Get-Content "$($g.FullName)\ladsqa\events.txt" -EA 0
    $done += Get-Content "$($g.FullName)\ladsqa\done.txt" -EA 0
}
$r.Add("run $Run, written $(Get-Date -f s)")
$r.Add('')
$r.Add('== coverage (done per phase / total)')
$totals = @{}
foreach ($e in $events) { $f = $e -split "`t"; if ($f[0] -eq 'COUNT' -and $f[2] -match '^(\w+)=(\d+)$' -and $Matches[1] -ne 'already') { $totals[$Matches[1]] = $Matches[2] } }
$by = @{}
foreach ($k in ($done | Sort-Object -Unique)) { $p = ($k -split ':')[0]; $by[$p] = 1 + $by[$p] }
foreach ($k in $by.Keys | Sort-Object) { $r.Add("$k done=$($by[$k])") }
foreach ($k in $totals.Keys | Sort-Object) { $r.Add("total $k=$($totals[$k])") }
$skips = @(Get-Content "$out\skip.txt" -EA 0)
$r.Add('')
$r.Add("== skipped after crash/hang/kick: $($skips.Count)")
$skips | ForEach-Object { $r.Add($_) }

$groups = @{}
foreach ($d in Get-ChildItem "$out\crashes" -Directory -EA 0 | Sort-Object Name) {
    $info = @{}
    Get-Content "$($d.FullName)\info.txt" | ForEach-Object { $k, $v = $_ -split '=', 2; $info[$k] = $v }
    $report = Get-ChildItem $d.FullName -Filter crash-*.txt | Select-Object -First 1
    $ex = "no crash report ($($info.kind))"; $frames = @(); $mods = @(); $file = $d.Name
    if ($report) {
        $lines = Get-Content $report.FullName -TotalCount 120
        $at = 0..($lines.Count - 1) | Where-Object { $lines[$_] -like 'Description:*' } | Select-Object -First 1
        $ex = "$($lines[$at] -replace 'Description: ','') | $($lines[$at + 2])"
        $trace = @($lines | Where-Object { $_ -match '^\s+at ' } | ForEach-Object { ($_ -replace '^\s+at (knot//)?', '') -replace '\(.*$', '' })
        $frames = @($trace | Select-Object -Unique -First 12)
        $mods = @($trace | ForEach-Object {
                if ($_ -match '\$[a-z]{3}\d{3}\$([a-z0-9_-]+)\$') { $Matches[1] }
                elseif ($_ -notmatch '^(net\.minecraft|net\.fabricmc|com\.mojang|java\.|jdk\.|org\.lwjgl|it\.unimi|com\.google|org\.spongepowered|org\.apache|io\.netty)' -and $_ -match '^([a-z0-9_]+\.[a-z0-9_]+(\.[a-z0-9_]+)?)\.') { $Matches[1] }
            } | Select-Object -Unique -First 6)
        $file = "$($d.Name)\$($report.Name)"
    }
    elseif (Test-Path "$($d.FullName)\latest-tail.log") {
        $m = Select-String "$($d.FullName)\latest-tail.log", "$($d.FullName)\stdout-tail.log" -Pattern 'Exception|Error:|/FATAL' | Select-Object -Last 1
        if ($m) { $ex = "$ex | $($m.Line)" }
    }
    $sig = (($ex -replace '[0-9a-f]{8}-[0-9a-f-]{27}|@[0-9a-f]+|\d+', '#') + '|' + (($frames | Select-Object -First 6) -join ';'))
    if (-not $groups.Contains($sig)) { $groups[$sig] = @{ ex = $ex; frames = $frames; mods = $mods; file = $file; keys = @() } }
    $who = if ($info.culprit) { "$($info.culprit) in $($info.key)" } else { $info.key }
    $groups[$sig].keys += "$who [$($info.step)] $($info.kind)"
}
$r.Add('')
$r.Add("== distinct crashes: $($groups.Count)")
$n = 0
foreach ($g in $groups.Values | Sort-Object { - $_.keys.Count }) {
    $n++
    $r.Add("-- crash $n x$($g.keys.Count): $($g.ex)")
    $r.Add("   mods/packages: $($g.mods -join ', ')")
    $r.Add("   report: crashes\$($g.file)")
    $g.frames | Select-Object -First 8 | ForEach-Object { $r.Add("   at $_") }
    $g.keys | Select-Object -First 40 | ForEach-Object { $r.Add("   culprit $_") }
}

$rows = foreach ($e in $events) { $f = $e -split "`t", 3; [pscustomobject]@{ type = $f[0]; key = $f[1]; text = $f[2] } }
$caught = @($rows | Where-Object type -eq 'BULKCULPRIT')
$kinds = $caught | Group-Object { ($_.text -replace '^\S+ ', '') -replace '\$\$Lambda\S*|0x[0-9a-f]+|\d+', '#' } | Sort-Object Count -Descending
$r.Add('')
$r.Add("== render crashes caught in the batch pass (each one ends a normal game): $($caught.Count) items, $(@($kinds).Count) distinct")
foreach ($g in $kinds) {
    $r.Add("-- x$($g.Count): $(($g.Group[0].text -replace '^\S+ ', ''))")
    $r.Add("   items: $(($g.Group.text | ForEach-Object { ($_ -split ' ')[0] } | Sort-Object -Unique) -join ', ')")
}
$r.Add('')
$errors = @($rows | Where-Object type -eq 'ERROR')
$grouped = $errors | Group-Object { ($_.text -replace '\d+', '#') -replace '^(.{140}).*$', '$1' } | Sort-Object { -(@($_.Group.key | Sort-Object -Unique).Count) }
$r.Add("== logged errors during steps: $($errors.Count) lines, $(@($grouped).Count) distinct")
foreach ($g in $grouped | Select-Object -First 80) {
    $keys = @($g.Group.key | Sort-Object -Unique)
    $r.Add("-- x$($g.Count) keys=$($keys -join ', ')")
    $r.Add("   $($g.Group[0].text)")
}
foreach ($type in 'REPEAT', 'STEPFAIL', 'SLOW', 'DISCONNECT', 'FATAL', 'SLEEP', 'DIM') {
    $list = @($rows | Where-Object type -eq $type)
    $r.Add('')
    $r.Add("== $type $($list.Count)")
    $list | Select-Object -First 150 | ForEach-Object { $r.Add("$($_.key)  $($_.text)") }
}
$r | Set-Content "$out\report.txt"
"report $out\report.txt crashes=$($groups.Count)"
