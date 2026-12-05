@echo off
rem Stops the lists website if it's running, starts it again and opens it in the browser.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0tools\pc.ps1" -Restart
pause
