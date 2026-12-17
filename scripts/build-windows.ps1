$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
Set-Location $Root

if (-not (Test-Path 'assets/models/en-fa.tzf.gz')) {
    throw 'Run scripts/fetch_assets.sh first (Git Bash is required).'
}

Push-Location native
try {
    cargo build --release
} finally {
    Pop-Location
}

$NativeDir = Join-Path $Root 'assets/native/windows-x64'
New-Item -ItemType Directory -Force -Path $NativeDir | Out-Null
Copy-Item 'native/target/release/voxora_core.dll' (Join-Path $NativeDir 'voxora_core.dll') -Force

bash scripts/stage-desktop-resources.sh
gradle --no-daemon :composeApp:packageMsi :composeApp:packageExe
New-Item -ItemType Directory -Force -Path (Join-Path $Root 'dist') | Out-Null
Get-ChildItem 'composeApp/build/compose/binaries/main' -Recurse -Include *.msi,*.exe | Copy-Item -Destination (Join-Path $Root 'dist') -Force
Get-ChildItem (Join-Path $Root 'dist')
