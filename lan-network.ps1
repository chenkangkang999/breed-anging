# 局域网网络工具：探测私有网络 IPv4 地址、生成防火墙规则名、申请放行规则。
# 返回唯一可用的私有网络 IPv4 地址（可指定 Address 过滤）
function Get-EldercarePrivateNetwork([string]$Address) {
    $privateProfiles = @(Get-NetConnectionProfile | Where-Object NetworkCategory -eq 'Private')
    if (!$privateProfiles.Count) {
        throw 'No trusted Private network found. Connect to your team network and check its Windows network profile.'
    }

    $addresses = @(Get-NetIPAddress -AddressFamily IPv4 |
        Where-Object {
            $_.InterfaceIndex -in $privateProfiles.InterfaceIndex -and $_.AddressState -eq 'Preferred' -and
            $_.IPAddress -notmatch '^(127\.|169\.254\.)'
        } | Sort-Object IPAddress)
    if ($Address) { $addresses = @($addresses | Where-Object IPAddress -eq $Address) }
    if (!$addresses.Count) { throw 'No usable IPv4 address was found on the selected Private network.' }
    if ($addresses.Count -ne 1) {
        $choices = $addresses.IPAddress -join ', '
        throw "Several Private IPv4 addresses were found ($choices). Run .\start.ps1 -Lan -Client Desktop -LanAddress with the address your team uses."
    }
    return $addresses[0]
}

# 根据网卡、IP 与 Java 路径哈希生成稳定的防火墙规则名
function Get-EldercareFirewallRuleName($Network, [string]$JavaPath) {
    $identity = "$($Network.InterfaceIndex)|$($Network.IPAddress)|$($JavaPath.ToUpperInvariant())"
    $sha = [System.Security.Cryptography.SHA256]::Create()
    try {
        $checksum = $sha.ComputeHash([System.Text.Encoding]::UTF8.GetBytes($identity))
        return 'EldercareLan8080-' + ([BitConverter]::ToString($checksum, 0, 8) -replace '-', '')
    } finally { $sha.Dispose() }
}

# 以管理员权限（UAC）申请放行后端端口的防火墙规则
function Enable-EldercareLanFirewall($Network, [string]$JavaPath) {
    $ruleName = Get-EldercareFirewallRuleName $Network $JavaPath
    $rule = Get-NetFirewallRule -Name $ruleName -PolicyStore ActiveStore -ErrorAction SilentlyContinue
    if ($rule -and $rule.Enabled -eq 'True') { return }

    $script = Join-Path $PSScriptRoot 'lan-firewall.ps1'
    $arguments = @('-NoLogo', '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', ('"' + $script + '"'),
        '-Address', $Network.IPAddress, '-JavaPath', ('"' + $JavaPath + '"'))
    $setup = Start-Process -FilePath 'powershell.exe' -ArgumentList $arguments -Verb RunAs -WindowStyle Hidden -PassThru -Wait
    if ($setup.ExitCode -ne 0) { throw 'The Windows Firewall rule was not applied. Check runtime/lan-firewall.log.' }

    $rule = Get-NetFirewallRule -Name $ruleName -PolicyStore ActiveStore -ErrorAction SilentlyContinue
    if (!$rule -or $rule.Enabled -ne 'True') { throw 'The local Windows Firewall rule is not active. Check the network administrator policy.' }
}
