[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'processes.ps1')

$lock = Lock-Deployment
try {
    Stop-Deployment
} finally {
    $lock.Dispose()
}
