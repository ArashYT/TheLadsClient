param($v)
$d="C:\LadsQA\wk1130\src\artifacts\verification\$v-title"
for($i=0;$i -lt 30;$i++){ if(Select-String "$d\logs\latest.log" -Pattern 'qa script END' -Quiet -EA 0){break}; Start-Sleep 5 }
New-Item -ItemType File -Force "$d\.lads-qa-capture-skinlayers" | Out-Null
for($i=0;$i -lt 12;$i++){ Start-Sleep 5; if(Select-String "$d\logs\latest.log" -Pattern 'skin layers capture (END|FAILED)' -Quiet){break} }
Select-String "$d\logs\latest.log" -Pattern 'skin layers|qa script END|auto-world QA' | %{ $_.Line.Substring(0,[Math]::Min(220,$_.Line.Length)) }
Get-Item "$d\screenshots\skinlayers*.png","$d\screenshots\lod8*.png" -EA 0 | %{ "$($_.Name) $($_.LastWriteTime)" }
Get-Content C:\LadsQA\wk1130\out\t9d18-*\status.txt
