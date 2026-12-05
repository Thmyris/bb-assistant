<#
.SYNOPSIS
  Make a release of BarkBark Assistant: build release\out\BBAssistant.apk, then (when asked, or
  with -Publish) publish it as GitHub release v<version> of Thmyris/bb-assistant, which the app's
  update check finds. The BarkBark suite's standard (apps/README.md in the suite assets).

.DESCRIPTION
  The release notes are the version's "## v<version> (date)" section of CHANGELOG.md. Publishing
  refuses when that section is missing, when the release exists, when this commit isn't on GitHub
  yet, or when app\google-services.json is missing (that build would have no cloud sync).

.EXAMPLE
  .\release\make_release.ps1
.EXAMPLE
  .\release\make_release.ps1 -NoPublish
#>
param([switch]$Publish, [switch]$NoPublish)
# Not "Stop": in PowerShell 5.1 that turns Gradle's harmless stderr lines into fatal errors.
$ErrorActionPreference = "Continue"
$Repo = "Thmyris/bb-assistant"
$root = Split-Path $PSScriptRoot -Parent
$out = Join-Path $PSScriptRoot "out"

$version = (Select-String -Path (Join-Path $root "app\build.gradle.kts") -Pattern 'versionName = "([^"]+)"').Matches[0].Groups[1].Value
if (-not $version) { throw "No versionName found in app\build.gradle.kts." }
$tag = "v$version"
"Release BarkBark Assistant $tag"

"[1/2] Building..."
& (Join-Path $root "gradlew.bat") -p $root assembleRelease
if ($LASTEXITCODE -ne 0) { throw "Build failed." }
$built = Join-Path $root "app\build\outputs\apk\release\app-release.apk"
if (-not (Test-Path $built)) { throw "No APK at $built." }
New-Item -ItemType Directory -Force $out | Out-Null
$apk = Join-Path $out "BBAssistant.apk"
Copy-Item $built $apk -Force
$mb = [math]::Round((Get-Item $apk).Length / 1MB, 1)
"BarkBark Assistant $tag -> $apk ($mb MB)"

"[2/2] Publishing..."
if ($NoPublish) { "Not published (-NoPublish)."; return }
if (-not (Test-Path (Join-Path $root "app\google-services.json"))) {
    throw "No app\google-services.json, so this build has no cloud sync. Set it up (README) before publishing."
}
# Read as UTF-8: 5.1 reads a file without a BOM as ANSI, which garbles signs like the pencil.
$changelog = [IO.File]::ReadAllText((Join-Path $root "CHANGELOG.md"), [Text.Encoding]::UTF8)
$m = [regex]::Match($changelog, "(?ms)^## v?$([regex]::Escape($version))(?=[ \t\r\n])[^\r\n]*\r?\n(.*?)(?=^## |\z)")
if (-not $m.Success) { throw "CHANGELOG.md has no '## v$version' section for the release notes." }
$notes = Join-Path $out "notes.md"
# No BOM: PowerShell 5.1's -Encoding UTF8 adds one, and it lands in front of the first bullet.
[IO.File]::WriteAllText($notes, $m.Groups[1].Value.Trim(), (New-Object Text.UTF8Encoding $false))
if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { "The GitHub CLI (gh) is not installed: upload BBAssistant.apk to a new release yourself."; return }
& gh release view $tag --repo $Repo *> $null
if ($LASTEXITCODE -eq 0) { throw "Release $tag already exists. Raise versionName in app\build.gradle.kts (and add its CHANGELOG.md section) first." }
# The release's tag goes on the commit GitHub has: it must be this one.
$head = (& git -C $root rev-parse HEAD).Trim()
& git -C $root fetch --quiet origin
$branch = (& git -C $root rev-parse --abbrev-ref HEAD).Trim()
$remote = (& git -C $root rev-parse "origin/$branch" 2>$null)
if ($head -ne "$remote".Trim()) { throw "This commit ($($head.Substring(0, 7))) is not on GitHub yet: push it first (git push)." }
if (-not $Publish) {
    $answer = Read-Host "Publish $tag to GitHub ($Repo) now? (y/n)"
    if ($answer -notmatch '^(y|yes)$') { "Not published."; return }
}
& gh release create $tag $apk --repo $Repo --target $head --title $tag --notes-file $notes
if ($LASTEXITCODE -ne 0) { throw "gh release create failed." }
"Published $tag. Phones find it within a day, or at once with Check for updates."
