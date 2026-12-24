@echo off
rem 微服务一键停止：调用 stop-all.ps1 结束后台进程
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0stop-all.ps1"
pause
