@echo off
rem 全量构建：调用 rebuild.ps1 重新构建前后端
chcp 65001 >nul
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0rebuild.ps1" %*
pause
