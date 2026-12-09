# 局域网防火墙配置脚本：以管理员权限为后端 Java 进程放行 TCP 8080 入站规则。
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
        # 规则已存在则直接启用
        Enable-NetFirewallRule -Name $taskName | Out-Null
    } else {
        # 新建仅限局域网子网访问的入站规则
        New-NetFirewallRule -Name $taskName -DisplayName "Eldercare LAN (TCP 8080, $Address)" -Group 'Eldercare' -Enabled True -Direction Inbound -Action Allow -Profile Private -Protocol TCP -LocalPort 8080 -LocalAddress $Address -RemoteAddress LocalSubnet -InterfaceAlias $taskNetwork.InterfaceAlias -Program $taskJava -EdgeTraversalPolicy Block | Out-Null
    }
    Set-Content -LiteralPath (Join-Path $taskRuntime 'lan-firewall.log') -Value "Firewall rule active for $Address on a Private profile."
} catch {
    Set-Content -LiteralPath (Join-Path $taskRuntime 'lan-firewall.log') -Value $_.Exception.Message
    exit 1
}
