[CmdletBinding()]
param(
    [switch]$Local,
    [string]$NacosAddress = '127.0.0.1:8848',
    [string]$NacosHome = $env:NACOS_HOME,
    [string]$Java,
    [string]$GatewayAddress = '127.0.0.1',
    [ValidateRange(1, 65535)][int]$GatewayPort = 8080,
    [ValidateRange(5, 600)][int]$TimeoutSeconds = 120
)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
. (Join-Path $PSScriptRoot 'processes.ps1')

function Test-Ready([string]$Url) {
    try {
        $response = Invoke-WebRequest -Uri $Url -UseBasicParsing -TimeoutSec 2
        return $response.StatusCode -eq 200
    } catch {
        return $false
    }
}

function Wait-Ready([string]$Name, [string]$Url, [Diagnostics.Process]$Process) {
    $deadline = [DateTime]::UtcNow.AddSeconds($TimeoutSeconds)
    do {
        if ($Process -and $Process.HasExited) {
            throw "$Name exited during startup. See $runtime/$Name.out.log and $runtime/$Name.err.log."
        }
        if (Test-Ready $Url) { return }
        Start-Sleep -Seconds 1
    } while ([DateTime]::UtcNow -lt $deadline)
    throw "$Name did not become ready at $Url within $TimeoutSeconds seconds. See $runtime."
}

