@echo off
rem 微服务一键启动：设置 UTF-8 编码后调用 start-all.ps1
chcp 65001 >nul
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0start-all.ps1"
pause
