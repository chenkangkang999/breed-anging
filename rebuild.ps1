# 全量构建脚本：先构建前端（npm ci + vite build），再打包后端（mvn clean package）。
param([switch]$Legacy, [string]$Maven)

$ErrorActionPreference = 'Stop'
$taskRoot = $PSScriptRoot
$taskNpm = Get-Command npm.cmd -ErrorAction Stop
$taskMavenPath = if ($Maven) { (Resolve-Path -LiteralPath $Maven -ErrorAction Stop).Path }
                 else { (Get-Command mvn.cmd -ErrorAction Stop).Source }
# 构建前端
Push-Location (Join-Path $taskRoot 'frontend')
try {
    & $taskNpm.Source ci --no-audit --no-fund
    if ($LASTEXITCODE -ne 0) { throw 'npm ci failed.' }
    & $taskNpm.Source run build
    if ($LASTEXITCODE -ne 0) { throw 'Frontend build failed.' }
} finally { Pop-Location }
# 打包后端（含测试）
$taskBackend = if ($Legacy) { 'backend' } else { 'microservices' }
Push-Location (Join-Path $taskRoot $taskBackend)
try {
    & $taskMavenPath clean package
    if ($LASTEXITCODE -ne 0) { throw 'Backend build or tests failed.' }
} finally { Pop-Location }
if ($Legacy) { Write-Host 'Build complete. Run start.bat -Legacy.' -ForegroundColor Green }
else { Write-Host 'Build complete. Run start.bat.' -ForegroundColor Green }
