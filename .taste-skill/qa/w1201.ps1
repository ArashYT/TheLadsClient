$o='C:\LadsQA\wk1130\out\t9d18-1201'
for($i=0;$i -lt 48;$i++){ $l=Get-ChildItem C:\LadsQA\wk1130\src\artifacts\verification -Recurse -Filter latest.log -EA 0 | ?{ $_.FullName -match '1\.?20' } | sort LastWriteTime | select -Last 1; if($l -and $l.LastWriteTime -gt (Get-Date).AddMinutes(-3) -and (Select-String $l.FullName -Pattern 'qa script END' -Quiet)){break}; if(Test-Path "$o\exit"){break}; Start-Sleep 5 }
$l.FullName; Get-Date; Get-Content "$o\status.txt"; Get-Content "$o\harness-1.20.1.log" -Tail 8
Select-String $l.FullName -Pattern 'script END|native 3D skin|FAIL' | select -Last 12 | %{ $_.Line.Substring(0,[Math]::Min(220,$_.Line.Length)) }
Get-ChildItem C:\LadsQA\wk1130\src\artifacts\verification -Recurse -Filter skin-o*.png -EA 0 | %{ "$($_.FullName) $($_.LastWriteTime)" }
