Start-Process conhost.exe -WindowStyle Hidden -ArgumentList '--headless','powershell.exe','-NoProfile','-ExecutionPolicy','Bypass','-File','C:\LadsQA\t9d18\fin.ps1','26.4'
& C:\LadsQA\wk1130\job.ps1 -Tag fin-height264 -Versions 26.4 -Script 'C:\LadsQA\t9d18\height.txt' -Timeout 420 -SetEnv 'LADS_SHOWCASE_WINDOW=1600x900@100,60'
