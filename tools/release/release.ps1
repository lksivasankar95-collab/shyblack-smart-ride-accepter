# Builds the signed release APK and publishes it to the ShyBlack website.
#
#   powershell -File tools/release/release.ps1 -Notes notes.txt              # build + stage + test site locally
#   powershell -File tools/release/release.ps1 -Notes notes.txt -Deploy      # ... and deploy Firebase Hosting
#   add -AllowQaKey only after the owner approves publishing a QA-signed build
#   add -SkipBuild to publish the APK already in build/app/outputs/flutter-apk
#
# Steps: load signing values from the user environment (never printed), flutter
# build apk --release, stage-apk.mjs (package, not debuggable, apksigner, known
# certificate; QA key stops here without -AllowQaKey), build.mjs (Download page
# with version and "What's new"), test.mjs locally, then optionally
# `firebase deploy --only hosting` and test.mjs against the live site.
# Payments-only backend rule: this deploys Hosting only, never functions/rules.
param(
    [string]$Notes,
    [switch]$Deploy,
    [switch]$AllowQaKey,
    [switch]$SkipBuild
)
$ErrorActionPreference = 'Stop'
$root = Resolve-Path (Join-Path $PSScriptRoot '..\..')
Set-Location $root
$apk = Join-Path $root 'build\app\outputs\flutter-apk\app-release.apk'
$site = 'https://shyblack-trading-intelli-3ce5b.web.app'

function Invoke-Step([string]$name, [scriptblock]$block) {
    Write-Host "== $name"
    & $block
    if ($LASTEXITCODE -ne 0) { Write-Host "STOPPED at: $name (exit $LASTEXITCODE)"; exit $LASTEXITCODE }
}

if (-not $SkipBuild) {
    foreach ($n in 'SHYBLACK_KEYSTORE_PATH', 'SHYBLACK_KEY_ALIAS', 'SHYBLACK_KEYSTORE_PASSWORD', 'SHYBLACK_KEY_PASSWORD', 'SHYBLACK_ENTITLEMENT_PUBLIC_KEY') {
        $v = [Environment]::GetEnvironmentVariable($n, 'User')
        if (-not $v) { $v = [Environment]::GetEnvironmentVariable($n, 'Machine') }
        if ($v) { Set-Item -Path "Env:$n" -Value $v } elseif ($n -ne 'SHYBLACK_ENTITLEMENT_PUBLIC_KEY') { throw "$n is not set" }
    }
    Invoke-Step 'flutter build apk --release' { flutter build apk --release }
}
if (-not (Test-Path $apk)) { throw "no release APK at $apk" }

$stageArgs = @('tools/website/stage-apk.mjs', $apk)
if ($Notes) { $stageArgs += @('--notes', $Notes) }
if ($AllowQaKey) { $stageArgs += '--allow-qa-key' }
Invoke-Step 'stage APK (signature check)' { node @stageArgs }
Invoke-Step 'build website' { node tools/website/build.mjs }
Invoke-Step 'test website locally' { node tools/website/test.mjs }
if ($Deploy) {
    Invoke-Step 'deploy Firebase Hosting' { firebase deploy --only hosting }
    Invoke-Step 'test live website' { node tools/website/test.mjs $site }
    Write-Host "Published: $site/download"
} else {
    Write-Host 'Staged and tested locally; not deployed (add -Deploy).'
}
