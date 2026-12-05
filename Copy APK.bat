@echo off
rem Copies the release APK to the clipboard, ready to paste into a chat or a folder for your phone.
powershell -NoProfile -Command "$f = '%~dp0release\out\BBAssistant.apk'; if (Test-Path -LiteralPath $f) { Set-Clipboard -LiteralPath $f; 'Copied ' + $f } else { 'No APK yet. Build one with release\make_release.ps1' }"
pause
