# 系统启动脚本：负责拉起后端 Spring Boot 服务，并打开浏览器 / 桌面客户端。
# 用法：.\start.ps1 [-Client Browser|Desktop|None] [-Legacy] [-Nacos] [-Lan]
param(
    [ValidateSet('Browser', 'Desktop', 'None')]
    [string]$Client = 'Browser',
    [switch]$Lan,
    [string]$LanAddress,
    [switch]$Legacy,
    [switch]$Nacos,
    [string]$NacosAddress = '127.0.0.1:8848'
)

$ErrorActionPreference = 'Stop'
$taskBackend = Join-Path $PSScriptRoot 'backend'
$taskJar = Join-Path $taskBackend 'target\eldercare.jar'
$taskRuntime = Join-Path $PSScriptRoot 'runtime'
$taskDesktop = Join-Path $PSScriptRoot 'desktop\bin\Eldercare.Desktop.exe'
$taskUrl = 'http://127.0.0.1:8080'

if (!$Legacy) {
    try {
        if ($Client -eq 'Desktop' -and !(Test-Path -LiteralPath $taskDesktop -PathType Leaf)) {
            throw 'Build the desktop client with desktop/build.ps1 first.'
        }
        $taskFrontend = Join-Path $PSScriptRoot 'frontend/dist/index.html'
        if (!(Test-Path -LiteralPath $taskFrontend -PathType Leaf)) {
            throw 'Missing frontend/dist/index.html. Run rebuild.bat first.'
        }

        $taskStart = Join-Path $PSScriptRoot 'microservices/start-all.ps1'
        $taskOptions = @{ Local = !$Nacos; NacosAddress = $NacosAddress }
        if ($Lan) {
            . (Join-Path $PSScriptRoot 'lan-network.ps1')
            $taskNetwork = Get-EldercarePrivateNetwork $LanAddress
            $taskJava = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin/java.exe' }
                        else { (Get-Command java.exe -ErrorAction Stop).Source }
            Enable-EldercareLanFirewall $taskNetwork $taskJava
            $taskOptions.GatewayAddress = '0.0.0.0'
        }
        & $taskStart @taskOptions
        if ($Lan) { Write-Host "Team browser address: http://$($taskNetwork.IPAddress):8080" -ForegroundColor Cyan }
        switch ($Client) {
            'Browser' { Start-Process $taskUrl }
            'Desktop' {
                Start-Process -FilePath $taskDesktop -ArgumentList '--backend-ready' -WorkingDirectory (Split-Path $taskDesktop)
            }
        }
    } catch {
        Write-Host $_.Exception.Message -ForegroundColor Red
        exit 1
    }
    return
}

# 通过健康检查接口探测后端是否已就绪
function Test-EldercareHealth([string]$Url) {
    try {
        $health = Invoke-RestMethod -Uri "$Url/api/health" -UseBasicParsing -TimeoutSec 2
        return $health.status -eq 'ok'
    } catch { return $false }
}

# 轮询等待后端就绪，最多 35 秒
function Wait-EldercareHealth($Process, [string]$Url) {
    $deadline = [DateTime]::UtcNow.AddSeconds(35)
    do {
        if ($Process.HasExited) { throw 'Backend stopped. See runtime/server-error.log and runtime/server.log.' }
        if (Test-EldercareHealth $Url) { return }
        Start-Sleep -Milliseconds 450
    } while ([DateTime]::UtcNow -lt $deadline)
    throw "Startup timed out at $Url. See runtime/server.log."
}

