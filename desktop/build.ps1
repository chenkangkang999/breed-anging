# 桌面客户端构建脚本：下载 WebView2 依赖程序集，再用 csc 编译生成 Eldercare.Desktop.exe。
$ErrorActionPreference = 'Stop'
$webViewVersion = '1.0.3537.50'
$packageUrl = "https://api.nuget.org/v3-flatcontainer/microsoft.web.webview2/$webViewVersion/microsoft.web.webview2.$webViewVersion.nupkg"
$packagePath = [IO.Path]::GetTempFileName()
$binPath = Join-Path $PSScriptRoot 'bin'
$compiler = Join-Path $env:SystemRoot 'Microsoft.NET/Framework64/v4.0.30319/csc.exe'

try {
    Invoke-WebRequest -Uri $packageUrl -OutFile $packagePath -UseBasicParsing
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $package = [IO.Compression.ZipFile]::OpenRead($packagePath)
    try {
        New-Item -ItemType Directory -Path $binPath -Force | Out-Null
        # 需要从 WebView2 NuGet 包中提取的运行库文件
        $runtimeFiles = @{
            'lib/net462/Microsoft.Web.WebView2.Core.dll' = 'Microsoft.Web.WebView2.Core.dll'
            'lib/net462/Microsoft.Web.WebView2.WinForms.dll' = 'Microsoft.Web.WebView2.WinForms.dll'
            'runtimes/win-x64/native/WebView2Loader.dll' = 'WebView2Loader.dll'
            'LICENSE.txt' = 'WebView2-LICENSE.txt'
            'NOTICE.txt' = 'WebView2-NOTICE.txt'
        }
        foreach ($packageEntry in $runtimeFiles.Keys) {
            $entry = $package.GetEntry($packageEntry)
            $destination = Join-Path $binPath $runtimeFiles[$packageEntry]
            [IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $destination, $true)
        }
    } finally {
        $package.Dispose()
    }

    $clientExe = Join-Path $binPath 'Eldercare.Desktop.exe'
    $sourceFile = Join-Path $PSScriptRoot 'Program.cs'
    $clientIcon = Join-Path $PSScriptRoot 'eldercare.ico'
    $manifest = Join-Path $PSScriptRoot 'app.manifest'
    $configuration = Join-Path $PSScriptRoot 'App.config'
    $coreAssembly = Join-Path $binPath 'Microsoft.Web.WebView2.Core.dll'
    $formsAssembly = Join-Path $binPath 'Microsoft.Web.WebView2.WinForms.dll'
    # 使用 .NET Framework 自带的 csc 编译器编译桌面程序
    $compileArguments = @(
        '/nologo', '/target:winexe', '/platform:x64', '/optimize+', '/codepage:65001'
        "/out:$clientExe", "/win32icon:$clientIcon", "/win32manifest:$manifest"
        '/reference:System.dll', '/reference:System.Drawing.dll', '/reference:System.Windows.Forms.dll'
        "/reference:$coreAssembly", "/reference:$formsAssembly", $sourceFile
    )
    & $compiler @compileArguments
    if ($LASTEXITCODE -ne 0) {
        throw "Desktop compilation failed (csc exit code $LASTEXITCODE)."
    }
    # 编译成功后复制 App.config 作为 exe 配置文件
    Copy-Item -LiteralPath $configuration -Destination "$clientExe.config" -Force
    Write-Host "Desktop application built: $clientExe"
} finally {
    Remove-Item -LiteralPath $packagePath -ErrorAction SilentlyContinue
}
