param(
    [Parameter(Mandatory = $true)][string]$Address,
    [Parameter(Mandatory = $true)][string]$JavaPath
)

$ErrorActionPreference = 'Stop'
$taskRuntime = Join-Path $PSScriptRoot 'runtime'
try {
    New-Item -ItemType Directory -Path $taskRuntime -Force | Out-Null
    . (Join-Path $PSScriptRoot 'lan-network.ps1')
    $taskNetwork = Get-EldercarePrivateNetwork $Address
    $taskJava = (Get-Item -LiteralPath $JavaPath).FullName
    $taskName = Get-EldercareFirewallRuleName $taskNetwork $taskJava
    $taskRule = Get-NetFirewallRule -Name $taskName -ErrorAction SilentlyContinue
    if ($taskRule) {
        Enable-NetFirewallRule -Name $taskName | Out-Null
    } else {
        New-NetFirewallRule -Name $taskName -DisplayName "Eldercare LAN (TCP 8080, $Address)" -Group 'Eldercare' -Enabled True -Direction Inbound -Action Allow -Profile Private -Protocol TCP -LocalPort 8080 -LocalAddress $Address -RemoteAddress LocalSubnet -InterfaceAlias $taskNetwork.InterfaceAlias -Program $taskJava -EdgeTraversalPolicy Block | Out-Null
    }
    Set-Content -LiteralPath (Join-Path $taskRuntime 'lan-firewall.log') -Value "Firewall rule active for $Address on a Private profile."
} catch {
    Set-Content -LiteralPath (Join-Path $taskRuntime 'lan-firewall.log') -Value $_.Exception.Message
    exit 1
}
