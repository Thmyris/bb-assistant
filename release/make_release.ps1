<#
.SYNOPSIS
  Build BarkBark Assistant's release APK: release\out\BBAssistant.apk.

.EXAMPLE
  .\release\make_release.ps1
#>
# Not "Stop": in PowerShell 5.1 that turns Gradle's harmless stderr lines into fatal errors.
$ErrorActionPreference = "Continue"
$root = Split-Path $PSScriptRoot -Parent
$out = Join-Path $PSScriptRoot "out"

& (Join-Path $root "gradlew.bat") -p $root assembleRelease
if ($LASTEXITCODE -ne 0) { throw "Build failed." }

$built = Join-Path $root "app\build\outputs\apk\release\app-release.apk"
if (-not (Test-Path $built)) { throw "No APK at $built." }
New-Item -ItemType Directory -Force $out | Out-Null
$apk = Join-Path $out "BBAssistant.apk"
Copy-Item $built $apk -Force

$version = (Select-String -Path (Join-Path $root "app\build.gradle.kts") -Pattern 'versionName = "([^"]+)"').Matches[0].Groups[1].Value
$mb = [math]::Round((Get-Item $apk).Length / 1MB, 1)
Write-Host "BarkBark Assistant v$version -> $apk ($mb MB)"