# 互斥锁防止多个启动流程并发执行
$taskLock = New-Object System.Threading.Mutex($false, 'Local\EldercareServer8080')
$taskLockAcquired = $false
try {
    if ($Client -eq 'Desktop' -and !(Test-Path -LiteralPath $taskDesktop -PathType Leaf)) {
        throw 'Desktop client is missing. Extract the complete project or build the desktop folder.'
    }
    if (!(Test-Path -LiteralPath $taskJar -PathType Leaf)) {
        throw 'Missing backend/target/eldercare.jar. Run rebuild.bat first.'
    }

    try { $taskLockAcquired = $taskLock.WaitOne(15000) }
    catch [System.Threading.AbandonedMutexException] { $taskLockAcquired = $true }
    if (!$taskLockAcquired) { throw 'Another Eldercare launch is still in progress. Try again when it finishes.' }

    $taskListeners = @(Get-NetTCPConnection -State Listen -LocalPort 8080 -ErrorAction SilentlyContinue)
    $taskServer = $null
    if ($taskListeners.Count) {
        $taskListenerIds = @($taskListeners.OwningProcess | Sort-Object -Unique)
        if ($taskListenerIds.Count -ne 1) { throw 'Multiple processes are using port 8080.' }
        $taskListener = Get-CimInstance Win32_Process -Filter "ProcessId = $($taskListenerIds[0])"
        if (!$taskListener -or $taskListener.Name -notmatch '^java(w)?\.exe$' -or
            !$taskListener.CommandLine -or $taskListener.CommandLine.IndexOf($taskJar, [StringComparison]::OrdinalIgnoreCase) -lt 0) {
            throw 'Port 8080 is in use by another application or another copy of Eldercare.'
        }
        $taskServer = Get-Process -Id $taskListener.ProcessId
        Wait-EldercareHealth $taskServer $taskUrl
    }

    # 局域网模式：探测私有网络地址并配置防火墙
    if ($Lan) {
        . (Join-Path $PSScriptRoot 'lan-network.ps1')
        $taskNetwork = Get-EldercarePrivateNetwork $LanAddress
        $LanAddress = $taskNetwork.IPAddress
        $taskLanUrl = "http://${LanAddress}:8080"
        $taskJava = (Get-Command java -ErrorAction SilentlyContinue).Source
        if (!$taskJava) { throw 'Java 17 or newer is required to host Eldercare.' }
        Enable-EldercareLanFirewall $taskNetwork $taskJava

        if ($taskServer -and $LanAddress -notin $taskListeners.LocalAddress) {
            # The same database can only be opened by one server process.
            Stop-Process -Id $taskServer.Id
            if (!$taskServer.WaitForExit(10000)) { throw 'The previous Eldercare server did not stop.' }
            $taskServer = $null
        }
    }

    # 若无在运行的后端，则启动 Java 进程
    if (!$taskServer) {
        if (!$taskJava) { $taskJava = (Get-Command java -ErrorAction SilentlyContinue).Source }
        if (!$taskJava) { throw 'Java 17 or newer is required. Install a JDK, then start again.' }
        New-Item -ItemType Directory -Path $taskRuntime -Force | Out-Null
        $taskArguments = @('-jar', ('"' + $taskJar + '"'), '--server.port=8080', '--server.address=127.0.0.1')
        if ($Lan) { $taskArguments += "--eldercare.lan-address=$LanAddress" }
        $taskServer = Start-Process -FilePath $taskJava -ArgumentList $taskArguments -WorkingDirectory $taskBackend -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $taskRuntime 'server.log') -RedirectStandardError (Join-Path $taskRuntime 'server-error.log')
        Set-Content -LiteralPath (Join-Path $taskRuntime 'server.pid') -Value $taskServer.Id -Encoding ascii
        Wait-EldercareHealth $taskServer $taskUrl
    }

    if ($Lan) {
        Wait-EldercareHealth $taskServer $taskLanUrl
        Write-Host "Team browser address: $taskLanUrl" -ForegroundColor Cyan
    } else {
        Write-Host "Eldercare running: $taskUrl" -ForegroundColor Green
    }

    # 按客户端类型打开浏览器或桌面窗口
    switch ($Client) {
        'Browser' { Start-Process $taskUrl }
        'Desktop' { Start-Process -FilePath $taskDesktop -ArgumentList '--backend-ready' -WorkingDirectory (Split-Path $taskDesktop) }
    }
} catch {
    Write-Host $_.Exception.Message -ForegroundColor Red
    exit 1
} finally {
    if ($taskLockAcquired) { $taskLock.ReleaseMutex() }
    $taskLock.Dispose()
}
