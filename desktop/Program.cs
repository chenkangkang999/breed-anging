/**
 * 桌面客户端入口：以 WinForms + WebView2 承载后端服务与前端页面。
 * 启动流程：先拉起后端 start.ps1，再用内嵌浏览器加载登录页。
 */
using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Runtime.InteropServices;
using System.Runtime.Versioning;
using System.Threading.Tasks;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

[assembly: TargetFramework(".NETFramework,Version=v4.7")]

namespace Eldercare.Desktop
{
    /// <summary>程序入口：初始化窗口，异步启动后端并加载登录页。</summary>
    internal static class Program
    {
        [STAThread]
        private static void Main(string[] startupArgs)
        {
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            using (Icon appIcon = Icon.ExtractAssociatedIcon(Application.ExecutablePath))
            using (var window = new MainWindow { Icon = appIcon })
            using (var context = new ApplicationContext())
            {
                // 应用空闲后执行一次：先启动后端，再加载登录页并显示主窗口
                EventHandler open = null;
                open = async (sender, args) =>
                {
                    Application.Idle -= open;
                    try
                    {
                        if (Array.IndexOf(startupArgs, "--backend-ready") < 0)
                            await StartBackendAsync();
                        await window.LoadLoginAsync();
                        context.MainForm = window;
                        window.Show();
                    }
                    catch (WebView2RuntimeNotFoundException)
                    {
                        ShowStartupError("请安装 Microsoft Edge WebView2 Runtime，再重新打开系统。");
                        context.ExitThread();
                    }
                    catch (Exception error)
                    {
                        // WebView2 会拒绝与旧版本客户端共享的用户数据目录
                        ShowStartupError(error is COMException && error.HResult == unchecked((int)0x8007139F)
                            ? "请先关闭其他已打开的颐养中心窗口，再从桌面快捷方式重新打开。"
                            : error.Message);
                        context.ExitThread();
                    }
                };
                Application.Idle += open;
                Application.Run(context);
            }
        }

        /// <summary>调用项目根目录的 start.ps1 启动后端服务，失败时抛出异常。</summary>
        private static async Task StartBackendAsync()
        {
            string project = Path.GetFullPath(Path.Combine(AppDomain.CurrentDomain.BaseDirectory, "..", ".."));
            string script = Path.Combine(project, "start.ps1");
            if (!File.Exists(script))
                throw new FileNotFoundException("找不到启动脚本。请完整解压项目后再运行。");

            var launch = new ProcessStartInfo
            {
                FileName = Path.Combine(Environment.SystemDirectory, "WindowsPowerShell", "v1.0", "powershell.exe"),
                Arguments = "-NoLogo -NoProfile -NonInteractive -ExecutionPolicy Bypass -File \"" + script + "\" -Client None",
                WorkingDirectory = project,
                UseShellExecute = false,
                CreateNoWindow = true,
                RedirectStandardOutput = true,
                RedirectStandardError = true
            };

            using (var process = Process.Start(launch))
            {
                var output = process.StandardOutput.ReadToEndAsync();
                var errors = process.StandardError.ReadToEndAsync();
                await Task.WhenAll(output, errors);
                process.WaitForExit();
                if (process.ExitCode != 0)
                {
                    string details = (output.Result + Environment.NewLine + errors.Result).Trim();
                    throw new InvalidOperationException("本机服务启动失败。请查看项目目录中 microservices\\runtime 下的启动日志。"
                        + (details.Length == 0 ? "" : "\n\n" + details));
                }
            }
        }

        /// <summary>以弹窗形式展示启动错误信息。</summary>
        private static void ShowStartupError(string message)
        {
            MessageBox.Show(message, "东软颐养中心", MessageBoxButtons.OK, MessageBoxIcon.Error);
        }
    }

    /// <summary>主窗口：承载 WebView2 浏览器并加载系统前端页面。</summary>
    internal sealed class MainWindow : Form
    {
        private static readonly Uri AppAddress = new Uri("http://127.0.0.1:8080/");
        private readonly WebView2 webView = new WebView2();

