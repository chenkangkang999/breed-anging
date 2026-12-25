@echo off
rem 局域网模式启动：供团队内其他设备访问（桌面客户端 + LAN）
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0start.ps1" -Lan -Client Desktop %*
pause
