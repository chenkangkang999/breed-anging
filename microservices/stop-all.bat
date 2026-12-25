@echo off
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0stop-all.ps1"
set "stopResult=%ERRORLEVEL%"
pause
exit /b %stopResult%
