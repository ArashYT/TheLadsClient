# watcher for one version: waits for the script's END, takes the 26.x skin pictures, waits for the clumps probe, then ends that game only
param($v)
$d="C:\LadsQA\wk1130\src\artifacts\verification\$v-title"; $log="$d\logs\latest.log"; $t0=Get-Date
function Has($p){ (Test-Path $log) -and (Get-Item $log).LastWriteTime -gt $t0 -and (Select-String $log -Pattern $p -Quiet -EA 0) }
for($i=0;$i -lt 130;$i++){ if(Has 'qa script END'){break}; Start-Sleep 4 }
if($v -like '26*'){
  New-Item -ItemType File -Force "$d\.lads-qa-capture-skinlayers" | Out-Null
  for($i=0;$i -lt 20;$i++){ Start-Sleep 4; if(Has 'skin layers capture (END|FAILED)'){break} }
}
for($i=0;$i -lt 15;$i++){ if(Has 'clumps server|Clumps.*END|auto-world QA'){break}; Start-Sleep 4 }
Start-Sleep 3
Copy-Item $log "C:\LadsQA\t9d18\fin-$v.log" -Force
Get-CimInstance Win32_Process | ?{ $_.Name -like 'java*' -and $_.CommandLine -like "*$v-title*" } | %{ Stop-Process -Id $_.ProcessId -Force }
