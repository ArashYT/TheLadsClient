foreach($v in '26.4','26.3'){ $t=$v -replace '\.',''; $d="C:\LadsQA\wk1130\src\artifacts\verification\$v-title\screenshots"
 & C:\LadsQA\t9d18\sheet.ps1 $d "C:\LadsQA\t9d18\f${t}a.png" 'm1.png,m6.png,m11.png,skinpage.png'
 & C:\LadsQA\t9d18\sheet.ps1 $d "C:\LadsQA\t9d18\f${t}b.png" 'hypixel.png,tall.png' 1300 }
$b='C:\LadsQA\wk1130\src\artifacts\verification'
& C:\LadsQA\t9d18\sheet.ps1 "$b" C:\LadsQA\t9d18\fmobs.png '26.4-title\screenshots\mobs.png,26.3-title\screenshots\mobs.png' 1000
