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
    internal static class Program
    {
        [STAThread]
        private static void Main()
        {
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            using (Icon appIcon = Icon.ExtractAssociatedIcon(Application.ExecutablePath))
            using (var window = new MainWindow { Icon = appIcon })
            using (var context = new ApplicationContext())
            {
                EventHandler open = null;
                open = async (sender, args) =>
                {
                    Application.Idle -= open;
                    try
                    {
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
                        // WebView2 can reject a profile shared with an older running client.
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
                    throw new InvalidOperationException("本机服务启动失败。请查看项目目录中的 runtime\\server.log 和 runtime\\server-error.log。"
                        + (details.Length == 0 ? "" : "\n\n" + details));
                }
            }
        }

        private static void ShowStartupError(string message)
        {
            MessageBox.Show(message, "东软颐养中心", MessageBoxButtons.OK, MessageBoxIcon.Error);
        }
    }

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

        public async Task LoadLoginAsync()
        {
            SizeInitialWindow();
            string profilePath = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                "Eldercare", "WebView2");
            var environment = await CoreWebView2Environment.CreateAsync(null, profilePath);
            // Create the child handle before initializing WebView2 without displaying the host form.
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

        private void SizeInitialWindow()
        {
            // The hidden form has a real monitor DPI only after its window handle exists.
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

        private static void KeepNavigationInApp(object sender, CoreWebView2NavigationStartingEventArgs e)
        {
            Uri destination;
            e.Cancel = !Uri.TryCreate(e.Uri, UriKind.Absolute, out destination)
                || destination.Scheme != AppAddress.Scheme
                || destination.Host != AppAddress.Host
                || destination.Port != AppAddress.Port;
        }

        private static void SuppressPopups(object sender, CoreWebView2NewWindowRequestedEventArgs e)
        {
            e.Handled = true;
        }

    }
}
