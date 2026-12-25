$runtime = Join-Path $PSScriptRoot 'runtime'
$deploymentFile = Join-Path $runtime 'deployment.json'
$ports = [ordered]@{
    'customer-service' = 8083
    'care-service' = 8084
    'meal-service' = 8085
    'approval-service' = 8086
    'pay-service' = 8087
    'platform-service' = 8088
    'ai-service' = 8089
    'gateway' = 8080
}

function Lock-Deployment {
    New-Item -ItemType Directory -Path $runtime -Force | Out-Null
    try {
        return [IO.File]::Open((Join-Path $runtime 'deployment.lock'), 'OpenOrCreate', 'ReadWrite', 'None')
    } catch [IO.IOException] {
        throw 'Another start or stop operation is using this deployment.'
    }
}

function Get-ManagedProcess([string]$Name) {
    $record = Join-Path $runtime "$Name.pid.json"
    if (-not (Test-Path -LiteralPath $record)) { return }

    $identity = Get-Content -LiteralPath $record -Raw | ConvertFrom-Json
    $process = Get-Process -Id $identity.Id -ErrorAction SilentlyContinue
    if ($process -and -not $process.HasExited -and
        $process.StartTime.ToUniversalTime().Ticks.ToString() -eq $identity.Started) {
        return $process
    }
}

function Stop-Deployment {
    # Stop the gateway and clients before the service holding the shared H2 database.
    $names = @('nacos') + @($ports.Keys)
    [array]::Reverse($names)
    $failures = @()
    foreach ($name in $names) {
        $record = Join-Path $runtime "$name.pid.json"
        try {
            $process = Get-ManagedProcess $name
            if ($process) {
                Stop-Process -InputObject $process -Force -ErrorAction Stop
                if (-not $process.WaitForExit(5000)) { throw 'Process did not exit.' }
                Write-Host "Stopped $name (PID $($process.Id))."
            }
            if (Test-Path -LiteralPath $record) { Remove-Item -LiteralPath $record }
        } catch {
            $failures += "${name}: $($_.Exception.Message)"
        }
    }
    if ($failures) { throw ($failures -join [Environment]::NewLine) }
    if (Test-Path -LiteralPath $deploymentFile) { Remove-Item -LiteralPath $deploymentFile }
}
