foreach($v in '189core','skin264','height264'){ "== $v"; $d="C:\LadsQA\wk1130\out\fin-$v"; Get-Content "$d\status.txt"
 Get-ChildItem $d -Filter 'harness-*.log' | ForEach-Object { Select-String $_.FullName -Pattern 'END|SMOKE|skin layers capture|Game exit|^  ' -CaseSensitive | Select-Object -Last 14 | ForEach-Object { $_.Line.Substring(0,[Math]::Min(260,$_.Line.Length)) } }
 Get-ChildItem $d -Filter '*.log' | ForEach-Object { Select-String $_.FullName -Pattern 'probe FAIL| FAIL ' -CaseSensitive | Select-Object -First 6 | ForEach-Object { $_.Line.Substring(0,[Math]::Min(260,$_.Line.Length)) } } }
$b='C:\LadsQA\wk1130\src\artifacts\verification'
Get-ChildItem $b -Recurse -Include 'h1.png','h2.png','h3.png','*skinlayers*.png' -EA 0 | Where-Object { $_.LastWriteTime -gt (Get-Date).AddMinutes(-20) } | ForEach-Object { $_.LastWriteTime.ToString('HH:mm:ss') + ' ' + $_.FullName }
Get-ChildItem $b -Recurse -Filter 'crash-*' -EA 0 | Where-Object { $_.LastWriteTime -gt (Get-Date).AddHours(-1) } | ForEach-Object FullName
