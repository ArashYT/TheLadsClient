$r='F:\LadsQA\work\t9d18\src\'
foreach($f in 'TheLadsCore\common\src\main\java\com\thelads\core\client\gui\LadsSettingsScreen.java','TheLadsCore\common\src\main\java\com\thelads\core\client\bridge\IconAtlas.java','TheLadsCore\common\src\main\resources\assets\theladscore\textures\gui\lads_icons.png','TheLadsCore\common\src\test\java\com\thelads\core\client\gui\ModuleIconsTest.java','TheLadsCore\common\src\main\java\com\thelads\core\client\gui\ModuleGroups.java'){ if(Test-Path ($r+$f)){(Get-FileHash ($r+$f)).Hash.Substring(0,12)+' '+(Split-Path $f -Leaf)}else{'MISSING '+$f} }
Get-ChildItem F:\LadsQA\work\t9d18 | % { "$($_.Name) $($_.LastWriteTime)" }
Get-Content F:\LadsQA\work\t9d18\status.txt
Get-Process java,dotnet -EA 0 | % { "$($_.Name) $($_.Id) $($_.StartTime)" }
Get-Date
