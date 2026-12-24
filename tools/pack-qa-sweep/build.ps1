# Builds ladsqa-sweep.jar next to the run root. Legion defaults.
param(
    [string]$Root = 'F:\LadsQA\work\rylqa\sweep',
    [string]$Wrapper = 'F:\LadsQA\work\rel1174\src\TheLadsCore',
    [string]$Mods = 'F:\LadsQA\work\rel1173\lq\base\instances\arash-ryleigh-1.21.1-dev\minecraft\mods'
)
$env:JAVA_HOME = 'C:\LadsQA\perf1912\jdk25'
$env:GRADLE_USER_HOME = 'F:\LadsQA\work\re1211\gh'
$env:TEMP = "$Root\tmp"; $env:TMP = "$Root\tmp"
New-Item -ItemType Directory -Force $env:TEMP | Out-Null
$jei = (Get-ChildItem $Mods -Filter 'jei-*.jar' | Select-Object -First 1).FullName
Set-Location $PSScriptRoot
cmd /c "`"$Wrapper\gradlew.bat`" -p `"$PSScriptRoot`" build --no-daemon --console=plain -PjeiJar=`"$jei`" -Porg.gradle.java.installations.paths=C:/LadsQA/perf1912/jdk21 > `"$Root\build.log`" 2>&1"
$code = $LASTEXITCODE
Select-String "$Root\build.log" -Pattern 'error:|warning: \[|FAILED|BUILD|What went wrong' -Context 0, 3 | Select-Object -First 60
if ($code -eq 0) { Copy-Item "$PSScriptRoot\build\libs\ladsqa-sweep.jar" "$Root\ladsqa-sweep.jar" -Force; "jar ok" }
exit $code