        [DllImport("user32.dll")]
        private static extern uint GetDpiForWindow(IntPtr window);

        public MainWindow()
        {
            Text = "东软颐养中心 · 智慧康养管理平台";
            StartPosition = FormStartPosition.CenterScreen;
            AutoScaleMode = AutoScaleMode.Dpi;
            BackColor = Color.FromArgb(244, 248, 240);

            webView.Dock = DockStyle.Fill;
            Controls.Add(webView);
        }

        /// <summary>初始化 WebView2 环境并加载登录页（30 秒超时）。</summary>
        public async Task LoadLoginAsync()
        {
            SizeInitialWindow();
            string profilePath = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                "Eldercare", "WebView2");
            var environment = await CoreWebView2Environment.CreateAsync(null, profilePath);
            // 在不显示宿主窗体的情况下初始化 WebView2 前，先确保子窗口句柄已创建
            if (webView.Handle == IntPtr.Zero)
                throw new InvalidOperationException("无法创建登录窗口。");
            await webView.EnsureCoreWebView2Async(environment);

            var browser = webView.CoreWebView2;
            browser.Settings.IsPasswordAutosaveEnabled = false;
            browser.NavigationStarting += KeepNavigationInApp;
            browser.NewWindowRequested += SuppressPopups;
            var navigation = new TaskCompletionSource<bool>(TaskCreationOptions.RunContinuationsAsynchronously);
            EventHandler<CoreWebView2NavigationCompletedEventArgs> loaded = (sender, args) =>
                navigation.TrySetResult(args.IsSuccess && (args.HttpStatusCode == 0 || args.HttpStatusCode < 400));
            browser.NavigationCompleted += loaded;
            try
            {
                browser.Navigate(AppAddress.AbsoluteUri);
                var completed = await Task.WhenAny(navigation.Task, Task.Delay(TimeSpan.FromSeconds(30)));
                if (completed != navigation.Task || !await navigation.Task)
                    throw new InvalidOperationException("无法打开登录页面。请确认项目完整解压后重试。");
            }
            finally
            {
                browser.NavigationCompleted -= loaded;
            }
        }

        /// <summary>根据当前屏幕 DPI 计算并设置初始窗口大小与居中位置。</summary>
        private void SizeInitialWindow()
        {
            // 只有在窗口句柄存在后，隐藏窗体才能获取真实的显示器 DPI
            IntPtr host = Handle;
            double scale = GetDpiForWindow(host) / 96.0;
            Rectangle workArea = Screen.FromHandle(host).WorkingArea;
            ClientSize = new Size((int)Math.Round(1400 * scale), (int)Math.Round(860 * scale));
            MinimumSize = new Size(
                Math.Min((int)Math.Round(820 * scale), workArea.Width),
                Math.Min((int)Math.Round(580 * scale), workArea.Height));
            Size = new Size(Math.Min(Width, workArea.Width), Math.Min(Height, workArea.Height));
            Location = new Point(
                workArea.Left + (workArea.Width - Width) / 2,
                workArea.Top + (workArea.Height - Height) / 2);
        }

        /// <summary>阻止导航离开本系统地址，保证客户端始终停留在应用内。</summary>
        private static void KeepNavigationInApp(object sender, CoreWebView2NavigationStartingEventArgs e)
        {
            Uri destination;
            e.Cancel = !Uri.TryCreate(e.Uri, UriKind.Absolute, out destination)
                || destination.Scheme != AppAddress.Scheme
                || destination.Host != AppAddress.Host
                || destination.Port != AppAddress.Port;
        }

        /// <summary>拦截新窗口请求，禁止弹出浏览器窗口。</summary>
        private static void SuppressPopups(object sender, CoreWebView2NewWindowRequestedEventArgs e)
        {
            e.Handled = true;
        }

    }
}
