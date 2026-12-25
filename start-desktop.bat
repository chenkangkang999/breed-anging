@echo off
rem 桌面模式启动：拉起后端后打开桌面客户端窗口
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0start.ps1" -Client Desktop %*
if errorlevel 1 pause
