Get-Date -Format s
Get-Content C:\LadsQA\t9d18\chain.txt -Tail 30
"done: " + (Test-Path C:\LadsQA\t9d18\chain.done)
foreach($v in '264','263','1201','189','189core','skin264'){ $d="C:\LadsQA\wk1130\out\fin-$v"; "$v exit=" + $(if(Test-Path "$d\exit"){Get-Content "$d\exit"}else{'-'}) }
foreach($v in '26.4','26.3','1.20.1','1.8.9'){ "== $v"; Get-ChildItem "C:\LadsQA\wk1130\src\artifacts\verification\$v-title\screenshots" -Recurse -Filter *.png -EA 0 | ForEach-Object { $_.LastWriteTime.ToString('HH:mm:ss')+' '+$_.Length+' '+$_.FullName.Substring(52) } }
foreach($v in '26.4','26.3'){ foreach($n in 'm1','m6','m11','skinpage','hypixel'){ $f="C:\LadsQA\wk1130\src\artifacts\verification\$v-title\screenshots\$n.png"; "$v $n " + (Get-FileHash $f).Hash.Substring(0,12) + ' ' + (Get-Item $f).LastWriteTime.ToString('HH:mm:ss') } }
