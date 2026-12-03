<#
.SYNOPSIS
  Open BarkBark Assistant's lists on the PC: serves pc\ on http://localhost:8790 and opens it in
  the default browser. Close this window (or press Ctrl+C) to stop it.

.DESCRIPTION
  Needs pc\firebase-config.js (the Firebase web app's config, see README) and Python.
  localhost, not 127.0.0.1: Firebase allows Google sign-in from localhost only.
#>
param([int]$Port = 8790)
$ErrorActionPreference = "Stop"
$pc = Join-Path (Split-Path $PSScriptRoot -Parent) "pc"
if (-not (Test-Path (Join-Path $pc "firebase-config.js"))) {
    throw "No pc\firebase-config.js. Set up cloud sync first (README)."
}
$url = "http://localhost:$Port/"
Write-Host "BarkBark Assistant: $url  (Ctrl+C to stop)"
Start-Process $url
& python -m http.server $Port --bind 127.0.0.1 --directory $pc
