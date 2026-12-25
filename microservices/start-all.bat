@echo off
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0start-all.ps1" %*
set "startupResult=%ERRORLEVEL%"
pause
exit /b %startupResult%
