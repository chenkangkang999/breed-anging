# 全量构建脚本：先构建前端（npm ci + vite build），再打包后端（mvn clean package）。
$ErrorActionPreference = 'Stop'
$taskRoot = $PSScriptRoot
$taskNpm = Get-Command npm.cmd -ErrorAction Stop
$taskMaven = Get-Command mvn.cmd -ErrorAction SilentlyContinue
if (!$taskMaven) {
    $taskIdeMaven = 'D:/IntelliJ IDEA/IntelliJ IDEA 2024.3.7.1/plugins/maven/lib/maven3/bin/mvn.cmd'
    if (Test-Path -LiteralPath $taskIdeMaven) { $taskMavenPath = $taskIdeMaven } else { throw 'Maven 3.6+ is required. Add mvn to PATH, or build backend/pom.xml with IDEA.' }
} else { $taskMavenPath = $taskMaven.Source }
# 构建前端
Push-Location (Join-Path $taskRoot 'frontend')
try {
    & $taskNpm.Source ci --no-audit --no-fund
    if ($LASTEXITCODE -ne 0) { throw 'npm ci failed.' }
    & $taskNpm.Source run build
    if ($LASTEXITCODE -ne 0) { throw 'Frontend build failed.' }
} finally { Pop-Location }
# 打包后端（含测试）
Push-Location (Join-Path $taskRoot 'backend')
try {
    & $taskMavenPath clean package
    if ($LASTEXITCODE -ne 0) { throw 'Backend build or tests failed.' }
} finally { Pop-Location }
Write-Host 'Build complete. Run start.bat.' -ForegroundColor Green
