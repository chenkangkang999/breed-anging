# 停止后端服务脚本：读取 server.pid 并结束对应 Java 进程，数据会保留。
param([switch]$Legacy)

$ErrorActionPreference = 'Stop'
if (!$Legacy) {
    & (Join-Path $PSScriptRoot 'microservices/stop-all.ps1')
    return
}
$taskPidFile = Join-Path $PSScriptRoot 'runtime/server.pid'
if (!(Test-Path -LiteralPath $taskPidFile)) { Write-Host 'No server started by start.bat was found.'; exit 0 }
$taskServerId = [int](Get-Content -LiteralPath $taskPidFile)
$taskProcess = Get-CimInstance Win32_Process -Filter "ProcessId = $taskServerId" -ErrorAction SilentlyContinue
$taskJar = Join-Path $PSScriptRoot 'backend/target/eldercare.jar'
if ($taskProcess -and $taskProcess.Name -match '^java(w)?\.exe$' -and $taskProcess.CommandLine.Contains($taskJar)) {
    Stop-Process -Id $taskServerId
    Write-Host 'Eldercare server stopped. Saved data is preserved.' -ForegroundColor Green
} else { Write-Host 'No matching Eldercare process. No other process was stopped.' }
Remove-Item -LiteralPath $taskPidFile -ErrorAction SilentlyContinue
