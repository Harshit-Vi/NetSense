param(
    [switch]$VerifyOnly
)
$ErrorActionPreference = "Stop"
Push-Location (Join-Path $PSScriptRoot "..\..\android")
try {
    if (-not $VerifyOnly) {
        .\gradlew.bat bundleProdRelease --no-daemon
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    }
    $aab = Get-ChildItem -Recurse -Path "app\build\outputs\bundle\prodRelease" -Filter "*.aab" -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $aab) {
        Write-Error "No prodRelease AAB found."
        exit 1
    }
    $hash = (Get-FileHash $aab.FullName -Algorithm SHA256).Hash
    Write-Host "AAB: $($aab.FullName)"
    Write-Host "Size: $($aab.Length) bytes"
    Write-Host "SHA256: $hash"
} finally {
    Pop-Location
}