function Start-ManagedJava([string]$Name, [string[]]$JavaArguments, [string]$WorkingDirectory) {
    $process = Start-Process -FilePath $javaExecutable -ArgumentList $JavaArguments `
        -WorkingDirectory $WorkingDirectory -WindowStyle Hidden -PassThru `
        -RedirectStandardOutput (Join-Path $runtime "$Name.out.log") `
        -RedirectStandardError (Join-Path $runtime "$Name.err.log")
    try {
        @{
            Id = $process.Id
            Started = $process.StartTime.ToUniversalTime().Ticks.ToString()
        } | ConvertTo-Json -Compress | Set-Content -LiteralPath (Join-Path $runtime "$Name.pid.json") -Encoding UTF8
    } catch {
        if (-not $process.HasExited) { Stop-Process -InputObject $process -Force }
        throw
    }
    return $process
}

$ports['gateway'] = $GatewayPort
if (@($ports.Values | Select-Object -Unique).Count -ne $ports.Count) {
    throw 'The gateway port overlaps a business service port.'
}
$gatewayIp = [Net.IPAddress]::Parse($GatewayAddress)
$healthHost = switch ($gatewayIp.ToString()) {
    '0.0.0.0' { '127.0.0.1' }
    '::' { '[::1]' }
    default {
        if ($gatewayIp.AddressFamily -eq 'InterNetworkV6') { "[$gatewayIp]" }
        else { "$gatewayIp" }
    }
}
$gatewayUrl = "http://${healthHost}:$GatewayPort"
$gatewayHealth = "$gatewayUrl/api/health"
if (-not $Local) {
    $nacosUri = [uri]"http://$NacosAddress"
    if ($nacosUri.AbsolutePath -ne '/' -or $nacosUri.UserInfo -or $nacosUri.Query -or $nacosUri.Fragment) {
        throw 'Use host:port for NacosAddress.'
    }
    $nacosHealth = "$($nacosUri.GetLeftPart('Authority'))/nacos/v1/console/health/readiness"
}

$lock = Lock-Deployment
try {
    $running = @(@('nacos') + @($ports.Keys) | Where-Object { Get-ManagedProcess $_ })
    if ($running.Count -gt 0) {
        if (Test-Path -LiteralPath $deploymentFile) {
            $started = Get-Content -LiteralPath $deploymentFile -Raw | ConvertFrom-Json
            $unready = @($ports.Keys | Where-Object {
                $url = if ($_ -eq 'gateway') { $gatewayHealth } else { "http://127.0.0.1:$($ports[$_])/actuator/health" }
                $_ -notin $running -or -not (Test-Ready $url)
            })
            if (-not $unready -and $started.Local -eq [bool]$Local -and
                $started.GatewayAddress -eq $GatewayAddress -and $started.GatewayPort -eq $GatewayPort -and
                ($Local -or ($started.NacosAddress -eq $NacosAddress -and (Test-Ready $nacosHealth)))) {
                Write-Host "The managed services are already ready at $gatewayUrl."
                return
            }
        }
        throw "The existing deployment is partial or uses different settings. Run stop-all.ps1 before restarting."
    }

    $listeners = [Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners()
    $usedPorts = @($ports.Values | Where-Object { $_ -in $listeners.Port })
    if ($usedPorts) { throw "These ports are already in use: $($usedPorts -join ', ')." }

    foreach ($serviceName in $ports.Keys) {
        $jar = Join-Path $PSScriptRoot "$serviceName/target/$serviceName-1.0.0.jar"
        if (-not (Test-Path -LiteralPath $jar -PathType Leaf)) {
            throw "Missing $jar. Run mvn clean package in $PSScriptRoot."
        }
    }

    if (-not $Java -and $env:JAVA_HOME) { $Java = Join-Path $env:JAVA_HOME 'bin/java.exe' }
    if (-not $Java) { $Java = 'java.exe' }
    $javaExecutable = $null
    foreach ($candidate in @(Get-Command -Name $Java -CommandType Application -All -ErrorAction SilentlyContinue)) {
        $javaInformation = @(& $candidate.Source --version 2>$null)
        if ($LASTEXITCODE -eq 0 -and $javaInformation[0] -match '(?i)^(?:openjdk|java)\s+(?<major>\d+)' -and
            [int]$Matches.major -ge 17) {
            $javaExecutable = $candidate.Source
            break
        }
    }
    if (-not $javaExecutable) { throw 'Java 17 or later is required. Set JAVA_HOME or pass -Java.' }

    try {
        if (-not $Local -and -not (Test-Ready $nacosHealth)) {
            if ($NacosHome) {
                if (-not $nacosUri.IsLoopback) { throw 'NacosHome can only start a loopback Nacos address.' }
                if ($nacosUri.Port -in $listeners.Port) {
                    throw "Another process is listening on Nacos port $($nacosUri.Port)."
                }
                $nacosRoot = (Resolve-Path -LiteralPath $NacosHome).Path
                $nacosJar = Join-Path $nacosRoot 'target/nacos-server.jar'
                if (-not (Test-Path -LiteralPath $nacosJar -PathType Leaf)) {
                    throw "Nacos 2.5.5 distribution JAR was not found at $nacosJar."
                }

                # Launch the standalone Nacos distribution directly so shutdown owns the actual Java PID.
                $nacosConfig = [uri]((Join-Path $nacosRoot 'conf') + '/')
                $nacosArguments = @(
                    '-Xms256m', '-Xmx512m', '-Dnacos.standalone=true',
                    ('-Dnacos.home="{0}"' -f $nacosRoot),
                    '-Dloader.path=plugins,plugins/health,plugins/cmdb,plugins/selector',
                    '-jar', ('"{0}"' -f $nacosJar),
                    "--spring.config.additional-location=$($nacosConfig.AbsoluteUri)",
                    ('--logging.config="{0}"' -f (Join-Path $nacosRoot 'conf/nacos-logback.xml')),
                    '--server.address=127.0.0.1', "--server.port=$($nacosUri.Port)"
                )
                $nacosProcess = Start-ManagedJava 'nacos' $nacosArguments $nacosRoot
                Wait-Ready 'Nacos' $nacosHealth $nacosProcess
            } else {
                throw "Nacos is unavailable at $NacosAddress. Start it in standalone mode, provide -NacosHome, or use -Local."
            }
        }

        foreach ($serviceName in $ports.Keys) {
            $port = $ports[$serviceName]
            $bindAddress = if ($serviceName -eq 'gateway') { $GatewayAddress } else { '127.0.0.1' }
            $healthUrl = if ($serviceName -eq 'gateway') { $gatewayHealth } else { "http://127.0.0.1:$port/actuator/health" }
            $jar = Join-Path $PSScriptRoot "$serviceName/target/$serviceName-1.0.0.jar"
            $javaArguments = @('-jar', ('"{0}"' -f $jar), "--server.address=$bindAddress", "--server.port=$port")
            if ($Local) {
                $javaArguments += '--spring.cloud.nacos.discovery.enabled=false'
                if ($serviceName -eq 'gateway') { $javaArguments += '--spring.profiles.active=local' }
            } else {
                $javaArguments += "--spring.cloud.nacos.discovery.server-addr=$NacosAddress"
                $javaArguments += '--spring.cloud.nacos.discovery.ip=127.0.0.1'
            }

            Write-Host "Starting $serviceName ($port)..."
            $process = Start-ManagedJava $serviceName $javaArguments $PSScriptRoot
            Wait-Ready $serviceName $healthUrl $process
        }

        @{
            Local = [bool]$Local
            NacosAddress = $NacosAddress
            GatewayAddress = $GatewayAddress
            GatewayPort = $GatewayPort
        } | ConvertTo-Json -Compress | Set-Content -LiteralPath $deploymentFile -Encoding UTF8
        Write-Host "All services are ready at $gatewayUrl."
    } catch {
        $startupError = $_
        try { Stop-Deployment } catch { Write-Warning "Failed to stop a managed process. $_" }
        throw $startupError
    }
} finally {
    $lock.Dispose()
}
