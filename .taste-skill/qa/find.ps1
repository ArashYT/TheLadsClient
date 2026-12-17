Get-ChildItem F:\LadsQA\work\t9d18\src | % Name
Get-ChildItem F:\LadsQA\work\t9d18\src -Recurse -Filter *.jar -EA 0 | ?{ $_.LastWriteTime -gt (Get-Date).AddMinutes(-30) -and $_.FullName -notmatch '\\(caches|tmp|\.gradle)\\' } | %{ "$($_.FullName) $($_.Length)" }
Get-ChildItem 'C:\The Lads Client\mods','C:\LadsQA\wk1130\src\TheLadsLauncher\game-mods' -Recurse -Filter *lads*core*.jar -EA 0 | %{ "$($_.FullName) $($_.Length) $($_.LastWriteTime)" }
