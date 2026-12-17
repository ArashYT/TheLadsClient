param($v,$shots='skinlayers-on.png,skinlayers-off.png')
$d="C:\LadsQA\wk1130\src\artifacts\verification\$v-title\screenshots"; $t=$v -replace '\.',''
if(!(Test-Path $d)){ $d=(Get-ChildItem C:\LadsQA\wk1130\src\artifacts\verification -Recurse -Filter m1.png -EA 0 | ?{ $_.FullName -match $v.Replace('.','\.?') } | sort LastWriteTime | select -Last 1).DirectoryName }
& C:\LadsQA\t9d18\sheet.ps1 $d "C:\LadsQA\t9d18\s${t}a.png" 'm1.png,m5.png,m6.png,m7.png'
& C:\LadsQA\t9d18\sheet.ps1 $d "C:\LadsQA\t9d18\s${t}b.png" 'm8.png,m10.png,skinpage.png,hypixel.png'
& C:\LadsQA\t9d18\sheet.ps1 $d "C:\LadsQA\t9d18\s${t}skin.png" $shots
