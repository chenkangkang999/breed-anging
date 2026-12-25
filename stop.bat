@echo off
rem 停止系统：调用 stop.ps1 结束后端进程
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0stop.ps1" %*
pause
