@echo off
rem 启动系统（浏览器模式）：设置 UTF-8 编码后调用 start.ps1
chcp 65001 >nul
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0start.ps1" %*
if errorlevel 1 pause
