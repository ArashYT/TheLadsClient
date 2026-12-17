$a='F:\LadsQA\work\t9d18\src\TheLadsCore'; $b='C:\LadsQA\wk1130\src\TheLadsLauncher\game-mods'
Copy-Item "$a\v1_8_9\build\libs\theladscore-1.15.4.jar" "$b\1.8.9\theladscore.jar" -Force
$k=Get-CimInstance Win32_Process | ?{ $_.Name -like 'java*' -and $_.CommandLine -like '*1.8.9-title*' }
$k | %{ "kill $($_.ProcessId)"; Stop-Process -Id $_.ProcessId -Force }
Get-CimInstance Win32_Process | ?{ $_.Name -like 'java*' } | %{ "left $($_.ProcessId) " + $_.CommandLine.Substring(0,[Math]::Min(140,$_.CommandLine.Length)) }
Start-Sleep 25
Get-ChildItem C:\LadsQA\wk1130\out -Filter t9d18-189* | %{ $_.Name }
$d='C:\LadsQA\wk1130\src\artifacts\verification\1.8.9-title\screenshots\screenshots'
& C:\LadsQA\t9d18\sheet.ps1 $d C:\LadsQA\t9d18\s189a.png 'm1.png,m5.png,m6.png,m7.png'
& C:\LadsQA\t9d18\sheet.ps1 $d C:\LadsQA\t9d18\s189b.png 'm8.png,m10.png,skinpage.png,hypixel.png'
$l=Get-ChildItem C:\LadsQA\wk1130\src\artifacts\verification\26.3-title\logs\latest.log
Select-String $l -Pattern 'rentit' | select -First 12 | %{ $_.Line.Substring(0,[Math]::Min(220,$_.Line.Length)) }
(Get-CimInstance Win32_VideoController).Name
