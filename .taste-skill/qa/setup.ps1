New-Item -ItemType Directory -Force C:\LadsQA\t9d18 | Out-Null
$a='F:\LadsQA\work\t9d18\src\TheLadsLauncher\game-mods'; $b='C:\LadsQA\wk1130\src\TheLadsLauncher\game-mods'
foreach($v in '26.4','26.3','1.20.1','1.8.9'){
  Get-ChildItem "$a\$v" -Filter *.jar -EA 0 | ?{ $_.LastWriteTime -gt (Get-Date).AddHours(-1) } | %{ Copy-Item $_.FullName "$b\$v\" -Force; "$v $($_.Name) $($_.Length) $($_.LastWriteTime)" }
}
Copy-Item "$a\26.4\client-mods.json" "$b\26.4\client-mods.json" -Force
Select-String -Path "$b\26.4\client-mods.json" -Pattern 'FkP6Rsat' | %{ $_.Line.Trim() }
Get-CimInstance Win32_Process -Filter "name='java.exe'" | %{ "$($_.ProcessId) $($_.CommandLine.Substring(0,[Math]::Min(200,$_.CommandLine.Length)))" }
Get-Content C:\LadsQA\wk1130\job.ps1 | Select-Object -First 70
