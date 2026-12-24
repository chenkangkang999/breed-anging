# ============================================================
# 东软颐养中心微服务改造 —— 一键启动脚本
# 启动顺序：Nacos 注册中心 → user-service → bed-service → gateway
# 双击 start-all.bat 即可（本脚本也可单独执行）
# ============================================================
$ErrorActionPreference = 'Stop'

$root = $PSScriptRoot   # 即 microservices 目录

# ---- 环境配置（如路径不同请修改这里）----
$NacosHome = 'D:\dev-env\nacos-dist\nacos'   # Nacos 解压目录
$Java = 'D:\dev-env\jdk21\bin\java.exe'      # JDK；不存在时回退到 PATH 里的 java
if (-not (Test-Path $Java)) { $Java = 'java' }

function Test-Port([int]$Port) {
    return [bool](Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue)
}

$step = 0

# ---- 1. Nacos 注册中心 ----
$step++
if (Test-Port 8848) {
    Write-Host "[$step/8] Nacos 注册中心已在运行，跳过" -ForegroundColor Green
} else {
    Write-Host "[$step/8] 启动 Nacos 注册中心 (8848)..." -ForegroundColor Cyan
    if (Test-Path "$NacosHome\bin\startup.cmd") {
        Start-Process -FilePath "$NacosHome\bin\startup.cmd" -ArgumentList '-m', 'standalone' -WorkingDirectory "$NacosHome\bin" -WindowStyle Minimized
    } else {
        Write-Host "    未找到 Nacos：$NacosHome\bin\startup.cmd，请先下载解压并修改本脚本的 `$NacosHome" -ForegroundColor Red
    }
}

# ---- 2/3/4. 三个微服务 ----
$services = @(
    @{ Name = 'customer-service'; Dir = (Join-Path $root 'customer-service'); Jar = 'target\customer-service-1.0.0.jar'; Port = 8083 },
    @{ Name = 'care-service'; Dir = (Join-Path $root 'care-service'); Jar = 'target\care-service-1.0.0.jar'; Port = 8084 },
    @{ Name = 'meal-service'; Dir = (Join-Path $root 'meal-service'); Jar = 'target\meal-service-1.0.0.jar'; Port = 8085 },
    @{ Name = 'approval-service'; Dir = (Join-Path $root 'approval-service'); Jar = 'target\approval-service-1.0.0.jar'; Port = 8086 },
    @{ Name = 'pay-service'; Dir = (Join-Path $root 'pay-service'); Jar = 'target\pay-service-1.0.0.jar'; Port = 8087 },
    @{ Name = 'platform-service'; Dir = (Join-Path $root 'platform-service'); Jar = 'target\platform-service-1.0.0.jar'; Port = 8088 },
    @{ Name = 'gateway';      Dir = (Join-Path $root 'gateway');      Jar = 'target\gateway-1.0.0.jar';      Port = 8080 }
)

foreach ($s in $services) {
    $step++
    if (Test-Port $s.Port) {
        Write-Host "[$step/8] $($s.Name) 已在运行，跳过" -ForegroundColor Green
        continue
    }
    $jar = Join-Path $s.Dir $s.Jar
    if (-not (Test-Path $jar)) {
        Write-Host "[$step/8] 未找到 $jar，请先在 microservices 目录执行 mvn package 打包" -ForegroundColor Red
        continue
    }
    Write-Host "[$step/8] 启动 $($s.Name) ($($s.Port))..." -ForegroundColor Cyan
    Start-Process -FilePath $Java -ArgumentList '-jar', $jar -WorkingDirectory $s.Dir -WindowStyle Minimized
    # 等待该服务端口就绪再启动下一个，避免共享 H2 库多进程并发抢锁（AUTO_SERVER 竞态）
    for ($w = 0; $w -lt 90 -and -not (Test-Port $s.Port); $w++) { Start-Sleep -Seconds 1 }
}

Write-Host ''
Write-Host '启动完成。网关: http://127.0.0.1:8080    Nacos 控制台: http://127.0.0.1:8848/nacos'
Write-Host '停止请运行 stop-all.bat'
