# ============================================================
# 东软颐养中心微服务改造 —— 一键停止脚本
# 按端口停止 gateway(8080) / user-service(8081) / bed-service(8082) 和 Nacos(8848)
# 双击 stop-all.bat 即可（本脚本也可单独执行）
# ============================================================
$ErrorActionPreference = 'SilentlyContinue'

$ports = 8080, 8083, 8084, 8085, 8086, 8087, 8088, 8848
$stopped = @()

foreach ($port in $ports) {
    $procIds = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue |
        Select-Object -ExpandProperty OwningProcess -Unique
    foreach ($procId in $procIds) {
        Stop-Process -Id $procId -Force -ErrorAction SilentlyContinue
        $stopped += $procId
    }
}

if ($stopped.Count -gt 0) {
    Write-Host "已停止进程 PID: $($stopped -join ', ')"
} else {
    Write-Host '没有发现正在运行的微服务进程'
}
