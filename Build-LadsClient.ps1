[CmdletBinding()]
param(
    [switch]$Launcher,
    [switch]$Install,
    [string]$OutputDirectory = (Join-Path $PSScriptRoot 'artifacts/client')
)
$ErrorActionPreference = 'Stop'
$coreDirectory = Join-Path $PSScriptRoot 'TheLadsCore'
$launcherProject = Join-Path $PSScriptRoot 'TheLadsLauncher/TheLadsLauncher.csproj'
$publishDirectory = [IO.Path]::GetFullPath($OutputDirectory)

Push-Location -LiteralPath $coreDirectory
try {
    & .\gradlew.bat build deploy -x test --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Core build/deploy failed. The previous release was not launched.' }
}
finally { Pop-Location }

if ($Launcher -or $Install) {
    $publishedGameMods = Join-Path $publishDirectory 'game-mods'
    if (Test-Path -LiteralPath $publishedGameMods) {
        Remove-Item -LiteralPath $publishedGameMods -Recurse -Force
    }
    & dotnet publish $launcherProject -c Release -r win-x64 --self-contained true -o $publishDirectory
    if ($LASTEXITCODE -ne 0) { throw 'Launcher publication failed.' }
    $seenVersions = @()
    foreach ($version in @('1.8.9', '1.20.1', '1.21.1', '1.21.11', '26.3', '26.4')) {
        $seenVersions += $version
        $artifact = Join-Path $publishDirectory "game-mods/$version/theladscore.jar"
        if (-not (Test-Path -LiteralPath $artifact -PathType Leaf)) { throw "Missing production core for $version." }
        $manifestPath = Join-Path $publishDirectory "game-mods/$version/client-mods.json"
        if (-not (Test-Path -LiteralPath $manifestPath -PathType Leaf)) { throw "Missing client mod manifest for $version." }
    }
    # 26.4.1 runs the 26.4 core jar, so it ships only its own client mod manifest.
    if (-not (Test-Path -LiteralPath (Join-Path $publishDirectory 'game-mods/26.4.1/client-mods.json') -PathType Leaf)) { throw 'Missing client mod manifest for 26.4.1.' }
    foreach ($jar in Get-ChildItem -LiteralPath $publishedGameMods -Filter 'theladscore.jar' -Recurse -File -ErrorAction SilentlyContinue) {
        $verDir = Split-Path -Leaf (Split-Path -Parent $jar.FullName)
        if ($seenVersions -notcontains $verDir) {
            throw "Unexpected stale core jar in publish output: game-mods/$verDir/theladscore.jar"
        }
    }
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'docs/MICROSOFT_LOGIN_SETUP.md') -Destination $publishDirectory -Force
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'docs/REPAIR_STATUS.md') -Destination $publishDirectory -Force
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'docs/CLIENT_MODS.md') -Destination $publishDirectory -Force
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'docs/INTEGRATED_MODULES.md') -Destination $publishDirectory -Force
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'docs/HUD_PERFORMANCE.md') -Destination $publishDirectory -Force
    foreach ($document in @('CLIENT_26_3.md', 'MOD_COVERAGE.md', 'mod-coverage.json', 'NATIVE_MODULES_26_2.md', 'STANDALONE_ACCOUNTS.md', 'REFERENCE_ENGINES_26_2.md', 'SHULKER_BOX_UTILS_26_2.md', 'RENDER_SCALE_26_2.md', 'DISCORD_RPC_SETUP.md', 'NATIVE_FOOD_26_2.md', 'NATIVE_RAISED_26_2.md', 'NATIVE_PAPER_DOLL_26_2.md', 'AUTO_RECONNECT_26_2.md', 'DYNAMIC_FPS_26_2.md', 'NATIVE_PARITY_AUDIT_26_2.md', 'AUTO_WORLD_QA_26_2.md', 'NATIVE_RUNTIME_CHECKPOINT_26_2.md', 'SIGNAL_LOSS_26_2.md', 'DURABILITY_TOOLTIP_26_2.md', 'NATIVE_TAB_TWEAKS_26_2.md', 'NATIVE_CROSSHAIR_26_2.md', 'NATIVE_SCREENSHOTS_26_2.md', 'NATIVE_CLUMPS_26_2.md', 'NATIVE_NARRATOR_26_2.md')) {
        Copy-Item -LiteralPath (Join-Path $PSScriptRoot "docs/$document") -Destination $publishDirectory -Force
    }
    Write-Host "Launcher ready: $(Join-Path $publishDirectory 'TheLadsLauncher.exe')"
}

if ($Install) {
    & (Join-Path $PSScriptRoot 'tools/Install-LadsRelease.ps1') -SourceDirectory $publishDirectory
}
