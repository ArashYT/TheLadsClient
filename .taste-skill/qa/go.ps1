$a='F:\LadsQA\work\t9d18\src\TheLadsCore'; $b='C:\LadsQA\wk1130\src\TheLadsLauncher\game-mods'
Copy-Item "$a\v26_4\build\libs\v26_4-1.15.4-mc26.4.jar" "$b\26.4\theladscore.jar" -Force
Copy-Item "$a\v26_3\build\libs\v26_3-1.15.4-mc26.3.jar" "$b\26.3\theladscore.jar" -Force
Copy-Item "$a\v1_20_1\build\libs\v1_20_1-1.15.4-mc1.20.1.jar" "$b\1.20.1\theladscore.jar" -Force
Copy-Item "$a\v1_8_9\build\libs\theladscore-1.15.4.jar" "$b\1.8.9\theladscore.jar" -Force
Copy-Item C:\LadsQA\t9d18\client-mods-264.json "$b\26.4\client-mods.json" -Force
(Get-CimInstance -Namespace root/WMI -ClassName WmiMonitorBrightnessMethods) | Invoke-CimMethod -MethodName WmiSetBrightness -Arguments @{Timeout=0;Brightness=0} | Out-Null
if(Test-Path C:\Users\Arash\lads-ingame.lock){'LOCK: '+(Get-Content C:\Users\Arash\lads-ingame.lock)}
Copy-Item C:\LadsQA\t9d18\chain.ps1 C:\LadsQA\inbox\t9d18-chain.ps1
Start-Sleep 60
Get-ChildItem C:\LadsQA\inbox,C:\LadsQA\wk1130\out\t9d18* -EA 0 | %{ "$($_.FullName) $($_.LastWriteTime)" }
Get-Content C:\LadsQA\wk1130\out\t9d18-264\status.txt -EA 0
