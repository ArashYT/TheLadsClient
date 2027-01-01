using TheLadsLauncher.Controls;
using System;
using System.Net.Http;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Text.RegularExpressions;
using System.Threading;
using System.Threading.Tasks;
using System.Text.Json;
using System.Text.Json.Nodes;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Input.Platform;
using Avalonia.Interactivity;
using Avalonia.LogicalTree;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Platform.Storage;
using Avalonia.Threading;
using Avalonia.Markup.Xaml.Templates;
using Avalonia.Controls.Templates;
using System.Runtime.InteropServices;
using CmlLib.Core;
using CmlLib.Core.Auth;
using XboxAuthNet.Game;
using CmlLib.Core.Auth.Microsoft;
using CmlLib.Core.ProcessBuilder;
using XboxAuthNet.XboxLive;
using XboxAuthNet.Game.Msal;
using XboxAuthNet.Game.Msal.OAuth;
using Microsoft.Identity.Client;
using TheLadsLauncher.Services;
using TheLadsLauncher.Views;

namespace TheLadsLauncher;



public partial class MainWindow : Window
{
    private MicrosoftAccountService loginHandler = null!;
    private LauncherSettings settings;
    private readonly TheLadsLauncher.Services.IProfileService _profileService = TheLadsLauncher.Services.ProfileService.Instance;
    private readonly TheLadsLauncher.Services.IJavaService _javaService = TheLadsLauncher.Services.JavaService.Instance;
    private readonly TheLadsLauncher.Services.IPathService _pathService = TheLadsLauncher.Services.PathService.Instance;
    private AvaloniaMsalProvider? _msalProvider;
    private CancellationTokenSource? _authCts;
    private bool _addingAccount;
    private bool _accountCacheRecoveryShown;
    private readonly Dictionary<string, string> _accountNotices = new(StringComparer.OrdinalIgnoreCase);
    private bool _launching;
    private CancellationTokenSource? _launchCts; // the launch overlay's Cancel, until the game process starts
    private bool _populatingProfileSelector = false;
    private readonly Dictionary<string, TheLadsLauncher.Services.AutoRelaunchPolicy> _relaunchPolicies = new(StringComparer.OrdinalIgnoreCase);
    private TheLadsLauncher.Services.AutoRelaunchPolicy GetRelaunchPolicy(string profileId)
    {
        if (!_relaunchPolicies.TryGetValue(profileId, out var policy))
            _relaunchPolicies[profileId] = policy = new TheLadsLauncher.Services.AutoRelaunchPolicy();
        return policy;
    }

    private string _selectedAccountInternal = "";
    private string _selectedAccount 
    {
        get => _selectedAccountInternal;
        set 
        {
            _selectedAccountInternal = value;
            if (settings != null)
            {
                settings.MainAccount = value;
                settings.Save();
            }
            if (RemoveAccountBtn != null)
            {
                RemoveAccountBtn.Content = string.IsNullOrEmpty(value) ? "Remove Account" : $"Remove '{value.Replace("_", "__")}'";
                RemoveAccountBtn.IsEnabled = !string.IsNullOrEmpty(value);
            }
            ExperiencesPage?.RefreshState();
        }
    }
    // Alt-account launch override: when non-empty, the next launch uses this account
    // WITHOUT changing _selectedAccount (the user's main). Set via LaunchAccountSelector.
    private string _launchAccountOverride = "";
    private bool _populatingLaunchSelector = false;
    private bool _showingMicrosoftSetup;
    // Games this launcher started, with their game folder. Touched only on the UI thread.
    private readonly Dictionary<Process, string> _runningProcesses = new();
    private string _exitReason = "the window was closed by the user"; // what Program.ExitBreadcrumb writes when the window closes
    private DispatcherTimer? _updateCheckTimer;
    private DispatcherTimer? _usageHeartbeatTimer;
    // --preview-shared <outputDir>: sandbox-only screenshot/JSON capture of the shared-content surfaces, then exit.
    private string? _previewSharedOutput;
    // --preview-mods <outputDir>: sandbox-only capture of the Mods page for every filter, then exit.
    private string? _previewModsOutput;
    private string? _previewWorldsOutput;
    private string? _previewServersOutput;

    // ── 16:9 aspect ratio lock ───────────────────────────────────────────────
    private bool   _lockAspect     = false;
    private bool   _adjustingAspect = false;
    private const  double ASPECT_RATIO   = 16.0 / 9.0;
    private const  double DEFAULT_WIDTH  = 1280.0; // 16:9 (1280 x 720)
    private const  double DEFAULT_HEIGHT = 720.0;
    private DispatcherTimer _statsTimer;
    private DispatcherTimer? _logTimer;
    private readonly Process _self = Process.GetCurrentProcess();
    private DispatcherTimer _particleTimer;
    private ParticleMeshControl? _meshControl;
    private bool _meshControlAdded;
    private Avalonia.Controls.TrayIcon? _trayIcon;

    // CPU & Download Tracking
    private TimeSpan _lastCpuTime = TimeSpan.Zero;
    private DateTime _lastCpuCheck = DateTime.UtcNow;
    private DateTime _lastDownloadTime = DateTime.UtcNow;
    private long _lastBytes = 0;

    // Particles
    private List<Particle> _particles = new();
    private Random _rng = new();

    // Nebula blobs (slow-drifting red glow clouds behind the particle mesh)
    private class NebulaBlob
    {
        public double X, Y, Radius, VX, VY, Phase, PulseSpeed, BaseOpacity;
    }
    private List<NebulaBlob> _nebulae = new();

    // Logging
    private Queue<string> logLines = new();
    private List<string> allLogLines = new();
    private bool _logDirty;

    // Web Client
    private System.Net.Http.HttpClient _httpClient = new();

    public MainWindow()
    {
        InitializeComponent();
        // The sandbox preview captures draw the window into a bitmap: they open it off screen and never activate it (the owner may be playing).
        if (Environment.GetCommandLineArgs().Any(a => a.StartsWith("--preview-", StringComparison.Ordinal)))
        {
            ShowActivated = false;
            WindowStartupLocation = WindowStartupLocation.Manual;
            Position = new PixelPoint(-32000, -32000);
        }
        // After an update the new launcher opens exactly where the old one was, under the bridge's snapshot of it.
        else if (UpdateBridge.TryParseRestoreWindow(Environment.GetCommandLineArgs(), out var restorePosition, out var restoreWidth, out var restoreHeight, out var restoreState))
        {
            WindowStartupLocation = WindowStartupLocation.Manual;
            Position = restorePosition;
            Width = restoreWidth;
            Height = restoreHeight;
            WindowState = restoreState;
        }
        // The window is invisible until its first frame is composed (no redirection bitmap), so the bridge is told only after
        // a frame has rendered: the second animation-frame callback runs after the first frame went out.
        Opened += (_, _) =>
        {
            RequestAnimationFrame(_ => RequestAnimationFrame(_ => Dispatcher.UIThread.Post(_launcherShown.FramePresented, DispatcherPriority.Background)));
            DispatcherTimer.RunOnce(() => { if (_launcherShown.Fallback()) Log("[Updater] No frame 2 s after opening; told the update bridge anyway."); },
                TimeSpan.FromSeconds(2), DispatcherPriority.Background);
            // Modpack screenshots left in an instance (a pack without Lads Core, or the launcher closed mid-game).
            if (settings.SyncScreenshotsToGlobal)
                _ = Task.Run(() =>
                {
                    try { InstanceScreenshots.MoveAll(_pathService.BaseDirectory, SharedContentService.Instance.ScreenshotsDirectory); }
                    catch (Exception ex) { Log($"[Sync] Modpack screenshots were not moved: {ex.Message}"); }
                });
        };
        _autoUpdater.PrepareRestart = PrepareUpdateRestart;

        _httpClient.DefaultRequestHeaders.UserAgent.ParseAdd("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36");

        settings = LauncherSettings.Load();
        _orphanedGames = SnapshotRunningMarkers(); // before anything reads a marker: a dead game's marker is deleted by the first read
        InitializeProductivity();
        TheLadsLauncher.Services.NotificationService.Initialize(new TheLadsLauncher.Services.AvaloniaWindowNotifier(new Avalonia.Controls.Notifications.WindowNotificationManager(this)));
        InitializeDeepLinking();
        if (settings.LauncherVersion != Program.Version)
        {
            settings.LauncherVersion = Program.Version;
            
            // Migrate to the default version and new Packwiz URLs if the user has legacy settings
            if (settings.FabricVersion.Contains("26.1.2") || settings.FabricVersion == "fabric-loader-0.19.2-26.1.2")
                settings.FabricVersion = $"fabric-loader-{GameVersionPolicy.DefaultFabricLoader(GameVersionPolicy.DefaultMinecraftVersion)}-{GameVersionPolicy.DefaultMinecraftVersion}";
            
            if (settings.PackwizPath.Contains("The Lads Client Packwiz") || settings.PackwizPath.Contains("Arash"))
                settings.PackwizPath = Path.Combine(TheLadsLauncher.Services.PathService.Instance.BaseDirectory, "packwiz");
                
            if (settings.PackwizUrl.Contains("The%20Lads%20Client%20Packwiz"))
                settings.PackwizUrl = "https://raw.githubusercontent.com/ArashYT/TheLadsClient/main/Packwiz/pack.toml";
            
            settings.Save();
        }
        
        Log($"[Settings] Loaded settings from BaseDirectory: {AppDomain.CurrentDomain.BaseDirectory}");
        Log($"[Settings] ModrinthApiUrl: '{settings.ModrinthApiUrl}', CurseForgeApiUrl: '{settings.CurseForgeApiUrl}', OverrideVersion: '{settings.SelectedMinecraftVersionOverride}', FabricVersion: '{settings.FabricVersion}'");
        AddOfflineAccountBtn.IsVisible = AddOfflineAccountHint.IsVisible = IsDevOfflineAllowed;
        InitializeAuthentication();

        // Removed automation Trigger login
        
#if DEBUG
        // Print API reflection info for accounts
        try
        {
            foreach (var prop in typeof(XboxAuthNet.Game.Accounts.IXboxGameAccount).GetProperties())
                Log($"[IXboxGameAccount Prop] {prop.Name}");
            foreach (var method in typeof(XboxAuthNet.Game.Accounts.IXboxGameAccountManager).GetMethods())
                Log($"[IXboxGameAccountManager Method] {method.Name}");
        }
        catch (Exception ex)
        {
            Log($"[Reflection ERROR] {ex.Message}");
        }
#endif

        var args = Environment.GetCommandLineArgs();
        if (args.Contains("--auto-login"))
        {
            Log("[AUTOMATION] --auto-login detected. Triggering AddNewAccount...");
            Dispatcher.UIThread.Post(async () =>
            {
                await Task.Delay(1000);
                await AddNewAccount();
            });
        }
        else if (IsDevOfflineAllowed && args.Contains("--auto-launch-offline"))
        {
            Log("[AUTOMATION] --auto-launch-offline detected. Triggering LaunchGame...");
            // QA: LADS_DEV_OFFLINE_NAME lets two games on one PC be two different players
            string offlineName = Environment.GetEnvironmentVariable("LADS_DEV_OFFLINE_NAME") is { Length: > 0 } n ? n : "TestPlayer";
            if (!settings.OfflineAccounts.Contains(offlineName))
            {
                settings.OfflineAccounts.Add(offlineName);
                settings.Save();
            }
            Dispatcher.UIThread.Post(async () =>
            {
                try
                {
                    await Task.Delay(2000);
                    _selectedAccount = offlineName;
                    await LaunchGame();
                }
                catch (Exception ex)
                {
                    Log($"[Auto-Launch Error] {ex.Message}");
                }
            });
        }
        
        LoadSettingsUI();
        InitializeLanguageSetting();
        InitializeSettingsAutoSave();
        SkinsPage.SkinApplied += ShowAppliedSkin;
        DiscordPresence.Log = Log;
        DiscordPresence.Enable(settings.DiscordRichPresence);
        // Every other launcher window (a dialog) shows on Discord by its title while it is open; the game splash runs with the game.
        WindowOpenedEvent.AddClassHandler<Window>((window, _) => { if (window is not MainWindow and not Views.GameStartupSplash) DiscordPresence.Dialog(window.Title); });
        WindowClosedEvent.AddClassHandler<Window>((window, _) => { if (window is not MainWindow and not Views.GameStartupSplash) DiscordPresence.Dialog(null); });
        ModsSubTabControl.SelectionChanged += ModsSubTab_SelectionChanged;
        WatchGalleryVisibility();
        LauncherStartupOverlay.PropertyChanged += (_, e) => { if (e.Property == IsVisibleProperty && !LauncherStartupOverlay.IsVisible) ReleaseMiningFrames(); };
        if (!string.IsNullOrEmpty(_profileService.StartupWarning))
        {
            Log($"[Profiles] {_profileService.StartupWarning}");
            Dispatcher.UIThread.Post(async () =>
            {
                await ShowLadsDialogAsync("Profiles Recovered", _profileService.StartupWarning);
            });
        }
        PopulateLaunchProfileSelector();
        LoadProfilesUI();
        LoadAccounts();
        InitClientImport(args);
        if (args.Contains("--preview-accounts")) Dispatcher.UIThread.Post(() => NavigateTo("Accounts"));
        // Program.Main already refused this switch unless THELADS_DIR and LADS_GLOBAL_MINECRAFT_DIR point at a sandbox.
        int previewShared = Array.IndexOf(args, "--preview-shared");
        if (previewShared >= 0 && previewShared + 1 < args.Length) _previewSharedOutput = Path.GetFullPath(args[previewShared + 1]);
        int previewMods = Array.IndexOf(args, "--preview-mods");
        if (previewMods >= 0 && previewMods + 1 < args.Length) _previewModsOutput = Path.GetFullPath(args[previewMods + 1]);
        int previewWorlds = Array.IndexOf(args, "--preview-worlds");
        if (previewWorlds >= 0 && previewWorlds + 1 < args.Length) _previewWorldsOutput = Path.GetFullPath(args[previewWorlds + 1]);
        int previewServers = Array.IndexOf(args, "--preview-servers");
        if (previewServers >= 0 && previewServers + 1 < args.Length) _previewServersOutput = Path.GetFullPath(args[previewServers + 1]);

        // Enable drag-and-drop of .jar files onto the Mods page to install them.
        if (ModsPage != null)
        {
            ModsPage.AddHandler(DragDrop.DragOverEvent, ModsPage_DragOver);
            ModsPage.AddHandler(DragDrop.DropEvent, ModsPage_Drop);
        }

        // === Startup/update screen: glowing logo, progress bar with a sweeping shine, mining animation ===
        const double startupBarWidth = 560.0;
        var startupSw = System.Diagnostics.Stopwatch.StartNew();
        int dots = 0;
        double dotAccumulatorMs = 0, lastTickMs = 0;
        // After an update the bridge left the bar at 100%; the new launcher continues from there instead of restarting at 0.
        _startupProgress = new StartupProgress(UpdateBridge.TryParseRestoreWindow(args, out _, out _, out _, out _) ? 1 : 0);
        int pinnedCycle = Array.IndexOf(args, UpdateBridge.MiningCycleArg);
        if (pinnedCycle >= 0 && pinnedCycle + 1 < args.Length && int.TryParse(args[pinnedCycle + 1], out int cycleNumber)) StartupMining.PinnedCycle = cycleNumber;
        StartupMining.Scene = Controls.Scenes.SceneRegistry.Choose(args, settings);
        StartupProgressFill.Width = startupBarWidth * _startupProgress.Value;
        StartupMining.Progress = _startupProgress.Value;
        StartupPercentText.Text = StartupProgress.Percent(_startupProgress.Value) + "%";
        if (settings.ReducedMotion) StartupMining.Freeze(StartupMining.Scene.ReducedMotionTime);
        var startupAnimTimer = _startupAnimTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(33) };
        startupAnimTimer.Tick += (s, e) =>
        {
            double t = startupSw.Elapsed.TotalMilliseconds, dt = t - lastTickMs;
            lastTickMs = t;
            double shownProgress = _startupProgress.Step(dt / 1000.0, _startupDownload, _startupComplete);
            StartupProgressFill.Width = startupBarWidth * shownProgress;
            StartupMining.Progress = shownProgress;
            StartupPercentText.Text = StartupProgress.Percent(shownProgress) + "%";
            if (settings.ReducedMotion) return;

            // Soft glow breathing around the logo (the logo itself stays still)
            if (StartupLogoImage?.Effect is Avalonia.Media.DropShadowEffect glow)
            {
                double g = 0.5 + 0.5 * Math.Sin(t / 450.0);
                glow.Opacity = 0.3 + 0.55 * g;
                glow.BlurRadius = 16 + 18 * g;
            }
            if (StartupProgressShine.RenderTransform is Avalonia.Media.TranslateTransform shine)
                shine.X = -110 + (Controls.Scenes.StartupScene.Now * 1000.0 % 1600.0) / 1600.0 * (startupBarWidth + 110);   // wall clock, like the bridge's shine

            // Animated trailing dots
            dotAccumulatorMs += dt;
            if (dotAccumulatorMs >= 350)
            {
                dotAccumulatorMs = 0;
                dots = (dots + 1) % 4;
                LoadingDots.Text = new string('.', dots);
            }
        };
        startupAnimTimer.Start();

        this.Loaded += async (s, e) =>
        {
            int startupPreview = Array.IndexOf(args, "--preview-startup");
            if (startupPreview >= 0) { await RunStartupPreviewAsync(Path.GetFullPath(args[startupPreview + 1])); return; }
            int handoffPreview = Array.IndexOf(args, "--preview-handoff");
            if (handoffPreview >= 0) { await RunHandoffPreviewAsync(Path.GetFullPath(args[handoffPreview + 1]), Path.GetFullPath(args[handoffPreview + 2])); return; }
            // Updates install before the launcher opens: this screen waits for the check (up to 10 s, a slow or offline network
            // then carries on in the background and offers its update through the title-bar button) and for a started download.
            var startupPoll = PollForUpdatesAsync();
            await Task.WhenAny(startupPoll, Task.Delay(10_000));
            while (!startupPoll.IsCompleted && _startupDownload != null) await Task.WhenAny(startupPoll, Task.Delay(100));
            if (_windowClosed) return;
            // The bar finishes its last stretch to 100% before the screen goes (about 0.4 s; nothing at all after an update, it starts full).
            _startupComplete = true;
            for (int waited = 0; !_startupProgress.Finished && waited < 800 && !_windowClosed; waited += 16) await Task.Delay(16);
            if (_windowClosed) return;
            Log($"[Startup] Launcher ready in {(DateTime.Now - System.Diagnostics.Process.GetCurrentProcess().StartTime).TotalMilliseconds:0} ms.");
            startupAnimTimer.Stop();
            StartupMining.Stop();
            StartupProgressFill.Width = startupBarWidth;
            StartupMining.Progress = 1;
            StartupPercentText.Text = "100%";
            Controls.Motion.FadeOut(LauncherStartupOverlay, 180);
            _launcherShown.StartupFinished();   // still running after a startup install means it failed: dismiss its bridge now, not after 15 s
            if (Program.InitialDeepLink != null)
            {
                var initial = Program.InitialDeepLink;
                Program.InitialDeepLink = null;
                _ = HandleDeepLinkAsync(initial);
            }
            int experienceUpdate = Array.IndexOf(args, "--preview-experience-update");
            if (experienceUpdate >= 0 && experienceUpdate + 1 < args.Length) { await RunExperienceUpdatePreviewAsync(Path.GetFullPath(args[experienceUpdate + 1]), args.Contains("--start-game")); return; }
            int installingPreview = Array.IndexOf(args, "--preview-installing");
            if (installingPreview >= 0) { await RunInstallingPreviewAsync(Path.GetFullPath(args[installingPreview + 1])); return; }
            int pagePreview = Array.IndexOf(args, "--preview-page");
            if (pagePreview >= 0 && pagePreview + 2 < args.Length) { await RunPagePreviewAsync(args[pagePreview + 1], Path.GetFullPath(args[pagePreview + 2])); return; }
            int discoveryPreview = Array.IndexOf(args, "--preview-discovery");
            if (discoveryPreview >= 0) { await RunDiscoveryPreviewAsync(Path.GetFullPath(args[discoveryPreview + 1])); return; }
            int productivityPreview = Array.IndexOf(args, "--preview-productivity");
            if (productivityPreview >= 0) { await RunProductivityPreviewAsync(Path.GetFullPath(args[productivityPreview + 1])); return; }
            int languagePreview = Array.IndexOf(args, "--preview-language");
            if (languagePreview >= 0)
            {
                await RunLanguagePreviewAsync(Path.GetFullPath(args[languagePreview + 1]),
                    languagePreview + 2 < args.Length ? args[languagePreview + 2].Split(',') : new[] { "es", "de", "ja" });
                return;
            }
            int chromePreview = Array.IndexOf(args, "--preview-chrome");
            if (chromePreview >= 0) { await RunChromePreviewAsync(Path.GetFullPath(args[chromePreview + 1])); return; }
            int contentPreview = Array.IndexOf(args, "--preview-content");
            if (contentPreview >= 0) { await RunContentPreviewAsync(Path.GetFullPath(args[contentPreview + 1])); return; }
            int modpacksPreview = Array.IndexOf(args, "--preview-modpacks");
            if (modpacksPreview >= 0) { await RunModpacksPreviewAsync(Path.GetFullPath(args[modpacksPreview + 1])); return; }
            int skinsPreview = Array.IndexOf(args, "--preview-skins");
            if (skinsPreview >= 0)
            {
                string output = Path.GetFullPath(args[skinsPreview + 1]);
                Directory.CreateDirectory(output);
                NavigateTo("Accounts");
                await Task.Delay(400);
                SaveWindowScreenshot(Path.Combine(output, "accounts.png"));
                NavigateTo("Skins");
                await SkinsPage.RunPreviewAsync(output, SaveWindowScreenshot);
                // Every head of an account that just applied a skin shows it (mc-heads.net would still serve the old one).
                NavigateTo("Accounts");
                await Task.Delay(600);
                SaveWindowScreenshot(Path.Combine(output, "accounts-after-apply.png"));
                Console.WriteLine($"[Preview] applied heads: PreviewLad={AppliedHead("PreviewLad") != null}, LocalLad={AppliedHead("LocalLad") != null}");
                Close();
                return;
            }
            if (_previewWorldsOutput != null)
            {
                Directory.CreateDirectory(_previewWorldsOutput);
                NavigateTo("Worlds");
                await WorldsPage.LoadAsync();
                await Task.Delay(750);
                SaveWindowScreenshot(Path.Combine(_previewWorldsOutput, "worlds.png"));
                Close();
                return;
            }
            if (_previewServersOutput != null)
            {
                Directory.CreateDirectory(_previewServersOutput);
                NavigateTo("Servers");
                await ServersPage.PreviewAsync(name => SaveWindowScreenshot(Path.Combine(_previewServersOutput, name)));
                Close();
                return;
            }
            if (_previewModsOutput != null)
            {
                await RunModsPreviewAsync(_previewModsOutput);
                return;
            }
            if (_previewSharedOutput != null)
            {
                await RunSharedPreviewAsync(_previewSharedOutput);
                return;
            }
            _ = RunStartupSharedContentPassAsync();
            HandleOrphanedGames();

            // Checks use a ten-minute interval; ready updates retry the idle condition
            // every fifteen seconds, including after the game or authentication ends.
            // From here on the launcher is open: updates are offered by the title-bar button instead of restarting on their own.
            _autoUpdater.AskBeforeInstall = true;
            _autoUpdater.Ready += version => Dispatcher.UIThread.Post(() => ShowUpdateButton(version));
            _updateCheckTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(15) };
            _updateCheckTimer.Tick += async (_, _) => await PollForUpdatesAsync();
            _updateCheckTimer.Start();
            StartFriends();
            if (InGameUpdate.PlayProfile(args) is { } playProfile)
            {
                // The game's own Update button restarted the launcher: the player waits for the game, so it starts at once and the
                // release notes wait for the next time the launcher opens.
                Log("[Launcher] Updated from the game's Update button; starting that profile again.");
                _ = StartLaunchAsync(afterVersionSwitch: true, profileId: playProfile);
            }
            else if (settings.LastSeenReleaseNotesVersion != Program.Version)
            {
                // After an update restart the bridge's snapshot still covers only this window's client area: a taller dialog would peek out
                // around it, so wait for the bridge's signal plus its hold and fade (HoldMs 350 + FadeMs 150 in BridgeForm.cs) and a margin.
                if (UpdateBridge.TryParseRestoreWindow(Environment.GetCommandLineArgs(), out _, out _, out _, out _))
                {
                    await _launcherShown.Shown;
                    await Task.Delay(600);
                }
                await ShowReleaseNotesAsync();
            }

            // Anonymous usage heartbeat (on start and every 6 h while open)
            _ = UsageStatsReporter.SendHeartbeatAsync(settings);
            _usageHeartbeatTimer = new DispatcherTimer { Interval = TimeSpan.FromHours(6) };
            _usageHeartbeatTimer.Tick += (_, _) => _ = UsageStatsReporter.SendHeartbeatAsync(settings);
            _usageHeartbeatTimer.Start();
        };
        // Runs only while the Logs page is on screen (UpdateAnimationTimers); _logDirty keeps what arrived meanwhile.
        var logTimer = _logTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(200) };
        logTimer.Tick += (_, _) =>
        {
            if (LogBox.IsFocused && !string.IsNullOrEmpty(LogBox.SelectedText))
                return; // pause UI updates while player is selecting text
            UpdateLogDisplay();
        };
        LogSearchBox.TextChanged += (_, _) => { _logDirty = true; UpdateLogDisplay(); };
        Closed += (_, _) => { Program.ExitBreadcrumb(_exitReason); RemoveTrayIcon(); _windowClosed = true; _updateCheckTimer?.Stop(); _usageHeartbeatTimer?.Stop(); _updateNowPulse?.Stop(); _particleTimer?.Stop(); _statsTimer?.Stop(); _startupAnimTimer?.Stop(); _modSearchDebounce?.Stop(); _filesMeasureCts?.Cancel(); logTimer.Stop(); _authCts?.Cancel(); _galleryScanCancellation?.Cancel(); ++_galleryGeneration; };
        // Stats timer (1 second)
        StartNetworkStatus();
        _statsTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(1) };
        _statsTimer.Tick += UpdateSystemStats;
        _statsTimer.Tick += WatchModFiles;
        _statsTimer.Tick += (_, _) => UpdateAnimationTimers();
        _statsTimer.Start();

        // Particle timer (20fps; UpdateParticles scales the motion by elapsed time)
        _particleTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(50) };
        _particleTimer.Tick += UpdateParticles;

        // Initialize particles
        for (int i = 0; i < 40; i++)
            _particles.Add(CreateParticle(randomY: true));

        // Initialize nebula blobs
        for (int i = 0; i < 5; i++)
        {
            _nebulae.Add(new NebulaBlob
            {
                X = _rng.NextDouble() * 1000,
                Y = _rng.NextDouble() * 650,
                Radius = 160 + _rng.NextDouble() * 180,
                VX = (_rng.NextDouble() - 0.5) * 0.12,
                VY = (_rng.NextDouble() - 0.5) * 0.12,
                Phase = _rng.NextDouble() * Math.PI * 2,
                PulseSpeed = 0.003 + _rng.NextDouble() * 0.004,
                BaseOpacity = 0.04 + _rng.NextDouble() * 0.05
            });
        }

        // Create custom rendering mesh control
        _meshControl = new ParticleMeshControl(this);

        // Synchronize mesh control size to canvas bounds
        ParticleCanvas.PropertyChanged += (s, e) =>
        {
            if (e.Property == BoundsProperty)
            {
                _meshControl.Width = ParticleCanvas.Bounds.Width;
                _meshControl.Height = ParticleCanvas.Bounds.Height;
            }
        };

        SyncHeroStars();

        if (settings.ShowParticles && !settings.ReducedMotion)
        {
            ParticleCanvas.Children.Add(_meshControl);
            _meshControlAdded = true;
        }

        PropertyChanged += (s, e) =>
        {
            if (e.Property == WindowStateProperty || e.Property == IsVisibleProperty)
                UpdateAnimationTimers();
        };
        Activated += (_, _) => { MemoryTrim.Cancel(); UpdateAnimationTimers(); WatchModFiles(null, EventArgs.Empty); };
        Deactivated += (_, _) => UpdateAnimationTimers();
        // Any input wakes the Home background again after it went still (ParticleIdleMs without input).
        AddHandler(PointerMovedEvent, (_, _) => NoteUserInput(), Avalonia.Interactivity.RoutingStrategies.Tunnel, true);
        AddHandler(PointerPressedEvent, (_, _) => NoteUserInput(), Avalonia.Interactivity.RoutingStrategies.Tunnel, true);
        AddHandler(PointerWheelChangedEvent, (_, _) => NoteUserInput(), Avalonia.Interactivity.RoutingStrategies.Tunnel, true);
        AddHandler(KeyDownEvent, (_, _) => NoteUserInput(), Avalonia.Interactivity.RoutingStrategies.Tunnel, true);

        // Immediate toggle listener
        ParticleCheckbox.IsCheckedChanged += (s, e) =>
        {
            bool show = ParticleCheckbox.IsChecked ?? false;
            settings.ShowParticles = show;
            settings.Save();
            SyncHeroStars();

            if (show && !settings.ReducedMotion)
            {
                if (!_meshControlAdded && _meshControl != null)
                {
                    ParticleCanvas.Children.Clear();
                    ParticleCanvas.Children.Add(_meshControl);
                    _meshControlAdded = true;
                }
            }
            else
            {
                ParticleCanvas.Children.Clear();
                _meshControlAdded = false;
            }
            UpdateAnimationTimers();
        };

        // Custom title bar dragging
        TitleBar.PointerPressed += (s, e) => { if (e.GetCurrentPoint(this).Properties.IsLeftButtonPressed) BeginMoveDrag(e); };
        ContentTitleBar.PointerPressed += (s, e) => { if (e.GetCurrentPoint(this).Properties.IsLeftButtonPressed) BeginMoveDrag(e); };

        // System tray
        SetupTrayIcon();

        // Apply theme & UI scale
        ApplyTheme();
        ApplyUiScale();

        // Version display
        VersionText.Text = $"v{Program.Version}";
        UpdateMinecraftVersionDisplay();
        ExperiencesPage.StateChanged += RefreshHomeCards;
        ExperiencesPage.RefreshState();
        RefreshHomeCards();
        InitializeSearchMcVersions();
        ReloadModsInventory();
    }

    // The Play page's JUMP IN cards: a real one-line status from launcher data, and the Experiences page's own handlers behind the buttons.
    private void RefreshHomeCards()
    {
        if (HomeCards == null || ExperiencesPage == null) return;
        void Fill(ExperienceDefinition exp, Border card, TextBlock status, Button button)
        {
            var st = ExperiencesPage.GetHomeState(exp);
            card.IsVisible = st.Visible;
            status.Text = LastPlayed.ExperienceLine(st.Installed, st.Running, st.Busy, st.PackVersion, st.Message, st.UpdateAvailable);
            bool failed = !st.Busy && !st.Running && LastPlayed.IsFailure(st.Message);
            status.TextWrapping = failed ? TextWrapping.Wrap : TextWrapping.NoWrap;
            status.MaxLines = failed ? 2 : 1;
            bool update = !failed && !st.Busy && !st.Running && st.UpdateAvailable;
            status.Foreground = Brush.Parse(failed ? "#E88585" : update ? "#E0A458" : "#B8B9C2");
            ToolTip.SetTip(status, failed ? status.Text : update ? "Press Play to update. Your worlds and settings stay." : null);
            button.Content = LastPlayed.ButtonLabel(st.Installed, st.Button.IsEnabled, st.Button.Text);
            button.IsEnabled = st.Button.IsEnabled;
            ToolTip.SetTip(button, st.Button.Hint);
        }
        Fill(ExperiencesService.LadsSmpReborn, HomeLadsSmpCard, HomeLadsSmpStatus, HomeLadsSmpBtn);
        Fill(ExperiencesService.ArashRyleigh, HomeArashRyleighCard, HomeArashRyleighStatus, HomeArashRyleighBtn);
        Fill(ExperiencesService.ZeroSmp, HomeZeroSmpCard, HomeZeroSmpStatus, HomeZeroSmpBtn);
        Fill(ExperiencesService.Recording, HomeRecordingCard, HomeRecordingStatus, HomeRecordingBtn);
        // Invite-only cards are hidden unless allowed: lay the visible cards out in order.
        var cards = new[] { HomeNetworkCard, HomeLadsSmpCard, HomeArashRyleighCard, HomeZeroSmpCard, HomeRecordingCard }.Where(c => c.IsVisible).ToList();
        HomeCards.ColumnDefinitions.Clear();
        for (int i = 0; i < cards.Count; i++)
        {
            HomeCards.ColumnDefinitions.Add(new ColumnDefinition(1, GridUnitType.Star));
            Grid.SetColumn(cards[i], i);
        }
    }

    private void HomeLadsSmp_Click(object? sender, RoutedEventArgs e) => ExperiencesPage.StartExperience(ExperiencesService.LadsSmpReborn);
    private void HomeArashRyleigh_Click(object? sender, RoutedEventArgs e) => ExperiencesPage.StartExperience(ExperiencesService.ArashRyleigh);
    private void HomeZeroSmp_Click(object? sender, RoutedEventArgs e) => ExperiencesPage.StartExperience(ExperiencesService.ZeroSmp);
    private void HomeRecording_Click(object? sender, RoutedEventArgs e) => ExperiencesPage.StartExperience(ExperiencesService.Recording);

    private void UpdateHeroLastPlayed()
    {
        string? text = LastPlayed.HeroText(settings.ProfileLastPlayedUtc, _profileService.GetActiveProfile()?.Id, DateTime.UtcNow);
        HeroLastPlayedText.Text = text;
        HeroLastPlayedText.IsVisible = HeroLastPlayedDot.IsVisible = text != null;
    }

    // ═══════════════════════════════════════
    //  NAVIGATION
    // ═══════════════════════════════════════

    private readonly AutoUpdater _autoUpdater = new(new VelopackUpdateBackend());
    private bool _releaseNotesOpen;
    private bool _windowClosed;
    private double? _startupDownload; // 0..1 once the updater reports a download; drives the startup progress bar
    private string? _qaUpdateExe;     // --preview-handoff only: a fake Update.exe so the real bridge can be started without an install
    private bool _miningFramesStarted;
    private bool _startupComplete;    // the startup work is over (installing, or nothing to download): the bar finishes to 100%
    private StartupProgress _startupProgress = new();
    private DispatcherTimer? _startupAnimTimer;
    private readonly LauncherShownSignal _launcherShown = new(UpdateBridge.SignalLauncherShown);

    /// <summary>Right before Update.exe takes over: puts the installing screen up, hands a snapshot of it to the bridge
    /// (which holds it on screen until the new launcher shows) and returns the args that reopen the launcher in this place.</summary>
    private string[] PrepareUpdateRestart(string version)
    {
        FlushSettingsSave();
        Program.ExitBreadcrumb($"restarting to install the update to v{version}");
        string[] play = _playAfterUpdate is { } profileId ? new[] { InGameUpdate.PlayArg, profileId } : Array.Empty<string>();
        if (WindowState == WindowState.Minimized) return play;   // nothing on screen to hold; the new launcher opens centred
        string[] restartArgs = Array.Empty<string>();
        try
        {
            string snapshot = Path.Combine(UpdateBridge.Folder, "snapshot.png"), frames = Path.Combine(UpdateBridge.Folder, "mining.frames");
            int cycle = StartupMining.PinnedCycle ?? StartupMining.CurrentCycle;
            var size = RenderInstallingScreen(version, snapshot, settings.ReducedMotion ? null : frames, cycle, out var mining);
            var origin = this.PointToScreen(new Point(0, 0));
            // Both bar corners go through TranslatePoint, so the UI-scale LayoutTransform is included.
            var track = (Control)StartupProgressFill.Parent!;
            var bar = UpdateBridge.ToScreenPixels(origin, new Rect(track.TranslatePoint(default, this)!.Value,
                track.TranslatePoint(new Point(track.Bounds.Width, track.Bounds.Height), this)!.Value), RenderScaling);
            if (!UpdateBridge.TryStart(snapshot, new PixelRect(origin, size), bar, settings.ReducedMotion, mining == null ? null : (frames, UpdateBridge.ToScreenPixels(origin, mining.Value, RenderScaling)), _qaUpdateExe))
                Log("[Updater] The installing screen could not be handed to the bridge; updating without it.");
            if (!settings.ReducedMotion) { StartupMining.Opacity = 1; StartupMining.Resume(); }   // if the bridge never took over, this window keeps animating
            restartArgs = new[] { Controls.Scenes.SceneRegistry.SceneArg, StartupMining.Scene.Id };   // the relaunch carries on with this scene
            if (!settings.ReducedMotion) restartArgs = restartArgs.Append(UpdateBridge.MiningCycleArg).Append(cycle.ToString(System.Globalization.CultureInfo.InvariantCulture)).ToArray();
        }
        catch (Exception ex)
        {
            Log($"[Updater] Could not snapshot the installing screen ({ex.Message}); updating without the bridge.");
        }
        return new[] { UpdateBridge.RestoreWindowArg, UpdateBridge.FormatRestoreWindow(Position, ClientSize.Width, ClientSize.Height, WindowState) }.Concat(play).Concat(restartArgs).ToArray();
    }

    private int MiningFrameCount => (int)(StartupMining.Scene.CycleSeconds * UpdateBridge.MiningFps + 0.5);
    private readonly List<byte[]> _miningFrames = new();
    private PixelSize _miningFramePixels;
    private SceneHost? _miningFrameSource;

    /// <summary>Drops the frames once the screen they loop on is gone; installing later renders them again.</summary>
    private void ReleaseMiningFrames()
    {
        _miningFrames.Clear();
        _miningFrames.TrimExcess();
        _miningFramePixels = default;   // stops the background rendering
        _miningFrameSource = null;
        _miningFramesStarted = false;
    }

    /// <summary>Where the scene overlay is in the window (DIPs) and how many physical pixels it covers.</summary>
    private (Rect Rect, PixelSize Pixels) MiningFrameTarget()
    {
        var topLeft = StartupMining.TranslatePoint(default, this)!.Value;
        var bottomRight = StartupMining.TranslatePoint(new Point(StartupMining.Bounds.Width, StartupMining.Bounds.Height), this)!.Value;
        var rect = new Rect(topLeft, bottomRight);
        return (rect, UpdateBridge.ToScreenPixels(default, rect, RenderScaling).Size);
    }

    /// <summary>One more frame of the loop, drawn by a separate off-screen copy of the scene so the visible one keeps running.</summary>
    private void RenderMiningFrame((Rect Rect, PixelSize Pixels) target, int cycle)
    {
        var size = StartupMining.Bounds.Size;
        if (_miningFrameSource == null)
        {
            // Progress 1: the frames loop through the install, when the bar stands full.
            _miningFrameSource = new SceneHost { Scene = StartupMining.Scene, Width = size.Width, Height = size.Height, PinnedCycle = cycle, Progress = 1 };
            _miningFrameSource.Measure(size);
            _miningFrameSource.Arrange(new Rect(size));
        }
        double seconds = StartupMining.Scene.CycleSeconds;
        _miningFrameSource.Freeze(cycle * seconds + seconds * _miningFrames.Count / MiningFrameCount);
        using var bitmap = new RenderTargetBitmap(target.Pixels, new Vector(96.0 * target.Pixels.Width / size.Width, 96.0 * target.Pixels.Height / size.Height));
        bitmap.Render(_miningFrameSource);
        using var stream = new MemoryStream();
        bitmap.Save(stream);
        _miningFrames.Add(stream.ToArray());
    }

    /// <summary>Once an update download starts: keeps the current loop (so the bridge can loop exactly it) and prepares the bridge's frames
    /// in the background, one per dispatcher turn, so installing later needs almost none of that work.</summary>
    private void PrepareMiningFramesInBackground()
    {
        if (settings.ReducedMotion || _miningFramesStarted || LauncherStartupOverlay?.IsVisible != true || StartupMining.Bounds.Width < 40) return;
        _miningFramesStarted = true;
        int cycle = StartupMining.PinnedCycle ??= StartupMining.CurrentCycle;
        var target = MiningFrameTarget();
        _miningFramePixels = target.Pixels;
        void Next()
        {
            if (_windowClosed || _miningFrames.Count >= MiningFrameCount || _miningFramePixels != target.Pixels) return;
            try { RenderMiningFrame(target, cycle); }
            catch (Exception ex) { Log($"[Updater] Mining frame {_miningFrames.Count} failed: {ex.Message}"); return; }
            Dispatcher.UIThread.Post(Next, DispatcherPriority.Background);
        }
        Dispatcher.UIThread.Post(Next, DispatcherPriority.Background);
    }

    /// <summary>Puts the installing screen up, fully laid out, and saves it to <paramref name="path"/> in physical pixels
    /// (the bridge draws it 1:1 over the same screen pixels); returns its size.</summary>
    private PixelSize RenderInstallingScreen(string version, string path, string? framesPath, int cycle, out Rect? miningRect)
    {
        miningRect = null;
        _startupAnimTimer?.Stop();
        StartupProgressShine.IsVisible = false;   // the bridge sweeps its own shine; a frozen one would sit under it
        if (framesPath == null) StartupMining.Freeze(StartupMining.Scene.ReducedMotionTime);
        StartupMining.Progress = 1;
        StartupLoadingSpinner.Text = $"Installing update v{version}";
        LoadingDots.Text = "...";
        StartupPercentText.Text = "100%";
        StartupProgressFill.Width = ((Control)StartupProgressFill.Parent!).Width;
        Controls.Motion.Cancel(LauncherStartupOverlay); // a startup fade still running must not hide this screen
        LauncherStartupOverlay.IsVisible = true;
        // Measured and arranged here, not through UpdateLayout(): that does nothing while a layout pass is running (a UI Automation
        // invoke can arrive inside one), and the snapshot then showed the old text sizes (version cut off, no 100%).
        foreach (var control in Avalonia.VisualTree.VisualExtensions.GetVisualDescendants(LauncherStartupOverlay).OfType<Avalonia.Layout.Layoutable>())
            control.InvalidateMeasure();
        LauncherStartupOverlay.InvalidateMeasure();
        var area = new Rect(((Avalonia.Layout.Layoutable)LauncherStartupOverlay.Parent!).Bounds.Size);
        LauncherStartupOverlay.Measure(area.Size);
        LauncherStartupOverlay.Arrange(area);
        double scale = RenderScaling;
        var size = UpdateBridge.ToScreenPixels(default, new Rect(ClientSize), scale).Size;   // the bridge's client rect uses the same size
        Directory.CreateDirectory(Path.GetDirectoryName(path)!);
        if (framesPath != null)
        {
            // The scene keeps playing during the install: one loop of the scene as PNG frames for the bridge (mostly rendered already while
            // the download ran), and the snapshot is drawn without it.
            var target = MiningFrameTarget();
            miningRect = target.Rect;
            if (_miningFramePixels != target.Pixels) { _miningFrames.Clear(); _miningFramePixels = target.Pixels; }   // the window changed size since
            while (_miningFrames.Count < MiningFrameCount) RenderMiningFrame(target, cycle);
            UpdateBridge.WriteMiningFrames(framesPath, _miningFrames, StartupMining.Scene.CycleSeconds);
            StartupMining.Opacity = 0;
        }
        using var bitmap = new RenderTargetBitmap(size, new Vector(96 * scale, 96 * scale));
        bitmap.Render(this);
        bitmap.Save(path);
        return size;
    }

    /// <summary>QA capture of the Update-button path: the startup screen is long hidden, the timer's update checks wrote to it
    /// meanwhile, and the click arrives inside a layout pass (as a UI Automation invoke does).</summary>
    private async Task RunInstallingPreviewAsync(string output)
    {
        // Like every other --preview-* mode it takes an output folder; a .png path is still accepted.
        if (!output.EndsWith(".png", StringComparison.OrdinalIgnoreCase)) output = Path.Combine(output, "installing.png");
        foreach (string message in new[] { "Checking for launcher updates…", "Downloading v9.9.9: 100%", "" })
        {
            ReportUpdate(message);
            await Task.Delay(300);
            UpdateLayout();   // the layout pass an on-screen window runs meanwhile; this off-screen one may skip it
        }
        var probe = new Border { Width = 1, Height = 1, HorizontalAlignment = Avalonia.Layout.HorizontalAlignment.Left, VerticalAlignment = Avalonia.Layout.VerticalAlignment.Top };
        RootGrid.Children.Add(probe);
        UpdateLayout();
        probe.SizeChanged += (_, _) => RenderInstallingScreen(Program.Version, output, null, 0, out _);   // raised inside the next layout pass
        probe.Width = 2;
        UpdateLayout();
        Close();
    }

    /// <summary>The startup screen splits "Downloading v1.3.5: 42%" (VelopackUpdateBackend's wording) into a status line and a large percentage.</summary>
    private void ShowStartupStatus(string message)
    {
        var download = System.Text.RegularExpressions.Regex.Match(message, @"^Downloading (v\S+): (\d+)%(?: · .+)?$");
        if (download.Success)
        {
            _startupDownload = Math.Clamp(int.Parse(download.Groups[2].Value) / 100.0, 0, 1);
            PrepareMiningFramesInBackground();
            StartupLoadingSpinner.Text = "Downloading update " + download.Groups[1].Value;
            return;
        }
        if (message.StartsWith("Installing", StringComparison.Ordinal)) { _startupDownload = 1; _startupComplete = true; }
        // The trailing dots are animated separately.
        StartupLoadingSpinner.Text = string.IsNullOrEmpty(message) ? "Loading resources" : message.TrimEnd('…', '.');
    }

    private Task PollForUpdatesAsync(bool force = false) => _autoUpdater.PollAsync(UpdateBlocked, ReportUpdate,
        Environment.GetEnvironmentVariable("LADS_SKIP_UPDATE") == "1" || _windowClosed, force);

    /// <summary>Installing restarts the launcher, so it waits for Minecraft, sign-in, mod work, Zero SMP / modpack installs and open dialogs.</summary>
    private bool UpdateBlocked() => _windowClosed || _launching || _modsBusy || _addingAccount || _showingMicrosoftSetup || _releaseNotesOpen
        || GameProcesses().Any(IsGameRunning) || PagesBusy() || SharedContentService.Instance.IsBusy
        || _profileService.GetProfiles().Any(p => GameRunningByMarker(_pathService.GetProfileDirectory(p)))
        || (FilesEditor != null && FilesEditor.IsDirty);

    /// <summary>Every game this launcher started: Play's, and the Experiences' and Modpacks' own (they write no running marker).</summary>
    private IEnumerable<Process> GameProcesses() => _runningProcesses.Keys.Concat(ExperiencesPage.RunningGames).Concat(ModpacksPage.RunningGames);
    private bool PagesBusy() => ExperiencesPage.IsBusy || ModpacksPage.IsBusy;

    private void ReportUpdate(string message)
    {
        Dispatcher.UIThread.Post(() =>
        {
            if (_windowClosed) return;
            ShowStartupStatus(message);
            UpdateBannerText.Text = message;
            UpdateBannerLayout(message);
            UpdateBanner.IsVisible = !string.IsNullOrEmpty(message);
            if (!string.IsNullOrEmpty(message) && (message.StartsWith("Launcher is up to date") || message.StartsWith("Update server busy")))
            {
                DispatcherTimer.RunOnce(() =>
                {
                    if (UpdateBannerText.Text == message)
                    {
                        UpdateBannerText.Text = "";
                        UpdateBanner.IsVisible = false;
                    }
                }, TimeSpan.FromSeconds(4));
            }
        });
        if (!string.IsNullOrEmpty(message)) Log($"[Updater] {message}");
    }

    private DispatcherTimer? _updateNowPulse;
    private string? _readyUpdateVersion; // a verified update waits for the Update button (offered again at Play)
    private string? _playAfterUpdate; // the profile whose game closed through its own Update button: the updated launcher starts it again
    private double _updateNowPulseElapsed;

    private DateTime _lastMarkerCheckUtc;
    private bool _cachedAnyMarkerRunning;

    private bool AnyMarkerRunningCached()
    {
        if (DateTime.UtcNow - _lastMarkerCheckUtc < TimeSpan.FromSeconds(30))
            return _cachedAnyMarkerRunning;

        _lastMarkerCheckUtc = DateTime.UtcNow;
        try
        {
            _cachedAnyMarkerRunning = _profileService.GetProfiles().Any(p => GameRunningByMarker(_pathService.GetProfileDirectory(p)));
        }
        catch
        {
            _cachedAnyMarkerRunning = false;
        }
        return _cachedAnyMarkerRunning;
    }

    private bool AnyGameRunning() => _runningProcesses.Keys.Any(IsGameRunning) || AnyMarkerRunningCached();

    private bool OutOfSight => !IsVisible || WindowState == WindowState.Minimized;
    private bool _wasOutOfSight, _wasGaming;

    /// <summary>The one place that starts and stops periodic work for the window's state, page and running games.</summary>
    private void UpdateAnimationTimers()
    {
        if (_windowClosed) return;
        bool outOfSight = OutOfSight;
        bool gameRunning = AnyGameRunning();
        bool activeForPulse = !outOfSight && !gameRunning && IsActive;

        // Particle timer
        if (activeForPulse && HomePage.IsVisible && settings.ShowParticles && !settings.ReducedMotion)
        {
            if (_particleTimer != null && !_particleTimer.IsEnabled && !_particlesIdle) { _particleClock.Restart(); _particleWakeTick = Environment.TickCount64; _particleTimer.Start(); }
        }
        else
        {
            _particleTimer?.Stop();
        }

        // Update now pulse timer (pauses when minimized, inactive, or game running; stops after 10s)
        if (activeForPulse && !settings.ReducedMotion && _readyUpdateVersion != null && _updateNowPulseElapsed < 10.0)
        {
            if (_updateNowPulse != null && !_updateNowPulse.IsEnabled) _updateNowPulse.Start();
        }
        else
        {
            _updateNowPulse?.Stop();
        }

        var statsInterval = TimeSpan.FromSeconds(outOfSight ? 5 : 1);
        if (_statsTimer != null && _statsTimer.Interval != statsInterval) _statsTimer.Interval = statsInterval;

        if (LogsPage.IsVisible && !outOfSight)
        {
            if (_logTimer is { IsEnabled: false }) { UpdateLogDisplay(); _logTimer.Start(); }
        }
        else _logTimer?.Stop();

        FriendsPage.PlayGifs(!outOfSight && IsActive && FriendsPage.IsVisible);

        // Out of the way: give memory back, and run on efficiency cores while hidden or while the player is in a game.
        bool gaming = gameRunning || GameProcesses().Any(IsGameRunning);
        if (outOfSight && !_wasOutOfSight) MemoryTrim.Schedule();
        else if (!outOfSight && _wasOutOfSight) MemoryTrim.Cancel();
        if (gaming && !_wasGaming) _ = Task.Delay(7000).ContinueWith(_ => MemoryTrim.Schedule(), TaskScheduler.Default); // 10 s with its debounce
        (_wasOutOfSight, _wasGaming) = (outOfSight, gaming);
        ProcessPriority.SetEfficiencyMode(!_launching && (outOfSight || (gaming && !IsActive)));
    }

    /// <summary>A verified update found while the launcher is open waits for the user behind the glowing title-bar button.</summary>
    private void ShowUpdateButton(string version)
    {
        if (_windowClosed) return;
        if (_readyUpdateVersion != version)
        {
            _readyUpdateVersion = version;
            // Games that are already running show their title screen's Update button for it.
            foreach (string game in _runningProcesses.Where(p => IsGameRunning(p.Key)).Select(p => p.Value).ToList()) WriteInGameUpdate(game, starting: false);
        }
        ToolTip.SetTip(UpdateNowBtn, $"Version {version} is ready. Click to install it and restart the launcher.");
        CheckUpdateBtn.IsVisible = false; // the check button turns into the red Update button
        if (UpdateNowHost.IsVisible) return;
        UpdateNowHost.IsVisible = true;
        Log($"[Updater] v{version} is ready; waiting for the Update button.");
        if (settings.ReducedMotion) return;
        _updateNowPulse?.Stop();
        _updateNowPulseElapsed = 0;
        _updateNowPulse = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(33) };
        _updateNowPulse.Tick += (_, _) =>
        {
            _updateNowPulseElapsed += 0.033;
            if (_updateNowPulseElapsed >= 10.0)
            {
                UpdateNowGlow.Opacity = 0.65;
                if (UpdateNowShine.RenderTransform is Avalonia.Media.TransformGroup g && g.Children.Count > 1 && g.Children[1] is Avalonia.Media.TranslateTransform s)
                {
                    s.X = -40;
                }
                _updateNowPulse.Stop();
                _updateNowPulse = null;
                return;
            }
            double t = _updateNowPulseElapsed;
            UpdateNowGlow.Opacity = 0.45 + 0.4 * (0.5 + 0.5 * Math.Sin(t * Math.PI / 0.9)); // slow breathing glow
            if (UpdateNowShine.RenderTransform is Avalonia.Media.TransformGroup group && group.Children.Count > 1 && group.Children[1] is Avalonia.Media.TranslateTransform shine)
            {
                double phase = t % 2.6, width = UpdateNowBtn.Bounds.Width + 60; // one sweep, then a pause
                shine.X = phase < 0.9 ? -40 + width * (phase / 0.9) : -40;
            }
        };
        UpdateAnimationTimers();
    }

    private void UpdateNow_Click(object? sender, RoutedEventArgs e)
    {
        if (_autoUpdater.InstallNow(UpdateBlocked, ReportUpdate)) return;
        // A failed install must not leave its installing screen, or the bridge's copy of it, over the launcher.
        LauncherStartupOverlay.IsVisible = false;
        UpdateBridge.SignalLauncherShown();
        ReportUpdate(UpdateBlocked()
            ? "Close Minecraft and finish signing in, installs or mod changes, then click Update again."
            : "The update is not ready yet; the launcher will offer it again shortly.");
    }

    private static bool IsGameRunning(Process process)
    {
        try { return !process.HasExited; }
        catch (InvalidOperationException) { return false; }
    }

    private readonly HashSet<string> _loggedMarkerErrors = new(StringComparer.OrdinalIgnoreCase);

    /// <summary>A game started for this folder by any launcher instance (running marker). Unreadable counts as running.</summary>
    private bool GameRunningByMarker(string gameDirectory)
    {
        try { return RunningGameMarker.IsRunning(gameDirectory); }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
        {
            if (_loggedMarkerErrors.Add(gameDirectory))
            {
                Log($"[Launcher] Could not read the running-game marker in '{gameDirectory}': {ex.Message}. Treating the game as running.");
            }
            return true;
        }
    }

    private bool IsGameRunningFor(string gameDirectory) =>
        _runningProcesses.Any(p => SafeFileOps.PathsEqual(p.Value, gameDirectory) && IsGameRunning(p.Key)) || GameRunningByMarker(gameDirectory);

    private async void ReleaseNotes_Click(object? sender, RoutedEventArgs e) => await ShowReleaseNotesAsync();

    /// <summary>The Flaticon credit (the icons are Flaticon Uicons): its page.</summary>
    private void IconCredit_Click(object? sender, RoutedEventArgs e)
    {
        try { Process.Start(new ProcessStartInfo("https://www.flaticon.com/uicons") { UseShellExecute = true }); }
        catch (Exception) { /* no browser to open: the credit stays on screen */ }
    }


    private async Task ShowReleaseNotesAsync()
    {
        if (_releaseNotesOpen || _windowClosed) return;
        _releaseNotesOpen = true;
        try
        {
            var notes = ReleaseNotes.Read(Path.Combine(AppContext.BaseDirectory, "release-notes"));
            var dialog = new Views.ReleaseNotesWindow(notes, Program.Version);
            await dialog.ShowDialog(this);
            settings.LastSeenReleaseNotesVersion = Program.Version;
            settings.Save();
        }
        catch (Exception ex) { Log($"[Release notes] {ex.Message}"); }
        finally { _releaseNotesOpen = false; }
    }
    // Mods and Packs sub-tabs show on Discord as their own pages. SelectionChanged bubbles from lists inside the tabs too.
    private void ModsSubTab_SelectionChanged(object? sender, SelectionChangedEventArgs e)
    {
        if (e.Source != ModsSubTabControl || !ModsPage.IsVisible) return;
        var tab = ModsSubTabControl.SelectedItem;
        DiscordPresence.Page(tab == ModsBrowseTab ? "BrowseMods" : tab == ModsSettingsTab ? "ModSettings" : tab == PacksBrowseTab ? "Packs"
            : tab == ShaderPacksTab ? "Shaders" : tab == DataPacksTab ? "DataPacks" : "Mods");
        // The shader and data pack views have their own status; a resource pack update line does not belong there.
        if (tab == ShaderPacksTab || tab == DataPacksTab) ModsStatus("");

        if (tab == ModsBrowseTab)
        {
            RefreshBrowseInstalledStates();
            EnsureBrowseLoaded();
        }
        else if (tab == PacksBrowseTab)
        {
            RefreshBrowseRpInstalledStates();
            EnsureBrowseLoaded();
        }
        else if (tab == ModsInstalledTab)
        {
            ReloadModsInventory();
        }
    }
    private void NavigateTo(string page)
    {
        DiscordPresence.Page(page);
        // Experiences has its own sidebar entry; it shows in the Play page's second panel.
        bool experiences = page == "Experiences";
        if (experiences) page = "Home";
        HomePage.IsVisible = page == "Home";
        if (page == "Home")
        {
            HomeTitle.Text = experiences ? "Experiences" : "Play";
            PlaySubTabs.SelectedItem = experiences ? PlayExperiencesTab : PlayStandardTab;
            if (experiences) ExperiencesPage?.RefreshState();
        }
        WorldsPage.IsVisible = page == "Worlds";
        NavWorlds.Classes.Set("active", page == "Worlds");
        ServersPage.IsVisible = page == "Servers";
        NavServers.Classes.Set("active", page == "Servers");
        FriendsPage.IsVisible = page == "Friends";
        NavFriends.Classes.Set("active", page == "Friends");
        ModpacksPage.IsVisible = page == "Modpacks";
        NavModpacks.Classes.Set("active", page == "Modpacks");
        ProfilesPage.IsVisible = page == "Profiles";
        AccountsPage.IsVisible = page == "Accounts";
        SkinsPage.IsVisible = page == "Skins";
        SettingsPage.IsVisible = page == "Settings";
        ModsPage.IsVisible = page is "Mods" or "Packs";
        if (page is "Mods" or "Packs")
        {
            bool packs = page == "Packs";
            ModsInstalledTab.IsVisible = ModsBrowseTab.IsVisible = ModsSettingsTab.IsVisible = !packs;
            PacksBrowseTab.IsVisible = ShaderPacksTab.IsVisible = DataPacksTab.IsVisible = packs;
            ModsSubTabControl.SelectedItem = packs ? PacksBrowseTab : ModsInstalledTab;
        }
        FilesPage.IsVisible = page == "Files";
        GalleryPage.IsVisible = page == "Gallery";
        LogsPage.IsVisible = page == "Logs";

        // Update nav button styles
        NavHome.Classes.Set("active", page == "Home" && !experiences);
        NavExperiences.Classes.Set("active", experiences);
        NavProfiles.Classes.Set("active", page == "Profiles");
        NavAccounts.Classes.Set("active", page == "Accounts");
        NavSkins.Classes.Set("active", page == "Skins");
        NavSettings.Classes.Set("active", page == "Settings");
        NavMods.Classes.Set("active", page == "Mods");
        NavPacks.Classes.Set("active", page == "Packs");
        NavFiles.Classes.Set("active", page == "Files");
        NavGallery.Classes.Set("active", page == "Gallery");
        NavLogs.Classes.Set("active", page == "Logs");
        // Lists left unbuilt or stale while hidden are filled now
        if (_modsListStale && page == "Mods") RenderModsInventory();
        EnsureBrowseLoaded();
        AnimateNavigation();
        UpdateAnimationTimers();
        WatchModFiles(null, EventArgs.Empty);
    }

    private async void NavWorlds_Click(object? sender, RoutedEventArgs e) { NavigateTo("Worlds"); await WorldsPage.LoadAsync(); }
    private async void NavServers_Click(object? sender, RoutedEventArgs e) { NavigateTo("Servers"); await ServersPage.LoadAsync(); }

    private void NavHome_Click(object? sender, RoutedEventArgs e) => NavigateTo("Home");
    private void NavExperiences_Click(object? sender, RoutedEventArgs e) => NavigateTo("Experiences");
    private async void PlaySubTabs_SelectionChanged(object? sender, SelectionChangedEventArgs e)
    {
        if (PlayStandardPanel == null || ExperiencesPage == null) return;
        bool isExperiences = PlaySubTabs.SelectedItem == PlayExperiencesTab;
        PlayStandardPanel.IsVisible = !isExperiences;
        ExperiencesPage.IsVisible = isExperiences;
        if (isExperiences)
        {
            await ExperiencesPage.LoadAsync();
        }
    }
    private void NavProfiles_Click(object? sender, RoutedEventArgs e)
    {
        LoadProfilesUI();
        NavigateTo("Profiles");
    }
    private void NavAccounts_Click(object? sender, RoutedEventArgs e) { LoadAccounts(); NavigateTo("Accounts"); }
    private void NavSkins_Click(object? sender, RoutedEventArgs e) { NavigateTo("Skins"); ShowSkins(); }
    // The Skins tab applies to the main account; Microsoft accounts get a silently refreshed Minecraft token.
    private void ShowSkins()
    {
        var account = loginHandler.AccountManager.GetAccounts().FirstOrDefault(a => (a as CmlLib.Core.Auth.Microsoft.Sessions.JEGameAccount)?.Profile?.Username == _selectedAccount);
        _ = SkinsPage.ShowAsync(_selectedAccount, account == null ? null : async ct => (await loginHandler.AuthenticateSilently(account, ct)).AccessToken!, _httpClient);
    }
    private void NavSettings_Click(object? sender, RoutedEventArgs e) => NavigateTo("Settings");
    private void NavMods_Click(object? sender, RoutedEventArgs e)
    {
        ReloadModsInventory();
        NavigateTo("Mods");
    }
    private void NavPacks_Click(object? sender, RoutedEventArgs e) => NavigateTo("Packs");
    private void NavFiles_Click(object? sender, RoutedEventArgs e) { LoadFiles(settings.InstancePath); NavigateTo("Files"); }
    private void NavLogs_Click(object? sender, RoutedEventArgs e) => NavigateTo("Logs");

    // ═══════════════════════════════════════
    //  WINDOW CONTROLS
    // ═══════════════════════════════════════

    protected override void OnPropertyChanged(AvaloniaPropertyChangedEventArgs change)
    {
        base.OnPropertyChanged(change);
        if (!_lockAspect || _adjustingAspect || WindowState == WindowState.Maximized) return;
        if (change.Property.Name == "Width" && change.NewValue is double w && w > 200)
        {
            _adjustingAspect = true;
            this.Height = Math.Round(w / ASPECT_RATIO);
            _adjustingAspect = false;
        }
        else if (change.Property.Name == "Height" && change.NewValue is double h && h > 100)
        {
            _adjustingAspect = true;
            this.Width = Math.Round(h * ASPECT_RATIO);
            _adjustingAspect = false;
        }
    }

    private async void CheckUpdateBtn_Click(object? sender, RoutedEventArgs e)
    {
        Log("[Updater] Manual update check triggered.");
        ReportUpdate("Checking for updates...");
        await PollForUpdatesAsync(force: true);
        // One click: what the check found (or already had) installs now; if something blocks it, the red Update button stays.
        if (!_windowClosed && _autoUpdater.HasPendingUpdate) UpdateNow_Click(sender, e);
    }

    private void MinimizeBtn_Click(object? sender, RoutedEventArgs e) => WindowState = WindowState.Minimized;
    private void CloseBtn_Click(object? sender, RoutedEventArgs e)
    {
        FlushSettingsSave();
        if (settings.CloseToTray && (GameProcesses().Any(IsGameRunning) || PagesBusy()))
        {
            this.Hide();
        }
        else
        {
            Close();
        }
    }

    private void AspectLockBtn_Click(object? sender, RoutedEventArgs e)
    {
        bool maximized = IsAnimatedMaximized();
        _lockAspect = !_lockAspect;
        if (AspectLockBtn != null)
            AspectLockBtn.Content = _lockAspect ? "Aspect Ratio: 16:9" : "Aspect Ratio: Free";

        if (maximized) AnimateToMaximized();
        else if (_lockAspect && WindowState == WindowState.Normal)
        {
            _adjustingAspect = true;
            this.Height = this.Width / ASPECT_RATIO;
            _adjustingAspect = false;
        }
    }

    private void ResetSizeBtn_Click(object? sender, RoutedEventArgs e)
    {
        if (WindowState != WindowState.Normal)
            WindowState = WindowState.Normal;
        ForgetAnimatedMaximize();
        _adjustingAspect = true;
        this.Width  = DEFAULT_WIDTH;
        this.Height = _lockAspect ? DEFAULT_WIDTH / ASPECT_RATIO : DEFAULT_HEIGHT;
        _adjustingAspect = false;
    }

    private void MaximizeBtn_Click(object? sender, RoutedEventArgs e) => ToggleAnimatedMaximize();

    // ═══════════════════════════════════════
    //  PARTICLES
    // ═══════════════════════════════════════

    private class Particle
    {
        public double X, Y, SpeedX, SpeedY, Size, Opacity, Life, MaxLife;
    }

    private Particle CreateParticle(bool randomY = false)
    {
        double w = ParticleCanvas.Bounds.Width > 0 ? ParticleCanvas.Bounds.Width : 800;
        double h = ParticleCanvas.Bounds.Height > 0 ? ParticleCanvas.Bounds.Height : 600;
        double maxLife = 300 + _rng.Next(300);
        return new Particle
        {
            X = _rng.NextDouble() * w,
            Y = randomY ? _rng.NextDouble() * h : h + 15,
            SpeedX = (_rng.NextDouble() - 0.5) * 0.35, // Slow horizontal drift
            SpeedY = (_rng.NextDouble() - 0.5) * 0.35, // Slow vertical drift
            Size = 2.0 + _rng.NextDouble() * 4.0,       // Particle size 2px to 6px
            Opacity = 0.15 + _rng.NextDouble() * 0.45,  // Opacity 0.15 to 0.60
            Life = randomY ? _rng.NextDouble() * maxLife : 0,
            MaxLife = maxLife
        };
    }

    private readonly System.Diagnostics.Stopwatch _particleClock = new();

    // The background drifts only while someone is there: with no input for ParticleIdleMs it slows to a stop
    // (a still frame costs nothing), and the next pointer move or key eases it back in.
    private const long ParticleIdleMs = 20_000, ParticleEaseMs = 1_500;
    private long _lastInputTick = Environment.TickCount64, _particleWakeTick;
    private bool _particlesIdle;

    private void NoteUserInput()
    {
        _lastInputTick = Environment.TickCount64;
        if (!_particlesIdle) return;
        _particlesIdle = false;
        UpdateAnimationTimers();
    }

    // Stars on the hero stay still (and lose the shooting star) with particles off or Reduced motion on.
    private void SyncHeroStars()
    {
        HeroStars.Animated = settings.ShowParticles && !settings.ReducedMotion;
        HeroStars.InvalidateVisual();
    }

    private void UpdateParticles(object? sender, EventArgs e)
    {
        if (!settings.ShowParticles || settings.ReducedMotion) return;

        long now = Environment.TickCount64;
        long left = ParticleIdleMs - (now - _lastInputTick);
        if (left <= 0) { _particlesIdle = true; _particleTimer.Stop(); return; }
        double ease = Math.Min(Math.Min(left, now - _particleWakeTick) / (double)ParticleEaseMs, 1.0);

        double w = ParticleCanvas.Bounds.Width > 0 ? ParticleCanvas.Bounds.Width : 800;
        double h = ParticleCanvas.Bounds.Height > 0 ? ParticleCanvas.Bounds.Height : 600;
        double step = Math.Min(_particleClock.Elapsed.TotalMilliseconds, 100) / 33.0 * ease;   // speeds are per 33 ms
        _particleClock.Restart();
        HeroStars.Advance(step * 0.033);

        for (int i = 0; i < _particles.Count; i++)
        {
            var p = _particles[i];
            p.X += p.SpeedX * step;
            p.Y += p.SpeedY * step;
            p.Life += step;

            // Smooth edge wrap-around for slow-drifting network effect
            if (p.X < -25) p.X = w + 25;
            else if (p.X > w + 25) p.X = -25;
            
            if (p.Y < -25) p.Y = h + 25;
            else if (p.Y > h + 25) p.Y = -25;

            // Recreate particle if it reaches end of life
            if (p.Life >= p.MaxLife)
            {
                _particles[i] = CreateParticle();
            }
        }

        // Drift + pulse the nebula blobs
        foreach (var n in _nebulae)
        {
            n.X += n.VX * step;
            n.Y += n.VY * step;
            n.Phase += n.PulseSpeed * step;

            if (n.X < -n.Radius) n.X = w + n.Radius;
            else if (n.X > w + n.Radius) n.X = -n.Radius;
            if (n.Y < -n.Radius) n.Y = h + n.Radius;
            else if (n.Y > h + n.Radius) n.Y = -n.Radius;
        }

        // Trigger redrawing of the custom canvas element
        _meshControl?.InvalidateVisual();
    }

    // ═══════════════════════════════════════
    //  THEME & UI SCALE
    // ═══════════════════════════════════════

    private void ApplyTheme()
    {
        var (accent, hover, pressed, subtle) = settings.Theme switch
        {
            "DarkBlue" => ("#3869AD", "#477CC4", "#2D568F", "#1C2430"),
            "DarkPurple" => ("#7757AA", "#8B69C0", "#624790", "#25202E"),
            "Midnight" => ("#555F76", "#69758F", "#424B60", "#22252D"),
            "Halloween" => ("#F28A2E", "#FF9F4A", "#C96A1A", "#2A1B38"),
            _ => ("#C44343", "#D65353", "#A53434", "#241C1D")
        };
        // Application scope also keeps owned dialogs consistent with the selected theme.
        var resources = Application.Current!.Resources;
        resources["LadsAccent"] = Brush.Parse(accent);
        resources["LadsAccentHover"] = Brush.Parse(hover);
        resources["LadsAccentPressed"] = Brush.Parse(pressed);
        resources["LadsAccentSubtle"] = Brush.Parse(subtle);
        GameStateText.Foreground = Brush.Parse("#B9BCC6");
        ApplySeasonalChrome();
    }

    private void SettingsPreview_Changed(object? sender, SelectionChangedEventArgs e) => UpdateSettingsPreview();

    // Mini launcher beside General settings: mirrors the picked theme and UI scale before Save. Nothing is saved here.
    private void UpdateSettingsPreview()
    {
        if (SettingsPreviewFrame == null || ThemeSelector.SelectedItem is not string theme) return;
        string accent = theme switch
        {
            "DarkBlue" => "#3B82F6",
            "DarkPurple" => "#8B5CF6",
            "Midnight" => "#CDD6F4",
            "Halloween" => "#FF8A1F",
            _ => "#FF4444"
        };
        double pct = double.TryParse((UiScaleSelector.SelectedItem as string ?? "100%").Replace("%", ""), out double p) ? p : 100;
        double s = pct / 100.0;
        SettingsPreviewTitle.Foreground = new SolidColorBrush(Color.Parse(accent));
        SettingsPreviewTitle.FontSize = 13 * s;
        SettingsPreviewHeading.FontSize = 13 * s;
        SettingsPreviewSub.FontSize = 12 * s;
        SettingsPreviewSummary.Text = $"{theme}, {pct:0}% UI scale";
    }

    private void ApplyUiScale()
    {
        if (double.TryParse(settings.UiScale.Replace("%", ""), out double pct))
        {
            double scale = pct / 100.0;
            // Keep all controls reachable at the supported scale settings, clamped to screen working area.
            double minW = 960 * scale;
            double minH = 540 * scale;
            if (Screens.ScreenFromWindow(this) is { } screen)
            {
                double scrScale = ScreenScaling();
                if (scrScale <= 0) scrScale = 1.0;
                double maxW = screen.WorkingArea.Width / scrScale;
                double maxH = screen.WorkingArea.Height / scrScale;
                if (maxW > 100 && maxH > 100)
                {
                    minW = Math.Min(minW, maxW);
                    minH = Math.Min(minH, maxH);
                }
            }
            MinWidth = minW;
            MinHeight = minH;
            if (UiScaleTransformControl?.LayoutTransform is ScaleTransform st)
            {
                st.ScaleX = scale;
                st.ScaleY = scale;
            }
            else if (UiScaleTransformControl != null)
            {
                UiScaleTransformControl.LayoutTransform = new ScaleTransform(scale, scale);
            }
        }
    }

    // ═══════════════════════════════════════
    //  SYSTEM STATS
    // ═══════════════════════════════════════

    private void UpdateSystemStats(object? sender, EventArgs e)
    {
        try
        {
            if (OutOfSight) return;   // nothing to show; game exits are reported by GameSession, not here
            var proc = _self;
            proc.Refresh();
            var cpuTime = proc.TotalProcessorTime;
            var now = DateTime.UtcNow;
            double cpuPercent = 0;
            if (_lastCpuCheck != DateTime.MinValue)
            {
                var cpuDelta = (cpuTime - _lastCpuTime).TotalMilliseconds;
                var timeDelta = (now - _lastCpuCheck).TotalMilliseconds;
                if (timeDelta > 0)
                    cpuPercent = (cpuDelta / (timeDelta * Environment.ProcessorCount)) * 100.0;
            }
            _lastCpuTime = cpuTime;
            _lastCpuCheck = now;

            double ramGb = proc.WorkingSet64 / (1024.0 * 1024.0 * 1024.0);

            var activeProcesses = GameProcesses().Where(IsGameRunning).ToList();
            if (activeProcesses.Count > 0)
            {
                double totalGameRam = 0;
                foreach (var gameProc in activeProcesses)
                {
                    try { gameProc.Refresh(); totalGameRam += gameProc.WorkingSet64 / (1024.0 * 1024.0 * 1024.0); } catch { }
                }
                GameStateText.Text = "RUNNING";
                ramGb = totalGameRam;
            }
            else if (!LaunchButton.IsEnabled)
            {
                GameStateText.Text = "LOADING";
            }
            else
            {
                GameStateText.Text = "IDLE";
            }

            string cpu = $"{cpuPercent:F1}%", ram = $"{ramGb:F2} GB";
            if (CpuText.Text != cpu) CpuText.Text = cpu;
            if (RamText.Text != ram) RamText.Text = ram;
        }
        catch (Exception ex) when (ex is InvalidOperationException or System.ComponentModel.Win32Exception)
        {
            if (!_statsErrorLogged) Log($"[Launcher] Could not read process statistics: {ex.Message}");
            _statsErrorLogged = true;
        }
    }
    private bool _statsErrorLogged;

    // ═══════════════════════════════════════
    //  LOGGING
    // ═══════════════════════════════════════

    private static readonly System.Collections.Concurrent.ConcurrentQueue<string> _pendingFileLogs = new();
    private static int _fileLogWriterRunning;
    private readonly System.Collections.Concurrent.ConcurrentQueue<string> _pendingUiLogs = new();
    private int _uiLogDrainScheduled;

    private static void EnqueueFileLog(string line)
    {
        _pendingFileLogs.Enqueue(line);
        if (System.Threading.Interlocked.CompareExchange(ref _fileLogWriterRunning, 1, 0) == 0)
        {
            _ = Task.Run(DrainFileLogsAsync);
        }
    }

    private static async Task DrainFileLogsAsync()
    {
        try
        {
            var logsDir = TheLadsLauncher.Services.PathService.Instance.LogsDirectory;
            Directory.CreateDirectory(logsDir);
            var logFile = Path.Combine(logsDir, "launcher_debug.txt");

            try
            {
                var fi = new FileInfo(logFile);
                if (fi.Exists && fi.Length > 4 * 1024 * 1024)
                {
                    var oldFile = Path.Combine(logsDir, "launcher_debug.old.txt");
                    File.Move(logFile, oldFile, overwrite: true);
                }
            }
            catch { }

            while (!_pendingFileLogs.IsEmpty)
            {
                try
                {
                    await using var stream = new FileStream(logFile, FileMode.Append, FileAccess.Write, FileShare.ReadWrite, 16384, useAsync: true);
                    await using var writer = new StreamWriter(stream);
                    while (_pendingFileLogs.TryDequeue(out var line))
                    {
                        await writer.WriteLineAsync(line);
                    }
                    await writer.FlushAsync();
                }
                catch
                {
                    while (_pendingFileLogs.TryDequeue(out _)) { }
                }
            }
        }
        catch { }
        finally
        {
            System.Threading.Interlocked.Exchange(ref _fileLogWriterRunning, 0);
            if (!_pendingFileLogs.IsEmpty && System.Threading.Interlocked.CompareExchange(ref _fileLogWriterRunning, 1, 0) == 0)
            {
                _ = Task.Run(DrainFileLogsAsync);
            }
        }
    }

    private void Log(string message)
    {
        string timestamped = $"[{DateTime.Now:HH:mm:ss}] {message}";
        EnqueueFileLog(timestamped);

        _pendingUiLogs.Enqueue(timestamped);
        if (System.Threading.Interlocked.CompareExchange(ref _uiLogDrainScheduled, 1, 0) == 0)
        {
            Dispatcher.UIThread.Post(DrainPendingUiLogs);
        }
    }

    /// <summary>An exception that escaped a UI handler (<see cref="Program"/> logged it in full): the launcher goes on, and says so.</summary>
    internal void ShowUnhandled(Exception error)
    {
        Log($"[UNHANDLED] {error.GetType().Name}: {error.Message} (full report in logs\\crash_ui.txt)");
        ShowActionNotice($"Something went wrong: {error.Message} The details are in logs\\crash_ui.txt.", error: true);
    }

    private void DrainPendingUiLogs()
    {
        System.Threading.Interlocked.Exchange(ref _uiLogDrainScheduled, 0);
        int drained = 0;
        while (drained < 250 && _pendingUiLogs.TryDequeue(out var timestamped))
        {
            drained++;
            allLogLines.Add(timestamped);
            logLines.Enqueue(timestamped);
            if (logLines.Count > 500)
                logLines.Dequeue();
        }
        if (allLogLines.Count > 2000)
            allLogLines.RemoveRange(0, allLogLines.Count - 1500);
        if (drained > 0)
            _logDirty = true;
        if (!_pendingUiLogs.IsEmpty && System.Threading.Interlocked.CompareExchange(ref _uiLogDrainScheduled, 1, 0) == 0)
        {
            Dispatcher.UIThread.Post(DrainPendingUiLogs);
        }
    }

    private void UpdateLogDisplay()
    {
        lock (logLines)
        {
            if (!_logDirty) return;
            string filter = LogSearchBox?.Text?.Trim() ?? "";
            if (string.IsNullOrEmpty(filter))
            {
                LogBox.Text = string.Join(Environment.NewLine, logLines);
            }
            else
            {
                var matches = allLogLines.Where(l => l.Contains(filter, StringComparison.OrdinalIgnoreCase)).TakeLast(500);
                LogBox.Text = string.Join(Environment.NewLine, matches);
            }
            _logDirty = false;
        }
    }

    private long _logClearCutoffBytes = -1;

    private static string GetRecentLogText(int maxLines = 2500, long cutoffBytes = -1)
    {
        try
        {
            var logsDir = TheLadsLauncher.Services.PathService.Instance.LogsDirectory;
            var logFile = Path.Combine(logsDir, "launcher_debug.txt");
            if (File.Exists(logFile))
            {
                using var fs = new FileStream(logFile, FileMode.Open, FileAccess.Read, FileShare.ReadWrite);
                if (cutoffBytes >= 0)
                {
                    if (cutoffBytes >= fs.Length) return "";
                    fs.Seek(cutoffBytes, SeekOrigin.Begin);
                }
                using var reader = new StreamReader(fs);
                if (cutoffBytes > 0) reader.ReadLine();
                var queue = new Queue<string>(maxLines);
                while (reader.ReadLine() is { } line)
                {
                    if (queue.Count >= maxLines) queue.Dequeue();
                    queue.Enqueue(line);
                }
                if (queue.Count > 0)
                    return string.Join(Environment.NewLine, queue);
            }
        }
        catch { }
        return "";
    }

    private async void CopyLogs_Click(object? sender, RoutedEventArgs e)
    {
        try
        {
            string textToCopy = LogBox.Text ?? "";
            if (string.IsNullOrWhiteSpace(LogSearchBox?.Text))
            {
                long cutoff = _logClearCutoffBytes;
                string fileText = await Task.Run(() => GetRecentLogText(2500, cutoff));
                if (!string.IsNullOrWhiteSpace(fileText))
                    textToCopy = fileText;
                else if (_logClearCutoffBytes >= 0)
                    textToCopy = LogBox.Text ?? "";
            }

            if (!string.IsNullOrEmpty(textToCopy))
            {
                var clipboard = TopLevel.GetTopLevel(this)?.Clipboard;
                if (clipboard != null)
                {
                    await clipboard.SetTextAsync(textToCopy);
                    StatusText.Text = "Logs copied to clipboard!";
                }
                else
                {
                    StatusText.Text = "Clipboard unavailable.";
                }
            }
            else
            {
                StatusText.Text = "Log is empty; nothing to copy.";
            }
        }
        catch (Exception ex)
        {
            StatusText.Text = $"Failed to copy logs: {ex.Message}";
        }
    }

    private async void SendLogsToLads_Click(object? sender, RoutedEventArgs e)
    {
        if (sender is Button button) button.IsEnabled = false;
        try
        {
            var profile = _profileService.GetActiveProfile();
            StatusText.Text = "Sending logs to the Lads team...";
            string? error = await TheLadsLauncher.Services.CrashReporter.SendLogsAsync(_pathService.GetProfileDirectory(profile), profile.MinecraftVersion ?? "", RecentLauncherLog());
            StatusText.Text = error == null ? "Logs sent to the Lads team. Tell them in Discord what went wrong." : $"Could not send logs: {error}";
        }
        finally { if (sender is Button b) b.IsEnabled = true; }
    }

    private async void ShareLogs_Click(object? sender, RoutedEventArgs e)
    {
        try
        {
            long cutoff = _logClearCutoffBytes;
            string logText = await Task.Run(() => GetRecentLogText(2500, cutoff));
            if (string.IsNullOrWhiteSpace(logText))
                logText = LogBox.Text ?? "";

            if (string.IsNullOrWhiteSpace(logText))
            {
                StatusText.Text = "Log is empty; nothing to share.";
                return;
            }

            string sanitized = TheLadsLauncher.Services.LogShareService.SanitizeLog(logText);
            string preview = sanitized.Length > 2000
                ? "[... older lines omitted ...]\n\n" + sanitized[^2000..]
                : sanitized;

            string prompt = "The following sanitized log will be publicly uploaded to mclo.gs for sharing:\n\n" + preview;
            var dialog = CreateLadsDialog(
                "Upload Log to mclo.gs",
                prompt,
                new[] { ("Upload to mclo.gs", false, true) },
                "Cancel");

            int? choice = await dialog.ShowDialog<int?>(this);
            if (choice != 0)
            {
                StatusText.Text = "Log upload cancelled.";
                return;
            }

            StatusText.Text = "Uploading sanitized log to mclo.gs...";
            var result = await TheLadsLauncher.Services.LogShareService.UploadLogAsync(sanitized);
            if (result.Success && result.Url != null)
            {
                bool copied = false;
                try
                {
                    var clipboard = TopLevel.GetTopLevel(this)?.Clipboard;
                    if (clipboard != null)
                    {
                        await clipboard.SetTextAsync(result.Url);
                        copied = true;
                    }
                }
                catch { }
                StatusText.Text = copied
                    ? $"Log uploaded and link copied: {result.Url}"
                    : $"Log uploaded: {result.Url}";
            }
            else
            {
                StatusText.Text = $"Could not upload log: {result.ErrorMessage ?? "Unknown error"}";
            }
        }
        catch (Exception ex)
        {
            StatusText.Text = $"Upload error: {ex.Message}";
        }
    }

    private void ClearLogs_Click(object? sender, RoutedEventArgs e)
    {
        lock (logLines)
        {
            logLines.Clear();
            allLogLines.Clear();
            LogBox.Text = "";
            _logDirty = false;
            try
            {
                var logsDir = TheLadsLauncher.Services.PathService.Instance.LogsDirectory;
                var logFile = Path.Combine(logsDir, "launcher_debug.txt");
                _logClearCutoffBytes = File.Exists(logFile) ? new FileInfo(logFile).Length : 0;
            }
            catch
            {
                _logClearCutoffBytes = long.MaxValue;
            }
        }
    }

    // ═══════════════════════════════════════
    //  ACCOUNTS SYSTEM
    // ═══════════════════════════════════════

    private void InitializeAuthentication()
    {
        var app = MsalClientHelper.BuildApplication(
            Guid.TryParse(settings.MicrosoftClientId, out var id) ? id.ToString() : Guid.Empty.ToString());
        _msalProvider = new AvaloniaMsalProvider(new MsalOAuthBuilder(app), this);
        _msalProvider.OnCancelRequested = () => _authCts?.Cancel();
        loginHandler = new MicrosoftAccountService(app, _msalProvider, _pathService.BaseDirectory, _httpClient) { Log = Log };
    }

    private void LoadAccounts()
    {
        var msAccounts = loginHandler.AccountManager.GetAccounts().ToList();
        if (loginHandler.CacheRecoveryNotice is { } recovery && !_accountCacheRecoveryShown)
        {
            _accountCacheRecoveryShown = true;
            Log("[AUTH] " + recovery);
            StatusText.Text = recovery;
            Dispatcher.UIThread.Post(async () =>
            {
                await ShowLadsDialogAsync("Account Cache Restored", recovery);
            });
        }
        var allAccountNames = new List<string>();

        foreach (var acc in msAccounts)
        {
            string? u = (acc as CmlLib.Core.Auth.Microsoft.Sessions.JEGameAccount)?.Profile?.Username;
            if (u != null)
                allAccountNames.Add(u);
        }
        // Nothing to sign out of or remove: the buttons stay visible but disabled (design rule: no live destructive action without a target).
        ClearCacheBtn.IsEnabled = allAccountNames.Count > 0;
        foreach (var off in settings.OfflineAccounts)
        {
            if (!allAccountNames.Contains(off))
                allAccountNames.Add(off);
        }

        // Apply order
        allAccountNames = allAccountNames.OrderBy(name => {
            int idx = settings.AccountOrder.IndexOf(name);
            return idx == -1 ? 999 : idx;
        }).ToList();

        // Update AccountOrder settings array to match
        settings.AccountOrder = allAccountNames.ToList();

        if (string.IsNullOrEmpty(_selectedAccountInternal) && !string.IsNullOrEmpty(settings.MainAccount))
        {
            _selectedAccountInternal = settings.MainAccount;
        }

        if (allAccountNames.Count > 0)
        {
            if (string.IsNullOrEmpty(_selectedAccount) || !allAccountNames.Contains(_selectedAccount))
            {
                _selectedAccount = allAccountNames[0];
            }
            MiniAccountName.Text = _selectedAccount;
            RemoveAccountBtn.Content = $"Remove '{_selectedAccount.Replace("_", "__")}'";
            RemoveAccountBtn.IsEnabled = true;
            _ = LoadPlayerSkin(_selectedAccount);
        }
        else
        {
            _selectedAccount = "";
            MiniAccountName.Text = "Offline User";
            RemoveAccountBtn.Content = "Remove Account";
            RemoveAccountBtn.IsEnabled = false;
        }

        // Listing accounts is local. Only launch or explicit refresh authenticates.
        RenderAccountsList(allAccountNames);
        PopulateLaunchSelector(allAccountNames);
        // Every account change comes through here: the games' switchers read this list.
        AccountExportService.Publish(_pathService.SharedAccountsFile, AccountExportService.PublishedList(GetAccountSummaries(), allAccountNames, ResolveLaunchAccountName()), Log);

        // Update Launch button context menu
        var launchMenu = this.FindControl<ContextMenu>("LaunchContextMenu") ?? LaunchContextMenu;
        if (launchMenu != null)
        {
            var items = new System.Collections.Generic.List<object>();
            var header = new MenuItem { Header = "Launch with account:", IsEnabled = false };
            items.Add(header);
            items.Add(new Separator());

            foreach (var accName in allAccountNames)
            {
                var item = new MenuItem { Header = accName }.Untranslated();
                if (accName == _selectedAccount)
                {
                    item.Icon = "✓";
                }
                
                item.Click += async (s, e) =>
                {
                    // Select this account first
                    _launchAccountOverride = "";
                    _selectedAccount = accName;
                    PopulateLaunchSelector(GetAccountSummaries().Select(a => a.username).ToList());
                    MiniAccountName.Text = accName;
                    await LoadPlayerSkin(accName);
                    await WriteLadsProfileAsync(accName);
                    Log($"[Auth] Switched account via launch menu to: {accName}");
                    
                    // Trigger launch
                    try
                    {
                        LaunchButton.IsEnabled = false;
                        await LaunchGame();
                    }
                    catch (Exception ex)
                    {
                        Log($"[CRASH] {ex.Message}");
                    }
                    finally
                    {
                        LaunchButton.IsEnabled = true;
                        GameLaunchOverlay.IsVisible = false;
                    }
                };
                items.Add(item);
            }
            launchMenu.Items.Clear();
            foreach (var it in items)
            {
                launchMenu.Items.Add(it);
            }
        }
    }

    // Fills the alt-account launch selector. The main account (_selectedAccount) is shown
    // selected by default; choosing any other entry sets _launchAccountOverride so the next
    // launch uses it WITHOUT changing the main account.
    private void PopulateLaunchSelector(List<string> allAccountNames)
    {
        if (LaunchAccountSelector == null) return;
        _populatingLaunchSelector = true;
        try
        {
            LaunchAccountSelector.Items.Clear();
            foreach (var name in allAccountNames)
            {
                bool isOffline = settings.OfflineAccounts.Contains(name);
                var choice = new TheLadsLauncher.Models.AccountChoice(name, name + (isOffline ? "  (Offline)" : "  (MS)"));
                LaunchAccountSelector.Items.Add(choice);
                _ = LoadAccountHeadAsync(choice);
            }

            // Keep an existing override selected if it still exists; otherwise default to main.
            string target = !string.IsNullOrEmpty(_launchAccountOverride) && allAccountNames.Contains(_launchAccountOverride)
                ? _launchAccountOverride
                : _selectedAccount;
            if (string.IsNullOrEmpty(_launchAccountOverride) || !allAccountNames.Contains(_launchAccountOverride))
                _launchAccountOverride = "";

            LaunchAccountSelector.SelectedItem = LaunchAccountSelector.Items
                .OfType<TheLadsLauncher.Models.AccountChoice>().FirstOrDefault(c => c.Name == target);
        }
        finally
        {
            _populatingLaunchSelector = false;
        }
        ExperiencesPage?.RefreshState();
    }

    // Skin heads by account name, so re-filling the picker does not download them again.
    private readonly System.Collections.Concurrent.ConcurrentDictionary<string, Bitmap> _accountHeads = new(StringComparer.OrdinalIgnoreCase);

    private async Task<Bitmap?> GetOrLoadAccountHeadAsync(string username)
    {
        if (_accountHeads.TryGetValue(username, out var cached)) return cached;
        Bitmap? applied = Dispatcher.UIThread.CheckAccess()
            ? AppliedHead(username)
            : await Dispatcher.UIThread.InvokeAsync(() => AppliedHead(username));
        if (applied != null) { _accountHeads[username] = applied; return applied; }
        try
        {
            var bytes = await _httpClient.GetByteArrayAsync($"https://mc-heads.net/avatar/{Uri.EscapeDataString(ResolveSkinId(username))}/64");
            using var ms = new MemoryStream(bytes);
            var bmp = new Bitmap(ms);
            _accountHeads[username] = bmp;
            return bmp;
        }
        catch
        {
            // Offline or no such player: the picker keeps the grey placeholder.
            return null;
        }
    }

    private async Task LoadAccountHeadAsync(TheLadsLauncher.Models.AccountChoice choice)
    {
        if (await GetOrLoadAccountHeadAsync(choice.Name) is { } head)
            choice.Head = head;
    }

    private void LaunchAccountSelector_SelectionChanged(object? sender, SelectionChangedEventArgs e)
    {
        if (_populatingLaunchSelector) return;
        if (LaunchAccountSelector?.SelectedItem is TheLadsLauncher.Models.AccountChoice { Name: var name })
        {
            // Only treat it as an override when it differs from the main account.
            _launchAccountOverride = (name == _selectedAccount) ? "" : name;
            Log(string.IsNullOrEmpty(_launchAccountOverride)
                ? "[Launcher] Launch account set to main account."
                : $"[Launcher] Next launch will use alt account: {_launchAccountOverride} (main unchanged).");
            ExperiencesPage?.RefreshState();
        }
    }

    private void RenderAccountsList(List<string> allAccountNames)
    {
        AccountsListContainer.Children.Clear();
        bool registrationReady = Guid.TryParse(settings.MicrosoftClientId, out var clientId) && clientId != Guid.Empty;
        AccountsSignInStatus.Text = registrationReady
            ? "Microsoft sign-in and session refresh happen inside The Lads Client. Your default account is used at launch."
            : "Microsoft sign-in needs this launcher's application setup. Local development accounts are ready to use.";
        if (allAccountNames.Count == 0)
            AccountsListContainer.Children.Add(new TextBlock
            {
                Text = "No accounts added yet. Add a Microsoft account, or a local account for development.",
                Foreground = new SolidColorBrush(Color.Parse("#9AA7B8")), FontSize = 13,
                TextWrapping = TextWrapping.Wrap, Margin = new Thickness(4, 10)
            });

        for (int i = 0; i < allAccountNames.Count; i++)
        {
            string username = allAccountNames[i];
            bool isOffline = !loginHandler.AccountManager.GetAccounts().OfType<CmlLib.Core.Auth.Microsoft.Sessions.JEGameAccount>().Any(a => string.Equals(a.Profile?.Username, username, StringComparison.OrdinalIgnoreCase)) && settings.OfflineAccounts.Contains(username, StringComparer.OrdinalIgnoreCase);
            bool isActive = string.Equals(_selectedAccount, username, StringComparison.OrdinalIgnoreCase);

            var border = new Border
            {
                Background = new SolidColorBrush(Color.Parse(isActive ? "#28262A" : "#1D1E22")),
                BorderBrush = new SolidColorBrush(Color.Parse(isActive ? "#C44343" : "#303137")),
                BorderThickness = new Thickness(isActive ? 1.5 : 1),
                CornerRadius = new CornerRadius(4),
                Padding = new Thickness(10, 7),
                Margin = new Thickness(0, 0, 0, 4)
            };

            var grid = new Grid
            {
                ColumnDefinitions = ColumnDefinitions.Parse("Auto,*"),
                RowDefinitions = RowDefinitions.Parse("Auto,Auto")
            };
            var actions = new WrapPanel
            {
                Orientation = Avalonia.Layout.Orientation.Horizontal,
                HorizontalAlignment = Avalonia.Layout.HorizontalAlignment.Right,
                Margin = new Thickness(0, 10, 0, 0)
            };
            Grid.SetRow(actions, 1);
            Grid.SetColumnSpan(actions, 2);
            grid.Children.Add(actions);

            // Avatar Head
            var skinHead = new Avalonia.Controls.Shapes.Ellipse
            {
                Width = 24, Height = 24,
                Fill = new SolidColorBrush(Color.Parse("#202125")),
                Margin = new Thickness(0, 0, 10, 0),
                VerticalAlignment = Avalonia.Layout.VerticalAlignment.Center
            };
            Grid.SetColumn(skinHead, 0);
            grid.Children.Add(skinHead);

            if (_accountHeads.TryGetValue(username, out var cachedHead))
            {
                skinHead.Fill = new ImageBrush(cachedHead);
            }
            else if (AppliedHead(username) is { } applied)
            {
                _accountHeads[username] = applied;
                skinHead.Fill = new ImageBrush(applied);
            }
            else
            {
                _ = Task.Run(async () =>
                {
                    var headBmp = await GetOrLoadAccountHeadAsync(username);
                    if (headBmp != null)
                    {
                        await Dispatcher.UIThread.InvokeAsync(() =>
                        {
                            skinHead.Fill = new ImageBrush(headBmp);
                        });
                    }
                });
            }

            // Account Name & Badges Stack
            var infoStack = new StackPanel
            {
                VerticalAlignment = Avalonia.Layout.VerticalAlignment.Center,
                Spacing = 3
            };

            var nameText = new TextBlock
            {
                Text = username,
                Foreground = Brushes.White,
                FontSize = 14,
                FontWeight = FontWeight.Bold,
                TextWrapping = TextWrapping.Wrap
            }.Untranslated();
            infoStack.Children.Add(nameText);

            var badgeRow = new StackPanel
            {
                Orientation = Avalonia.Layout.Orientation.Horizontal,
                Spacing = 6
            };

            // Type Badge
            var typeBadge = new Border
            {
                Background = new SolidColorBrush(Color.Parse(isOffline ? "#B8860B" : "#107C41")),
                CornerRadius = new CornerRadius(4),
                Padding = new Thickness(6, 1)
            };
            typeBadge.Child = new TextBlock
            {
                Text = isOffline ? "Offline" : "Microsoft",
                Foreground = Brushes.White,
                FontSize = 10,
                FontWeight = FontWeight.SemiBold
            };
            badgeRow.Children.Add(typeBadge);

            // Active Badge
            if (isActive)
            {
                var activeBadge = new Border
                {
                    Background = new SolidColorBrush(Color.Parse("#1A3A2A")),
                    BorderBrush = new SolidColorBrush(Color.Parse("#00FF88")),
                    BorderThickness = new Thickness(1),
                    CornerRadius = new CornerRadius(4),
                    Padding = new Thickness(6, 1)
                };
                activeBadge.Child = new TextBlock
                {
                    Text = "Default",
                    Foreground = new SolidColorBrush(Color.Parse("#00FF88")),
                    FontSize = 10,
                    FontWeight = FontWeight.Bold
                };
                badgeRow.Children.Add(activeBadge);
            }

            infoStack.Children.Add(badgeRow);
            infoStack.Children.Add(new TextBlock
            {
                Text = _accountNotices.TryGetValue(username, out var notice) ? notice
                    : isOffline ? "Local play only" : "Session checked at launch",
                Foreground = new SolidColorBrush(Color.Parse("#91A0B4")), FontSize = 10,
                TextWrapping = TextWrapping.Wrap
            });
            Grid.SetColumn(infoStack, 1);
            grid.Children.Add(infoStack);

            // Set Active Button
            if (!isActive)
            {
                var activeBtn = new Button
                {
                    Content = "Set default",
                    Classes = { "action" },
                    Height = 28, FontSize = 11,
                    FontWeight = FontWeight.SemiBold,
                    Margin = new Thickness(4, 0),
                    VerticalAlignment = Avalonia.Layout.VerticalAlignment.Center
                };
                Ico.SetName(activeBtn, "check");
                activeBtn.Click += async (s, e) => {
                    if (_addingAccount || _launching) return;
                    _selectedAccount = username;
                    _launchAccountOverride = "";
                    MiniAccountName.Text = username;
                    await LoadPlayerSkin(username);
                    _ = WriteLadsProfileAsync(username);
                    Log($"[Auth] Default account set: {username}");
                    LoadAccounts();
                };
                actions.Children.Add(activeBtn);
            }

            // Refresh Button
            var refreshBtn = new Button
            {
                Content = TheLadsLauncher.Views.LadsIcons.Glyph(TheLadsLauncher.Views.LadsIcons.Refresh, 14),
                Classes = { "action" },
                Height = 28, Width = 28,
                FontSize = 11,
                Margin = new Thickness(2, 0),
                VerticalAlignment = Avalonia.Layout.VerticalAlignment.Center
            };
            string refreshTip = isOffline ? "Reload skin" : "Refresh session; right-click to sign in again";
            ToolTip.SetTip(refreshBtn, refreshTip);
            Avalonia.Automation.AutomationProperties.SetName(refreshBtn, refreshTip);
            refreshBtn.Click += async (s, e) => await RefreshSavedAccountAsync(username);
            if (!isOffline)
            {
                var signInAgain = new MenuItem { Header = "Sign in again…" };
                signInAgain.Click += async (_, _) => await RefreshSavedAccountAsync(username, true);
                refreshBtn.ContextMenu = new ContextMenu();
                refreshBtn.ContextMenu.Items.Add(signInAgain);

                var signInAgainBtn = new Button
                {
                    Content = "Sign in again",
                    Classes = { "action" },
                    Height = 28,
                    FontSize = 11,
                    FontWeight = FontWeight.SemiBold,
                    Margin = new Thickness(2, 0),
                    VerticalAlignment = Avalonia.Layout.VerticalAlignment.Center
                };
                Ico.SetName(signInAgainBtn, "sign-in");
                ToolTip.SetTip(signInAgainBtn, "Sign in again with Microsoft");
                Avalonia.Automation.AutomationProperties.SetName(signInAgainBtn, "Sign in again with Microsoft");
                signInAgainBtn.Click += async (s, e) => await RefreshSavedAccountAsync(username, true);
                actions.Children.Add(signInAgainBtn);
            }
            actions.Children.Add(refreshBtn);

            // Reorder buttons (Up/Down)
            var upBtn = new Button { Classes = { "action" }, Height = 28, Width = 28, FontSize = 14, Margin = new Thickness(2, 0), VerticalAlignment = Avalonia.Layout.VerticalAlignment.Center };
            Ico.SetName(upBtn, "angle-small-up");
            var downBtn = new Button { Classes = { "action" }, Height = 28, Width = 28, FontSize = 14, Margin = new Thickness(2, 0), VerticalAlignment = Avalonia.Layout.VerticalAlignment.Center };
            Ico.SetName(downBtn, "angle-small-down");
            ToolTip.SetTip(upBtn, "Move account up");
            ToolTip.SetTip(downBtn, "Move account down");
            upBtn.IsEnabled = i > 0;
            downBtn.IsEnabled = i < allAccountNames.Count - 1;

            int currentIndex = i;
            upBtn.Click += (s, e) => {
                if (currentIndex > 0) {
                    string temp = settings.AccountOrder[currentIndex];
                    settings.AccountOrder[currentIndex] = settings.AccountOrder[currentIndex - 1];
                    settings.AccountOrder[currentIndex - 1] = temp;
                    settings.Save();
                    LoadAccounts();
                }
            };
            downBtn.Click += (s, e) => {
                if (currentIndex < allAccountNames.Count - 1) {
                    string temp = settings.AccountOrder[currentIndex];
                    settings.AccountOrder[currentIndex] = settings.AccountOrder[currentIndex + 1];
                    settings.AccountOrder[currentIndex + 1] = temp;
                    settings.Save();
                    LoadAccounts();
                }
            };

            var orderPanel = new StackPanel
            {
                Orientation = Avalonia.Layout.Orientation.Horizontal,
                VerticalAlignment = Avalonia.Layout.VerticalAlignment.Center
            };
            orderPanel.Children.Add(upBtn);
            orderPanel.Children.Add(downBtn);
            actions.Children.Add(orderPanel);

            // Delete Button
            var delBtn = new Button
            {
                Classes = { "danger" },
                Height = 28, Width = 28,
                FontSize = 14,
                Margin = new Thickness(4, 0),
                VerticalAlignment = Avalonia.Layout.VerticalAlignment.Center
            };
            Ico.SetName(delBtn, "cross-small");
            ToolTip.SetTip(delBtn, "Remove this account");
            delBtn.Click += async (s, e) => {
                await RemoveSpecificAccount(username);
            };
            actions.Children.Add(delBtn);

            border.Child = grid;
            AccountsListContainer.Children.Add(border);
        }
    }

    private async Task RefreshSavedAccountAsync(string username, bool signInAgain = false)
    {
        if (_addingAccount || _launching || _authCts != null) return;
        var account = loginHandler.AccountManager.GetAccounts()
            .OfType<CmlLib.Core.Auth.Microsoft.Sessions.JEGameAccount>()
            .FirstOrDefault(a => string.Equals(a.Profile?.Username, username, StringComparison.OrdinalIgnoreCase));
        if (account != null && (!Guid.TryParse(settings.MicrosoftClientId, out var clientId) || clientId == Guid.Empty))
        {
            _accountNotices[username] = "Microsoft application setup required";
            LoadAccounts();
            StatusText.Text = "The launcher owner must configure The Lads Client's Microsoft application ID in Settings.";
            return;
        }
        if (account == null && !settings.OfflineAccounts.Contains(username, StringComparer.OrdinalIgnoreCase)) return;
        _addingAccount = true;
        _authCts = new CancellationTokenSource(TimeSpan.FromMinutes(16));
        _accountNotices[username] = signInAgain ? "Waiting for Microsoft sign-in…" : "Refreshing…";
        LoadAccounts();
        try
        {
            string updatedName = username;
            if (account != null)
            {
                var session = signInAgain
                    ? await loginHandler.AuthenticateInteractively(account, _authCts.Token)
                    : await loginHandler.RefreshOrSignInAsync(account, _authCts.Token);
                updatedName = session.Username!;
                // Minecraft names can change while the account UUID stays the same.
                if (string.Equals(_selectedAccount, username, StringComparison.OrdinalIgnoreCase)) _selectedAccount = updatedName;
                if (string.Equals(_launchAccountOverride, username, StringComparison.OrdinalIgnoreCase)) _launchAccountOverride = updatedName;
                int index = settings.AccountOrder.FindIndex(name => string.Equals(name, username, StringComparison.OrdinalIgnoreCase));
                if (index >= 0) settings.AccountOrder[index] = updatedName;
                _accountNotices.Remove(username);
                _accountNotices[updatedName] = "Minecraft session verified";
                settings.Save();
            }
            else _accountNotices[username] = "Local play only";
            await LoadPlayerSkin(updatedName);
            StatusText.Text = account == null ? $"Skin reloaded for {updatedName}." : $"Minecraft session refreshed for {updatedName}.";
        }
        catch (Exception error)
        {
            var detail = MicrosoftAccountService.DescribeError(error);
            _accountNotices[username] = detail;
            StatusText.Text = detail;
            Log("[Auth] " + detail);
        }
        finally
        {
            _msalProvider?.CompleteDialog();
            _authCts?.Dispose();
            _authCts = null;
            _addingAccount = false;
            LoadAccounts();
        }
    }

    private async Task RemoveSpecificAccount(string username)
    {
        if (string.IsNullOrWhiteSpace(username) || _addingAccount || _launching) return;

        bool isOffline = !loginHandler.AccountManager.GetAccounts().OfType<CmlLib.Core.Auth.Microsoft.Sessions.JEGameAccount>().Any(a => string.Equals(a.Profile?.Username, username, StringComparison.OrdinalIgnoreCase)) && settings.OfflineAccounts.Contains(username, StringComparer.OrdinalIgnoreCase);
        string message = isOffline
            ? $"Remove local account '{username}'?"
            : $"Remove '{username}'? You'll need to sign in with Microsoft again.";
        if (!await ShowLadsDialogAsync("Remove Account", message, "Remove", "Cancel", danger: true))
            return;
        await RemoveAccountAsync(username, isOffline);
    }

    /// <summary>False when signing out failed, and the account stays.</summary>
    private async Task<bool> RemoveAccountAsync(string username, bool isOffline)
    {
        if (isOffline)
        {
            settings.OfflineAccounts.Remove(username);
        }
        else
        {
            try
            {
                var msAcc = loginHandler.AccountManager.GetAccounts()
                    .FirstOrDefault(a => (a as CmlLib.Core.Auth.Microsoft.Sessions.JEGameAccount)?.Profile?.Username == username);
                if (msAcc != null)
                {
                    await loginHandler.Signout(msAcc);
                }
            }
            catch (Exception ex)
            {
                StatusText.Text = "The account could not be removed. Try again.";
                Log($"[Auth] Account removal failed: {MicrosoftAccountService.DescribeError(ex)}");
                return false;
            }
        }

        settings.AccountOrder.Remove(username);
        _accountNotices.Remove(username);
        if (string.Equals(_launchAccountOverride, username, StringComparison.OrdinalIgnoreCase)) _launchAccountOverride = "";
        if (_selectedAccount == username)
        {
            _selectedAccount = "";
        }
        settings.Save();
        LoadAccounts();
        StatusText.Text = $"Account removed: {username}";
        Log($"[Auth] Removed account: {username}");
        return true;
    }

    // ═══════════════════════════════════════
    //  SHARED CONTENT (worlds, packs, servers)
    // ═══════════════════════════════════════

    /// <summary>What the Home folder buttons open: the shared folders every version uses (also written by --preview-shared).</summary>
    private static string SharedFolderTarget(string folder) => folder switch
    {
        "saves" => SharedContentService.Instance.SavesDirectory,
        "resourcepacks" => SharedContentService.Instance.ResourcePacksDirectory,
        "shaderpacks" => SharedContentService.Instance.ShaderPacksDirectory,
        "screenshots" => SharedContentService.Instance.ScreenshotsDirectory,
        _ => throw new ArgumentOutOfRangeException(nameof(folder), folder, "Not a shared folder.")
    };

    private void OpenSharedFolder_Click(object? sender, RoutedEventArgs e)
    {
        if ((sender as Control)?.Tag is not string folder) return;
        var error = OpenFolderCreatingIt(SharedFolderTarget(folder));
        if (error != null) StatusText.Text = error;
    }

    /// <summary>Creates the folder when missing and opens it in Explorer. Returns the error to show, or null.</summary>
    private string? OpenFolderCreatingIt(string dir)
    {
        try
        {
            Directory.CreateDirectory(dir);
            Process.Start(new ProcessStartInfo { FileName = dir, UseShellExecute = true });
            Log($"[Launcher] Opened folder: {dir}");
            return null;
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException or System.ComponentModel.Win32Exception or InvalidOperationException)
        {
            Log($"[Launcher] Could not open '{dir}': {ex.Message}");
            return $"Could not open '{dir}': {ex.Message}";
        }
    }

    /// <summary>
    /// Code-built dialog in the style of the 'Game Already Running' window. With <paramref name="confirmText"/> it asks and
    /// returns true when that button was pressed; without it, it only informs.
    /// </summary>
    private async Task<bool> ShowLadsDialogAsync(string title, string message, string? confirmText = null, string cancelText = "OK",
        bool danger = false, bool confirmEnabled = true) =>
        await ShowLadsChoiceAsync(title, message, confirmText == null ? Array.Empty<(string, bool, bool)>()
            : new[] { (confirmText, danger, confirmEnabled) }, cancelText) == 0;

    /// <summary>
    /// A window hidden to the tray cannot own a dialog (Avalonia throws "Cannot show window with non-visible owner."), and an exception
    /// there ended the launcher. A dialog that must be seen (the crash dialog, a deep-link join) brings the window back first.
    /// </summary>
    private void ShowForDialog()
    {
        if (!IsVisible) Show();
        if (WindowState == WindowState.Minimized) WindowState = WindowState.Normal;
        Activate();
    }

    /// <summary>
    /// The same dialog with one button per choice (a disabled choice cannot be pressed) and a cancel button. Returns the
    /// index of the pressed choice, or -1 for cancel, closing the window, or a hidden (tray) window.
    /// </summary>
    private async Task<int> ShowLadsChoiceAsync(string title, string message, IReadOnlyList<(string Text, bool Danger, bool Enabled)> choices,
        string cancelText = "Cancel")
    {
        if (!IsVisible)
        {
            // A hidden (tray) window cannot own a dialog; the message still reaches the log and the status line.
            Log($"[Launcher] {title}: {message}");
            StatusText.Text = message;
            return -1;
        }
        return await CreateLadsDialog(title, message, choices, cancelText).ShowDialog<int?>(this) ?? -1;
    }

    private static Window CreateLadsDialog(string title, string message, IReadOnlyList<(string Text, bool Danger, bool Enabled)> choices, string cancelText)
    {
        var dialog = new Window
        {
            Title = title,
            Width = choices.Count > 1 ? 600 : 480, SizeToContent = SizeToContent.Height,
            WindowStartupLocation = WindowStartupLocation.CenterOwner,
            Background = new SolidColorBrush(Color.Parse("#17181B")),
            CanResize = false
        };
        var panel = new StackPanel { Margin = new Thickness(14), Spacing = 8 };
        panel.Children.Add(new TextBlock { Text = title, Foreground = Brushes.Orange, FontSize = 16, FontWeight = FontWeight.Bold, TextWrapping = TextWrapping.Wrap });
        panel.Children.Add(new ScrollViewer { MaxHeight = 420, Content = new TextBlock { Text = message, TextWrapping = TextWrapping.Wrap, Foreground = Brushes.White, FontSize = 12, Margin = new Thickness(0, 0, 14, 0) } });
        var buttons = new WrapPanel { HorizontalAlignment = Avalonia.Layout.HorizontalAlignment.Right };
        for (int i = 0; i < choices.Count; i++)
        {
            int index = i;
            var confirm = new Button
            {
                Content = new TextBlock { Text = choices[i].Text, TextWrapping = TextWrapping.Wrap, MaxWidth = 300, Foreground = Brushes.White },
                Classes = { choices[i].Danger ? "danger" : "launch" }, MinHeight = 30, Padding = new Thickness(12, 4),
                VerticalContentAlignment = Avalonia.Layout.VerticalAlignment.Center, IsEnabled = choices[i].Enabled, Margin = new Thickness(0, 0, 8, 0)
            };
            confirm.Click += (_, _) => dialog.Close(index);
            buttons.Children.Add(confirm);
        }
        var cancel = new Button { Content = cancelText, MinWidth = 80, Height = 30, HorizontalContentAlignment = Avalonia.Layout.HorizontalAlignment.Center, VerticalContentAlignment = Avalonia.Layout.VerticalAlignment.Center };
        Ico.SetName(cancel, "cross");
        cancel.Click += (_, _) => dialog.Close(-1);
        buttons.Children.Add(cancel);
        panel.Children.Add(buttons);
        dialog.Content = panel;
        return dialog;
    }

    // Per game folder: the last prepare report that needs the user's attention (renamed, waiting, warned or kept aside).
    private readonly Dictionary<string, (string Profile, SharedContentReport Report)> _sharedNotices = new(StringComparer.OrdinalIgnoreCase);

    private static bool NeedsNotice(SharedContentReport report) =>
        report.Renamed > 0 || report.Pending > 0 || report.Warnings.Count > 0 || report.BackupPath != null;

    /// <summary>Logs a prepare report and keeps the persistent notice (Home + Profiles) in step with it.</summary>
    private void RecordSharedReport(string gameDirectory, string profileName, SharedContentReport report)
    {
        foreach (var message in report.Messages) Log($"[Shared] {profileName}: {message}");
        foreach (var warning in report.Warnings) Log($"[Shared WARNING] {profileName}: {warning}");
        var key = Path.TrimEndingDirectorySeparator(Path.GetFullPath(gameDirectory));
        if (NeedsNotice(report)) _sharedNotices[key] = (profileName, report);
        else if (!report.Skipped) _sharedNotices.Remove(key); // a skipped run (game running) says nothing new
        RenderSharedNotices();
    }

    private void RecordSharedReports(IReadOnlyDictionary<string, SharedContentReport> reports)
    {
        // Two profiles can share one game folder: the first one names it.
        var names = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
        foreach (var p in _profileService.GetProfiles())
            names.TryAdd(Path.TrimEndingDirectorySeparator(Path.GetFullPath(_pathService.GetProfileDirectory(p))), p.Name);
        foreach (var (gameDirectory, report) in reports)
            RecordSharedReport(gameDirectory, names.TryGetValue(gameDirectory, out var name) ? name : gameDirectory, report);
    }

    private void RenderSharedNotices()
    {
        var items = _sharedNotices.Values.ToList();
        HomeSharedNotice.IsVisible = ProfilesSharedNotice.IsVisible = items.Count > 0;
        if (items.Count == 0)
        {
            HomeSharedNotice.Child = ProfilesSharedNotice.Child = null;
            return;
        }
        HomeSharedNotice.Child = BuildSharedNotice(items, detailed: false);
        ProfilesSharedNotice.Child = BuildSharedNotice(items, detailed: true);
    }

    private static string SharedNoticeCounts(IEnumerable<SharedContentReport> reports)
    {
        var list = reports.ToList();
        var parts = new List<string>();
        int renamed = list.Sum(r => r.Renamed), pending = list.Sum(r => r.Pending), warnings = list.Sum(r => r.Warnings.Count);
        if (renamed > 0) parts.Add($"{renamed} renamed (both kept)");
        if (pending > 0) parts.Add($"{pending} waiting to move");
        if (warnings > 0) parts.Add($"{warnings} warning(s)");
        if (list.Any(r => r.BackupPath != null)) parts.Add("profile copies kept as backup");
        return string.Join(" · ", parts);
    }

    private Control BuildSharedNotice(List<(string Profile, SharedContentReport Report)> items, bool detailed)
    {
        var stack = new StackPanel { Spacing = 6 };
        stack.Children.Add(new TextBlock
        {
            Text = $"SHARED WORLDS & PACKS · {SharedNoticeCounts(items.Select(i => i.Report))}",
            Foreground = this.FindResource("LadsAccent") as IBrush ?? Brushes.IndianRed, FontSize = 11, FontWeight = FontWeight.Bold,
            LetterSpacing = 1, TextWrapping = TextWrapping.Wrap
        });
        if (detailed)
        {
            foreach (var (profile, report) in items)
            {
                stack.Children.Add(new TextBlock { Text = $"{profile}: {SharedNoticeCounts(new[] { report })}", Foreground = Brushes.White, FontSize = 13, FontWeight = FontWeight.SemiBold, Margin = new Thickness(0, 4, 0, 0), TextWrapping = TextWrapping.Wrap });
                // Renamed items ("<name> → <new name> (both kept)"), what was kept aside, and every warning with its reason.
                var lines = report.Messages.Where(m => m.Contains(" → ") || m.Contains(" kept in ")).Concat(report.Warnings).ToList();
                foreach (var line in lines.Take(8))
                    stack.Children.Add(new TextBlock { Text = "• " + line, Foreground = new SolidColorBrush(Color.Parse("#A0A1AA")), FontSize = 12, TextWrapping = TextWrapping.Wrap });
                if (lines.Count > 8)
                    stack.Children.Add(new TextBlock { Text = $"…and {lines.Count - 8} more in the report.", Foreground = new SolidColorBrush(Color.Parse("#90929D")), FontSize = 12 });
                stack.Children.Add(SharedNoticeButtons(report, withDismiss: false));
            }
            var footer = new StackPanel { Orientation = Avalonia.Layout.Orientation.Horizontal, Spacing = 6, Margin = new Thickness(0, 4, 0, 0) };
            footer.Children.Add(NoticeButton("Dismiss", () => { _sharedNotices.Clear(); RenderSharedNotices(); }));
            stack.Children.Add(footer);
        }
        else
        {
            // One set of buttons on Home: the first report that has a report file or backup folder to open.
            var report = items.Select(i => i.Report).FirstOrDefault(r => r.ReportPath != null || r.BackupPath != null) ?? items[0].Report;
            stack.Children.Add(new TextBlock { Text = $"{string.Join(", ", items.Select(i => i.Profile))}. Details are on the Profiles page.", Foreground = new SolidColorBrush(Color.Parse("#A0A1AA")), FontSize = 11, TextWrapping = TextWrapping.Wrap });
            stack.Children.Add(SharedNoticeButtons(report, withDismiss: true));
        }
        return stack;
    }

    private StackPanel SharedNoticeButtons(SharedContentReport report, bool withDismiss)
    {
        var row = new StackPanel { Orientation = Avalonia.Layout.Orientation.Horizontal, Spacing = 6 };
        var openReport = NoticeButton("Open report", () => OpenSharedNoticeTarget(report.ReportPath!, isFile: true));
        openReport.IsEnabled = report.ReportPath != null;
        row.Children.Add(openReport);
        row.Children.Add(NoticeButton("Open shared saves", () => OpenSharedNoticeTarget(SharedContentService.Instance.SavesDirectory, isFile: false)));
        var openBackup = NoticeButton("Open backup folder", () => OpenSharedNoticeTarget(report.BackupPath!, isFile: false));
        openBackup.IsEnabled = report.BackupPath != null;
        row.Children.Add(openBackup);
        if (withDismiss) row.Children.Add(NoticeButton("Dismiss", () => { _sharedNotices.Clear(); RenderSharedNotices(); }));
        return row;
    }

    private static Button NoticeButton(string text, Action onClick)
    {
        var button = new Button { Content = text, Classes = { "action" }, Height = 26, FontSize = 11, Padding = new Thickness(10, 0), HorizontalContentAlignment = Avalonia.Layout.HorizontalAlignment.Center, VerticalContentAlignment = Avalonia.Layout.VerticalAlignment.Center };
        Ico.SetName(button, text == "Dismiss" ? "cross" : text == "Open report" ? "document" : "folder-open");
        button.Click += (_, _) => onClick();
        return button;
    }

    private void OpenSharedNoticeTarget(string path, bool isFile)
    {
        string? error;
        if (isFile)
        {
            try
            {
                // The report is JSON Lines, which has no default program; Notepad always exists.
                Process.Start(new ProcessStartInfo { FileName = "notepad.exe", ArgumentList = { path }, UseShellExecute = false });
                error = null;
            }
            catch (Exception ex) when (ex is System.ComponentModel.Win32Exception or InvalidOperationException)
            {
                error = $"Could not open the report '{path}': {ex.Message}";
                Log($"[Shared] {error}");
            }
        }
        else error = OpenFolderCreatingIt(path);
        if (error != null) StatusText.Text = ProfilesStatusText.Text = error;
    }

    /// <summary>
    /// Startup pass: links and migrates every existing profile folder in the background (profiles whose game is running are
    /// skipped by the service and done at their next launch), then shows the notice when something needs attention.
    /// </summary>
    private async Task<IReadOnlyDictionary<string, SharedContentReport>?> RunStartupSharedContentPassAsync()
    {
        if (_runningProcesses.Keys.Any(IsGameRunning)) return null;
        StatusText.Text = "Checking shared worlds, packs and servers...";
        try
        {
            var progress = new Progress<string>(message => { if (!_launching) StatusText.Text = message; });
            var reports = await Task.Run(() => _profileService.PrepareAllProfilesSharedContentAsync(progress));
            RecordSharedReports(reports);
            // Never redirect silently: an isolated THELADS_DIR or an explicit override shares from somewhere else.
            var redirected = SharedContentService.Instance.RedirectedRootNotice;
            if (redirected != null) Log($"[Shared] {redirected}");
            if (!_launching)
                StatusText.Text = _sharedNotices.Count > 0 ? "Shared worlds & packs need a look: see the notice below." : redirected ?? "Ready to play";
            return reports;
        }
        catch (Exception ex)
        {
            Log($"[Shared ERROR] Startup shared-content check failed: {ex}");
            if (!_launching) StatusText.Text = $"Shared worlds/packs check failed: {ex.Message}. It runs again at launch.";
            return null;
        }
    }

    /// <summary>
    /// --preview-shared &lt;outputDir&gt; (sandbox only; Program.Main refuses it otherwise): runs the startup prepare pass,
    /// captures Home, Profiles, Files and Gallery, writes preview-shared.json (folder-button targets, shared-folder states,
    /// prepare reports) and exits: 0 on success, 1 on failure.
    /// </summary>
    private async Task RunSharedPreviewAsync(string outputDirectory)
    {
        int exitCode = 0;
        var result = new JsonObject();
        try
        {
            Directory.CreateDirectory(outputDirectory);
            var reports = await RunStartupSharedContentPassAsync()
                ?? throw new InvalidOperationException("The startup shared-content pass did not run or failed; see the log.");
            var shots = new JsonArray();
            async Task Capture(string page, string file)
            {
                NavigateTo(page);
                await Task.Delay(700); // layout and row animations settle
                var target = Path.Combine(outputDirectory, file);
                SaveWindowScreenshot(target);
                shots.Add((JsonNode)target);
            }
            await Capture("Home", "home.png");
            LoadProfilesUI();
            await Capture("Profiles", "profiles.png");
            LoadFiles(settings.InstancePath);
            await Capture("Files", "files.png");
            await LoadGalleryAsync();
            await _galleryThumbnails;
            await Capture("Gallery", "gallery.png");

            var shared = SharedContentService.Instance;
            result["sharedRoot"] = shared.Root;
            result["launcherBase"] = _pathService.BaseDirectory;
            result["folderButtons"] = new JsonObject
            {
                ["Game folder"] = settings.InstancePath,
                ["Worlds"] = SharedFolderTarget("saves"),
                ["Resource packs"] = SharedFolderTarget("resourcepacks"),
                ["Shader packs"] = SharedFolderTarget("shaderpacks"),
                ["Screenshots"] = SharedFolderTarget("screenshots"),
                ["Gallery: Open Folder"] = shared.ScreenshotsDirectory
            };
            result["homeStatus"] = StatusText.Text;
            result["notice"] = new JsonObject
            {
                ["homeVisible"] = HomeSharedNotice.IsVisible,
                ["profilesVisible"] = ProfilesSharedNotice.IsVisible,
                ["profilesText"] = new JsonArray(ProfilesSharedNotice.GetLogicalDescendants().OfType<TextBlock>().Select(t => (JsonNode?)t.Text).ToArray())
            };
            result["filesRoot"] = _filesRootDir;
            result["gallery"] = new JsonObject
            {
                ["folder"] = shared.ScreenshotsDirectory, ["shown"] = _galleryShown, ["total"] = _galleryFiles.Count,
                ["loadMoreVisible"] = GalleryLoadMoreBtn.IsVisible, ["status"] = GalleryStatusText.Text
            };
            result["serverPicker"] = new JsonArray(QuickLaunchServerComboBox.Items
                .Select(i => (JsonNode?)(i is ComboBoxItem c ? c.Content?.ToString() : i?.ToString())).ToArray());
            var profiles = new JsonArray();
            foreach (var profile in _profileService.GetProfiles())
            {
                var dir = _pathService.GetProfileDirectory(profile);
                var key = Path.TrimEndingDirectorySeparator(Path.GetFullPath(dir));
                profiles.Add(new JsonObject
                {
                    ["name"] = profile.Name,
                    ["gameDirectory"] = dir,
                    ["sharedFolders"] = JsonSerializer.SerializeToNode(shared.GetStatus(dir)
                        .Select(st => new { st.Name, State = st.State.ToString(), st.ProfilePath, st.SharedPath, st.Detail })),
                    ["prepareReport"] = reports.TryGetValue(key, out var report) ? JsonSerializer.SerializeToNode(report) : null
                });
            }
            result["profiles"] = profiles;
            result["screenshots"] = shots;
        }
        catch (Exception ex)
        {
            exitCode = 1;
            result["error"] = ex.ToString();
            Log($"[Preview] {ex}");
        }
        try
        {
            File.WriteAllText(Path.Combine(outputDirectory, "preview-shared.json"), result.ToJsonString(new JsonSerializerOptions(JsonSerializerOptions.Default) { WriteIndented = true }));
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
        {
            Console.Error.WriteLine($"--preview-shared could not write its report to '{outputDirectory}': {ex.Message}");
            exitCode = 1;
        }
        Environment.Exit(exitCode);
    }

    /// <summary>
    /// Pre-launch shared content for this profile. When the folders cannot be shared (e.g. a FAT32 or network game folder),
    /// the user may launch once without sharing (WithoutSharing: that choice, for a second prepare of the same launch);
    /// null means the user cancelled.
    /// </summary>
    private async Task<(SharedContentReport Report, bool WithoutSharing)?> PrepareSharedContentForLaunchAsync(
        TheLadsLauncher.Models.LauncherProfile profile, string gameDirectory, CancellationToken token, bool withoutSharing = false)
    {
        var progress = new Progress<string>(message => GameLaunchStatusText.Text = message);
        SharedContentReport report;
        try
        {
            report = await _profileService.PrepareProfileEnvironmentAsync(profile, progress, token, withoutSharedFolders: withoutSharing);
        }
        catch (SharedContentUnavailableException ex) when (!withoutSharing)
        {
            if (ex.Report != null) RecordSharedReport(gameDirectory, profile.Name, ex.Report);
            Log($"[Shared] {profile.Name}: {ex.Message}");
            bool launchWithoutSharing = await ShowLadsDialogAsync("Shared worlds and packs are unavailable",
                ex.Message + (ex.Report != null && NeedsNotice(ex.Report) ? " What was already done is listed on the Profiles page." : ""),
                SharedContentUnavailableException.LaunchWithoutSharingChoice, "Cancel");
            if (!launchWithoutSharing)
            {
                StatusText.Text = "Launch cancelled: shared worlds and packs are unavailable for this profile.";
                return null;
            }
            report = await _profileService.PrepareProfileEnvironmentAsync(profile, progress, token, withoutSharedFolders: true);
            withoutSharing = true;
        }
        RecordSharedReport(gameDirectory, profile.Name, report);
        return (report, withoutSharing);
    }

    private async void RemoveAccount_Click(object? sender, RoutedEventArgs e)
    {
        if (!string.IsNullOrEmpty(_selectedAccount))
        {
            await RemoveSpecificAccount(_selectedAccount);
        }
        else
        {
            StatusText.Text = "No account selected to remove.";
        }
    }

    private async void ClearCache_Click(object? sender, RoutedEventArgs e)
    {
        if (_addingAccount || _launching) return;
        var msAccounts = loginHandler.AccountManager.GetAccounts()
            .OfType<CmlLib.Core.Auth.Microsoft.Sessions.JEGameAccount>().ToList();
        int count = msAccounts.Count;
        string message = count switch
        {
            0 => "Sign out Microsoft accounts? No Microsoft accounts are currently signed in.",
            1 => $"Sign out of Microsoft account '{msAccounts[0].Profile?.Username ?? "Account"}'? You'll need to sign in with Microsoft again.",
            _ => $"Sign out of all {count} Microsoft accounts? You'll need to sign in with Microsoft again."
        };
        if (!await ShowLadsDialogAsync("Sign out Microsoft", message, "Sign out", "Cancel", danger: true))
            return;
        try
        {
            await loginHandler.ClearAsync();
            _selectedAccount = "";
            LoadAccounts();
            StatusText.Text = "Microsoft accounts signed out. Offline accounts kept.";
        }
        catch (Exception ex) { StatusText.Text = MicrosoftAccountService.DescribeError(ex); }
    }

    private static bool IsDevOfflineAllowed => AuthService.IsDevOfflineAllowed;

    private async void AddOfflineAccount_Click(object? sender, RoutedEventArgs e)
    {
        if (!IsDevOfflineAllowed || _addingAccount || _launching || _authCts != null) return;
        try
        {
            var dialog = new TheLadsLauncher.Views.AddOfflineAccountDialog();
            await dialog.ShowDialog(this);
            string? username = dialog.ResultUsername;
            if (!string.IsNullOrWhiteSpace(username))
            {
                username = AccountIdentity.NormalizeOfflineName(username);
                if (GetAccountSummaries().Any(a => a.type == "microsoft" && string.Equals(a.username, username, StringComparison.OrdinalIgnoreCase)))
                    throw new InvalidOperationException("A Microsoft account already uses that username.");
                if (!settings.OfflineAccounts.Contains(username, StringComparer.OrdinalIgnoreCase))
                {
                    settings.OfflineAccounts.Add(username);
                }
                if (!settings.AccountOrder.Contains(username))
                {
                    settings.AccountOrder.Add(username);
                }
                settings.Save();
                _launchAccountOverride = "";
                _selectedAccount = username;
                LoadAccounts();
                MiniAccountName.Text = username;
                await LoadPlayerSkin(username);
                await WriteLadsProfileAsync(username);
                StatusText.Text = $"Offline account selected: {username}. Ready for local play.";
                Log($"[Auth] Added offline account: {username}");
            }
        }
        catch (Exception ex)
        {
            StatusText.Text = "Failed to add offline account: " + ex.Message;
            Log($"[Auth ERROR] {MicrosoftAccountService.DescribeError(ex)}");
        }
    }

    private void AddMicrosoftAccount_Click(object? sender, RoutedEventArgs e)
    {
        _ = AddNewAccount();
    }

    private async Task AddNewAccount()
    {
        if (_addingAccount || _authCts != null || _launching) return;
        if (!Guid.TryParse(settings.MicrosoftClientId, out var clientId) || clientId == Guid.Empty)
        {
            StatusText.Text = "Configure The Lads Client's Microsoft application ID in Settings before signing in.";
            NavigateTo("Settings");
            return;
        }
        _addingAccount = true;
        try
        {
            _authCts?.Cancel();
            _authCts = new CancellationTokenSource(TimeSpan.FromMinutes(16));
            StatusText.Text = "Initiating Microsoft sign-in...";
            Log("[Auth] Starting Microsoft device code sign-in...");

            var session = await loginHandler.AuthenticateInteractively(cancellationToken: _authCts.Token);

            Log($"[Auth] Microsoft login successful! Username: {session.Username}, UUID: {session.UUID}");
            
            _msalProvider?.CompleteDialog();
            if (!string.IsNullOrEmpty(session.Username))
            {
                _selectedAccount = session.Username;
                MiniAccountName.Text = session.Username;
                _ = LoadPlayerSkin(session.Username);
            }
            LoadAccounts();
            StatusText.Text = $"Account added: {session.Username}!";
            Log($"[Auth] Microsoft account added: {session.Username}");
        }
        catch (OperationCanceledException)
        {
            StatusText.Text = "Microsoft sign-in cancelled.";
            Log("[Auth] Sign-in cancelled by user.");
        }
        catch (Exception ex)
        {
            StatusText.Text = MicrosoftAccountService.DescribeError(ex);
            Log($"[Auth ERROR] {StatusText.Text}");
        }
        finally
        {
            _msalProvider?.CompleteDialog();
            _authCts?.Dispose();
            _authCts = null;
            _addingAccount = false;
        }
    }

    private void ManualLoginCancel_Click(object? sender, Avalonia.Interactivity.RoutedEventArgs e)
    {
        ManualLoginOverlay.IsVisible = false;
        StatusText.Text = "Manual login cancelled.";
    }

    private void ManualLoginSubmit_Click(object? sender, RoutedEventArgs e)
    {
        ManualLoginOverlay.IsVisible = false;
        ManualUrlTextBox.Text = "";
        _ = AddNewAccount();
    }

    // ═══════════════════════════════════════
    //  ACCOUNT SKIN HEADS (the Skins tab is Views/SkinsView)
    // ═══════════════════════════════════════

    // mc-heads renders by username OR uuid. Prefer the account's real UUID (most reliable,
    // reflects the current skin); fall back to the username. NOTE: the legacy "/body/player/<name>"
    // form silently ignores the name and always returns a default Steve — never use it.
    private string ResolveSkinId(string username)
    {
        try
        {
            var msAcc = loginHandler.AccountManager.GetAccounts()
                .FirstOrDefault(a =>
                    (a as CmlLib.Core.Auth.Microsoft.Sessions.JEGameAccount)?.Profile?.Username == username)
                as CmlLib.Core.Auth.Microsoft.Sessions.JEGameAccount;
            string? uuid = msAcc?.Profile?.UUID;
            if (!string.IsNullOrEmpty(uuid)) return uuid;
        }
        catch { }
        return username;
    }

    private string AppliedHeadFile(string account) => Path.Combine(_pathService.BaseDirectory, "cache", "applied-heads",
        string.Concat(account.ToLowerInvariant().Select(c => Path.GetInvalidFileNameChars().Contains(c) ? '_' : c)) + ".png");

    private readonly System.Collections.Concurrent.ConcurrentDictionary<string, (DateTime writeTime, Bitmap bmp)> _appliedHeadCache = new(StringComparer.OrdinalIgnoreCase);

    /// <summary>
    /// The head of the skin last applied in the Skins tab. mc-heads.net keeps serving the old skin for a while after an
    /// upload, so for a day every player head of that account is drawn from the applied texture instead.
    /// </summary>
    private Bitmap? AppliedHead(string account)
    {
        var file = new FileInfo(AppliedHeadFile(account));
        if (!file.Exists || file.LastWriteTimeUtc < DateTime.UtcNow.AddDays(-1)) return null;
        if (_appliedHeadCache.TryGetValue(account, out var entry) && entry.writeTime == file.LastWriteTimeUtc)
            return entry.bmp;
        try
        {
            var bmp = new Bitmap(file.FullName);
            _appliedHeadCache[account] = (file.LastWriteTimeUtc, bmp);
            return bmp;
        }
        catch (Exception) { return null; }
    }

    private void ShowAppliedSkin(string account, byte[] png)
    {
        try
        {
            using var head = Views.SkinsView.Head(png, 64);
            Directory.CreateDirectory(Path.GetDirectoryName(AppliedHeadFile(account))!);
            head.Save(AppliedHeadFile(account));
        }
        catch (Exception) { return; } // the skin itself was applied: only the heads stay old until mc-heads catches up
        _appliedHeadCache.TryRemove(account, out _);
        foreach (var key in _accountHeads.Keys.Where(k => string.Equals(k, account, StringComparison.OrdinalIgnoreCase)).ToList())
            _accountHeads.TryRemove(key, out _);
        LoadAccounts(); // sidebar, account pickers (Play, Experiences) and the Accounts list
    }

    private async Task LoadPlayerSkin(string username)
    {
        try
        {
            MiniAccountName.Text = username;
            if (_accountHeads.TryGetValue(username, out var cached))
            {
                MiniSkinHead.Fill = new ImageBrush(cached);
                return;
            }
            if (AppliedHead(username) is { } applied)
            {
                _accountHeads[username] = applied;
                MiniSkinHead.Fill = new ImageBrush(applied);
                return;
            }

            var headBmp = await GetOrLoadAccountHeadAsync(username);
            if (headBmp != null)
            {
                MiniSkinHead.Fill = new ImageBrush(headBmp);
            }
            else
            {
                MiniSkinHead.Fill = new SolidColorBrush(Color.Parse("#202125"));
            }
        }
        catch
        {
            MiniSkinHead.Fill = new SolidColorBrush(Color.Parse("#202125"));
        }
    }

    internal IReadOnlyList<AccountSummary> GetAccountSummaries()
    {
        var accounts = loginHandler.AccountManager.GetAccounts()
            .OfType<CmlLib.Core.Auth.Microsoft.Sessions.JEGameAccount>()
            .Where(a => !string.IsNullOrWhiteSpace(a.Profile?.Username))
            .Select(a => new AccountSummary(a.Profile!.Username!, a.Profile.UUID ?? "", "microsoft"))
            .ToList();
        foreach (string name in settings.OfflineAccounts)
        {
            if (!accounts.Any(a => string.Equals(a.username, name, StringComparison.OrdinalIgnoreCase)))
            {
                try
                {
                    accounts.Add(new AccountSummary(name, AccountIdentity.OfflineUuid(name), "offline"));
                }
                catch (ArgumentException ex)
                {
                    Log($"[Accounts] Skipping invalid offline account '{name}': {ex.Message}");
                }
            }
        }
        return accounts;
    }

    internal AccountSummary? GetCurrentAccount()
    {
        string user = ResolveLaunchAccountName();
        if (string.IsNullOrWhiteSpace(user)) return null;
        return GetAccountSummaries().FirstOrDefault(a => string.Equals(a.username, user, StringComparison.OrdinalIgnoreCase));
    }

    private Task WriteLadsProfileAsync(string username)
    {
        // Account selection is persisted by _selectedAccount. Launch exports are awaited separately.
        return Task.CompletedTask;
    }

    private Task WriteLaunchAccountFilesAsync(MSession session, bool offline, string gameDirectory) =>
        AccountExportService.WriteLaunchAsync(gameDirectory, session, offline, GetAccountSummaries());

    // ═══════════════════════════════════════
    //  SETTINGS PAGE
    // ═══════════════════════════════════════

    private void LoadSettingsUI()
    {
        MicrosoftClientIdTextBox.Text = settings.MicrosoftClientId;
        ulong totalRamBytes = 8UL * 1024 * 1024 * 1024;
        try { totalRamBytes = (ulong)GC.GetGCMemoryInfo().TotalAvailableMemoryBytes; } catch {}
        int maxRamGb = (int)(totalRamBytes / (1024 * 1024 * 1024));
        if (maxRamGb < 2) maxRamGb = 2;
        RamSlider.Maximum = maxRamGb;

        int currentGb = settings.MaxRamMb / 1024;
        if (currentGb < 1) currentGb = 1;
        if (currentGb > maxRamGb) currentGb = maxRamGb;

        RamSlider.Value = currentGb;
        RamValueText.Text = $"{currentGb} GB";
        RamRecommendText.Text = $"Recommended for this PC ({Math.Round(LauncherSettings.TotalMemoryBytes() / (1024.0 * 1024 * 1024))} GB): {LauncherSettings.RecommendedRamMb(LauncherSettings.TotalMemoryBytes()) / 1024} GB";
        
        RamSlider.PropertyChanged += (s, e) =>
        {
            if (e.Property.Name == "Value")
                RamValueText.Text = $"{(int)RamSlider.Value} GB";
        };

        CloseToTrayCheckbox.IsChecked = settings.CloseToTray;
        KeepLauncherOpenCheckbox.IsChecked = settings.KeepLauncherOpen;
        DiscordPresenceCheckbox.IsChecked = settings.DiscordRichPresence;
        KeepClosedOnExitCheckbox.IsChecked = settings.KeepClosedOnExit;
        FullscreenOnLaunchCheckbox.IsChecked = settings.FullscreenOnLaunch;
        GraphicsRendererSelector.SelectedIndex = GraphicsRenderer.Normalize(settings.GraphicsRenderer) == GraphicsRenderer.OpenGl ? 1 : 0;
        OptiFinePackRendererSelector.SelectedIndex = Math.Max(0, Array.IndexOf(OptiFinePackRenderers, settings.OptiFinePackRenderer));
        QuickLaunchCheckbox.IsChecked = settings.QuickLaunch;
        AutoLaunchCheckbox.IsChecked = settings.AutoLaunch;
        AutoFixCrashesCheckbox.IsChecked = settings.AutoFixCrashes;
        AutoRelaunchOnCrashCheckbox.IsChecked = settings.AutoRelaunchOnCrash;
        SunflowerAutoRelaunchCheckbox.IsChecked = settings.SunflowerAutoRelaunchOnCrash;
        SendCrashReportsCheckbox.IsChecked = settings.SendCrashReports;
        SendUsageStatsCheckbox.IsChecked = settings.SendAnonymousUsageStats;
        AutoJoinNetworkCheckbox.IsChecked = settings.AutoJoinNetwork;
        AutoRejoinServerCheckbox.IsChecked = settings.AutoRejoinServer;
        MultiInstanceCheckbox.IsChecked = settings.AllowMultiInstance;
        ParticleCheckbox.IsChecked = settings.ShowParticles;
        // settings.SyncResourcePacksFromGlobal is retired (kept only so old settings.json files load): packs are shared now.
        SyncScreenshotsCheckbox.IsChecked = settings.SyncScreenshotsToGlobal;

        InstancePathBox.Text = settings.InstancePath;
        PackwizPathBox.Text = settings.PackwizPath;
        FabricVersionBox.Text = settings.FabricVersion;
        CurseForgeApiKeyBox.Text = settings.CurseForgeApiKey;
        ModrinthApiUrlBox.Text = settings.ModrinthApiUrl;
        ModrinthApiUrlBox_ModTab.Text = settings.ModrinthApiUrl;
        CurseForgeApiUrlBox.Text = settings.CurseForgeApiUrl;
        CurseForgeApiUrlBox_ModTab.Text = settings.CurseForgeApiUrl;
        CfApiKeyInputBox.Text = settings.CurseForgeApiKey;
        MinecraftVersionOverrideBox.Text = settings.SelectedMinecraftVersionOverride;

        PopulateJavaSelector();

        ThemeSelector.Items.Clear();
        foreach (var theme in LauncherSettings.GetAvailableThemes())
            ThemeSelector.Items.Add(theme);
        ThemeSelector.SelectedItem = settings.Theme;

        // UI Scale
        UiScaleSelector.Items.Clear();
        string[] scales = { "100%", "125%", "150%", "175%", "200%" };
        foreach (var sc in scales)
            UiScaleSelector.Items.Add(sc);
        UiScaleSelector.SelectedItem = settings.UiScale;
        UpdateSettingsPreview();
        LoadingScreenBgColorBox.Text = settings.LoadingScreenBgColor ?? "";
        LoadingScreenBarColorBox.Text = settings.LoadingScreenBarColor ?? "";
        LoadingScreenGlowColorBox.Text = settings.LoadingScreenGlowColor ?? "";
    }

    // ── Server list picker ────────────────────────────────────────────────────

    private record ServerListItem(string Display, string? Ip)
    {
        public override string ToString() => Display;
    }

    /// <summary>Fills the picker from the shared server list (every profile uses it). An unreadable list is shown, not fatal.</summary>
    private void PopulateServerList()
    {
        QuickLaunchServerComboBox.Items.Clear();
        QuickLaunchServerComboBox.Items.Add(new ServerListItem("Auto (detect from logs)", null));

        try
        {
            foreach (var s in MinecraftServerListReader.Read())
                QuickLaunchServerComboBox.Items.Add(new ServerListItem($"{s.Name}  ({s.Ip})", s.Ip));
        }
        catch (Exception ex) when (ex is InvalidDataException or IOException or UnauthorizedAccessException or InvalidOperationException)
        {
            Log($"[Settings] The shared server list '{SharedContentService.Instance.ServersFile}' is unreadable: {ex.Message}");
            QuickLaunchServerComboBox.Items.Add(new ComboBoxItem { Content = "Server list unreadable (details in Logs)", IsEnabled = false });
        }

        // Restore saved selection
        if (!string.IsNullOrEmpty(settings.QuickLaunchServerIp))
        {
            foreach (var item in QuickLaunchServerComboBox.Items)
            {
                if (item is ServerListItem sli && sli.Ip == settings.QuickLaunchServerIp)
                {
                    QuickLaunchServerComboBox.SelectedItem = sli;
                    return;
                }
            }
            // Saved IP no longer in server list — add it as a manual entry
            var manual = new ServerListItem($"{settings.QuickLaunchServerIp} (manual)", settings.QuickLaunchServerIp);
            QuickLaunchServerComboBox.Items.Add(manual);
            QuickLaunchServerComboBox.SelectedItem = manual;
        }
        else
        {
            QuickLaunchServerComboBox.SelectedIndex = 0;
        }
    }

    private void RefreshServerList_Click(object? sender, RoutedEventArgs e) => PopulateServerList();

    // ── Java selector ─────────────────────────────────────────────────────────

    private void PopulateJavaSelector()
    {
        JavaSelector.Items.Clear();
        var javaInstalls = settings.DetectJavaInstallations();
        foreach (var path in javaInstalls)
            JavaSelector.Items.Add(path);
        
        if (JavaSelector.Items.Contains(settings.JavaPath))
            JavaSelector.SelectedItem = settings.JavaPath;
        else if (JavaSelector.Items.Count > 0)
            JavaSelector.SelectedIndex = 0;
    }

    private void DetectJava_Click(object? sender, RoutedEventArgs e)
    {
        PopulateJavaSelector();
        Log("[Settings] Detected Java installations refreshed.");
    }

    private async void DownloadJava_Click(object? sender, RoutedEventArgs e)
    {
        try
        {
            DownloadJavaBtn.IsEnabled = false;
            JavaDownloadProgress.IsVisible = true;
            JavaDownloadProgress.Value = 0;
            var active = _profileService.GetActiveProfile();
            int verToDownload = active?.JavaMajorVersion ?? 21;
            JavaStatusText.Text = $"Downloading Adoptium JDK {verToDownload}...";

            var progress = new Progress<double>(p =>
            {
                Dispatcher.UIThread.Post(() =>
                {
                    JavaDownloadProgress.Value = p;
                    JavaStatusText.Text = $"Downloading JDK {verToDownload}: {p:F0}%";
                });
            });

            string javaPath = await _javaService.EnsureJavaAsync(verToDownload, progress);

            JavaDownloadProgress.Value = 100;
            JavaStatusText.Text = $"Adoptium JDK {verToDownload} ready!";
            PopulateJavaSelector();
            JavaSelector.SelectedItem = javaPath;
            settings.JavaPath = javaPath;
            settings.Save();
            Log($"[Java] Adoptium JDK {verToDownload} ready at: {javaPath}");
        }
        catch (Exception ex)
        {
            JavaStatusText.Text = $"Download failed: {ex.Message}";
            Log($"[Java ERROR] {ex.Message}");
        }
        finally
        {
            DownloadJavaBtn.IsEnabled = true;
        }
    }

    // ═══════════════════════════════════════
    //  PROFILES MANAGEMENT
    // ═══════════════════════════════════════

    private void PopulateLaunchProfileSelector()
    {
        _populatingProfileSelector = true;
        try
        {
            LaunchProfileSelector.Items.Clear();
            var active = _profileService.GetActiveProfile();
            bool has1710 = false;
            foreach (var p in ProfileTools.NewestFirst(_profileService.GetProfiles()))
            {
                if (p.MinecraftVersion == "26.2")
                    continue;

                if (GameVersionPolicy.IsComingNever(p.MinecraftVersion))
                {
                    has1710 = true;
                    var comingNeverItem = new ComboBoxItem { Content = "The Lads Client 1.7.10 (COMING NEVER!)", Tag = p, IsEnabled = false, Opacity = 0.5 };
                    ToolTip.SetTip(comingNeverItem, GameVersionPolicy.ComingNeverMessage);
                    ToolTip.SetShowOnDisabled(comingNeverItem, true);
                    LaunchProfileSelector.Items.Add(comingNeverItem);
                    continue;
                }
                bool offered = ProfileTools.PlayableVersions.Contains(p.MinecraftVersion);
                var item = new ComboBoxItem { Content = p.ToString(), Tag = p, IsEnabled = offered };
                if (!offered) ToolTip.SetTip(item, GameVersionPolicy.IsPaused(p.MinecraftVersion) ? GameVersionPolicy.PausedMessage : $"Minecraft {p.MinecraftVersion} is not offered on the Play screen.");
                LaunchProfileSelector.Items.Add(item);
                if (p.Id == active.Id) LaunchProfileSelector.SelectedItem = item;
            }
            if (!has1710)
            {
                var neverItem = new ComboBoxItem
                {
                    Content = "The Lads Client 1.7.10 (COMING NEVER!)",
                    IsEnabled = false,
                    Opacity = 0.5
                };
                ToolTip.SetTip(neverItem, GameVersionPolicy.ComingNeverMessage);
                ToolTip.SetShowOnDisabled(neverItem, true);
                LaunchProfileSelector.Items.Add(neverItem);
            }
            LaunchProfileSelector.SelectedItem ??= LaunchProfileSelector.Items.OfType<ComboBoxItem>().FirstOrDefault(i => i.IsEnabled);
            ApplyProfile(active, false);
        }
        finally
        {
            _populatingProfileSelector = false;
        }
    }

    private void LaunchProfileSelector_SelectionChanged(object? sender, SelectionChangedEventArgs e)
    {
        if (_populatingProfileSelector) return;
        if (_launching) { PopulateLaunchProfileSelector(); return; }
        if (LaunchProfileSelector.SelectedItem is ComboBoxItem { IsEnabled: false })
        {
            PopulateLaunchProfileSelector();
            return;
        }
        if (LaunchProfileSelector.SelectedItem is ComboBoxItem { Tag: TheLadsLauncher.Models.LauncherProfile profile })
        {
            try { GameVersionPolicy.ResolveVersionId(profile); }
            catch (ArgumentException ex)
            {
                StatusText.Text = ex.Message;
                PopulateLaunchProfileSelector();
                return;
            }
            _profileService.SetActiveProfile(profile.Id);
            ApplyProfile(profile, true);
            LoadProfilesUI();
        }
    }

    private void ApplyProfile(TheLadsLauncher.Models.LauncherProfile profile, bool saveSettings = true)
    {
        settings.SelectedMinecraftVersionOverride = profile.MinecraftVersion;
        settings.FabricVersion = GameVersionPolicy.ResolveVersionId(profile);
        if (!string.IsNullOrEmpty(profile.FabricVersion))
        {
            settings.FabricVersion = profile.FabricVersion.StartsWith("fabric-loader-")
                ? profile.FabricVersion
                : $"fabric-loader-{profile.FabricVersion}-{profile.MinecraftVersion}";
        }
        settings.PackwizUrl = profile.PackwizUrl ?? "";

        settings.InstancePath = _pathService.GetProfileDirectory(profile);
        if (!string.IsNullOrEmpty(profile.CustomJavaPath))
            settings.JavaPath = profile.CustomJavaPath;

        if (saveSettings)
            settings.Save();
        ShowProfileSettings();

        UpdateMinecraftVersionDisplay();
        ApplyNextAccountRequest(settings.InstancePath);
        // Everything bound to the previous profile follows the switch.
        PopulateServerList();
        ResetFilesRoot();
        ReloadModsInventory();
    }

    private void LoadProfilesUI()
    {
        ProfilesListContainer.Children.Clear();
        var profiles = ProfileTools.Filter(_profileService.GetProfiles(), ProfileSearch.Text, ProfileVersionFilter.SelectedItem as string).ToList();
        var active = _profileService.GetActiveProfile();
        if (profiles.Count == 0) ProfilesListContainer.Children.Add(new TextBlock { Text = "No profiles match. Clear the search or choose All versions.", Foreground = Brushes.Gray, TextWrapping = TextWrapping.Wrap });

        foreach (var profile in profiles)
        {
            bool isActive = profile.Id == active.Id;

            var card = new Border
            {
                Classes = { "card" },
                Padding = new Thickness(12, 9),
                Margin = new Thickness(0, 0, 0, 6)
            };
            if (isActive) card.Classes.Add("selected");
            if (GameVersionPolicy.IsPaused(profile.MinecraftVersion) || GameVersionPolicy.IsComingNever(profile.MinecraftVersion))
            {
                card.Opacity = 0.5;
                ToolTip.SetTip(card, GameVersionPolicy.IsComingNever(profile.MinecraftVersion) ? GameVersionPolicy.ComingNeverMessage : GameVersionPolicy.PausedMessage);
            }

            var grid = new Grid
            {
                ColumnDefinitions = new ColumnDefinitions("*,Auto")
            };

            // Left side details
            var leftStack = new StackPanel { Spacing = 5 };

            var titlePanel = new WrapPanel { VerticalAlignment = Avalonia.Layout.VerticalAlignment.Center };
            string glyph = TheLadsLauncher.Services.ProfileIconService.GetGlyph(profile.IconKey);
            string col = !string.IsNullOrEmpty(profile.IconColor) ? profile.IconColor : "#3A3B42";
            if (!Color.TryParse(col, out var iconColor)) iconColor = Color.Parse("#3A3B42");
            var iconBadge = new Border
            {
                Width = 26, Height = 26, CornerRadius = new CornerRadius(13),
                Background = new SolidColorBrush(iconColor),
                Margin = new Thickness(0, 0, 8, 0),
                VerticalAlignment = Avalonia.Layout.VerticalAlignment.Center,
                Child = new TextBlock
                {
                    Text = glyph,
                    FontSize = 13,
                    HorizontalAlignment = Avalonia.Layout.HorizontalAlignment.Center,
                    VerticalAlignment = Avalonia.Layout.VerticalAlignment.Center
                }
            };
            titlePanel.Children.Add(iconBadge);

            titlePanel.Children.Add(new TextBlock
            {
                Text = (profile.IsFavorite ? "★ " : "") + profile.Name,
                TextTrimming = TextTrimming.CharacterEllipsis,
                Foreground = Brushes.White,
                FontSize = 14,
                FontWeight = FontWeight.Bold,
                Margin = new Thickness(0, 0, 10, 0),
                VerticalAlignment = Avalonia.Layout.VerticalAlignment.Center
            }.Untranslated());

            if (isActive)
            {
                var activeChip = new Border
                {
                    Classes = { "chip", "good" },
                    Margin = new Thickness(0, 0, 8, 0),
                    Child = new TextBlock { Text = "CURRENT", FontWeight = FontWeight.Bold, FontSize = 10.5 }
                };
                titlePanel.Children.Add(activeChip);
            }

            var verChip = new Border
            {
                Classes = { "chip" },
                Margin = new Thickness(0, 0, 8, 0),
                Child = new TextBlock { Text = $"MC {profile.MinecraftVersion}", FontSize = 11 }
            };
            titlePanel.Children.Add(verChip);

            if (!string.IsNullOrEmpty(profile.FabricVersion))
            {
                var loaderChip = new Border
                {
                    Classes = { "chip" },
                    Margin = new Thickness(0, 0, 8, 0),
                    Child = new TextBlock { Text = $"Fabric {profile.FabricVersion}", FontSize = 11 }
                };
                titlePanel.Children.Add(loaderChip);
            }
            else if (GameVersionPolicy.UsesForge(profile.MinecraftVersion))
            {
                var loaderChip = new Border
                {
                    Classes = { "chip" },
                    Margin = new Thickness(0, 0, 8, 0),
                    Child = new TextBlock { Text = "Forge", FontSize = 11 }
                };
                titlePanel.Children.Add(loaderChip);
            }

            var javaChip = new Border
            {
                Classes = { "chip" },
                Margin = new Thickness(0, 0, 8, 0),
                Child = new TextBlock { Text = $"Java {profile.JavaMajorVersion}", FontSize = 11 }
            };
            titlePanel.Children.Add(javaChip);

            if (profile.IsIsolated)
            {
                var isoChip = new Border
                {
                    Classes = { "chip", "accent" },
                    Margin = new Thickness(0, 0, 8, 0),
                    Child = new TextBlock { Text = "Isolated", FontSize = 11 }
                };
                titlePanel.Children.Add(isoChip);
            }

            leftStack.Children.Add(titlePanel);

            // Isolate toggle checkbox
            bool fromLunar = GameVersionPolicy.UsesForge(profile.MinecraftVersion) && GameOptionsService.LunarOptions18() != null;
            var isolateCheck = new CheckBox
            {
                Content = new TextBlock { Text = "Isolate game settings (options.txt, keybinds)", FontSize = 12 },
                IsChecked = profile.IsIsolated,
                Margin = new Thickness(0, 2, 0, 0)
            };
            ToolTip.SetTip(isolateCheck, fromLunar ? IsolationText + LunarSettingsText : IsolationText);
            isolateCheck.IsCheckedChanged += (s, e) =>
            {
                profile.IsIsolated = isolateCheck.IsChecked ?? false;
                _profileService.SaveProfiles();
                Log($"[Profiles] Profile '{profile.Name}' isolated set to: {profile.IsIsolated}");
                LoadProfilesUI();
            };
            leftStack.Children.Add(isolateCheck);

            grid.Children.Add(leftStack);
            Grid.SetColumn(leftStack, 0);

            // Right side buttons
            var rightStack = new StackPanel
            {
                Orientation = Avalonia.Layout.Orientation.Horizontal,
                Spacing = 6,
                VerticalAlignment = Avalonia.Layout.VerticalAlignment.Center
            };

            if (!isActive)
            {
                var selectBtn = new Button
                {
                    Content = "Switch to",
                    Classes = { "launch" },
                    Height = 29,
                    Padding = new Thickness(12, 0),
                    FontSize = 12.5
                };
                Ico.SetName(selectBtn, "exchange");
                if (GameVersionPolicy.IsPaused(profile.MinecraftVersion) || GameVersionPolicy.IsComingNever(profile.MinecraftVersion))
                {
                    selectBtn.IsEnabled = false;
                    ToolTip.SetTip(selectBtn, GameVersionPolicy.IsComingNever(profile.MinecraftVersion) ? GameVersionPolicy.ComingNeverMessage : GameVersionPolicy.PausedMessage);
                    ToolTip.SetShowOnDisabled(selectBtn, true);
                }
                selectBtn.Click += (s, e) =>
                {
                    if (_launching) return;
                    try { GameVersionPolicy.ResolveVersionId(profile); }
                    catch (ArgumentException ex) { StatusText.Text = ex.Message; return; }
                    _profileService.SetActiveProfile(profile.Id);
                    ApplyProfile(profile);
                    PopulateLaunchProfileSelector();
                    LoadProfilesUI();
                };
                rightStack.Children.Add(selectBtn);

                var deleteBtn = new Button
                {
                    Content = "Delete",
                    Classes = { "danger" },
                    Height = 29,
                    Padding = new Thickness(10, 0),
                    FontSize = 12
                };
                Ico.SetName(deleteBtn, "trash");
                deleteBtn.Click += async (s, e) =>
                {
                    if (_launching) return;
                    if (!await ShowLadsDialogAsync("Delete Profile", $"Delete profile '{profile.Name}'? This cannot be undone.", "Delete", "Cancel", danger: true))
                        return;
                    _profileService.DeleteProfile(profile.Id);
                    PopulateLaunchProfileSelector();
                    LoadProfilesUI();
                };
                rightStack.Children.Add(deleteBtn);
            }
            else
            {
                var activeBadge = new Border
                {
                    Classes = { "chip", "good" },
                    Padding = new Thickness(10, 4),
                    Child = new TextBlock
                    {
                        Text = "Active Profile",
                        FontWeight = FontWeight.Bold,
                        FontSize = 12
                    }
                };
                rightStack.Children.Add(activeBadge);
            }

            rightStack.Children.Add(ProfileActions(profile));
            grid.Children.Add(rightStack);
            Grid.SetColumn(rightStack, 1);

            card.Child = grid;
            ProfilesListContainer.Children.Add(card);
        }
    }

    private const string IsolationText =
        "Keep this profile's game settings separate (options.txt, keybinds). Worlds, resource packs, shader packs and servers are always shared from the global .minecraft folder.";
    private const string LunarSettingsText =
        "\nOtherwise its controls are shared with the other versions and its other settings come from Lunar Client's 1.8 profile (Lunar's files are never changed).";

    private async void AddProfile_Click(object? sender, RoutedEventArgs e)
    {
        var window = new Window
        {
            Title = "Create New Version Profile",
            Width = 440,
            SizeToContent = SizeToContent.Height,
            WindowStartupLocation = WindowStartupLocation.CenterOwner,
            Background = new SolidColorBrush(Color.Parse("#17181B")),
            CanResize = false
        };

        var panel = new StackPanel { Margin = new Thickness(16), Spacing = 8 };
        panel.Children.Add(new TextBlock
        {
            Text = "New Game Profile",
            Foreground = Brushes.White,
            FontSize = 16,
            FontWeight = FontWeight.Bold
        });

        var nameBox = new TextBox { PlaceholderText = $"Profile Name (e.g. My {GameVersionPolicy.DefaultMinecraftVersion})", Text = "New Profile", Height = 32 };
        panel.Children.Add(nameBox);

        var versionBox = new ComboBox
        {
            HorizontalAlignment = Avalonia.Layout.HorizontalAlignment.Stretch,
            Height = 32
        };
        foreach (var ver in ProfileTools.PlayableVersions)
            versionBox.Items.Add(ver);
        versionBox.SelectedIndex = 0;
        panel.Children.Add(versionBox);

        var isolateCheck = new CheckBox
        {
            Content = new TextBlock { Text = IsolationText, TextWrapping = TextWrapping.Wrap },
            IsChecked = false,
            Foreground = new SolidColorBrush(Color.Parse("#CCCCCC"))
        };
        panel.Children.Add(isolateCheck);

        var createBtn = new Button
        {
            Content = "Create Profile",
            Classes = { "launch" },
            Height = 32,
            HorizontalAlignment = Avalonia.Layout.HorizontalAlignment.Stretch,
            HorizontalContentAlignment = Avalonia.Layout.HorizontalAlignment.Center,
            Foreground = Brushes.White,
            FontWeight = FontWeight.Bold
        };
        Ico.SetName(createBtn, "plus");
        createBtn.Click += (s, ev) =>
        {
            string name = nameBox.Text?.Trim() ?? "";
            string version = versionBox.SelectedItem?.ToString() ?? GameVersionPolicy.DefaultMinecraftVersion;
            if (string.IsNullOrEmpty(name)) name = $"Profile {version}";

            bool forge = GameVersionPolicy.UsesForge(version); // 1.8.9: Forge (Java 25 through 8to25), never Fabric
            int javaVer = GameVersionPolicy.GetRequiredJavaMajor(version);
            var newProfile = new TheLadsLauncher.Models.LauncherProfile
            {
                Name = name,
                MinecraftVersion = version,
                FabricVersion = forge ? null : GameVersionPolicy.DefaultFabricLoader(version),
                JavaMajorVersion = javaVer,
                IsIsolated = isolateCheck.IsChecked ?? false
            };

            _profileService.AddProfile(newProfile);
            PopulateLaunchProfileSelector();
            LoadProfilesUI();
            Log($"[Profiles] Created new profile '{newProfile.Name}' for Minecraft {newProfile.MinecraftVersion}");
            window.Close();
        };

        panel.Children.Add(createBtn);
        window.Content = panel;
        await window.ShowDialog(this);
    }

    /// <summary>Settings sync plus shared folders/server list for the active profile; results go to the same notice as startup.</summary>
    private async void SyncSharedSettings_Click(object? sender, RoutedEventArgs e)
    {
        var active = _profileService.GetActiveProfile();
        string gameDirectory = _pathService.GetProfileDirectory(active);
        SyncSharedBtn.IsEnabled = false;
        void Status(string text) => StatusText.Text = ProfilesStatusText.Text = text;
        try
        {
            var report = await _profileService.PrepareProfileEnvironmentAsync(active, new Progress<string>(Status));
            RecordSharedReport(gameDirectory, active.Name, report);
            Status(report.Skipped ? $"{active.Name}: {report.Messages.FirstOrDefault()}"
                : NeedsNotice(report) ? $"Synced '{active.Name}'. Some items need a look: see the notice."
                : $"'{active.Name}' is up to date: settings synced, worlds, packs and servers shared.");
            Log($"[Profiles] Synced settings and shared folders for '{active.Name}'.");
        }
        catch (SharedContentUnavailableException ex)
        {
            if (ex.Report != null) RecordSharedReport(gameDirectory, active.Name, ex.Report);
            Status($"Shared worlds and packs are unavailable for '{active.Name}'.");
            Log($"[Profiles ERROR] {ex.Message}");
            await ShowLadsDialogAsync("Shared worlds and packs are unavailable", ex.Message);
        }
        catch (Exception ex)
        {
            Status($"Sync failed: {ex.Message}");
            Log($"[Profiles ERROR] Failed to sync '{active.Name}': {ex}");
        }
        finally
        {
            SyncSharedBtn.IsEnabled = true;
        }
    }

    /// <summary>Settings → settings.json, run by the auto-save timer (see InitializeSettingsAutoSave). A field with an invalid
    /// value keeps its saved value and shows the error under itself; every other change is still saved.</summary>
    private void SaveSettingsFromUi()
    {
        if (_launching) { _settingsSaveTimer.Start(); SettingsSaveStatus.Text = "Changes are saved when the launch has finished."; return; }
        bool retry = false;
        string newClientId = MicrosoftClientIdTextBox.Text?.Trim() ?? "";
        if (newClientId.Length == 0) newClientId = LauncherSettings.DefaultMicrosoftClientId;
        string? clientIdError = Guid.TryParse(newClientId, out var parsedId) && parsedId != Guid.Empty ? null
            : "Enter a valid Microsoft application ID, or leave it blank to restore The Lads Client's default.";
        if (clientIdError == null && newClientId != settings.MicrosoftClientId)
        {
            if (_addingAccount)
            {
                clientIdError = "Finish or cancel the current sign-in before changing the application ID.";
                retry = true;
            }
            else
            {
                settings.MicrosoftClientId = newClientId;
                InitializeAuthentication();
            }
        }
        string? fabricError = string.IsNullOrWhiteSpace(FabricVersionBox.Text) ? "Enter a Fabric loader version." : null;
        string? modrinthError = ModrinthApiUrlError(ModrinthApiUrlBox.Text);
        string? curseForgeError = CurseForgeApiUrlError(CurseForgeApiUrlBox.Text);
        string? loadingBgError = LoadingScreenColorError(LoadingScreenBgColorBox.Text);
        string? loadingBarError = LoadingScreenColorError(LoadingScreenBarColorBox.Text);
        string? loadingGlowError = LoadingScreenColorError(LoadingScreenGlowColorBox.Text);
        bool valid = ShowFieldError(MicrosoftClientIdTextBox, clientIdError) & ShowFieldError(FabricVersionBox, fabricError)
            & ShowFieldError(ModrinthApiUrlBox, modrinthError) & ShowFieldError(ModrinthApiUrlBox_ModTab, modrinthError)
            & ShowFieldError(CurseForgeApiUrlBox, curseForgeError) & ShowFieldError(CurseForgeApiUrlBox_ModTab, curseForgeError)
            & ShowFieldError(LoadingScreenBgColorBox, loadingBgError)
            & ShowFieldError(LoadingScreenBarColorBox, loadingBarError)
            & ShowFieldError(LoadingScreenGlowColorBox, loadingGlowError);

        int ramMb = (int)RamSlider.Value * 1024;
        settings.RamChosenByUser |= ramMb != settings.MaxRamMb;
        settings.MaxRamMb = ramMb;
        settings.CloseToTray = CloseToTrayCheckbox.IsChecked ?? true;
        settings.KeepLauncherOpen = KeepLauncherOpenCheckbox.IsChecked ?? false;
        settings.DiscordRichPresence = DiscordPresenceCheckbox.IsChecked ?? true;
        DiscordPresence.Enable(settings.DiscordRichPresence);
        settings.KeepClosedOnExit = KeepClosedOnExitCheckbox.IsChecked ?? false;
        settings.AutoLaunch = AutoLaunchCheckbox.IsChecked ?? false;
        settings.AutoFixCrashes = AutoFixCrashesCheckbox.IsChecked ?? true;
        settings.AutoRelaunchOnCrash = AutoRelaunchOnCrashCheckbox.IsChecked ?? false;
        settings.SunflowerAutoRelaunchOnCrash = SunflowerAutoRelaunchCheckbox.IsChecked ?? true;
        settings.SendCrashReports = SendCrashReportsCheckbox.IsChecked ?? true;
        settings.SendAnonymousUsageStats = SendUsageStatsCheckbox.IsChecked ?? true;
        settings.AutoJoinNetwork = AutoJoinNetworkCheckbox.IsChecked ?? false;
        settings.AutoRejoinServer = AutoRejoinServerCheckbox.IsChecked ?? false;
        if (QuickLaunchServerComboBox.SelectedItem is ServerListItem sli && sli.Ip != null)
            settings.QuickLaunchServerIp = sli.Ip;
        else
            settings.QuickLaunchServerIp = "";
        settings.AllowMultiInstance = MultiInstanceCheckbox.IsChecked ?? false;
        settings.FullscreenOnLaunch = FullscreenOnLaunchCheckbox.IsChecked ?? true;
        var renderer = GraphicsRendererSelector.SelectedIndex == 1 ? GraphicsRenderer.OpenGl : GraphicsRenderer.Vulkan;
        bool rendererChanged = renderer != GraphicsRenderer.Normalize(settings.GraphicsRenderer);
        settings.GraphicsRenderer = renderer;
        settings.OptiFinePackRenderer = OptiFinePackRenderers[Math.Max(0, OptiFinePackRendererSelector.SelectedIndex)];
        settings.QuickLaunch = QuickLaunchCheckbox.IsChecked ?? false;
        settings.ShowParticles = ParticleCheckbox.IsChecked ?? true;
        settings.SyncScreenshotsToGlobal = SyncScreenshotsCheckbox.IsChecked ?? true;
        if (fabricError == null) settings.FabricVersion = FabricVersionBox.Text!.Trim();
        settings.CurseForgeApiKey = CurseForgeApiKeyBox.Text ?? "";
        if (modrinthError == null) settings.ModrinthApiUrl = ModrinthApiUrlBox.Text!.Trim();
        if (curseForgeError == null) settings.CurseForgeApiUrl = CurseForgeApiUrlBox.Text!.Trim();
        settings.SelectedMinecraftVersionOverride = MinecraftVersionOverrideBox.Text ?? settings.SelectedMinecraftVersionOverride;
        
        if (JavaSelector.SelectedItem is string javaPath)
            settings.JavaPath = javaPath;
        
        if (ThemeSelector.SelectedItem is string theme)
            settings.Theme = theme;

        if (UiScaleSelector.SelectedItem is string scale)
        {
            settings.UiScale = scale;
            ApplyUiScale();
        }
        settings.LoadingScreenBgColor = string.IsNullOrWhiteSpace(LoadingScreenBgColorBox.Text) ? "" : LoadingScreenBgColorBox.Text.Trim();
        settings.LoadingScreenBarColor = string.IsNullOrWhiteSpace(LoadingScreenBarColorBox.Text) ? "" : LoadingScreenBarColorBox.Text.Trim();
        settings.LoadingScreenGlowColor = string.IsNullOrWhiteSpace(LoadingScreenGlowColorBox.Text) ? "" : LoadingScreenGlowColorBox.Text.Trim();

        settings.Save();
        if (rendererChanged) ReloadModsInventory(); // Iris's "Requires OpenGL" lock follows the saved renderer
        ExperiencesPage?.RefreshState();
        ModpacksPage?.RefreshButtons();
        UpdateMinecraftVersionDisplay();
        ApplyTheme();

        if (settings.ShowParticles && !settings.ReducedMotion)
        {
            if (!_meshControlAdded && _meshControl != null)
            {
                ParticleCanvas.Children.Clear();
                ParticleCanvas.Children.Add(_meshControl);
                _meshControlAdded = true;
            }
            UpdateAnimationTimers();
        }
        else
        {
            if (_particleTimer.IsEnabled)
                _particleTimer.Stop();
            ParticleCanvas.Children.Clear();
            _meshControlAdded = false;
        }

        if (retry) _settingsSaveTimer.Start();
        SettingsSaveStatus.Text = valid ? "All changes saved" : "Fix the highlighted fields; everything else is saved.";
        SettingsSaveStatus.Foreground = Brush.Parse(valid ? "#A4BAA7" : "#E27676");
        Log("[Settings] Configuration saved.");
    }

    // ═══════════════════════════════════════
    //  MODS BROWSER
    // ═══════════════════════════════════════

    private string ResolveMinecraftVersion()
    {
        return ResolveMinecraftVersionInternal(settings.FabricVersion);
    }

    // Extracts the Minecraft version from a version id, supporting both legacy (1.20.1)
    // and modern (26.1.2) version formats.
    // e.g. "fabric-loader-0.19.2-26.1.2" -> "26.1.2", "26.3" -> "26.3"
    private static string? ExtractMcVersionFromId(string versionId)
    {
        // Loader-style ids: the MC version is the part after the loader version
        var m = Regex.Match(versionId, @"(?:fabric|quilt|forge|neoforge)-loader-[\d\.]+-(\d+\.\d+(?:\.\d+)?)$", RegexOptions.IgnoreCase);
        if (m.Success) return m.Groups[1].Value;

        // Plain version id
        if (Regex.IsMatch(versionId, @"^\d+\.\d+(?:\.\d+)?$")) return versionId;

        // Otherwise take the LAST version-looking token (avoids grabbing loader versions)
        var all = Regex.Matches(versionId, @"\d+\.\d+(?:\.\d+)?");
        if (all.Count > 0) return all[all.Count - 1].Value;

        return null;
    }

    private string ResolveMinecraftVersionInternal(string versionId)
    {
        try
        {
            string versionJsonPath = Path.Combine(settings.InstancePath, "versions", versionId, versionId + ".json");
            if (!File.Exists(versionJsonPath))
            {
                return ExtractMcVersionFromId(versionId) ?? versionId;
            }

            string jsonContent = File.ReadAllText(versionJsonPath);
            using (JsonDocument doc = JsonDocument.Parse(jsonContent))
            {
                var root = doc.RootElement;

                // 1. Recurse if inheritsFrom is present
                if (root.TryGetProperty("inheritsFrom", out JsonElement inheritsFromProp))
                {
                    string inheritedVersion = inheritsFromProp.GetString() ?? "";
                    if (!string.IsNullOrEmpty(inheritedVersion))
                    {
                        return ResolveMinecraftVersionInternal(inheritedVersion);
                    }
                }

                // 2. Direct Match (e.g. 1.20.1 or 26.1.2)
                if (Regex.IsMatch(versionId, @"^\d+\.\d+(?:\.\d+)?$"))
                {
                    return versionId;
                }

                // 3. Extract from logging xml id (e.g., client-1.21.2.xml)
                if (root.TryGetProperty("logging", out JsonElement loggingProp) &&
                    loggingProp.TryGetProperty("client", out JsonElement clientProp) &&
                    clientProp.TryGetProperty("file", out JsonElement fileProp) &&
                    fileProp.TryGetProperty("id", out JsonElement idProp))
                {
                    string logId = idProp.GetString() ?? "";
                    var match = Regex.Match(logId, @"\d+\.\d+(?:\.\d+)?");
                    if (match.Success)
                        return match.Value;
                }

                // 4. Extract from downloads URL
                if (root.TryGetProperty("downloads", out JsonElement downloadsProp) &&
                    downloadsProp.TryGetProperty("client", out JsonElement clientDlProp) &&
                    clientDlProp.TryGetProperty("url", out JsonElement urlProp))
                {
                    string url = urlProp.GetString() ?? "";
                    var match = Regex.Match(url, @"1\.\d+(?:\.\d+)?");
                    if (match.Success)
                        return match.Value;
                }

                // Fallback: extract version number from the ID itself
                var selfExtracted = ExtractMcVersionFromId(versionId);
                if (selfExtracted != null)
                    return selfExtracted;
            }
        }
        catch (Exception ex)
        {
            Log($"[Version Resolve Warning] {ex.Message}");
        }

        return "Unknown";
    }

    private void UpdateMinecraftVersionDisplay()
    {
        string mcVersion = string.IsNullOrEmpty(settings.SelectedMinecraftVersionOverride)
            ? ResolveMinecraftVersion()
            : settings.SelectedMinecraftVersionOverride;
        string loader = GameVersionPolicy.UsesForge(mcVersion) ? "Forge" : "Fabric";
        MinecraftVersionText.Text = $"Minecraft {mcVersion} / {loader}";
        HeroTitle.Text = $"Minecraft {mcVersion}";
        HeroLoaderText.Text = loader;
        GameLaunchVersionText.Text = $"Minecraft {mcVersion} · {loader}";
        UpdateHeroLastPlayed();
    }

    // ═══════════════════════════════════════
    //  INSTALLED MODS (inventory)
    // ═══════════════════════════════════════

    // Loaded ids come from the running marker (what the game loaded at start); null while the profile's game is not running.
    // Renderer locks follow the saved Settings → Graphics choice (what the next launch applies), not only the last launch.
    private readonly ModInventoryService _modInventoryService = new(gameDirectory => RunningGameMarker.GetRunning(gameDirectory)?.LoadedMods,
        () => LauncherSettings.Load().GraphicsRenderer);
    private readonly ModStateService _modStateService = new(RunningGameMarker.IsRunning);
    private ModInventory? _modInventory;
    // The profile whose list is being built while none is shown (after a profile switch), else null.
    private string? _modsLoadingProfile;
    private int _modsGeneration;
    private string? _modsWatchSignature;
    private bool _modsWatchBusy;
    private bool _modsBusy;
    private bool _resettingModFilters;
    private readonly Dictionary<string, ModInventoryEntry> _selectedMods = new(StringComparer.OrdinalIgnoreCase);
    // The rows the list shows now (filter and search applied): Select all and --preview-mods use exactly these.
    private readonly List<ModRowView> _modRows = new();

    private sealed record ModRowView(ModInventoryEntry Entry, Control Row, Button Toggle, CheckBox? Select, Panel? Children, IReadOnlyList<string> Actions, Image Icon);

    private (string GameDirectory, string MinecraftVersion) ModsTarget()
    {
        var profile = _profileService.GetActiveProfile();
        return (_pathService.GetProfileDirectory(profile), profile.MinecraftVersion);
    }

    /// <summary>
    /// Rebuilds the Mods page (and the Home MODS stat) for the active profile: on page open, profile switch, after every
    /// change, and when the 1 s timer sees a mod file change. The build runs off the UI thread; only the newest one is shown.
    /// </summary>
    private void ReloadModsInventory() => _ = ReloadModsInventoryAsync();

    /// <summary>Returns the inventory this call built (read after any change that preceded it), even when a newer reload
    /// is the one shown; null when it failed or was skipped.</summary>
    private async Task<ModInventory?> ReloadModsInventoryAsync()
    {
        // During a launch the installers rename and replace jars; reading them now would only race that. The 1 s watch
        // reloads as soon as the launch is over (the Mods folder and the running marker have changed by then).
        if (_launching) return null;
        int generation = ++_modsGeneration;
        string gameDirectory = "";
        try
        {
            (gameDirectory, var version) = ModsTarget();
            var directory = gameDirectory;
            if (!ModInventoryView.IsFor(_modInventory, directory))
            {
                // Another profile's rows must not stay on screen (and clickable) while this one's first build hashes every jar.
                _modInventory = null;
                _modsLoadingProfile = _profileService.GetActiveProfile().Name;
                ShowModsNotice(null);
                RenderModsInventory();
            }
            var signature = await Task.Run(() => ModsWatchSignature(directory));
            if (generation == _modsGeneration) _modsWatchSignature = signature;
            var inventory = await _modInventoryService.BuildAsync(AppContext.BaseDirectory, directory, version);
            var preferencesError = await Task.Run(() => ModPreferences.Load(directory).Error);
            if (generation == _modsGeneration)
            {
                _modInventory = inventory;
                _modsLoadingProfile = null;
                ShowModsNotice(preferencesError);
                RenderModsInventory();
                RefreshBrowseInstalledStates();
            }
            return inventory;
        }
        catch (Exception ex)
        {
            Log($"[Mods ERROR] Could not list the mods of '{gameDirectory}': {ex.Message}");
            if (generation != _modsGeneration) return null;
            _modInventory = null;
            _modsLoadingProfile = null;
            ShowModsNotice($"Could not list this profile's mods: {ex.Message}");
            RenderModsInventory();
            return null;
        }
    }

    /// <summary>Modification times of what the Mods page shows: choices, Lads module settings and list, the Mods folder and
    /// the running marker. No FileSystemWatcher: the 1 s stats timer compares this.</summary>
    private static string ModsWatchSignature(string gameDirectory)
    {
        try
        {
            return string.Join("|", new[] { ModPreferences.FileName, "thelads_config.json", "lads-core-catalog.json", RunningGameMarker.FileName }
                .Select(name => File.GetLastWriteTimeUtc(Path.Combine(gameDirectory, name)).Ticks)
                .Append(Directory.GetLastWriteTimeUtc(Path.Combine(gameDirectory, "mods")).Ticks));
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException or ArgumentException)
        {
            return "unreadable: " + ex.Message; // a new state still triggers the reload, which reports the problem
        }
    }

    private async void WatchModFiles(object? sender, EventArgs e)
    {
        if (_modsWatchBusy || _modsWatchSignature == null || !ModsPage.IsVisible || !IsActive || OutOfSight) return;
        _modsWatchBusy = true;
        try
        {
            var (gameDirectory, _) = ModsTarget();
            var signature = await Task.Run(() => ModsWatchSignature(gameDirectory));
            if (signature != _modsWatchSignature) ReloadModsInventory();
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException or ArgumentException or InvalidOperationException)
        {
            Log($"[Mods] Could not check the Mods folder for changes: {ex.Message}");
        }
        finally { _modsWatchBusy = false; }
    }

    private void ShowModsNotice(string? text)
    {
        ModsNoticeText.Text = text ?? "";
        ModsNoticeText.IsVisible = !string.IsNullOrEmpty(text);
    }

    /// <summary>The Mods page's own status line (Home's StatusText is not visible there).</summary>
    private void ModsStatus(string text, bool error = false)
    {
        ModsStatusText.Text = text;
        ModsStatusText.Foreground = new SolidColorBrush(Color.Parse(error ? "#E27676" : "#A0A1AA"));
        if (!string.IsNullOrEmpty(text)) Log(error ? $"[Mods ERROR] {text}" : $"[Mods] {text}");
    }

    // The rows are built only while the Installed tab is shown; otherwise NavigateTo or the next reload builds them.
    private bool _modsListStale;

    private void RenderModsInventory()
    {
        if (ModsList == null || ModsFilterBox == null) return; // events raised while the page is still being loaded
        _selectedMods.Clear();
        _modRows.Clear();
        UpdateModsSelectionBar();
        SelectAllModsCheckbox.IsChecked = false;
        ModsList.Children.Clear();
        var inventory = _modInventory;
        _modsListStale = !TabShown(ModsInstalledTab);
        if (inventory == null)
        {
            ModsPageCount.Text = "";
            ModCountText.Text = "—";
            ToolTip.SetTip(ModCountText, null);
            if (_modsListStale) return;
            ModsList.Children.Add(FilesNote(_modsLoadingProfile != null ? $"Loading the mods of {_modsLoadingProfile}…"
                : "The mod list is not available; the message below says why. Refresh to try again."));
            return;
        }
        ModsPageCount.Text = ModInventoryView.CountsText(inventory.Counts);
        ModCountText.Text = inventory.Counts.EnabledFiles.ToString();
        ToolTip.SetTip(ModCountText, ModsPageCount.Text);
        if (_modsListStale) return;
        var filter = (ModListFilter)Math.Clamp(ModsFilterBox.SelectedIndex, 0, ModInventoryView.FilterLabels.Count - 1);
        var favorites = ContentFavorites.Shared;
        bool onlyFavorites = ModFavoritesOnly.IsChecked == true;
        bool Favorite(ModInventoryEntry e) => IsFavoritable(e) && favorites.IsFavorite(FavoriteOf(e));
        foreach (var row in ModInventoryView.Filter(inventory, filter, ModNameSearchBox.Text)
                     .Where(r => !onlyFavorites || Favorite(r.Entry)).OrderByDescending(r => Favorite(r.Entry)))
            ModsList.Children.Add(BuildModRow(inventory, row.Entry, row.Expanded));
        if (_modRows.Count == 0)
            ModsList.Children.Add(FilesNote(onlyFavorites ? "No favorite mods here. Click a star to add one."
                : "Nothing matches this filter and search. Reset filters to see the whole inventory."));
        _ = LoadModIconsAsync();
    }

    // Lads modules and the platform are not mods a player picks.
    private static bool IsFavoritable(ModInventoryEntry e) => e.Ownership is not (ModOwnership.Platform or ModOwnership.NativeModule);

    private static FavoriteItem FavoriteOf(ModInventoryEntry e) => FavoriteItem.Installed(ContentKind.Mod, e.FileName ?? "", e.DisplayName,
        e.ProjectId, modId: e.Id, author: e.Authors.FirstOrDefault());

    private void ModFavoritesOnly_Changed(object? sender, RoutedEventArgs e) => RenderModsInventory();

    private static bool IsUserJar(ModInventoryEntry e) => e.Ownership == ModOwnership.User && e.FilePath != null;

    // Updates need a real Fabric id (an unreadable jar is listed under its file name).
    private static bool IsUpdatableJar(ModInventoryEntry e) => IsUserJar(e) && FabricModMetadata.ValidId(e.Id);

    private static bool IsSelectableMod(ModInventoryEntry e) =>
        e.Ownership is ModOwnership.Core or ModOwnership.Pack or ModOwnership.User && e.Status != ModEntryStatus.Unavailable;

    private string? ModToggleBlocked(ModInventoryEntry e) =>
        _launching ? "Wait until the launch has finished." : e.CanToggle ? null : e.ToggleBlockedReason ?? "This entry cannot be switched here.";

    private static string ModOwnershipBadge(ModInventoryEntry e) => e.Ownership switch
    {
        ModOwnership.Core or ModOwnership.NativeModule => "Lads",
        ModOwnership.Platform => "Platform",
        ModOwnership.Retired => "Removed from pack",
        _ when e.IsLibrary => "Library",
        ModOwnership.User => "User",
        _ => "Third-party"
    };

    private static string ModMetaLine(ModInventoryEntry e)
    {
        if (e.Ownership == ModOwnership.NativeModule)
            return e.Id == ModInventoryService.CatalogPlaceholderId ? "Lads modules" : "Lads module · configure it in game (Lads menu)";
        if (e.Ownership == ModOwnership.Platform) return $"id: {e.Id} · platform component";
        var parts = new List<string?> { e.Id == e.FileName ? null : "id: " + e.Id, e.FileName };
        if (e.UpstreamName != null && e.UpstreamName != e.DisplayName) parts.Add("upstream: " + e.UpstreamName);
        if (e.Authors.Count > 0) parts.Add("by " + string.Join(", ", e.Authors.Take(2)) + (e.Authors.Count > 2 ? " and others" : ""));
        return string.Join(" · ", parts.Where(p => !string.IsNullOrEmpty(p)));
    }

    // Invalid rows carry their reason in the status; other notes (e.g. "Lads integration: X") get their own line.
    private static string? ModInvalidReason(ModInventoryEntry e) =>
        e.Status == ModEntryStatus.Invalid ? e.ToggleBlockedReason ?? e.Note : null;

    private static string? ModNoteLine(ModInventoryEntry e) => e.Note == ModInvalidReason(e) ? null : e.Note;

    private static string ModStatusLine(ModInventoryEntry e, string minecraftVersion)
    {
        var status = e.Status switch
        {
            ModEntryStatus.Installed => e.Ownership == ModOwnership.NativeModule ? "Enabled" : "Installed",
            ModEntryStatus.Disabled => "Disabled",
            ModEntryStatus.PendingDownload => e.Ownership == ModOwnership.Core ? "Pending install" : "Pending download",
            ModEntryStatus.NotDownloaded => e.Ownership == ModOwnership.Core ? "Not installed" : "Not downloaded",
            ModEntryStatus.Unavailable => e.Ownership == ModOwnership.NativeModule ? "Unavailable" : $"Unavailable for {minecraftVersion}",
            ModEntryStatus.Unsupported => "Unsupported",
            ModEntryStatus.Embedded => "Embedded",
            ModEntryStatus.RetiredCopy => "Removed from pack",
            ModEntryStatus.Invalid => ModInvalidReason(e) is { } reason ? "Invalid: " + reason : "Invalid",
            _ => e.Status.ToString()
        };
        var parts = new List<string> { status };
        if (e.LoadedNow is bool loaded && loaded != e.RequestedEnabled && e.Ownership != ModOwnership.Platform)
            parts.Add($"Loaded now: {(loaded ? "yes" : "no")} · Next launch: {(e.RequestedEnabled ? "on" : "off")}");
        if (e.RestartRequired) parts.Add("Restart required");
        return string.Join(" · ", parts);
    }

    private static string ModStatusColor(ModInventoryEntry e) => e.Status switch
    {
        ModEntryStatus.Installed when e.Ownership != ModOwnership.Platform => "#A4BAA7",
        ModEntryStatus.PendingDownload => "#E0A458",
        ModEntryStatus.Disabled or ModEntryStatus.NotDownloaded => "#90929D",
        ModEntryStatus.Unsupported or ModEntryStatus.Invalid or ModEntryStatus.RetiredCopy => "#E27676",
        _ => "#A0A1AA"
    };

    private static Border ModBadge(string text, string color = "#E27676") => new()
    {
        Background = new SolidColorBrush(Color.Parse("#303137")), CornerRadius = new CornerRadius(4), Padding = new Thickness(6, 2),
        Margin = new Thickness(0, 0, 6, 0), VerticalAlignment = Avalonia.Layout.VerticalAlignment.Center,
        Child = new TextBlock { Text = text, Foreground = new SolidColorBrush(Color.Parse(color)), FontSize = 9, FontWeight = FontWeight.Bold }
    };

    private static Button ModActionButton(string text, string style, string? tip, Action onClick)
    {
        var button = new Button
        {
            Content = text, Classes = { style }, Height = 27, FontSize = 11, Padding = new Thickness(10, 0),
            HorizontalContentAlignment = Avalonia.Layout.HorizontalAlignment.Center, VerticalContentAlignment = Avalonia.Layout.VerticalAlignment.Center
        };
        Ico.SetName(button, text switch { "Project" => "external-link", "Update" => "cloud-download", "Enable" => "check", "Delete" => "trash", _ => style == "danger" ? "ban" : "puzzle-piece" });
        if (tip != null) ToolTip.SetTip(button, tip);
        button.Click += (_, _) => onClick();
        return button;
    }

    // "v1.2.0"; manifest version names such as "fabric-1.5.1+26.3" or "v3.3.0" are shown as they are.
    private static string ModVersionText(string version) => char.IsDigit(version[0]) ? "v" + version : version;

    private static IEnumerable<(ModInventoryEntry Entry, int Level)> ModDescendants(ModInventoryEntry entry, int level) =>
        entry.Children.SelectMany(child => ModDescendants(child, level + 1).Prepend((child, level)));

    private static string ModExpanderText(int count, bool open) =>
        $"{(open ? "Hide" : "Show")} {count} embedded {(count == 1 ? "library" : "libraries")}";

    // The valid operation for an embedded library: switch off the jar that contains it (with the usual confirmation).
    private string? ModChildActionLabel(ModInventoryEntry parent) =>
        parent.Ownership is ModOwnership.Core or ModOwnership.Pack or ModOwnership.User && parent.CanToggle && parent.RequestedEnabled
            ? $"Disable {parent.DisplayName}..." : null;

    private Control BuildModRow(ModInventory inventory, ModInventoryEntry entry, bool expanded)
    {
        bool on = entry.RequestedEnabled;
        var details = new StackPanel { Spacing = 1, VerticalAlignment = Avalonia.Layout.VerticalAlignment.Center };
        var header = new WrapPanel();
        header.Children.Add(new TextBlock
        {
            Text = entry.DisplayName, FontSize = 14, FontWeight = FontWeight.Bold, Margin = new Thickness(0, 0, 8, 0),
            Foreground = new SolidColorBrush(Color.Parse(on || entry.Ownership == ModOwnership.Platform ? "#FFFFFF" : "#90929D")),
            VerticalAlignment = Avalonia.Layout.VerticalAlignment.Center
        }.Untranslated());
        if (!string.IsNullOrEmpty(entry.Version))
            header.Children.Add(new TextBlock { Text = ModVersionText(entry.Version), Foreground = new SolidColorBrush(Color.Parse("#868994")), FontSize = 11, Margin = new Thickness(0, 0, 8, 0), VerticalAlignment = Avalonia.Layout.VerticalAlignment.Center });
        header.Children.Add(ModBadge(ModOwnershipBadge(entry)));
        if (entry.RestartRequired) header.Children.Add(ModBadge("Restart required", "#E0A458"));
        details.Children.Add(header);
        // Ids, file names and authors stay as they are; a Lads module's line is the launcher's own text.
        details.Children.Add(new TextBlock { Text = ModMetaLine(entry), Foreground = new SolidColorBrush(Color.Parse("#868994")), FontSize = 11, TextTrimming = TextTrimming.CharacterEllipsis }.Untranslated(entry.Ownership != ModOwnership.NativeModule));
        details.Children.Add(new TextBlock { Text = ModStatusLine(entry, inventory.MinecraftVersion), Foreground = new SolidColorBrush(Color.Parse(ModStatusColor(entry))), FontSize = 12, FontWeight = FontWeight.SemiBold, TextWrapping = TextWrapping.Wrap });
        if (ModNoteLine(entry) is { } note)
            details.Children.Add(new TextBlock { Text = note, Foreground = new SolidColorBrush(Color.Parse("#A0A1AA")), FontSize = 12, TextWrapping = TextWrapping.Wrap });

        StackPanel? children = null;
        Button? expander = null;
        if (entry.Children.Count > 0)
        {
            children = new StackPanel { Spacing = 4, Margin = new Thickness(0, 8, 0, 0), IsVisible = expanded, Classes = { "reveal" } };
            var list = children;
            int count = ModDescendants(entry, 0).Count();
            void Fill()
            {
                // Built on first open: a large jar (Fabric API) embeds dozens of libraries.
                if (list.Children.Count > 0) return;
                foreach (var (child, level) in ModDescendants(entry, 0)) list.Children.Add(BuildModChildRow(entry, child, level));
            }
            if (expanded) Fill();
            expander = new Button
            {
                Content = ModExpanderText(count, expanded), Classes = { "action" }, Height = 26, FontSize = 11, Padding = new Thickness(10, 0),
                HorizontalAlignment = Avalonia.Layout.HorizontalAlignment.Left, VerticalAlignment = Avalonia.Layout.VerticalAlignment.Bottom,
                VerticalContentAlignment = Avalonia.Layout.VerticalAlignment.Center
            };
            Ico.SetName(expander, expanded ? "angle-small-up" : "angle-small-down");
            var toggleList = expander;
            toggleList.Click += (_, _) =>
            {
                Fill();
                list.IsVisible = !list.IsVisible;
                toggleList.Content = ModExpanderText(count, list.IsVisible);
                Ico.SetName(toggleList, list.IsVisible ? "angle-small-up" : "angle-small-down");
            };
        }

        var actionLabels = new List<string>();
        var actions = new StackPanel { Orientation = Avalonia.Layout.Orientation.Horizontal, Spacing = 4, VerticalAlignment = Avalonia.Layout.VerticalAlignment.Bottom, HorizontalAlignment = Avalonia.Layout.HorizontalAlignment.Right, Margin = new Thickness(12, 0, 0, 0) };
        void Action(Button button) { actions.Children.Add(button); actionLabels.Add(button.Content?.ToString() ?? ""); }
        if (IsFavoritable(entry)) actions.Children.Add(FavoriteStar.Create(FavoriteOf(entry)));
        if (entry.ProjectUrl is { } projectUrl) Action(ModActionButton("Project", "action", projectUrl, () => OpenPath(projectUrl)));
        if (IsUpdatableJar(entry)) Action(ModActionButton("Update", "action", "Look for a newer release on Modrinth", () => _ = UpdateUserModsAsync(new[] { entry })));
        var toggle = ModActionButton(on ? "Disable" : "Enable", on ? "danger" : "action", null, () => _ = ToggleModEntryAsync(entry, !on));
        toggle.MinWidth = 72; // a translated Disable is longer
        var blocked = ModToggleBlocked(entry);
        toggle.IsEnabled = blocked == null;
        ToolTip.SetTip(toggle, blocked);
        ToolTip.SetShowOnDisabled(toggle, true);
        Action(toggle);
        if (IsUserJar(entry)) Action(ModActionButton("Delete", "danger", "Move this jar to the Recycle Bin", () => _ = DeleteUserModsAsync(new[] { entry })));

        // Two cards per line (ModsList is a two-column WrapPanel): icon and details on top, with selection checkmark in top-right, the expander and actions below.
        var grid = new Grid { ColumnDefinitions = new ColumnDefinitions("Auto,*,Auto") };
        grid.Children.Add(ModIconBox(entry, out var icon));
        Grid.SetColumn(details, 1);
        grid.Children.Add(details);

        CheckBox? select = null;
        if (IsSelectableMod(entry))
        {
            select = new CheckBox
            {
                VerticalAlignment = Avalonia.Layout.VerticalAlignment.Top,
                HorizontalAlignment = Avalonia.Layout.HorizontalAlignment.Right,
                Margin = new Thickness(10, 0, 0, 0)
            };
            ToolTip.SetTip(select, "Select for batch action");
            string key = entry.FilePath ?? entry.Id;
            select.IsCheckedChanged += (_, _) =>
            {
                if (select.IsChecked == true) _selectedMods[key] = entry;
                else _selectedMods.Remove(key);
                UpdateModsSelectionBar();
            };
            Grid.SetColumn(select, 2);
            grid.Children.Add(select);
        }

        var footer = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto") };
        if (expander != null) footer.Children.Add(expander);
        Grid.SetColumn(actions, 1);
        footer.Children.Add(actions);
        var body = new StackPanel();
        body.Children.Add(grid);
        body.Children.Add(footer);
        if (children != null) body.Children.Add(children);
        var card = new Border
        {
            Background = new SolidColorBrush(Color.Parse("#1D1E22")), BorderBrush = new SolidColorBrush(Color.Parse("#303137")),
            BorderThickness = new Thickness(1), CornerRadius = new CornerRadius(6), Padding = new Thickness(10, 6),
            Margin = new Thickness(0, 0, 5, 5), Child = body
        };

        _modRows.Add(new ModRowView(entry, card, toggle, select, children, actionLabels, icon));
        return card;
    }

    private Control BuildModChildRow(ModInventoryEntry parent, ModInventoryEntry child, int level)
    {
        var text = new StackPanel { Spacing = 2, VerticalAlignment = Avalonia.Layout.VerticalAlignment.Center };
        var header = new WrapPanel();
        header.Children.Add(new TextBlock { Text = child.DisplayName, Foreground = new SolidColorBrush(Color.Parse("#CCCCCC")), FontSize = 12, FontWeight = FontWeight.SemiBold, Margin = new Thickness(0, 0, 8, 0), VerticalAlignment = Avalonia.Layout.VerticalAlignment.Center }.Untranslated());
        if (!string.IsNullOrEmpty(child.Version))
            header.Children.Add(new TextBlock { Text = ModVersionText(child.Version), Foreground = new SolidColorBrush(Color.Parse("#868994")), FontSize = 11, Margin = new Thickness(0, 0, 8, 0), VerticalAlignment = Avalonia.Layout.VerticalAlignment.Center });
        header.Children.Add(ModBadge(ModOwnershipBadge(child)));
        text.Children.Add(header);
        text.Children.Add(new TextBlock { Text = ModMetaLine(child) + " · " + ModStatusLine(child, _modInventory?.MinecraftVersion ?? ""), Foreground = new SolidColorBrush(Color.Parse("#868994")), FontSize = 11, TextWrapping = TextWrapping.Wrap }.Untranslated(child.Ownership != ModOwnership.NativeModule));
        var note = ModNoteLine(child) ?? child.ToggleBlockedReason;
        if (note != null) text.Children.Add(new TextBlock { Text = note, Foreground = new SolidColorBrush(Color.Parse("#90929D")), FontSize = 11, TextWrapping = TextWrapping.Wrap });
        var grid = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto") };
        grid.Children.Add(text);
        if (ModChildActionLabel(parent) is { } label)
        {
            var disableParent = ModActionButton(label, "danger", child.ToggleBlockedReason, () => _ = ToggleModEntryAsync(parent, false, alwaysConfirm: true));
            disableParent.Height = 26;
            disableParent.Margin = new Thickness(8, 0, 0, 0);
            disableParent.IsEnabled = !_launching;
            Grid.SetColumn(disableParent, 1);
            grid.Children.Add(disableParent);
        }
        return new Border
        {
            Background = new SolidColorBrush(Color.Parse("#202125")), BorderBrush = new SolidColorBrush(Color.Parse("#3A3B42")),
            BorderThickness = new Thickness(1), CornerRadius = new CornerRadius(4), Padding = new Thickness(8, 4),
            Margin = new Thickness(level * 16, 0, 0, 0), Child = grid
        };
    }

    private Task ToggleModEntryAsync(ModInventoryEntry entry, bool enable, bool alwaysConfirm = false) =>
        entry.Ownership == ModOwnership.NativeModule
            ? SetNativeModuleAsync(entry, enable)
            : ApplyModChoiceAsync(new[] { entry.Id }, enable, entry.DisplayName, alwaysConfirm);

    private bool ModsCanChange()
    {
        // Only the active profile's list: right after a profile switch the old one must not be changed by a click.
        bool current = ModInventoryView.IsFor(_modInventory, ModsTarget().GameDirectory);
        if (_launching) ModsStatus("Wait until the launch has finished, then try again.", true);
        else if (_modsBusy) ModsStatus("Another mod change is still being applied.", true);
        else if (!current) ModsStatus(_modsLoadingProfile != null ? $"The mods of {_modsLoadingProfile} are still loading. Try again in a moment."
            : "The mod list is not loaded. Refresh and try again.", true);
        return !_launching && !_modsBusy && current;
    }

    /// <summary>The profile whose game folder the inventory lists (what a confirmation must name).</summary>
    private string ModsProfileName(ModInventory inventory) =>
        _profileService.GetProfiles().FirstOrDefault(p => SafeFileOps.PathsEqual(_pathService.GetProfileDirectory(p), inventory.GameDirectory))?.Name
            ?? inventory.GameDirectory;

    /// <summary>
    /// Enable/disable through the dependency planner: the plan (other mods switched with it, warnings, blockers) is confirmed
    /// in a dialog when it reaches beyond the chosen mods, then applied. The list is always re-read from disk afterwards, so
    /// a failed change shows the real state.
    /// </summary>
    private async Task ApplyModChoiceAsync(IReadOnlyCollection<string> ids, bool enable, string what, bool alwaysConfirm = false)
    {
        if (ids.Count == 0 || !ModsCanChange()) return;
        var inventory = _modInventory!;
        string verb = enable ? "Enable" : "Disable";
        _modsBusy = true;
        try
        {
            var plan = _modStateService.Plan(inventory, ids, enable);
            if ((alwaysConfirm || plan.AlsoDisable.Count + plan.AlsoEnable.Count + plan.Warnings.Count + plan.Blockers.Count > 0)
                && !await ShowLadsDialogAsync($"{verb} {what}", DescribeModPlan(inventory, plan, $"{verb} {what}?"), verb, "Cancel",
                    danger: !enable, confirmEnabled: plan.Blockers.Count == 0))
            {
                ModsStatus(plan.Blockers.Count > 0 ? "Not changed: " + string.Join(" ", plan.Blockers) : "Nothing was changed.", plan.Blockers.Count > 0);
                return;
            }
            ModsStatus($"{verb} {what}...");
            var result = await _modStateService.ApplyAsync(inventory.GameDirectory, inventory, plan);
            ModsStatus(result.Message, !result.Success);
        }
        catch (Exception ex)
        {
            ModsStatus($"Could not {verb.ToLowerInvariant()} {what}: {ex.Message}", true);
        }
        finally { _modsBusy = false; }
        await AfterModsChangedAsync();
    }

    /// <summary>A Lads module (thelads_config.json); the inventory already blocks this while the game runs.</summary>
    private async Task SetNativeModuleAsync(ModInventoryEntry module, bool enable)
    {
        if (!ModsCanChange()) return;
        _modsBusy = true;
        try
        {
            var result = await _modStateService.SetNativeModuleAsync(_modInventory!.GameDirectory, module.Id, enable);
            ModsStatus(result.Message, !result.Success);
        }
        catch (Exception ex)
        {
            ModsStatus($"Could not switch {module.DisplayName}: {ex.Message}", true);
        }
        finally { _modsBusy = false; }
        await AfterModsChangedAsync();
    }

    /// <summary>Re-reads the disk state and refreshes the in-game Mods view's snapshot (.lads-mod-cache\inventory.json).</summary>
    private async Task AfterModsChangedAsync()
    {
        // The inventory this reload read, not _modInventory: a newer reload may still be running, and the one shown until
        // then can predate the change.
        if (await ReloadModsInventoryAsync() is not { } inventory) return;
        RefreshBrowseInstalledStates();
        try { await _modInventoryService.WriteSnapshotAsync(inventory); }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
        {
            ModsStatus($"{ModsStatusText.Text} The in-game mod list could not be updated: {ex.Message}", true);
        }
    }

    private static string ModNames(ModInventory inventory, IEnumerable<string> ids, int max = 3)
    {
        var names = ids.Distinct().Select(id => inventory.Entries.SelectMany(ModInventoryView.Flatten).FirstOrDefault(e => e.Id == id)?.DisplayName ?? id).ToList();
        return string.Join(", ", names.Take(max)) + (names.Count > max ? $" and {names.Count - max} more" : "");
    }

    private static string DescribeModPlan(ModInventory inventory, ModTogglePlan plan, string question)
    {
        string Name(string id) => inventory.Entries.SelectMany(ModInventoryView.Flatten).FirstOrDefault(e => e.Id == id) is { } e && e.DisplayName != id
            ? $"{e.DisplayName} ({id})" : id;
        var lines = new List<string> { question };
        void Section(string title, IEnumerable<string> items)
        {
            var list = items.ToList();
            if (list.Count == 0) return;
            lines.Add("");
            lines.Add(title);
            lines.AddRange(list.Select(item => "• " + item));
        }
        if (plan.TargetIds.Count > 1) Section("Selected:", plan.TargetIds.Select(Name));
        Section("Also switched off, because they need it:", plan.AlsoDisable.Select(Name));
        Section("Also switched on, because it needs them:", plan.AlsoEnable.Select(Name));
        Section("Please note:", plan.Warnings);
        Section("This cannot be applied:", plan.Blockers);
        return string.Join("\n", lines);
    }

    private void RefreshMods_Click(object? sender, RoutedEventArgs e) => ReloadModsInventory();

    private DispatcherTimer? _modSearchDebounce;

    private void ModNameSearch_TextChanged(object? sender, TextChangedEventArgs e)
    {
        if (_resettingModFilters) return;
        _modSearchDebounce ??= new DispatcherTimer(TimeSpan.FromMilliseconds(150), DispatcherPriority.Background, (_, _) =>
        {
            _modSearchDebounce!.Stop();
            RenderModsInventory();
        });
        _modSearchDebounce.Stop();
        _modSearchDebounce.Start();
    }

    private void ModsFilter_Changed(object? sender, SelectionChangedEventArgs e)
    {
        _modSearchDebounce?.Stop();
        if (!_resettingModFilters) RenderModsInventory();
    }

    private void SetModFilters(int filter, string search)
    {
        _modSearchDebounce?.Stop();
        _resettingModFilters = true;
        try
        {
            ModsFilterBox.SelectedIndex = filter;
            ModNameSearchBox.Text = search;
        }
        finally { _resettingModFilters = false; }
        RenderModsInventory();
    }

    private void ResetModFilters_Click(object? sender, RoutedEventArgs e)
    {
        ModFavoritesOnly.IsChecked = false;
        SetModFilters(0, "");
    }

    private async void RestoreDefaultMods_Click(object? sender, RoutedEventArgs e)
    {
        if (!ModsCanChange()) return;
        var inventory = _modInventory!;
        // Busy from the question on: a launch (e.g. a crash auto-relaunch) cannot start its installers while it is open.
        _modsBusy = true;
        try
        {
            if (!await ShowLadsDialogAsync("Restore default mod set",
                    $"Clear every saved enable/disable choice for '{ModsProfileName(inventory)}'? The Lads pack mods and LadsCore are switched back on " +
                    "(missing ones are downloaded at the next launch). Mods you added yourself keep their current state.",
                    "Restore defaults", "Cancel", danger: true))
                return;
            var result = await _modStateService.RestoreDefaultsAsync(inventory.GameDirectory, inventory);
            ModsStatus(result.Success ? "Default mod set restored. " + result.Message : result.Message, !result.Success);
        }
        catch (Exception ex)
        {
            ModsStatus($"Could not restore the default mod set: {ex.Message}", true);
        }
        finally { _modsBusy = false; }
        await AfterModsChangedAsync();
    }

    /// <summary>Checks game files, libraries and LadsCore mod integrity, reinstalling any missing or corrupted files.</summary>
    private async void RepairGameFiles_Click(object? sender, RoutedEventArgs e)
    {
        if (_modsBusy || _launching)
        {
            ModsStatus("Cannot repair game files while a launch or mod update is in progress.", true);
            return;
        }

        var profile = _profileService.GetActiveProfile();
        if (IsGameRunningFor(_pathService.GetProfileDirectory(profile)))
        {
            ModsStatus($"Minecraft is running for '{profile.Name}'. Close it, then repair game files.", true);
            return;
        }

        _modsBusy = true;
        var repairBtn = sender as Button;
        if (repairBtn != null) repairBtn.IsEnabled = false;
        ModsStatus($"Repairing game files for '{profile.Name}'...");
        try
        {
            var report = await TheLadsLauncher.Services.GameRepairService.RepairProfileAsync(AppContext.BaseDirectory, profile, s => ModsStatus(s));
            if (report.Success)
            {
                ModsStatus($"Repair complete: {report.FilesChecked} checks passed, {report.FilesRepaired} items repaired.");
                await ShowLadsDialogAsync("Repair complete", $"Repair finished successfully for '{profile.Name}'.\n\n• Verified {report.FilesChecked} checks\n• Repaired/restored {report.FilesRepaired} items", "OK");
            }
            else
            {
                string details = report.Messages.Count > 0 ? "\n\n• " + string.Join("\n• ", report.Messages) : "";
                ModsStatus($"Repair finished with problems for '{profile.Name}'.", true);
                await ShowLadsDialogAsync("Repair finished with problems", $"Game repair for '{profile.Name}' could not verify all files.{details}", "OK");
            }
        }
        catch (Exception ex)
        {
            ModsStatus($"Repair failed: {ex.Message}", true);
            await ShowLadsDialogAsync("Repair failed", $"Game repair encountered an unexpected error:\n\n{ex.Message}", "OK");
        }
        finally
        {
            _modsBusy = false;
            if (repairBtn != null) repairBtn.IsEnabled = true;
        }
    }

    private async void BisectMods_Click(object? sender, RoutedEventArgs e)
    {
        var profile = _profileService.GetActiveProfile();
        string gameDir = _pathService.GetProfileDirectory(profile);
        if (IsGameRunningFor(gameDir))
        {
            ModsStatus($"Minecraft is running for '{profile.Name}'. Close it before bisecting mods.", true);
            return;
        }

        var session = TheLadsLauncher.Services.ModBisectService.LoadSession(gameDir);
        if (session == null || session.State == TheLadsLauncher.Services.BisectState.Inactive)
        {
            var startDialog = CreateLadsDialog(
                "Mod Bisect Troubleshooting",
                $"Mod Bisect helps isolate a mod that causes crashes or low FPS by dividing candidate mods across test steps.\n\n" +
                $"A full backup of your mods folder will be created in .lads-mod-cache before starting.\n\n" +
                $"Start bisect for '{profile.Name}'?",
                new[] { ("Start Bisect", false, true) },
                "Cancel");

            int? choice = await startDialog.ShowDialog<int?>(this);
            if (choice != 0) return;

            try
            {
                session = TheLadsLauncher.Services.ModBisectService.StartBisect(gameDir);
                ModsStatus($"Bisect started (Step 1 of ~{session.TotalEstimatedSteps}). {session.CurrentActiveHalf.Count} mods active.");
                ReloadModsInventory();
            }
            catch (Exception ex)
            {
                ModsStatus($"Could not start bisect: {ex.Message}", true);
                return;
            }
        }

        while (session != null && session.State == TheLadsLauncher.Services.BisectState.InProgress)
        {
            var stepDialog = CreateLadsDialog(
                $"Mod Bisect (Step {session.Step} of ~{session.TotalEstimatedSteps})",
                $"Testing {session.CurrentActiveHalf.Count} active mods (other candidates safely isolated in .lads-mod-cache/bisect-disabled).\n\n" +
                "1. Launch Minecraft and check if the crash/FPS issue occurs.\n" +
                "2. Report whether the issue reproduced:\n\n" +
                "• Crashed / Problem reproduced: Culprit is in the active half.\n" +
                "• Worked / Problem fixed: Culprit is in the disabled half.\n" +
                "• Cancel: Restores all your original mods immediately.",
                new[]
                {
                    ("Crashed (reproduced)", true, true),
                    ("Worked (fixed)", false, true)
                },
                "Cancel Bisect");

            int? answer = await stepDialog.ShowDialog<int?>(this);
            if (answer == 0) // Crashed
            {
                session = TheLadsLauncher.Services.ModBisectService.RecordStepResult(gameDir, stillReproduces: true);
                ReloadModsInventory();
            }
            else if (answer == 1) // Worked
            {
                session = TheLadsLauncher.Services.ModBisectService.RecordStepResult(gameDir, stillReproduces: false);
                ReloadModsInventory();
            }
            else // Cancel
            {
                TheLadsLauncher.Services.ModBisectService.FinishOrCancel(gameDir, keepCulpritDisabled: false);
                ModsStatus("Mod bisect cancelled. Original mods restored.");
                ReloadModsInventory();
                return;
            }
        }

        if (session != null && session.State == TheLadsLauncher.Services.BisectState.FoundCulprit)
        {
            var resultDialog = CreateLadsDialog(
                "Culprit Mod Identified!",
                $"Mod Bisect has successfully isolated the culprit mod:\n\n" +
                $"★ {session.CulpritFile}\n\n" +
                "All innocent mods have been returned to your mods folder.\n" +
                "Would you like to keep this culprit mod disabled?",
                new[] { ("Keep Culprit Disabled", false, true) },
                "Re-enable Culprit");

            int? res = await resultDialog.ShowDialog<int?>(this);
            bool keepDisabled = (res == 0);
            TheLadsLauncher.Services.ModBisectService.FinishOrCancel(gameDir, keepCulpritDisabled: keepDisabled);
            ModsStatus($"Bisect complete. Culprit: {session.CulpritFile} ({(keepDisabled ? "kept disabled" : "re-enabled")}).");
            ReloadModsInventory();
        }
    }

    private async void ResetModsFolder_Click(object? sender, RoutedEventArgs e)
    {
        if (!ModsCanChange()) return;
        var inventory = _modInventory!;
        if (IsGameRunningFor(inventory.GameDirectory))
        {
            ModsStatus($"Minecraft is running for '{ModsProfileName(inventory)}'. Close it, then reset the mods folder.", true);
            return;
        }
        // Busy from the question on: a launch cannot start its installers while it is open or while the pack reinstalls.
        _modsBusy = true;
        try
        {
            if (!await ShowLadsDialogAsync("Reset mods folder",
                    $"Reset the mods folder of '{ModsProfileName(inventory)}'?\n\n" +
                    "• Every mod file in it goes to the Recycle Bin, including mods you added yourself.\n" +
                    "• Saved mod on/off choices are cleared.\n" +
                    "• LadsCore and the Lads pack are reinstalled fresh.\n\n" +
                    "Worlds, settings and mod configs are not touched.",
                    "Reset mods folder", "Cancel", danger: true))
                return;
            ModsStatus("Resetting the mods folder...");
            var result = await Task.Run(() => _modStateService.ResetModsFolderAsync(AppContext.BaseDirectory, inventory.GameDirectory,
                inventory.MinecraftVersion, message => Dispatcher.UIThread.Post(() => ModsStatusText.Text = message)));
            ModsStatus(result.Message, !result.Success);
        }
        catch (Exception ex)
        {
            ModsStatus($"Could not reset the mods folder: {ex.Message}", true);
        }
        finally { _modsBusy = false; }
        await AfterModsChangedAsync();
    }

    // ─── Add / delete / update your own mods ───────────────

    private async void AddModFromFile_Click(object? sender, RoutedEventArgs e)
    {
        IReadOnlyList<IStorageFile> files;
        try
        {
            files = await StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions
            {
                Title = "Add mod .jar file(s)",
                AllowMultiple = true,
                FileTypeFilter = new[] { new FilePickerFileType("Fabric mod (*.jar)") { Patterns = new[] { "*.jar" } } }
            });
        }
        catch (Exception ex) when (ex is InvalidOperationException or IOException or UnauthorizedAccessException)
        {
            ModsStatus($"Could not open the file picker: {ex.Message}", true);
            return;
        }
        await AddUserModsAsync(files.Select(f => f.Path.LocalPath));
    }

    private async void AddModFromFolder_Click(object? sender, RoutedEventArgs e)
    {
        string[] jars;
        try
        {
            var folders = await StorageProvider.OpenFolderPickerAsync(new FolderPickerOpenOptions { Title = "Add all .jar files from a folder", AllowMultiple = false });
            if (folders.Count == 0) return;
            jars = Directory.GetFiles(folders[0].Path.LocalPath, "*.jar");
        }
        catch (Exception ex) when (ex is InvalidOperationException or IOException or UnauthorizedAccessException or ArgumentException)
        {
            ModsStatus($"Could not read that folder: {ex.Message}", true);
            return;
        }
        if (jars.Length == 0) { ModsStatus("That folder has no .jar files.", true); return; }
        await AddUserModsAsync(jars);
    }

    private void ModsPage_DragOver(object? sender, DragEventArgs e)
    {
        // Only accept file drops (Avalonia 12 data-transfer API)
        e.DragEffects = e.DataTransfer.Contains(DataFormat.File)
            ? DragDropEffects.Copy
            : DragDropEffects.None;
        e.Handled = true;
    }

    private async void ModsPage_Drop(object? sender, DragEventArgs e)
    {
        e.Handled = true;
        var files = e.DataTransfer.TryGetFiles();
        if (files == null) return;
        await AddUserModsAsync(files.Select(f => f.Path.LocalPath).ToList());
    }

    /// <summary>Add from file, folder or drag-and-drop: each jar is copied into Mods by UserModFiles, which never
    /// overwrites and refuses pack/LadsCore mods and a second copy of a mod. Every refusal is listed.</summary>
    private async Task AddUserModsAsync(IEnumerable<string> paths)
    {
        var list = paths.Where(p => !string.IsNullOrEmpty(p)).ToList();
        if (list.Count == 0 || !ModsCanChange()) return;
        var (gameDirectory, version) = ModsTarget();
        var added = new List<string>();
        var refused = new List<string>();
        _modsBusy = true;
        try
        {
            foreach (var path in list)
            {
                try
                {
                    // Rebuilt for every jar, so two dropped copies of one mod are caught (the scan cache keeps this cheap).
                    var inventory = await _modInventoryService.BuildAsync(AppContext.BaseDirectory, gameDirectory, version);
                    var destination = await Task.Run(() => UserModFiles.Add(inventory, path));
                    added.Add(Path.GetFileName(destination));
                }
                catch (Exception ex)
                {
                    refused.Add($"{Path.GetFileName(path)}: {ex.Message}");
                }
            }
        }
        finally { _modsBusy = false; }
        var text = added.Count > 0 ? $"Added {string.Join(", ", added)}." : "";
        if (refused.Count > 0) text += (text.Length > 0 ? " " : "") + "Not added: " + string.Join(" ", refused);
        ModsStatus(text, refused.Count > 0);
        await AfterModsChangedAsync();
    }

    /// <summary>Only jars you added yourself are deleted here (to the Recycle Bin, after confirmation); pack mods and
    /// LadsCore are switched off instead, so the launcher does not download them again.</summary>
    private async Task DeleteUserModsAsync(IReadOnlyList<ModInventoryEntry> entries)
    {
        var jars = entries.Where(IsUserJar).ToList();
        if (jars.Count == 0)
        {
            ModsStatus("Only mods you added yourself can be deleted. Switch pack mods and LadsCore off instead.", true);
            return;
        }
        if (!ModsCanChange()) return;
        int skipped = entries.Count - jars.Count;
        var message = $"Move {(jars.Count == 1 ? "this mod" : $"these {jars.Count} mods")} of '{ModsProfileName(_modInventory!)}' to the Recycle Bin?\n\n"
            + string.Join("\n", jars.Take(12).Select(j => $"• {j.DisplayName} ({j.FileName})"))
            + (jars.Count > 12 ? $"\n…and {jars.Count - 12} more" : "")
            + (skipped > 0 ? $"\n\n{skipped} selected pack or Lads entries are not deleted; switch them off instead." : "");
        var failures = new List<string>();
        // Busy from the question on: a launch cannot start its installers while it is open.
        _modsBusy = true;
        try
        {
            if (!await ShowLadsDialogAsync("Delete mods", message, "Move to Recycle Bin", "Cancel", danger: true)) return;
            foreach (var jar in jars)
            {
                try { await Task.Run(() => SafeFileOps.DeleteToRecycleBin(jar.FilePath!)); }
                catch (Exception ex) { failures.Add($"{jar.FileName}: {ex.Message}"); }
            }
        }
        finally { _modsBusy = false; }
        ModsStatus(failures.Count == 0
            ? $"Moved {string.Join(", ", jars.Select(j => j.FileName))} to the Recycle Bin."
            : $"Moved {jars.Count - failures.Count} of {jars.Count} to the Recycle Bin. Not deleted: {string.Join("; ", failures)}", failures.Count > 0);
        await AfterModsChangedAsync();
    }

    private async void DeleteSelectedMods_Click(object? sender, RoutedEventArgs e) => await DeleteUserModsAsync(_selectedMods.Values.ToList());

    private void UpdateModsSelectionBar()
    {
        int count = _selectedMods.Count;
        if (ModsMassActionBar != null) ModsMassActionBar.IsVisible = count > 0;
        if (ModsSelectionCount != null) ModsSelectionCount.Text = $"{count} selected";
    }

    // Selects only the rows the filter and search show: a mass action never reaches a mod you cannot see.
    private void SelectAllMods_Click(object? sender, RoutedEventArgs e)
    {
        bool selectAll = SelectAllModsCheckbox?.IsChecked == true;
        foreach (var row in _modRows)
            if (row.Select != null) row.Select.IsChecked = selectAll;
        UpdateModsSelectionBar();
    }

    private string SelectionName() =>
        _selectedMods.Count == 1 ? _selectedMods.Values.First().DisplayName : $"{_selectedMods.Count} selected mods";

    private async void EnableSelectedMods_Click(object? sender, RoutedEventArgs e) =>
        await ApplyModChoiceAsync(_selectedMods.Values.Select(m => m.Id).Distinct().ToList(), true, SelectionName());

    private async void DisableSelectedMods_Click(object? sender, RoutedEventArgs e) =>
        await ApplyModChoiceAsync(_selectedMods.Values.Select(m => m.Id).Distinct().ToList(), false, SelectionName());

    private async void UpdateSelectedMods_Click(object? sender, RoutedEventArgs e) => await UpdateUserModsAsync(_selectedMods.Values.ToList());

    private async void UpdateAllMods_Click(object? sender, RoutedEventArgs e) =>
        await UpdateUserModsAsync(_modInventory?.Entries.Where(IsUpdatableJar).ToList() ?? new List<ModInventoryEntry>());

    /// <summary>
    /// Updates mods you added yourself from Modrinth (mod id as the project slug). Pack mods and LadsCore come only from the
    /// launcher's pinned pack. The download must be the same Fabric mod; it replaces the old jar (kept in
    /// .lads-mod-cache\user-mod-backups) and keeps its disabled state.
    /// </summary>
    private async Task UpdateUserModsAsync(IReadOnlyList<ModInventoryEntry> entries)
    {
        var jars = entries.Where(IsUpdatableJar).ToList();
        if (jars.Count == 0)
        {
            ModsStatus("Only mods you added yourself are updated here; the launcher keeps the pack mods and LadsCore up to date.", entries.Count > 0);
            return;
        }
        if (!ModsCanChange()) return;
        var inventory = _modInventory!;
        var lines = new List<string>();
        int updated = 0, failed = 0;
        _modsBusy = true;
        UpdateAllModsBtn.IsEnabled = false;
        try
        {
            foreach (var jar in jars)
            {
                ModsStatus($"Checking {jar.DisplayName}...");
                try
                {
                    var (changed, message) = await UpdateUserModAsync(inventory, jar);
                    if (changed) updated++;
                    lines.Add(message);
                }
                catch (Exception ex)
                {
                    failed++;
                    lines.Add($"{jar.DisplayName}: {ex.Message}");
                }
            }
        }
        finally
        {
            _modsBusy = false;
            UpdateAllModsBtn.IsEnabled = true;
        }
        ModsStatus($"Updated {updated} of {jars.Count}. " + string.Join(" ", lines), failed > 0);
        if (updated > 0) await AfterModsChangedAsync();
    }

    private async Task<(bool Updated, string Message)> UpdateUserModAsync(ModInventory inventory, ModInventoryEntry jar)
    {
        string modrinthBase = ContentCatalog.IsTrustedModrinthApiUrl(settings.ModrinthApiUrl)
            ? settings.ModrinthApiUrl.Trim().TrimEnd('/')
            : "https://api.modrinth.com/v2";
        if (!modrinthBase.EndsWith("/v2") && !modrinthBase.Contains("/v2/")) modrinthBase += "/v2";
        string url = $"{modrinthBase}/project/{Uri.EscapeDataString(jar.Id)}/version?loaders=[\"fabric\"]&game_versions=[\"{inventory.MinecraftVersion}\"]";
        using var response = await _httpClient.GetAsync(url);
        if (response.StatusCode == System.Net.HttpStatusCode.NotFound)
            return (false, $"{jar.DisplayName}: Modrinth has no project '{jar.Id}'.");
        response.EnsureSuccessStatusCode();
        using var document = JsonDocument.Parse(await response.Content.ReadAsStringAsync());
        if (document.RootElement.ValueKind != JsonValueKind.Array || document.RootElement.GetArrayLength() == 0)
            return (false, $"{jar.DisplayName}: no Modrinth release for Minecraft {inventory.MinecraftVersion}.");
        var latest = document.RootElement[0];
        string latestVersion = latest.TryGetProperty("version_number", out var number) ? number.GetString() ?? "?" : "?";
        var file = PrimaryModrinthFile(latest) ?? throw new InvalidDataException($"Modrinth lists no file for {jar.DisplayName} {latestVersion}.");
        string? sha512 = file.TryGetProperty("hashes", out var hashes) && hashes.TryGetProperty("sha512", out var hash) ? hash.GetString() : null;
        string? sha1 = file.TryGetProperty("hashes", out var hashes1) && hashes1.TryGetProperty("sha1", out var hash1) ? hash1.GetString() : null;
        string installed = await Task.Run(() => FileSha512(jar.FilePath!));
        if (!string.IsNullOrWhiteSpace(sha512) ? sha512.Equals(installed, StringComparison.OrdinalIgnoreCase) : latestVersion == jar.Version)
            return (false, $"{jar.DisplayName} is up to date ({latestVersion}).");
        if (string.IsNullOrWhiteSpace(sha512) && string.IsNullOrWhiteSpace(sha1))
            throw new InvalidDataException($"Modrinth lists no checksum for {jar.DisplayName} {latestVersion}.");
        string downloadUrl = file.TryGetProperty("url", out var link) ? link.GetString() ?? "" : "";
        if (downloadUrl.Length == 0) throw new InvalidDataException($"Modrinth lists no download for {jar.DisplayName} {latestVersion}.");
        string fileName = file.TryGetProperty("filename", out var name) ? name.GetString() ?? "" : "";
        var temp = await DownloadToModCacheAsync(downloadUrl, inventory.GameDirectory, sha512, null, sha1);
        try
        {
            await Task.Run(() => UserModFiles.Install(inventory, temp, fileName, expectedId: jar.Id));
        }
        finally
        {
            if (File.Exists(temp)) File.Delete(temp);
        }
        return (true, $"{jar.DisplayName}: {jar.Version} → {latestVersion}.");
    }

    private static JsonElement? PrimaryModrinthFile(JsonElement version)
    {
        if (!version.TryGetProperty("files", out var files) || files.ValueKind != JsonValueKind.Array || files.GetArrayLength() == 0) return null;
        foreach (var file in files.EnumerateArray())
            if (file.TryGetProperty("primary", out var primary) && primary.ValueKind == JsonValueKind.True) return file;
        return files[0];
    }

    private static string FileSha512(string path)
    {
        using var stream = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.Read | FileShare.Delete);
        return Convert.ToHexString(System.Security.Cryptography.SHA512.HashData(stream)).ToLowerInvariant();
    }

    /// <summary>Downloads into the profile's .lads-mod-cache (the same drive as Mods, so placing it is a rename). A failed or
    /// mismatching download is deleted; Mods is not touched here.</summary>
    private async Task<string> DownloadToModCacheAsync(string url, string gameDirectory, string? sha512, IProgress<double>? progress, string? sha1 = null)
    {
        if (string.IsNullOrWhiteSpace(sha512) && string.IsNullOrWhiteSpace(sha1))
            throw new InvalidDataException("Refusing to install unverified mod download (missing SHA-512/SHA-1 checksum).");
        var cache = Path.Combine(gameDirectory, ".lads-mod-cache");
        Directory.CreateDirectory(cache);
        var temp = Path.Combine(cache, "download-" + Guid.NewGuid().ToString("N") + ".tmp");
        try
        {
            using (var response = await _httpClient.GetAsync(url, HttpCompletionOption.ResponseHeadersRead))
            {
                response.EnsureSuccessStatusCode();
                long? total = response.Content.Headers.ContentLength;
                await using var input = await response.Content.ReadAsStreamAsync();
                await using var output = new FileStream(temp, FileMode.CreateNew, FileAccess.Write, FileShare.None, 81920, true);
                var buffer = new byte[81920];
                long done = 0;
                int read;
                while ((read = await input.ReadAsync(buffer)) > 0)
                {
                    await output.WriteAsync(buffer.AsMemory(0, read));
                    done += read;
                    if (total > 0) progress?.Report(done * 100.0 / total.Value);
                }
            }
            if (!string.IsNullOrWhiteSpace(sha512) && !(await Task.Run(() => FileSha512(temp))).Equals(sha512, StringComparison.OrdinalIgnoreCase))
                throw new InvalidDataException("The download does not match the SHA-512 checksum published by the provider. Nothing was changed.");
            if (!string.IsNullOrWhiteSpace(sha1) && !(await Task.Run(() => ContentCatalog.Sha1(temp))).Equals(sha1, StringComparison.OrdinalIgnoreCase))
                throw new InvalidDataException("The download does not match the SHA-1 checksum published by the provider. Nothing was changed.");
            return temp;
        }
        catch
        {
            if (File.Exists(temp)) File.Delete(temp);
            throw;
        }
    }

    /// <summary>
    /// --preview-mods &lt;outputDir&gt; (sandbox only; Program.Main refuses it otherwise): builds the active profile's inventory,
    /// opens the Mods page and, for every filter, one search for an embedded library id and a Reset, saves a screenshot and
    /// the visible rows (texts, statuses, badges, toggle state, children) with the counts to mods-preview.json; then exits.
    /// </summary>
    private async Task RunModsPreviewAsync(string outputDirectory)
    {
        int exitCode = 0;
        var result = new JsonObject();
        try
        {
            Directory.CreateDirectory(outputDirectory);
            NavigateTo("Mods");
            await ReloadModsInventoryAsync();
            var inventory = _modInventory ?? throw new InvalidOperationException("The mod list could not be built: " + ModsNoticeText.Text);
            result["profile"] = _profileService.GetActiveProfile().Name;
            result["gameDirectory"] = inventory.GameDirectory;
            result["minecraftVersion"] = inventory.MinecraftVersion;
            result["gameRunning"] = inventory.GameRunning;
            result["counts"] = JsonSerializer.SerializeToNode(inventory.Counts);
            result["countsLabel"] = ModsPageCount.Text;
            result["homeModsStat"] = ModCountText.Text;
            result["notice"] = ModsNoticeText.IsVisible ? ModsNoticeText.Text : null;
            result["entriesTotal"] = inventory.Entries.Count;
            var views = new JsonArray();
            async Task Capture(string name)
            {
                await Task.Delay(600); // layout settles
                var shot = Path.Combine(outputDirectory, $"mods-{name}.png");
                SaveWindowScreenshot(shot);
                views.Add(new JsonObject
                {
                    ["name"] = name,
                    ["filter"] = ModInventoryView.FilterLabels[ModsFilterBox.SelectedIndex],
                    ["search"] = ModNameSearchBox.Text ?? "",
                    ["screenshot"] = shot,
                    ["visibleRows"] = _modRows.Count,
                    ["rows"] = new JsonArray(_modRows.Select(r => (JsonNode?)DescribeModRow(inventory, r)).ToArray())
                });
            }
            for (int i = 0; i < ModInventoryView.FilterLabels.Count; i++)
            {
                SetModFilters(i, "");
                await Capture("filter-" + Regex.Replace(ModInventoryView.FilterLabels[i].ToLowerInvariant(), "[^a-z0-9]+", "-"));
            }
            // An embedded library whose parent's own name/id does not contain its id: found only through the children.
            var nested = inventory.Entries.SelectMany(parent => ModInventoryView.Flatten(parent).Skip(1).Select(child => (Parent: parent, Child: child)))
                .FirstOrDefault(p => FabricModMetadata.ValidId(p.Child.Id) && !p.Parent.Id.Contains(p.Child.Id, StringComparison.OrdinalIgnoreCase)
                    && !p.Parent.DisplayName.Contains(p.Child.Id, StringComparison.OrdinalIgnoreCase));
            // A profile whose mods are not installed yet (all pending) has no embedded libraries: that step is skipped and said so.
            if (nested.Child == null) result["nestedSearch"] = "skipped: this profile has no embedded library";
            else
            {
                SetModFilters(0, nested.Child.Id);
                await Capture("search-nested-library");
            }
            ResetModFilters_Click(this, new RoutedEventArgs());
            await Capture("reset");
            result["views"] = views;
            // Layout check of every kind of row: the list scrolled to the first row of each status (screenshots only).
            var statusShots = new JsonObject();
            foreach (var group in _modRows.GroupBy(r => r.Entry.Status).ToList())
            {
                group.First().Row.BringIntoView();
                await Task.Delay(600);
                var shot = Path.Combine(outputDirectory, $"mods-status-{group.Key.ToString().ToLowerInvariant()}.png");
                SaveWindowScreenshot(shot);
                statusShots[group.Key.ToString()] = new JsonObject { ["firstRow"] = group.First().Entry.Id, ["rows"] = group.Count(), ["screenshot"] = shot };
            }
            result["statusScreenshots"] = statusShots;
            // The confirmation a toggle shows: the library whose disabling reaches the most mods, and LadsCore (warning).
            var dialogs = new JsonArray();
            var library = inventory.Entries.Where(e => e.CanToggle && e.RequestedEnabled && e.Ownership is ModOwnership.Pack or ModOwnership.User)
                .Select(e => (Entry: e, Plan: _modStateService.Plan(inventory, new[] { e.Id }, false)))
                .OrderByDescending(p => p.Plan.AlsoDisable.Count).FirstOrDefault();
            var core = inventory.Entries.FirstOrDefault(e => e.Ownership == ModOwnership.Core);
            foreach (var (name, entry) in new[] { ("disable-library", library.Entry), ("disable-core", core) })
            {
                if (entry == null) continue;
                var plan = _modStateService.Plan(inventory, new[] { entry.Id }, false);
                var text = DescribeModPlan(inventory, plan, $"Disable {entry.DisplayName}?");
                var dialog = CreateLadsDialog($"Disable {entry.DisplayName}", text, new[] { ("Disable", true, plan.Blockers.Count == 0) }, "Cancel");
                dialog.Show(this);
                await Task.Delay(600);
                var shot = Path.Combine(outputDirectory, $"mods-dialog-{name}.png");
                using (var bitmap = new RenderTargetBitmap(new PixelSize(Math.Max(1, (int)dialog.Bounds.Width), Math.Max(1, (int)dialog.Bounds.Height)), new Vector(96, 96)))
                {
                    bitmap.Render(dialog);
                    bitmap.Save(shot);
                }
                dialog.Close();
                dialogs.Add(new JsonObject { ["name"] = name, ["plan"] = JsonSerializer.SerializeToNode(plan), ["text"] = text, ["screenshot"] = shot });
            }
            result["dialogs"] = dialogs;
        }
        catch (Exception ex)
        {
            exitCode = 1;
            result["error"] = ex.ToString();
            Log($"[Preview] {ex}");
        }
        try
        {
            File.WriteAllText(Path.Combine(outputDirectory, "mods-preview.json"), result.ToJsonString(new JsonSerializerOptions(JsonSerializerOptions.Default) { WriteIndented = true }));
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
        {
            Console.Error.WriteLine($"--preview-mods could not write its report to '{outputDirectory}': {ex.Message}");
            exitCode = 1;
        }
        Environment.Exit(exitCode);
    }

    private JsonObject DescribeModRow(ModInventory inventory, ModRowView row)
    {
        var e = row.Entry;
        return new JsonObject
        {
            ["id"] = e.Id,
            ["displayName"] = e.DisplayName,
            ["upstreamName"] = e.UpstreamName,
            ["version"] = e.Version,
            ["fileName"] = e.FileName,
            ["badge"] = ModOwnershipBadge(e),
            ["meta"] = ModMetaLine(e),
            ["status"] = ModStatusLine(e, inventory.MinecraftVersion),
            ["note"] = ModNoteLine(e),
            ["restartRequired"] = e.RestartRequired,
            ["loadedNow"] = e.LoadedNow,
            ["nextLaunch"] = e.RequestedEnabled,
            ["toggle"] = new JsonObject
            {
                ["label"] = row.Toggle.Content?.ToString(),
                ["enabled"] = row.Toggle.IsEnabled,
                ["blockedReason"] = ToolTip.GetTip(row.Toggle)?.ToString()
            },
            ["selectable"] = row.Select != null,
            ["actions"] = new JsonArray(row.Actions.Select(a => (JsonNode?)a).ToArray()),
            ["expanded"] = row.Children?.IsVisible ?? false,
            ["children"] = new JsonArray(ModDescendants(e, 0).Select(c => (JsonNode?)new JsonObject
            {
                ["level"] = c.Level,
                ["id"] = c.Entry.Id,
                ["displayName"] = c.Entry.DisplayName,
                ["version"] = c.Entry.Version,
                ["badge"] = ModOwnershipBadge(c.Entry),
                ["status"] = ModStatusLine(c.Entry, inventory.MinecraftVersion),
                ["note"] = ModNoteLine(c.Entry) ?? c.Entry.ToggleBlockedReason,
                ["action"] = ModChildActionLabel(e)
            }).ToArray())
        };
    }

    private void SaveWindowScreenshot(string target)
    {
        var size = new PixelSize(Math.Max(1, (int)Bounds.Width), Math.Max(1, (int)Bounds.Height));
        using var bitmap = new RenderTargetBitmap(size, new Vector(96, 96));
        bitmap.Render(this);
        bitmap.Save(target);
    }

    // ═══════════════════════════════════════
    //  GAME LAUNCH
    // ═══════════════════════════════════════

    private async void LaunchButton_Click(object? sender, RoutedEventArgs e) => await StartLaunchAsync();

    /// <param name="afterVersionSwitch">The game closed to switch versions (or renderer) from its own screen: the player wants to play
    /// at once, so nothing optional (the update prompt) holds the launch up.</param>
    /// <param name="relaunch">The game closed to switch renderer: it starts in the world or on the server it was in.</param>
    /// <param name="profileId">The profile to start when it is not the active one (a game that closed itself to update).</param>
    private async Task StartLaunchAsync(bool afterVersionSwitch = false, GraphicsRenderer.Relaunch? relaunch = null, string? profileId = null)
    {
        try {
            LaunchButton.IsEnabled = false;

            if (string.IsNullOrEmpty(_selectedAccount))
            {
                // Don't silently do nothing — tell the user and send them to Accounts.
                StatusText.Text = "Select or add an account first.";
                Log("[Launcher] Launch aborted: no account is selected.");
                NavigateTo("Accounts");
                return;
            }

            await LaunchGame(afterVersionSwitch, relaunch, relaunchProfileId: profileId);
        } catch (Exception ex) {
            try {
                var crashFile = Path.Combine(TheLadsLauncher.Services.PathService.Instance.LogsDirectory, "crash_launchbtn.txt");
                System.IO.File.WriteAllText(crashFile, ex.ToString());
            } catch { }
            Log($"[CRASH] {ex.Message}");
            StatusText.Text = $"Launch failed: {ex.Message}";
        } finally {
            LaunchButton.IsEnabled = true;
            GameLaunchOverlay.IsVisible = false;
            RefreshHomeCards();
        }
    }

    // Stops the launch at its next step; LaunchGame reports it once the steps have unwound (the game is never started).
    private void CancelLaunch_Click(object? sender, RoutedEventArgs e)
    {
        if (_launchCts is not { IsCancellationRequested: false } launch) return;
        CancelLaunchButton.IsEnabled = false;
        CancelLaunchButton.Content = "Cancelling...";
        Log("[Launcher] Cancelling the launch...");
        launch.Cancel();
    }

    private string ResolveLaunchAccountName()
    {
        return !string.IsNullOrEmpty(_launchAccountOverride)
            && GetAccountSummaries().Any(a => string.Equals(a.username, _launchAccountOverride, StringComparison.OrdinalIgnoreCase))
                ? _launchAccountOverride : _selectedAccount;
    }

    private async Task ShowMicrosoftSetupDialogAsync()
    {
        _showingMicrosoftSetup = true;
        try
        {
            var dialog = new Window
            {
                Title = "Microsoft login setup required", Width = 600, Height = 276,
                WindowStartupLocation = WindowStartupLocation.CenterOwner, CanResize = false,
                Background = new SolidColorBrush(Color.Parse("#1D1E22"))
            };
            var panel = new StackPanel { Margin = new Thickness(16), Spacing = 12 };
            panel.Children.Add(new TextBlock
            {
                Text = "Microsoft login setup required", FontSize = 18,
                FontWeight = FontWeight.Bold, Foreground = Brushes.White
            });
            panel.Children.Add(new TextBlock
            {
                Text = "This launcher has no Microsoft application ID configured. Its owner must register The Lads Client and obtain Minecraft API approval before Microsoft accounts can launch.",
                TextWrapping = TextWrapping.Wrap, FontSize = 14, Foreground = Brushes.LightGray
            });
            if (IsDevOfflineAllowed)
            {
                panel.Children.Add(new TextBlock
                {
                    Text = "To try the new title screen now, add a separate offline account. Offline accounts support local play, but cannot join Realms or servers requiring Microsoft authentication.",
                    TextWrapping = TextWrapping.Wrap, FontSize = 13, Foreground = Brushes.LightGray
                });
            }
            var buttons = new Grid { ColumnDefinitions = ColumnDefinitions.Parse(IsDevOfflineAllowed ? "*,*,Auto" : "*,Auto") };
            var setup = new Button { Content = "Set up Microsoft login", Height = 32, HorizontalAlignment = Avalonia.Layout.HorizontalAlignment.Stretch, HorizontalContentAlignment = Avalonia.Layout.HorizontalAlignment.Center, Margin = new Thickness(0, 0, 8, 0) };
            Ico.SetName(setup, "settings");
            var cancel = new Button { Content = "Cancel", Height = 32, Width = 80, HorizontalContentAlignment = Avalonia.Layout.HorizontalAlignment.Center };
            Ico.SetName(cancel, "cross");
            setup.Click += (_, _) => dialog.Close("setup");
            cancel.Click += (_, _) => dialog.Close("cancel");
            buttons.Children.Add(setup);
            if (IsDevOfflineAllowed)
            {
                var offline = new Button { Content = "Add offline account", Height = 32, HorizontalAlignment = Avalonia.Layout.HorizontalAlignment.Stretch, HorizontalContentAlignment = Avalonia.Layout.HorizontalAlignment.Center, Margin = new Thickness(0, 0, 8, 0) };
                Ico.SetName(offline, "user-gear");
                offline.Click += (_, _) => dialog.Close("offline");
                Grid.SetColumn(offline, 1);
                Grid.SetColumn(cancel, 2);
                buttons.Children.Add(offline);
            }
            else
            {
                Grid.SetColumn(cancel, 1);
            }
            panel.Children.Add(buttons);
            dialog.Content = panel;
            string choice = await dialog.ShowDialog<string>(this);
            if (choice == "setup")
            {
                NavigateTo("Settings");
                MicrosoftClientIdTextBox.Focus();
            }
            else if (IsDevOfflineAllowed && choice == "offline")
            {
                NavigateTo("Accounts");
                AddOfflineAccount_Click(this, new RoutedEventArgs());
            }
        }
        finally { _showingMicrosoftSetup = false; }
    }

    private async Task LaunchGame(bool afterVersionSwitch = false, GraphicsRenderer.Relaunch? relaunch = null, string? relaunchProfileId = null, bool isCrashRelaunch = false)
    {
        if (_launching || _addingAccount || _authCts != null || _showingMicrosoftSetup)
        {
            if (afterVersionSwitch || isCrashRelaunch) Log("[Launcher] The game was not started again: a launch or sign-in is already in progress.");
            return;
        }
        if (!string.IsNullOrEmpty(relaunchProfileId))
        {
            var target = _profileService.GetProfile(relaunchProfileId);
            if (target != null && !string.Equals(_profileService.GetActiveProfile().Id, target.Id, StringComparison.OrdinalIgnoreCase))
            {
                _profileService.SetActiveProfile(target.Id);
                ApplyProfile(_profileService.GetActiveProfile(), true);
                PopulateLaunchProfileSelector();
                LoadProfilesUI();
            }
        }
        if (GameVersionPolicy.IsPaused(_profileService.GetActiveProfile().MinecraftVersion))
        {
            StatusText.Text = GameVersionPolicy.PausedMessage;
            return;
        }
        if (GameVersionPolicy.IsComingNever(_profileService.GetActiveProfile().MinecraftVersion))
        {
            StatusText.Text = GameVersionPolicy.ComingNeverMessage;
            return;
        }
        if (_modsBusy)
        {
            // An add/update/delete on the Mods page is writing to Mods; the installers must not run next to it.
            StatusText.Text = "A mod change on the Mods page is still being applied. Launch again when it has finished.";
            return;
        }
        if (string.IsNullOrWhiteSpace(_selectedAccount))
        {
            StatusText.Text = "Add or select an account before launching.";
            NavigateTo("Accounts");
            return;
        }
        // Resolve and validate identity before touching game files or starting downloads.
        string selectedUser = ResolveLaunchAccountName();
        string requestedLaunchOverride = _launchAccountOverride;
        bool isOffline = GetAccountSummaries().Any(a => a.type == "offline" && string.Equals(a.username, selectedUser, StringComparison.OrdinalIgnoreCase));
        if (isOffline && !IsDevOfflineAllowed)
        {
            StatusText.Text = "Offline accounts are only available in debug builds. Sign in with a Microsoft account.";
            NavigateTo("Accounts");
            return;
        }
        if (!isOffline && (!Guid.TryParse(settings.MicrosoftClientId, out var configuredId) || configuredId == Guid.Empty))
        {
            StatusText.Text = IsDevOfflineAllowed
                ? "Microsoft login setup required. Add an offline account to try local play."
                : "Microsoft login setup required.";
            await ShowMicrosoftSetupDialogAsync();
            return;
        }
        var guardProfile = _profileService.GetActiveProfile();
        if (!settings.AllowMultiInstance && IsGameRunningFor(_pathService.GetProfileDirectory(guardProfile)))
        {
            await ShowLadsDialogAsync("⚠️ Game Already Running",
                $"Minecraft is already running for '{guardProfile.Name}'. Please turn on 'Allow launching multiple copies' in settings if you want to open another instance.");
            return;
        }
        // A waiting launcher update brings the current Lads pack and LadsCore: offer it before playing with the old ones.
        if (!afterVersionSwitch && _readyUpdateVersion is { } update && !UpdateBlocked()
            && await ShowLadsDialogAsync("Update ready", $"An update is ready (v{update}). Restart and update now? (recommended)",
                "Update now", "Play anyway"))
        {
            UpdateNow_Click(this, new RoutedEventArgs());
            return;
        }

        _launching = true;
        ProcessPriority.SetEfficiencyMode(false);
        DiscordPresence.Launching(guardProfile.MinecraftVersion);
        bool gameStarted = false; // from then on the launch shows on Discord until the game window is up (WatchForGameWindowAsync)
        using var launchCts = new CancellationTokenSource();
        _launchCts = launchCts;
        var token = launchCts.Token;
        CancelLaunchButton.Content = "Cancel";
        CancelLaunchButton.IsEnabled = true;
        LaunchButton.IsEnabled = false;
        GameLaunchOverlay.IsVisible = true;
        RenderModsInventory(); // toggles are off while launching
        try
        {
            GameLaunchProgressBar.Value = 0;
            GameLaunchStatusText.Text = "Initializing...";

            StatusText.Text = "Initializing...";
            Log("[Launcher] Starting launch sequence...");
            // Where a launch spends its time before the game process starts (one line per step in launcher_debug.txt).
            var launchClock = System.Diagnostics.Stopwatch.StartNew();
            long lastMark = 0;
            void Mark(string step) { long now = launchClock.ElapsedMilliseconds; Log($"[Launch timing] {step}: {now - lastMark} ms (total {now} ms)"); lastMark = now; }

            var activeProfile = _profileService.GetActiveProfile();
            settings.ProfileLastPlayedUtc[activeProfile.Id] = DateTime.UtcNow;
            settings.Save();
            Dispatcher.UIThread.Post(UpdateHeroLastPlayed);
            string gameDirectory = _pathService.GetProfileDirectory(activeProfile);
            UsageStatsReporter.RecordClientVersionUsed(settings, activeProfile.MinecraftVersion);
            string launchVersionId = GameVersionPolicy.ResolveVersionId(activeProfile);
            if (GameVersionPolicy.RequiresFabric(activeProfile.MinecraftVersion) && string.IsNullOrWhiteSpace(activeProfile.FabricVersion))
                throw new InvalidOperationException("The Lads Client profile requires a Fabric loader.");
            // Silent Microsoft sign-in waits on the network: it runs while the launch prepares files below (awaited in SignInAsync).
            var launchAccount = isOffline ? null : loginHandler.AccountManager.GetAccounts().FirstOrDefault(a => (a as CmlLib.Core.Auth.Microsoft.Sessions.JEGameAccount)?.Profile?.Username == selectedUser);
            var silentLogin = launchAccount != null && Guid.TryParse(settings.MicrosoftClientId, out var launchClientId) && launchClientId != Guid.Empty
                ? loginHandler.AuthenticateSilently(launchAccount, token) : null;
            silentLogin?.ContinueWith(t => _ = t.Exception, TaskContinuationOptions.OnlyOnFaulted); // observed even when the launch stops before SignInAsync
            // Shared worlds/packs/server list (and options.txt unless isolated). Null: the user cancelled at the sharing prompt.
            if (await PrepareSharedContentForLaunchAsync(activeProfile, gameDirectory, token) is not { } prepared) return;
            // The server list was prepared for this LadsCore state (Core reads the shared list, a profile without it gets a copy).
            bool coreRequested = SharedContentService.IsCoreRequested(gameDirectory, out _);
            Mark("shared content");
            settings.InstancePath = gameDirectory;

            var path = new MinecraftPath(gameDirectory);
            var launcher = new MinecraftLauncher(path);

            _lastBytes = 0;
            _lastDownloadTime = DateTime.UtcNow;

            long lastProgressTick = 0;
            launcher.ByteProgressChanged += (sender, args) =>
            {
                long nowTick = Environment.TickCount64;
                if (nowTick - Interlocked.Read(ref lastProgressTick) < 100 && args.ProgressedBytes < args.TotalBytes) return;
                Interlocked.Exchange(ref lastProgressTick, nowTick);
                Dispatcher.UIThread.InvokeAsync(() =>
                {
                    if (args.TotalBytes > 0)
                    {
                        long progressPercentage = (args.ProgressedBytes * 100) / args.TotalBytes;

                        var now = DateTime.UtcNow;
                        var elapsed = (now - _lastDownloadTime).TotalSeconds;
                        if (elapsed >= 0.5)
                        {
                            var bytesDiff = args.ProgressedBytes - _lastBytes;
                            double mbPerSec = (bytesDiff / elapsed) / (1024.0 * 1024.0);
                            DownloadSpeedText.Text = $"{mbPerSec:F1} MB/s";
                            _lastDownloadTime = now;
                            _lastBytes = args.ProgressedBytes;
                        }

                        double currentMb = args.ProgressedBytes / (1024.0 * 1024.0);
                        double totalMb = args.TotalBytes / (1024.0 * 1024.0);
                        GameLaunchStatusText.Text = $"Downloading assets: {currentMb:F1}MB / {totalMb:F1}MB ({progressPercentage}%)";
                        GameLaunchProgressBar.Maximum = 100;
                        GameLaunchProgressBar.Value = (int)progressPercentage;
                    }
                });
            };

            launcher.FileProgressChanged += (sender, args) =>
            {
                Dispatcher.UIThread.InvokeAsync(() =>
                {
                    int percentage = args.TotalTasks > 0 ? (args.ProgressedTasks * 100 / args.TotalTasks) : 0;
                    GameLaunchStatusText.Text = $"Downloading assets... {percentage}% ({args.Name})";
                    GameLaunchProgressBar.Maximum = args.TotalTasks;
                    GameLaunchProgressBar.Value = args.ProgressedTasks;
                });

            };

            GameLaunchStatusText.Text = "Checking version...";
            // Awaited once the files are ready; the silent sign-in started above runs meanwhile.
            async Task<MSession> SignInAsync()
            {
                // The chosen identity was captured before the first asynchronous launch step.
                if (selectedUser != _selectedAccount)
                    Log($"[Launcher] Launching with alt account '{selectedUser}' (main stays '{_selectedAccount}').");
                MSession session;
                if (isOffline)
                {
                    if (!IsDevOfflineAllowed)
                        throw new AccountVerificationException("Offline accounts are only available in debug builds. Sign in with a Microsoft account that owns Minecraft: Java Edition.");
                    session = AccountIdentity.CreateOfflineSession(selectedUser);
                }
                else
                {
                    var msAccount = launchAccount;

                    try
                    {
                        if (!Guid.TryParse(settings.MicrosoftClientId, out var registeredId) || registeredId == Guid.Empty)
                            throw new AccountVerificationException("Configure your approved Microsoft application ID in Settings before launching a Microsoft account.");
                        if (msAccount == null)
                        {
                            throw new InvalidOperationException("The selected account is no longer saved. Add it again before launching.");
                        }
                        else
                        {
                            try
                            {
                                // Use cached refresh tokens — no UI
                                GameLaunchStatusText.Text = "Logging in silently...";
                                session = await (silentLogin ?? loginHandler.AuthenticateSilently(msAccount, token));
                            }
                            catch (Exception silentEx) when (MicrosoftAccountService.NeedsInteractiveLogin(silentEx) && !token.IsCancellationRequested)
                            {
                                // Tokens expired/revoked: fall back to the sign-in window
                                Log("[Auth] The selected account needs Microsoft sign-in again.");
                                GameLaunchStatusText.Text = "Session expired — please sign in again...";
                                _authCts?.Cancel();
                                _authCts = CancellationTokenSource.CreateLinkedTokenSource(token);
                                _authCts.CancelAfter(TimeSpan.FromMinutes(16));
                                session = await loginHandler.AuthenticateInteractively(msAccount, cancellationToken: _authCts.Token);
                            }
                        }
                    }
                    catch (PlatformNotSupportedException ex)
                    {
                        GameLaunchStatusText.Text = "Login failed: default browser could not be opened.";
                        Log($"[Auth ERROR] Platform not supported: {ex.Message}");
                        throw;
                    }
                    catch (Exception ex) when (!token.IsCancellationRequested)
                    {
                        GameLaunchStatusText.Text = "Login failed.";
                        Log($"[Auth ERROR] {MicrosoftAccountService.DescribeError(ex)}");
                        throw new InvalidOperationException(MicrosoftAccountService.DescribeError(ex));
                    }
                    finally
                    {
                        _msalProvider?.CompleteDialog();
                        _authCts?.Dispose();
                        _authCts = null;
                    }
                }

                LoadAccounts();
                await WriteLaunchAccountFilesAsync(session, isOffline, gameDirectory);
                GameLaunchStatusText.Text = $"Welcome, {session.Username}!";
                Log($"[Auth] Logged in as {session.Username}");

                return session;
            }

            Log($"[Launcher] Building process for {launchVersionId}...");

            // QuickLaunch: skip asset verification for a faster startup.
            // If the game fails to start, the user should turn QuickLaunch off.
            System.Diagnostics.Process process;
            var launchOpt = new MLaunchOption
            {
                MaximumRamMb = Math.Max(1024, settings.MaxRamMb),
                MinimumRamMb = LaunchService.StartupHeapMb(Math.Clamp(settings.MinRamMb, 256, Math.Max(1024, settings.MaxRamMb)), Math.Max(1024, settings.MaxRamMb)),
                FullScreen = settings.FullscreenOnLaunch,
                JavaPath = settings.JavaPath
            };

            int requiredJava = GameVersionPolicy.GetRequiredJavaMajor(activeProfile.MinecraftVersion, activeProfile.JavaMajorVersion > 0 ? activeProfile.JavaMajorVersion : null);
            if (!string.IsNullOrEmpty(activeProfile.CustomJavaPath))
            {
                launchOpt.JavaPath = activeProfile.CustomJavaPath;
            }
            else if (!settings.AutoDetectJava)
            {
                launchOpt.JavaPath = settings.JavaPath;
            }
            else
            {
                try
                {
                    GameLaunchStatusText.Text = $"Verifying Java {requiredJava}...";
                    string resolvedJava = await _javaService.EnsureJavaAsync(requiredJava, new Progress<double>(p =>
                    {
                        Dispatcher.UIThread.Post(() =>
                        {
                            GameLaunchStatusText.Text = $"Downloading Java {requiredJava} runtime: {p:F0}%";
                            GameLaunchProgressBar.Value = (int)p;
                        });
                    }), cancellationToken: token);
                    launchOpt.JavaPath = resolvedJava;
                }
                catch (Exception jEx)
                {
                    throw new InvalidOperationException($"Could not prepare Java {requiredJava} for Minecraft {activeProfile.MinecraftVersion}.", jEx);
                }
            }

            if (_javaService.GetJavaMajorVersion(launchOpt.JavaPath) != requiredJava)
                throw new InvalidOperationException($"Select a Java {requiredJava} installation for Minecraft {activeProfile.MinecraftVersion}.");
            Mark("java");
            await RunPackwizInstaller(activeProfile, launchOpt.JavaPath, token);
            await GraphicsRenderer.PrepareAsync(gameDirectory, activeProfile.MinecraftVersion, GraphicsRenderer.Preference(gameDirectory, settings.GraphicsRenderer), message => Dispatcher.UIThread.Post(() => StatusText.Text = message), token);
            Mark("packwiz + renderer");
            await BundledModInstaller.InstallAsync(AppContext.BaseDirectory, gameDirectory, activeProfile.MinecraftVersion, token);
            Mark("bundled mods");
            // Without a loader (Fabric, or Forge on 1.8.9) nothing in Mods loads, as in LaunchService: no choices to apply.
            bool forge = GameVersionPolicy.UsesForge(activeProfile.MinecraftVersion);
            if ((forge || !string.IsNullOrWhiteSpace(activeProfile.FabricVersion)) && !await InstallClientModsAsync(gameDirectory, activeProfile.MinecraftVersion, token, settings.OptiFinePackRenderer)) return;
            Mark("client mods");
            // OptiFine is downloaded from optifine.net and verified; if that fails the game starts without it (warned below).
            string? optiFineWarning = forge ? await Task.Run(() => OptiFineInstaller.InstallAsync(_pathService.BaseDirectory, gameDirectory,
                status: message => Dispatcher.UIThread.Post(() => GameLaunchStatusText.Text = message), cancellationToken: token)) : null;
            if (optiFineWarning != null) Log($"[OptiFine] {optiFineWarning}");
            // A dependency fix chosen at the prompt above can switch LadsCore: prepare the server list again for the new state.
            if (SharedContentService.IsCoreRequested(gameDirectory, out _) != coreRequested
                && await PrepareSharedContentForLaunchAsync(activeProfile, gameDirectory, token, prepared.WithoutSharing) == null) return;
            // The final mod set: the in-game Mods view reads this snapshot, and the running marker records its enabled ids.
            GameLaunchStatusText.Text = "Checking mods...";
            var launchInventory = await _modInventoryService.BuildAsync(AppContext.BaseDirectory, gameDirectory, activeProfile.MinecraftVersion, token);
            Mark("mod inventory");
            var session = await SignInAsync();
            launchOpt.Session = session;
            Mark("account");
            // ModSync: a request nobody took is dropped. The snapshot and the ModSync list are written once the game has started.
            ModSyncService.DropRelaunch(gameDirectory);
            var loadedMods = ModInventoryView.EnabledJarIds(launchInventory);

            // A renderer relaunch goes back where the player was (a world, a server or the title screen) instead.
            if (relaunch?.World is { } world) ModpackLauncher.JoinWorld(launchOpt, world);
            else if (relaunch?.Server is { } server) ModpackLauncher.JoinServer(launchOpt, server);
            else if (relaunch == null && IsDevOfflineAllowed && Environment.GetEnvironmentVariable("LADS_DEV_WORLD") is { Length: > 0 } devWorld) ModpackLauncher.JoinWorld(launchOpt, devWorld); // QA: open this save at start
            else if (relaunch == null && !isCrashRelaunch && settings.AutoJoinNetwork) ModpackLauncher.JoinServer(launchOpt, ServerListService.PinnedAddress);
            else if (relaunch == null && !isCrashRelaunch && settings.AutoRejoinServer)
            {
                // Prefer a manually-picked server; fall back to the last log-detected one
                string rejoinIp = !string.IsNullOrEmpty(settings.QuickLaunchServerIp)
                    ? settings.QuickLaunchServerIp
                    : settings.LastServerIp;

                if (!string.IsNullOrEmpty(rejoinIp))
                {
                    // Parse host:port if present
                    int colon = rejoinIp.LastIndexOf(':');
                    if (colon > 0 && int.TryParse(rejoinIp.Substring(colon + 1), out int parsedPort))
                    {
                        launchOpt.ServerIp = rejoinIp.Substring(0, colon);
                        launchOpt.ServerPort = parsedPort;
                    }
                    else
                    {
                        launchOpt.ServerIp = rejoinIp;
                        if (settings.LastServerPort > 0 && string.IsNullOrEmpty(settings.QuickLaunchServerIp))
                            launchOpt.ServerPort = settings.LastServerPort;
                    }
                    Log($"[Launcher] Auto-Rejoin: {launchOpt.ServerIp}:{launchOpt.ServerPort}");
                }
            }

            // Ensure the Fabric version JSON exists locally; if not, automatically download & install it via FabricInstaller
            string versionDir = Path.Combine(gameDirectory, "versions", launchVersionId);
            string versionJson = Path.Combine(versionDir, launchVersionId + ".json");
            if (!File.Exists(versionJson))
            {
                var fabricMatch = Regex.Match(launchVersionId, @"fabric-loader-(?<loader>[\d\.]+)-(?<mc>[\w\.\-]+)");
                if (fabricMatch.Success)
                {
                    string loaderVer = fabricMatch.Groups["loader"].Value;
                    string mcVer = fabricMatch.Groups["mc"].Value;
                    try
                    {
                        GameLaunchStatusText.Text = $"Installing Fabric Loader ({loaderVer} for MC {mcVer})...";
                        Log($"[Launcher] Auto-installing Fabric Loader {loaderVer} for Minecraft {mcVer} into '{gameDirectory}'...");
                        var fabricInstaller = new CmlLib.Core.ModLoaders.FabricMC.FabricInstaller(_httpClient);
                        await fabricInstaller.Install(mcVer, loaderVer, path);
                        Log($"[Launcher] Fabric Loader installation complete for {launchVersionId}");
                    }
                    catch (Exception fEx)
                    {
                        throw new InvalidOperationException($"Could not install Fabric {loaderVer} for Minecraft {mcVer}.", fEx);
                    }
                }
            }
            if (GameVersionPolicy.UsesForge(activeProfile.MinecraftVersion))
                await LaunchService.InstallForgeAsync(launcher, gameDirectory, _httpClient,
                    message => Dispatcher.UIThread.Post(() => GameLaunchStatusText.Text = message), token);

            string installedMarker = Path.Combine(gameDirectory, "versions", launchVersionId, ".lads-verified");
            LaunchService.ConfigureCachedNativesDirectory(path, launchVersionId, launchOpt);
            var launchSettings = settings.Clone();
            if (!LaunchService.IsValidLoadingScreenColor(launchSettings.LoadingScreenBgColor)) launchSettings.LoadingScreenBgColor = "";
            if (!LaunchService.IsValidLoadingScreenColor(launchSettings.LoadingScreenBarColor)) launchSettings.LoadingScreenBarColor = "";
            if (!LaunchService.IsValidLoadingScreenColor(launchSettings.LoadingScreenGlowColor)) launchSettings.LoadingScreenGlowColor = "";
            LaunchService.EnsureLoadingScreenColors(launchOpt, launchSettings);
            LaunchService.EnsureSecurityJvmArguments(launchOpt, requiredJava, gameDirectory, activeProfile.MinecraftVersion);
            StartupBoost.SeedCache(AppContext.BaseDirectory, _pathService.BaseDirectory, gameDirectory, activeProfile.MinecraftVersion, settings, Log);
            StartupBoost.Apply(launchOpt, settings, gameDirectory, activeProfile.MinecraftVersion, Log, AppContext.BaseDirectory, _pathService.BaseDirectory);
            AddSocialLaunchArgument(launchOpt);
            AddCrashHookArgument(launchOpt);
            if (!(settings.QuickLaunch && File.Exists(installedMarker)))
                await SharedAssets.SeedAsync(launcher, launchVersionId, _pathService.BaseDirectory, _httpClient, message => Log("[Launcher] " + message), token);
            if (settings.QuickLaunch && File.Exists(installedMarker))
            {
                GameLaunchStatusText.Text = "Quick launching (skipping verification)...";
                Log("[Launcher] QuickLaunch enabled — skipping asset verification.");
                try
                {
                    process = await launcher.BuildProcessAsync(launchVersionId, launchOpt, token);
                    LaunchService.EnsureClassPathPresent(process, installedMarker);
                }
                catch (Exception qEx) when (qEx is not OperationCanceledException)
                {
                    Log($"[Launcher] QuickLaunch failed ({qEx.Message}); falling back to full asset verification...");
                    process = await launcher.InstallAndBuildProcessAsync(launchVersionId, launchOpt, token);
                    Directory.CreateDirectory(Path.GetDirectoryName(installedMarker)!);
                    await File.WriteAllTextAsync(installedMarker, DateTimeOffset.UtcNow.ToString("O"), token);
                }
            }
            else
            {
                process = await launcher.InstallAndBuildProcessAsync(launchVersionId, launchOpt, token);
                Directory.CreateDirectory(Path.GetDirectoryName(installedMarker)!);
                await File.WriteAllTextAsync(installedMarker, DateTimeOffset.UtcNow.ToString("O"), token);
            }

            Mark(settings.QuickLaunch ? "quick build" : "verify + build");
            LaunchService.MarkCachedNativesReady(path, launchVersionId);

            // The last point a cancel stops the launch (steps without a token, like the Fabric install, end here). Nothing
            // below awaits before process.Start(), so the overlay's Cancel cannot run in between.
            token.ThrowIfCancellationRequested();
            process.StartInfo.UseShellExecute = false;
            process.StartInfo.RedirectStandardOutput = true;
            process.StartInfo.RedirectStandardError = true;
            process.StartInfo.CreateNoWindow = true;
            GameSession.Configure(process.StartInfo, gameDirectory, SharedContentService.Instance.Root, activeProfile.MinecraftVersion);
            LaunchToken.Hide(process, gameDirectory, launchOpt.Session?.AccessToken, accountHandOff: !ModInventoryView.HasEnabledUserJar(launchInventory)); // a mod the player added could use the hand-off to take every saved account's token

            // Pop the startup splash as soon as the process starts and feed live output to it.
            var startupSplash = new Views.GameStartupSplash { ReducedMotion = settings.ReducedMotion };
            startupSplash.SetGameVersion(activeProfile.MinecraftVersion);

            // Dropped when the splash closes, so the session's output does not keep the window alive.
            Views.GameStartupSplash? splashFeed = startupSplash;
            startupSplash.Closed += (_, _) => splashFeed = null;

            process.OutputDataReceived += (s, ev) =>
            {
                if (GameSession.ReadableOutput(ev.Data) is { } line)
                {
                    splashFeed?.ReportOutputLine(line);
                    Log($"[Game] {line}");
                }
            };
            process.ErrorDataReceived += (s, ev) =>
            {
                if (GameSession.ReadableOutput(ev.Data) is { } line)
                {
                    splashFeed?.ReportOutputLine(line);
                    Log($"[Game ERROR] {line}");
                }
            };

            // Apply fullscreen setting by patching options.txt before launch.
            if (settings.FullscreenOnLaunch)
            {
                try
                {
                    string optFile = System.IO.Path.Combine(gameDirectory, "options.txt");
                    string optContent = System.IO.File.Exists(optFile) ? System.IO.File.ReadAllText(optFile) : "";
                    var lines = new System.Collections.Generic.List<string>(optContent.Split('\n'));
                    bool found = false;
                    for (int li = 0; li < lines.Count; li++)
                    {
                        if (lines[li].StartsWith("fullscreen:"))
                        {
                            lines[li] = "fullscreen:true";
                            found = true;
                            break;
                        }
                    }
                    if (!found) lines.Add("fullscreen:true");
                    await LockFiles.WriteAtomicallyAsync(optFile, System.Text.Encoding.UTF8.GetBytes(string.Join('\n', lines)));
                }
                catch (Exception ex) { Log($"[Launch] Could not set fullscreen in options.txt: {ex.Message}"); }
            }

            GameLaunchStatusText.Text = "Launching game...";
            Mark("start prep");
            Log("[Launcher] Starting game process...");
            PrepareVersionSwitch(gameDirectory, activeProfile.MinecraftVersion);
            PrepareAccountSwitch(gameDirectory);
            WriteInGameUpdate(gameDirectory, starting: true);
            ProcessPriority.SetEfficiencyMode(false);
            process.Start();
            LaunchToken.Send(process);
            _runningProcesses[process] = gameDirectory; UpdateAnimationTimers();
            DiscordPresence.GameRunning(gameStarted = true);
            // Running marker now; on exit (once): marker removed, server list reconciled, then OnGameExitedAsync.
            var sessionMessages = optiFineWarning == null ? new List<string>() : new List<string> { optiFineWarning };
            GameSession.Attach(process, gameDirectory, loadedMods, message =>
                {
                    lock (sessionMessages) sessionMessages.Add(message);
                    Log($"[Shared] {message}");
                },
                afterExit: () => OnGameExitedAsync(process, activeProfile, gameDirectory, sessionMessages));
            process.BeginOutputReadLine();
            process.BeginErrorReadLine();
            // Read only when the player opens the in-game Mods view or hosts a world, long after start: off the launch path (the
            // ModSync list may ask Modrinth/CurseForge for up to 8 s).
            var modSyncCatalog = forge ? null : Catalog();
            _ = Task.Run(async () =>
            {
                try { await _modInventoryService.WriteSnapshotAsync(launchInventory); }
                catch (Exception ex) when (ex is IOException or UnauthorizedAccessException) { Log($"[Launcher] The mod snapshot was not written ({ex.Message})."); }
                if (modSyncCatalog == null) return;
                try { await ModSyncService.WriteListAsync(launchInventory, modSyncCatalog, message => Log("[Launcher] " + message)); }
                catch (Exception ex) when (ex is IOException or UnauthorizedAccessException) { Log($"[Launcher] ModSync: the mod list was not written ({ex.Message})."); }
            });

            // A next-launch choice is consumed only after a process actually starts.
            // Preserve a different choice made while this launch was preparing.
            if (!string.IsNullOrEmpty(requestedLaunchOverride)
                && string.Equals(_launchAccountOverride, requestedLaunchOverride, StringComparison.OrdinalIgnoreCase)
                && string.Equals(selectedUser, requestedLaunchOverride, StringComparison.OrdinalIgnoreCase))
            {
                _launchAccountOverride = "";
                PopulateLaunchSelector(GetAccountSummaries().Select(account => account.username).ToList());
            }

            // Until the game window appears: the exit then says "Launch cancelled" (OnGameExitedAsync), not a crash.
            startupSplash.CancelRequested += () =>
            {
                Log("[Launcher] Launch cancelled while the game was starting; stopping it.");
                GameSession.Cancel(process);
            };
            startupSplash.Show();
            _ = WatchForGameWindowAsync(process, startupSplash, gameDirectory);

            lock (sessionMessages) StatusText.Text = sessionMessages.Count > 0 ? "Game running. " + string.Join(" ", sessionMessages) : "Game running.";
            GameLaunchOverlay.IsVisible = false;

            // Hide to tray after launch, unless the user wants the launcher to stay open.
            if (settings.CloseToTray && !settings.KeepLauncherOpen)
                this.Hide();
        }
        catch (Exception ex) when (token.IsCancellationRequested)
        {
            // Whatever a step threw once Cancel was pressed (often its OperationCanceledException) ends the launch quietly.
            StatusText.Text = "Launch cancelled.";
            Log(ex is OperationCanceledException ? "[Launcher] Launch cancelled." : $"[Launcher] Launch cancelled ({ex.Message}).");
        }
        catch (Exception ex)
        {
            StatusText.Text = "Launch failed: " + ex.Message;
            Log($"[Launch ERROR] {ex.Message}");
            throw;
        }
        finally
        {
            _launchCts = null;
            _launching = false;
            if (!gameStarted) DiscordPresence.Launching(null);
            GameLaunchOverlay.IsVisible = false;
            LaunchButton.IsEnabled = true;
            RenderModsInventory();
        }
    }

    /// <summary>OptiFinePackRendererSelector's items, in order.</summary>
    private static readonly string[] OptiFinePackRenderers = { OptiFinePacks.Auto, OptiFinePacks.AlwaysIonium, OptiFinePacks.AlwaysOptiFine };

    /// <summary>
    /// Installs the pinned pack. When the requested mods cannot load together (typically a library switched off while a mod
    /// that needs it stays on), it offers the coherent fixes from the dependency planner: disable the mods that need it, or
    /// switch the library back on. The choice is saved and the install tried once more. False: cancelled (status says why).
    /// </summary>
    private async Task<bool> InstallClientModsAsync(string gameDirectory, string minecraftVersion, CancellationToken token,
        string? optiFinePackRenderer = null)
    {
        // The launch overlay shows it too, or a long download looks like the step before it hanging.
        Action<string> status = message => Dispatcher.UIThread.Post(() => StatusText.Text = GameLaunchStatusText.Text = message);
        try
        {
            PackNotice(await ClientModInstaller.InstallAsync(AppContext.BaseDirectory, gameDirectory, minecraftVersion, status, token,
                optiFinePackRenderer: optiFinePackRenderer));
            return true;
        }
        catch (ClientModDependencyException problem)
        {
            Log($"[Mods] {problem.Message}");
            var inventory = await _modInventoryService.BuildAsync(AppContext.BaseDirectory, gameDirectory, minecraftVersion, token);
            var (disable, enable) = _modStateService.DependencyFixes(inventory, problem);
            var fixes = new List<(string Text, ModTogglePlan Plan, bool Danger)>();
            if (disable != null) fixes.Add(("Disable " + ModNames(inventory, disable.TargetIds.Concat(disable.AlsoDisable)), disable, true));
            if (enable != null) fixes.Add(("Re-enable " + ModNames(inventory, enable.TargetIds.Concat(enable.AlsoEnable)), enable, false));
            if (fixes.Count == 0) throw; // nothing coherent to offer: the message names each problem and its fix
            var message = problem.Message + "\n\nChoose a fix; it is saved for this profile and the launch continues."
                + string.Concat(fixes.Where(f => f.Plan.Warnings.Count > 0).Select(f => $"\n\n{f.Text}: {string.Join(" ", f.Plan.Warnings)}"));
            int picked = await ShowLadsChoiceAsync("Mods cannot load together", message, fixes.Select(f => (f.Text, f.Danger, true)).ToList());
            if (picked < 0)
            {
                StatusText.Text = "Launch cancelled. " + problem.Message;
                Log("[Launcher] Launch cancelled at the mod dependency prompt.");
                return false;
            }
            var result = await _modStateService.ApplyAsync(gameDirectory, inventory, fixes[picked].Plan, token);
            if (!result.Success) throw new InvalidOperationException(result.Message);
            Log($"[Mods] {fixes[picked].Text}: {result.Message}");
            // Once: a second failure ends the launch with its own message. (The Mods page reloads when the launch is over.)
            PackNotice(await ClientModInstaller.InstallAsync(AppContext.BaseDirectory, gameDirectory, minecraftVersion, status, token,
                optiFinePackRenderer: optiFinePackRenderer));
            return true;
        }

        // 1.8.9: a resource pack with OptiFine features Ionium lacks (CTM, custom sky...) renders through OptiFine this launch.
        void PackNotice(string? notice)
        {
            if (notice == null) return;
            Log($"[Renderer] {notice} (Settings > General > Graphics: 1.8.9 renderer for OptiFine-feature packs).");
            Dispatcher.UIThread.Post(() => NotificationService.Notify("1.8.9 renderer", notice));
        }
    }

    /// <summary>Browse install/update of a mod: downloaded next to Mods, then placed by UserModFiles, which replaces only
    /// your own copy of the same Fabric id (read from the download), refuses pack/LadsCore mods and never overwrites.</summary>
    private async Task<string?> InstallBrowsedModAsync(ModSearchItem item, string downloadUrl, string fileName, string? sha512, string? sha1, IProgress<double> progress)
    {
        var (gameDirectory, version) = ModsTarget();
        var temp = await DownloadToModCacheAsync(downloadUrl, gameDirectory, sha512, progress, sha1);
        try
        {
            // A launch or another Mods change that started during the download is writing to Mods right now.
            if (_launching || _modsBusy)
                throw new InvalidOperationException("A launch or another mod change started during the download, so nothing was installed. Install it again when it has finished.");
            // Held until the jar is placed, so a launch cannot start its installers in between (LaunchGame checks it).
            _modsBusy = true;
            try
            {
                var inventory = await _modInventoryService.BuildAsync(AppContext.BaseDirectory, gameDirectory, version);
                var path = await Task.Run(() => UserModFiles.Install(inventory, temp, fileName));
                Log($"[Installer] Installed {item.Name} as '{path}'");
                ContentFavorites.Shared.NoteFile(FavoriteItem.Project(ContentKind.Mod, item), path);
                ModsStatus($"Installed {item.Name} as {Path.GetFileName(path)}.");
            }
            finally { _modsBusy = false; }
        }
        finally
        {
            if (File.Exists(temp)) File.Delete(temp);
        }
        await AfterModsChangedAsync();
        return null;
    }

    /// <summary>
    /// After a game exits (GameSession already removed its marker and reconciled the server list): settings back to the
    /// shared copy and the 1.21.x screenshot copy off the UI thread, then the account request, window and crash handling.
    /// Every failure ends up in the status line and the log.
    /// </summary>
    private async Task OnGameExitedAsync(Process process, TheLadsLauncher.Models.LauncherProfile profile, string gameDirectory, List<string> sessionMessages)
    {
        var notes = new List<string>();
        lock (sessionMessages) notes.AddRange(sessionMessages);
        try
        {
            await _profileService.SyncProfileToSharedAsync(profile, reconcileServerList: false);
        }
        catch (Exception ex)
        {
            notes.Add($"Game settings (options.txt) were not synced back: {ex.Message}");
        }
        if (settings.SyncScreenshotsToGlobal)
        {
            var error = await Task.Run(() => SyncScreenshotsToGlobal(gameDirectory));
            if (error != null) notes.Add(error);
        }
        try
        {
            if (process.HasExited && process.ExitCode == 0)
            {
                await Task.Run(() => StartupBoost.PromoteToSharedSeed(_pathService.BaseDirectory, gameDirectory, profile.MinecraftVersion, settings, Log));
            }
        }
        catch { }
        await Dispatcher.UIThread.InvokeAsync(() =>
        {
            _runningProcesses.Remove(process); UpdateAnimationTimers();
            DiscordPresence.GameRunning(_runningProcesses.Count > 0);
            ApplyNextAccountRequest(gameDirectory);
            // Cancelled from the startup splash: killed on purpose, so no crash report or auto-relaunch.
            bool cancelled = GameSession.WasCancelled(process);
            bool relaunchRequested = ApplyNextVersionRequest(gameDirectory);
            bool rendererRelaunch = !relaunchRequested && !cancelled && ApplyRendererRelaunch(gameDirectory, profile);
            relaunchRequested |= rendererRelaunch;
            bool modSyncRelaunch = !relaunchRequested && !cancelled && ApplyModSyncRelaunch(gameDirectory, profile);
            relaunchRequested |= modSyncRelaunch;
            bool updateRelaunch = !relaunchRequested && !cancelled && ApplyUpdateRelaunch(gameDirectory, profile);
            relaunchRequested |= updateRelaunch;
            int exitCode = 0;
            try { exitCode = process.ExitCode; }
            catch (InvalidOperationException ex) { Log($"[Launcher] Could not read the game's exit code: {ex.Message}"); }
            var gameStarted = GameStart(process);
            if (exitCode != 0 && !CrashReporter.IsRealCrash(gameDirectory, exitCode, gameStarted, AutoRelaunchPolicy.CalculateUptime(gameStarted), TimeSpan.FromSeconds(20)))
            {
                Log($"[Launcher] Game exited with code {exitCode} but left no crash evidence: treated as the player closing it.");
                exitCode = 0;
            }

            // Re-show the launcher when the game closes, unless the user opted out (a cancel always shows it).
            if ((!settings.KeepClosedOnExit || cancelled) && !relaunchRequested)
            {
                this.Show();
                this.WindowState = WindowState.Normal;
            }
            DownloadSpeedText.Text = "0 MB/s";
            foreach (var note in notes) Log($"[Launcher] {note}");
            string suffix = notes.Count > 0 ? " " + string.Join(" ", notes) : "";

            if (cancelled)
            {
                StatusText.Text = "Launch cancelled." + suffix;
                Log("[Launcher] The game was stopped before its window appeared (launch cancelled).");
            }
            else if (relaunchRequested)
            {
                // The player closed it from the Switch Versions screen or the shader toggle: the new launch reports from here.
                Log(rendererRelaunch ? "[Launcher] The game closed to switch renderer." : modSyncRelaunch ? "[Launcher] The game closed to start a friend's world as its own modpack."
                    : updateRelaunch ? "[Launcher] The game closed through its Update button." : "[Launcher] The game closed to switch versions.");
            }
            else if (exitCode != 0)
            {
                StatusText.Text = $"Game crashed! (exit code: {exitCode}){suffix}";
                Log($"[Launcher] Game exited with code {exitCode}");
                var policy = GetRelaunchPolicy(profile.Id);
                var uptime = AutoRelaunchPolicy.CalculateUptime(GameStart(process));
                string relaunchReason = "Auto-relaunch disabled in settings.";
                bool canRelaunch = settings.AutoRelaunchOnCrash && policy.ShouldRelaunch(uptime, cancelled, DateTimeOffset.UtcNow, out relaunchReason);
                Log($"[Crash Detection] {relaunchReason}");
                HandleCrashDetection(gameDirectory, canRelaunch, relaunchReason, profile);
                if (settings.SendCrashReports && string.IsNullOrEmpty(profile.PackwizUrl) && policy.ShouldSendCrashReport(DateTimeOffset.UtcNow))
                    _ = SendCrashReportAsync(gameDirectory, GameWorkingDirectory(process), profile.MinecraftVersion, exitCode);
            }
            else
            {
                StatusText.Text = "Game exited normally." + suffix;
                Log("[Launcher] Game exited normally.");
                // Lads Crash Catcher kept the game running after a crash: its reports from this session go out as a crash's would.
                if (settings.SendCrashReports && string.IsNullOrEmpty(profile.PackwizUrl) && GameStart(process) is { } started)
                    foreach (var report in CrashReporter.CaughtReports(gameDirectory, started))
                        _ = SendCrashReportAsync(gameDirectory, GameWorkingDirectory(process), profile.MinecraftVersion, exitCode, report);
            }
        });
    }

    /// <summary>The working directory the game was started in; null for a game this launcher adopted (Windows does not say, and StartInfo throws).</summary>
    private static string? GameWorkingDirectory(Process process)
    {
        try { return process.StartInfo.WorkingDirectory; }
        catch (InvalidOperationException) { return null; }
    }

    /// <summary>When the game process started, or null when Windows no longer says.</summary>
    private static DateTime? GameStart(Process process)
    {
        try { return process.StartTime; }
        catch (Exception ex) when (ex is InvalidOperationException or System.ComponentModel.Win32Exception or NotSupportedException) { return null; }
    }

    /// <summary>
    /// After any game (a profile, Zero SMP, a modpack) has exited from <paramref name="gameDirectory"/>: when it asked for another
    /// account, applies the account switch so the next launch uses it. Runs on the UI thread.
    /// </summary>
    internal bool ApplyNextAccountRequest(string gameDirectory)
    {
        try
        {
            if (AccountSwitch.Apply(gameDirectory, GetAccountSummaries(), settings, Log, IsDevOfflineAllowed) is not { } account)
                return false;

            _launchAccountOverride = account.username;
            LoadAccounts();
            return true;
        }
        catch (Exception ex)
        {
            Log($"[Accounts] Could not apply account switch: {ex.Message}");
            return false;
        }
    }

    private void PrepareAccountSwitch(string gameDirectory)
    {
        try { AccountSwitch.Prepare(gameDirectory); }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
        {
            Log($"[Launcher] Could not prepare {AccountSwitch.RequestFile}: {ex.Message}");
        }
    }

    /// <summary>Tells the game in <paramref name="gameDirectory"/> which update is ready (none: no Update button on its title screen).</summary>
    private void WriteInGameUpdate(string gameDirectory, bool starting)
    {
        try
        {
            if (starting) InGameUpdate.Prepare(gameDirectory, _readyUpdateVersion);
            else InGameUpdate.Notify(gameDirectory, _readyUpdateVersion);
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
        {
            Log($"[Launcher] Could not write {InGameUpdate.NoticeFile}: {ex.Message}");
        }
    }

    /// <summary>
    /// After a profile's game has exited from <paramref name="gameDirectory"/>: when it closed through its title screen's Update
    /// button, installs the waiting update, and the updated launcher starts that profile again (<see cref="InGameUpdate.PlayArg"/>).
    /// When the update cannot be installed (another game still runs, or it is no longer ready) the profile starts again without it.
    /// Runs on the UI thread. True: the update or a launch is on its way.
    /// </summary>
    private bool ApplyUpdateRelaunch(string gameDirectory, TheLadsLauncher.Models.LauncherProfile profile)
    {
        if (!InGameUpdate.TakeRequest(gameDirectory)) return false;
        StatusText.Text = "Updating The Lads Client...";
        _ = Dispatcher.UIThread.InvokeAsync(async () =>
        {
            await Task.Delay(500);
            // What the launcher does at every game exit (settings and shared content sync) finishes first; another running game never does.
            for (int i = 0; i < 60 && UpdateBlocked() && !GameProcesses().Any(IsGameRunning); i++) await Task.Delay(500);
            if (_windowClosed) return;
            this.Show();   // the installing screen, which the update bridge then holds until the new launcher is up
            this.WindowState = WindowState.Normal;
            _playAfterUpdate = profile.Id;
            if (_autoUpdater.InstallNow(UpdateBlocked, ReportUpdate)) return;
            _playAfterUpdate = null;
            LauncherStartupOverlay.IsVisible = false;
            UpdateBridge.SignalLauncherShown();
            Log("[Launcher] The update could not be installed now; starting the game again without it.");
            await StartLaunchAsync(afterVersionSwitch: true, profileId: profile.Id);
        });
        return true;
    }

    private void PrepareVersionSwitch(string gameDirectory, string currentVersion)
    {
        try { VersionSwitch.Prepare(gameDirectory, currentVersion); }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
        {
            Log($"[Launcher] Could not write {VersionSwitch.VersionsFile}: {ex.Message}");
        }
    }

    /// <summary>
    /// After any game (a profile, Zero SMP, a modpack) has exited from <paramref name="gameDirectory"/>: when it was closed from
    /// the in-game Switch Versions screen, makes the chosen version's profile the active one and starts it. Runs on the UI thread.
    /// True: a launch of the chosen version is on its way.
    /// </summary>
    internal bool ApplyNextVersionRequest(string gameDirectory)
    {
        try
        {
            if (VersionSwitch.Apply(gameDirectory, _profileService, Log, out string? joinServer) is not { } targetProfile) return false;
            ApplyProfile(targetProfile, true);
            PopulateLaunchProfileSelector();
            LoadProfilesUI();
            Log($"[Launcher] Switched active profile to: {targetProfile.Name} ({targetProfile.MinecraftVersion}). Auto-relaunching...");
            StatusText.Text = $"Switching to Lads Client {targetProfile.MinecraftVersion}...";

            _ = Dispatcher.UIThread.InvokeAsync(async () =>
            {
                await Task.Delay(500);
                // The game asked to be joined again (a wrong-version player moved off the Lads Network): back onto that server.
                await StartLaunchAsync(afterVersionSwitch: true, relaunch: joinServer == null ? null : new GraphicsRenderer.Relaunch("Network", null, joinServer));
            });
            return true;
        }
        catch (Exception ex)
        {
            Log($"[Launcher] Could not apply version switch: {ex.Message}");
            return false;
        }
    }

    /// <summary>
    /// After a profile's game has exited from <paramref name="gameDirectory"/>: when it closed itself to switch renderer (the in-game
    /// shader toggle), starts that profile again, in the world or on the server it was in. Runs on the UI thread. True: on its way.
    /// </summary>
    private bool ApplyRendererRelaunch(string gameDirectory, TheLadsLauncher.Models.LauncherProfile profile)
    {
        if (GraphicsRenderer.TakeRelaunch(gameDirectory, message => Log("[Launcher] " + message)) is not { } relaunch) return false;
        if (!string.Equals(_profileService.GetActiveProfile().Id, profile.Id, StringComparison.OrdinalIgnoreCase))
        {
            _profileService.SetActiveProfile(profile.Id); // another profile was picked while it ran: the same one starts again
            ApplyProfile(_profileService.GetActiveProfile(), true);
            PopulateLaunchProfileSelector();
            LoadProfilesUI();
        }
        bool vulkan = GraphicsRenderer.SupportsVulkan(profile.MinecraftVersion);
        StatusText.Text = relaunch.Reason == "shaders-on" ? "Restarting Minecraft with shaders" + (vulkan ? " (OpenGL)..." : "...")
            : vulkan ? "Restarting Minecraft on Vulkan..." : "Restarting Minecraft with shaders off...";
        _ = Dispatcher.UIThread.InvokeAsync(async () =>
        {
            await Task.Delay(500);
            await StartLaunchAsync(afterVersionSwitch: true, relaunch);
        });
        return true;
    }

    /// <summary>
    /// After a profile's game has exited from <paramref name="gameDirectory"/>: when it closed itself to load a friend's mods
    /// (ModSync), makes (or refreshes) the modpack "&lt;world&gt; - &lt;owner&gt;" with this profile's mods and settings plus the host's
    /// checked jars, and starts it from the Modpacks page; that game rejoins the host. Runs on the UI thread.
    /// </summary>
    private bool ApplyModSyncRelaunch(string gameDirectory, TheLadsLauncher.Models.LauncherProfile profile)
    {
        void ShowAfterGame()
        {
            if (settings.KeepClosedOnExit || IsVisible) return;
            Show();
            WindowState = WindowState.Normal;
        }
        if (ModSyncService.TakeRelaunch(gameDirectory, message => Log("[Launcher] " + message)) is not { } modSync) return false;
        if (string.IsNullOrWhiteSpace(profile.FabricVersion))
        {
            Log("[Launcher] ModSync: this profile has no Fabric Loader, so no modpack is made.");
            return false;
        }
        StatusText.Text = $"Making the modpack {ModSyncService.PackName(modSync)}...";
        // The launcher is hidden and the new game takes a while: without this splash nothing is on screen for up to a minute,
        // so it looked as if no restart happened (and a second launch from the launcher started the pack twice).
        var splash = new Views.GameStartupSplash { ReducedMotion = settings.ReducedMotion };
        splash.SetGameVersion(profile.MinecraftVersion);
        splash.SetStatus("Loading your friend's mods");
        splash.SetDetail($"Making {ModSyncService.PackName(modSync)}...");
        System.Diagnostics.Process? started = null;
        splash.CancelRequested += () => { if (started is { HasExited: false }) GameSession.Cancel(started); };
        splash.Show();
        _ = Dispatcher.UIThread.InvokeAsync(async () =>
        {
            try
            {
                string changes = "";
                var instance = await Task.Run(() => ModSyncService.BuildInstance(_pathService.BaseDirectory, modSync, gameDirectory,
                    profile.MinecraftVersion, profile.FabricVersion!, message =>
                    {
                        if (message.StartsWith("ModSync: " + ModSyncService.SummaryPrefix)) changes = " (" + message["ModSync: ".Length..].TrimEnd('.') + ")";
                        Log("[Launcher] " + message);
                    }));
                StatusText.Text = $"Starting {instance.Name}...{changes}";
                splash.SetDetail($"Starting {instance.Name}...{changes}");
                NavigateTo("Modpacks");
                bool ok = await ModpacksPage.PlayModSyncAsync(instance, modSync.Host);
                // The profile's game hid the launcher and its exit left it hidden for this launch: back when this game closes, as after
                // a profile's game, and at once when it did not start (the Modpacks page says why).
                if (!ok || ModpacksPage.RunningGame(instance.Id) is not { } game)
                {
                    splash.Close();
                    ShowForDialog();
                }
                else
                {
                    started = game;
                    _ = WatchForGameWindowAsync(game, splash, instance.GameDirectory);
                    game.Exited += (_, _) => Dispatcher.UIThread.Post(ShowAfterGame);
                    if (game.HasExited) ShowAfterGame();
                }
            }
            catch (Exception ex) // any failure: this runs unobserved, so an unlisted exception type would end it without a word and nothing would start
            {
                Log($"[Launcher] ModSync: the modpack could not be made or started ({ex}).");
                StatusText.Text = "Could not make the modpack for your friend's world.";
                try { splash.Close(); } catch { }
                ShowForDialog();
            }
        });
        return true;
    }

    // Keeps the startup splash visible until the game window actually exists
    // (the mod's early window makes that fast), then closes it.
    private async Task WatchForGameWindowAsync(System.Diagnostics.Process process, Views.GameStartupSplash splash, string gameDirectory)
    {
        try
        {
            var sw = System.Diagnostics.Stopwatch.StartNew();
            var launchUtc = DateTime.UtcNow.AddSeconds(-2);
            string latestLogPath = Path.Combine(gameDirectory, "logs", "latest.log");
            long logOffset = 0;
            bool logInitialized = false;

            while (sw.Elapsed < TimeSpan.FromSeconds(120))
            {
                if (process.HasExited)
                {
                    Log("[Launcher] Game exited before its window appeared.");
                    splash.SetStatus("Minecraft stopped before opening");
                    splash.SetDetail("Check the launcher logs or crash report for details.");
                    break;
                }
                try
                {
                    process.Refresh();
                    if (process.MainWindowHandle != IntPtr.Zero)
                    {
                        Log($"[Launcher] Game window detected after {sw.Elapsed.TotalSeconds:F1}s.");
                        splash.SetStatus("Minecraft is ready to show");
                        splash.SetDetail("Opening game window...");
                        break;
                    }
                }
                catch { break; }

                // Also tail logs/latest.log in case the mod loader writes directly to the log file before stdout flushes.
                try
                {
                    var fi = new FileInfo(latestLogPath);
                    if (fi.Exists && fi.LastWriteTimeUtc >= launchUtc)
                    {
                        if (!logInitialized || fi.Length < logOffset)
                        {
                            logOffset = Math.Max(0, fi.Length - 8192);
                            logInitialized = true;
                        }
                        if (fi.Length > logOffset)
                        {
                            using var fs = new FileStream(latestLogPath, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete);
                            fs.Seek(logOffset, SeekOrigin.Begin);
                            using var sr = new StreamReader(fs);
                            string? line;
                            while ((line = await sr.ReadLineAsync()) != null)
                            {
                                splash.ReportOutputLine(line);
                            }
                            logOffset = fs.Position;
                        }
                    }
                }
                catch { }

                splash.UpdateElapsedFallback(sw.Elapsed.TotalSeconds);
                await Task.Delay(450);
            }
        }
        catch { }

        // Small grace period so the game's first (black) frame is on screen
        // before the splash disappears.
        await Task.Delay(500);
        DiscordPresence.Launching(null);
        Dispatcher.UIThread.Post(() => { try { splash.Close(); } catch { } });
    }

    // Resolve only the explicitly selected profile's exact version.
    private string ResolveLaunchVersionId() => GameVersionPolicy.ResolveVersionId(_profileService.GetActiveProfile());

    // ═══════════════════════════════════════
    //  CRASH DETECTION
    // ═══════════════════════════════════════

    /// <summary>
    /// 1.21.x saves screenshots in the profile; copy them to the shared screenshots folder (26.x writes there directly).
    /// Runs off the UI thread; returns the error to show, or null.
    /// </summary>
    private string? SyncScreenshotsToGlobal(string gameDirectory)
    {
        try
        {
            string instanceScreenshots = Path.Combine(gameDirectory, "screenshots");
            string globalScreenshots = SharedContentService.Instance.ScreenshotsDirectory;

            if (!Directory.Exists(instanceScreenshots)) return null;
            Directory.CreateDirectory(globalScreenshots);

            int count = 0;
            foreach (string src in Directory.GetFiles(instanceScreenshots))
            {
                string dst = Path.Combine(globalScreenshots, Path.GetFileName(src));
                if (!File.Exists(dst) || File.GetLastWriteTime(src) > File.GetLastWriteTime(dst))
                {
                    File.Copy(src, dst, overwrite: true);
                    count++;
                }
            }
            if (count > 0)
                Log($"[Sync] Copied {count} screenshot(s) to the shared screenshots folder '{globalScreenshots}'.");
            return null;
        }
        catch (Exception ex)
        {
            Log($"[Sync] Screenshots copy failed: {ex.Message}");
            return $"Screenshots were not copied to the shared screenshots folder: {ex.Message}";
        }
    }

    private async Task SendCrashReportAsync(string gameDirectory, string? workingDirectory, string minecraftVersion, object exitCode, string? caughtReport = null, DateTime? since = null)
    {
        string? error = await Task.Run(() => CrashReporter.SendAsync(gameDirectory, workingDirectory, minecraftVersion, exitCode, caughtReport, since));
        await Dispatcher.UIThread.InvokeAsync(() => Log(error == null ? "[Crash] Crash report sent to the Lads team." : $"[Crash] Crash report not sent: {error}"));
    }

    private void HandleCrashDetection(string gameDirectory, bool allowAutoRelaunch = false, string? loopGuardReason = null, Models.LauncherProfile? crashedProfile = null)
    {
        try
        {
            string crashDir = Path.Combine(gameDirectory, "crash-reports");
            string latestLog = Path.Combine(gameDirectory, "logs", "latest.log");

            if (File.Exists(latestLog))
            {
                string logContent = File.ReadAllText(latestLog);
                var ipMatch = System.Text.RegularExpressions.Regex.Match(logContent, @"Connecting to ([a-zA-Z0-9\.\-_]+), (\d+)");
                if (ipMatch.Success)
                {
                    settings.LastServerIp = ipMatch.Groups[1].Value;
                    settings.LastServerPort = int.Parse(ipMatch.Groups[2].Value);
                    settings.Save();
                }
            }

            string crashInfo = "The game has crashed.";
            string? crashFile = null;

            if (Directory.Exists(crashDir))
            {
                var latestCrash = Directory.GetFiles(crashDir, "*.txt")
                    .OrderByDescending(File.GetLastWriteTime)
                    .FirstOrDefault();

                if (latestCrash != null && (DateTime.Now - File.GetLastWriteTime(latestCrash)).TotalMinutes < 2)
                {
                    crashFile = latestCrash;
                    var allLines = File.ReadAllLines(latestCrash);
                    var lines = allLines.Take(20).ToArray();
                    var descLine = lines.FirstOrDefault(l => l.Contains("Description:"));
                    var causeLine = allLines.FirstOrDefault(l => l.Contains("Caused by:"));

                    if (descLine != null)
                        crashInfo = descLine.Trim();
                    if (causeLine != null)
                        crashInfo += "\n" + causeLine.Trim();

                    // Include mixin/mod detail lines so the culprit is visible in the dialog
                    var detailLines = allLines
                        .Where(l => l.Contains("Mixin", StringComparison.OrdinalIgnoreCase)
                                 || l.Contains("from mod")
                                 || l.Contains("InjectionError")
                                 || l.Contains("Critical injection failure"))
                        .Select(l => l.Trim())
                        .Distinct()
                        .Take(8)
                        .ToList();
                    if (detailLines.Count > 0)
                        crashInfo += "\n" + string.Join("\n", detailLines);
                }
            }

            if (File.Exists(latestLog))
            {
                var logContent = File.ReadAllText(latestLog);
                if (logContent.Contains("Incompatible mods found"))
                {
                    crashInfo = "Incompatible mods detected! Check the Mods page to disable conflicting mods.";
                }
                else if (logContent.Contains("MixinApplyError") || logContent.Contains("MixinTransformerError"))
                {
                    crashInfo = "A mod's mixin failed to apply (MixinTransformerError). A mod is incompatible with this Minecraft version.";
                }
            }

            // The launch that crashed ran on Vulkan: suggest OpenGL, never switch for the user.
            string rendererHint = GraphicsRenderer.ReadState(gameDirectory)?.Vulkan == true ? GraphicsRenderer.VulkanCrashHint : "";
            if (rendererHint.Length > 0) crashInfo += "\n" + rendererHint;
            Log($"[Crash] {crashInfo}");

            // AutoFixCrashes removed by user request (inert setting retained for settings.json compatibility)

            if (settings.AutoRelaunchOnCrash)
            {
                if (allowAutoRelaunch)
                {
                    Log("[Crash Detection] Auto-relaunching due to AutoRelaunchOnCrash setting.");
                    StatusText.Text = ("Auto-relaunching after crash... " + rendererHint).TrimEnd();
                    _ = LaunchGame(relaunchProfileId: crashedProfile?.Id, isCrashRelaunch: true);
                    return;
                }
                else
                {
                    Log($"[Crash Detection] Auto-relaunch skipped: {loopGuardReason}");
                    StatusText.Text = $"Auto-relaunch stopped: {loopGuardReason}";
                    if (!string.IsNullOrEmpty(loopGuardReason))
                        crashInfo += "\n\n⚠️ " + loopGuardReason;
                }
            }

            ShowCrashDialog(crashInfo, crashFile);
        }
        catch (Exception ex)
        {
            Log($"[Crash Detection ERROR] {ex.Message}");
        }
    }

    private async void ShowCrashDialog(string crashInfo, string? crashFile)
    {
        var window = new Window
        {
            Title = "Game Crashed",
            Width = 550, Height = 276,
            WindowStartupLocation = WindowStartupLocation.CenterOwner,
            Background = new SolidColorBrush(Color.Parse("#17181B")),
            CanResize = false
        };

        var panel = new StackPanel { Margin = new Thickness(16), Spacing = 12 };

        panel.Children.Add(new TextBlock
        {
            Text = "💥 Game Crashed",
            Foreground = new SolidColorBrush(Color.Parse("#E27676")),
            FontSize = 18,
            FontWeight = FontWeight.Bold
        });

        panel.Children.Add(new TextBox
        {
            Text = crashInfo,
            IsReadOnly = true,
            TextWrapping = TextWrapping.Wrap,
            MaxHeight = 120,
            Background = new SolidColorBrush(Color.Parse("#202125")),
            Foreground = new SolidColorBrush(Color.Parse("#CCCCCC")),
            FontSize = 13,
            BorderBrush = new SolidColorBrush(Color.Parse("#3A3B42"))
        });

        var buttonRow = new StackPanel { Orientation = Avalonia.Layout.Orientation.Horizontal, Spacing = 8 };

        var relaunchBtn = new Button
        {
            Content = "Relaunch",
            Background = new SolidColorBrush(Color.Parse("#C44343")),
            Foreground = Brushes.White,
            FontWeight = FontWeight.Bold,
            Height = 32, Width = 120,
            HorizontalContentAlignment = Avalonia.Layout.HorizontalAlignment.Center,
            CornerRadius = new CornerRadius(8)
        };
        Ico.SetName(relaunchBtn, "refresh");
        relaunchBtn.Click += async (s, e) =>
        {
            try
            {
                window.Close();
                await LaunchGame();
            }
            catch (Exception ex)
            {
                Log($"[Relaunch ERROR] {ex.Message}");
                StatusText.Text = "Relaunch failed: " + ex.Message;
            }
        };
        buttonRow.Children.Add(relaunchBtn);

        if (crashFile != null)
        {
            var openBtn = new Button
            {
                Content = "Open Report",
                Background = new SolidColorBrush(Color.Parse("#303137")),
                Foreground = new SolidColorBrush(Color.Parse("#AAAAAA")),
                Height = 32, Width = 120,
                HorizontalContentAlignment = Avalonia.Layout.HorizontalAlignment.Center,
                CornerRadius = new CornerRadius(8)
            };
            Ico.SetName(openBtn, "document");
            openBtn.Click += (s, e) =>
            {
                try { Process.Start(new ProcessStartInfo(crashFile) { UseShellExecute = true }); }
                catch (Exception ex) when (ex is IOException or UnauthorizedAccessException or System.ComponentModel.Win32Exception or InvalidOperationException)
                {
                    Log($"[Crash Detection] Could not open the crash report '{crashFile}': {ex.Message}");
                    StatusText.Text = $"Could not open the crash report: {ex.Message}";
                }
            };
            buttonRow.Children.Add(openBtn);
        }

        var modsBtn = new Button
        {
            Content = "View Mods",
            Background = new SolidColorBrush(Color.Parse("#303137")),
            Foreground = new SolidColorBrush(Color.Parse("#AAAAAA")),
            Height = 32, Width = 120,
            HorizontalContentAlignment = Avalonia.Layout.HorizontalAlignment.Center,
            CornerRadius = new CornerRadius(8)
        };
        Ico.SetName(modsBtn, "puzzle-piece");
        modsBtn.Click += (s, e) => { window.Close(); ReloadModsInventory(); NavigateTo("Mods"); };
        buttonRow.Children.Add(modsBtn);

        panel.Children.Add(buttonRow);
        window.Content = panel;
        try
        {
            ShowForDialog(); // hidden to the tray after the launch, and kept closed on exit: the dialog still has to be seen
            await window.ShowDialog(this);
        }
        catch (InvalidOperationException ex)
        {
            Log($"[Crash Detection ERROR] Could not show the crash dialog: {ex.Message}");
        }
    }

    // ═══════════════════════════════════════
    //  PACKWIZ
    // ═══════════════════════════════════════

    private async Task RunPackwizInstaller(TheLadsLauncher.Models.LauncherProfile profile, string javaPath, CancellationToken token)
    {
        if (string.IsNullOrWhiteSpace(profile.PackwizUrl)) return;
        string bootstrap = Path.Combine(AppContext.BaseDirectory, "packwiz-installer-bootstrap.jar");
        if (!File.Exists(bootstrap)) bootstrap = Path.Combine(_pathService.BinDirectory, "packwiz-installer-bootstrap.jar");
        if (!File.Exists(bootstrap))
            throw new FileNotFoundException("This profile uses Packwiz, but its installer is missing. Install the bootstrap or clear this profile's Packwiz URL.");
        // packwiz-installer writes, replaces and deletes its files through the shared-folder links, i.e. in the worlds and packs
        // every version uses. A pack that manages files there is not run.
        var linked = SharedContentService.Instance.GetStatus(_pathService.GetProfileDirectory(profile))
            .Where(s => s.State is not (SharedFolderState.SeparateFolder or SharedFolderState.NotCreated)).Select(s => s.Name).ToList();
        IReadOnlyList<string> shared = Array.Empty<string>(), ladsFiles;
        try
        {
            if (linked.Count > 0) shared = await PackwizIndex.FilesInFoldersAsync(profile.PackwizUrl, linked, _httpClient, token);
            ladsFiles = await PackwizIndex.LadsStateFilesAsync(profile.PackwizUrl, _httpClient, token);
        }
        catch (Exception ex) when (ex is HttpRequestException or IOException or UnauthorizedAccessException or UriFormatException or TaskCanceledException)
        {
            throw new InvalidOperationException($"Could not read this profile's Packwiz pack '{profile.PackwizUrl}' ({ex.Message}). Check its Packwiz URL and connection.", ex);
        }
        if (shared.Count > 0)
            throw new InvalidOperationException($"This profile's Packwiz pack manages files in the folders every version shares " +
                $"({string.Join(", ", shared.Take(5))}{(shared.Count > 5 ? $" and {shared.Count - 5} more" : "")}). Packwiz would replace or delete " +
                "them for every version, so it was not run. Remove those files from the pack, or clear this profile's Packwiz URL in Profiles.");
        // A pack may not write Lads' own state files (server_bypasses.json would switch the anti-ban server rules off).
        if (ladsFiles.Count > 0)
            throw new InvalidOperationException($"This profile's Packwiz pack writes Lads' own settings files " +
                $"({string.Join(", ", ladsFiles.Take(5))}{(ladsFiles.Count > 5 ? $" and {ladsFiles.Count - 5} more" : "")}), which only the player may change, " +
                "so it was not run. Remove those files from the pack, or clear this profile's Packwiz URL in Profiles.");
        using var process = new Process();
        process.StartInfo = new ProcessStartInfo(javaPath)
        {
            WorkingDirectory = settings.InstancePath,
            UseShellExecute = false,
            CreateNoWindow = true,
            RedirectStandardOutput = true,
            RedirectStandardError = true
        };
        foreach (string argument in new[] { "-jar", bootstrap, "--no-gui", profile.PackwizUrl })
            process.StartInfo.ArgumentList.Add(argument);
        process.Start();
        // Cancelling the launch stops packwiz-installer and what it started; the next launch updates the profile again.
        using var stop = token.Register(() => { try { process.Kill(entireProcessTree: true); } catch { } });
        Task output = process.StandardOutput.ReadToEndAsync();
        Task error = process.StandardError.ReadToEndAsync();
        await Task.WhenAll(output, error, process.WaitForExitAsync());
        token.ThrowIfCancellationRequested();
        if (process.ExitCode != 0) throw new InvalidOperationException($"Packwiz could not update this profile (exit {process.ExitCode}). Check its Packwiz URL and connection.");
        Log("[Packwiz] Profile update complete.");
    }

    private async Task PatchModAccessWideners()
    {
        string modsDir = Path.Combine(settings.InstancePath, "mods");
        if (!Directory.Exists(modsDir)) return;

        await Task.Run(() =>
        {
            foreach (string jarPath in Directory.GetFiles(modsDir, "*.jar"))
            {
                try
                {
                    if (PatchJarRecursive(jarPath))
                        Log($"[AW-Patch] Patched {Path.GetFileName(jarPath)}");
                }
                catch (Exception ex)
                {
                    Log($"[AW-Patch] Skipped {Path.GetFileName(jarPath)}: {ex.Message}");
                    try { File.Delete(jarPath + ".aw_patch.tmp"); } catch { }
                }
            }
        });
    }

    // Returns true if any patching was done. Handles JIJ (Jar-in-Jar) nested jars recursively.
    private bool PatchJarRecursive(string jarPath)
    {
        var rootPatches = new List<(string fullName, string patched)>();
        var jijPatches = new List<(string fullName, byte[] patchedBytes)>();

        using (var zip = System.IO.Compression.ZipFile.OpenRead(jarPath))
        {
            foreach (var entry in zip.Entries)
            {
                string n = entry.Name.ToLowerInvariant();
                if (n.EndsWith(".accesswidener") || n.EndsWith(".classtweaker") || n.EndsWith(".aw") || n.EndsWith(".ct"))
                {
                    string content;
                    using (var s = entry.Open()) using (var r = new System.IO.StreamReader(s)) content = r.ReadToEnd();
                    if (content.Contains("official"))
                        rootPatches.Add((entry.FullName, content.Replace("official", "intermediary")));
                }
                else if (entry.FullName.StartsWith("META-INF/jars/") && n.EndsWith(".jar"))
                {
                    byte[] nestedBytes;
                    using (var s = entry.Open()) using (var ms = new System.IO.MemoryStream())
                    { s.CopyTo(ms); nestedBytes = ms.ToArray(); }
                    string tmpNested = jarPath + "." + entry.Name + ".jij.tmp";
                    File.WriteAllBytes(tmpNested, nestedBytes);
                    bool nestedPatched = PatchJarRecursive(tmpNested);
                    if (nestedPatched) jijPatches.Add((entry.FullName, File.ReadAllBytes(tmpNested)));
                    File.Delete(tmpNested);
                }
            }
        }

        if (rootPatches.Count == 0 && jijPatches.Count == 0) return false;

        string tmp = jarPath + ".aw_patch.tmp";
        File.Copy(jarPath, tmp, true);
        using (var zip = System.IO.Compression.ZipFile.Open(tmp, System.IO.Compression.ZipArchiveMode.Update))
        {
            foreach (var (fullName, patched) in rootPatches)
            {
                zip.GetEntry(fullName)?.Delete();
                var ne = zip.CreateEntry(fullName, System.IO.Compression.CompressionLevel.Fastest);
                using var s = ne.Open(); using var w = new System.IO.StreamWriter(s); w.Write(patched);
            }
            foreach (var (fullName, bytes) in jijPatches)
            {
                zip.GetEntry(fullName)?.Delete();
                var ne = zip.CreateEntry(fullName, System.IO.Compression.CompressionLevel.NoCompression);
                using var s = ne.Open(); s.Write(bytes, 0, bytes.Length);
            }
        }
        File.Move(tmp, jarPath, true);
        return true;
    }

    // ═══════════════════════════════════════
    //  SYSTEM TRAY
    // ═══════════════════════════════════════

    private void SetupTrayIcon()
    {
        if (_trayIcon != null) return; // one icon per launcher process
        string iconPath = Path.Combine(AppDomain.CurrentDomain.BaseDirectory, "Assets", "icon.ico");
        _trayIcon = _liveTrayIcon = new TrayIcon
        {
            Icon = File.Exists(iconPath) ? new WindowIcon(iconPath) : this.Icon,
            ToolTipText = "The Lads Client",
            IsVisible = true
        };

        _trayIcon.Clicked += (s, e) => { this.Show(); this.WindowState = WindowState.Normal; this.Activate(); UpdateAnimationTimers(); };

        var showItem = new NativeMenuItem("Show Launcher");
        showItem.Click += (s, e) => { this.Show(); this.WindowState = WindowState.Normal; this.Activate(); UpdateAnimationTimers(); };

        var exitItem = new NativeMenuItem("Exit");
        exitItem.Click += (s, e) => { _exitReason = "Exit was chosen in the tray menu"; Close(); };

        var menu = new NativeMenu();
        menu.Items.Add(showItem);
        menu.Items.Add(exitItem);
        _trayIcon.Menu = menu;
    }

    private static TrayIcon? _liveTrayIcon;

    /// <summary>Takes the tray icon away. Windows keeps the icon of a process that ends without doing this until the mouse passes
    /// over it, so every exit path (window closed, process exit, a crash) calls it. Safe to call twice and from any thread.</summary>
    internal static void RemoveTrayIcon()
    {
        var tray = System.Threading.Interlocked.Exchange(ref _liveTrayIcon, null);
        if (tray == null) return;
        try { tray.IsVisible = false; tray.Dispose(); } catch (Exception) { }
    }
}

public class ParticleMeshControl : Avalonia.Controls.Control
{
    private readonly MainWindow _parent;

    public ParticleMeshControl(MainWindow parent)
    {
        _parent = parent;
        IsHitTestVisible = false;
    }

    public override void Render(DrawingContext context)
    {
        base.Render(context);
        _parent.DrawParticleMesh(context, Bounds.Width, Bounds.Height);
    }
}

public partial class MainWindow : Window
{
    private static readonly Dictionary<(Color, int), SolidColorBrush> _brushBucketCache = new();
    private static readonly Dictionary<(Color, int), Pen> _penBucketCache = new();

    private static SolidColorBrush GetCachedBrush(Color color, double opacity)
    {
        int bucket = Math.Clamp((int)Math.Round(opacity * 50.0), 0, 50);
        var key = (color, bucket);
        if (!_brushBucketCache.TryGetValue(key, out var brush))
        {
            brush = new SolidColorBrush(color, bucket / 50.0);
            _brushBucketCache[key] = brush;
        }
        return brush;
    }

    private static Pen GetCachedPen(Color color, double opacity)
    {
        int bucket = Math.Clamp((int)Math.Round(opacity * 50.0), 0, 50);
        var key = (color, bucket);
        if (!_penBucketCache.TryGetValue(key, out var pen))
        {
            pen = new Pen(GetCachedBrush(color, opacity), 1.0);
            _penBucketCache[key] = pen;
        }
        return pen;
    }

    private (string? Primary, string? Accent, Color PrimaryColor, Color AccentColor) _meshTheme;

    public void DrawParticleMesh(DrawingContext context, double width, double height)
    {
        if (!settings.ShowParticles || settings.ReducedMotion) return;

        var (primaryHex, _, _, accentHex) = settings.GetThemeColors();
        if (_meshTheme.Primary != primaryHex || _meshTheme.Accent != accentHex)
            _meshTheme = (primaryHex, accentHex, Color.Parse(primaryHex), Color.Parse(accentHex));
        var (_, _, primaryColor, accentColor) = _meshTheme;

        // Draw nebula glow clouds first (deepest layer) — concentric soft ellipses
        foreach (var n in _nebulae)
        {
            double pulse = 0.7 + 0.3 * Math.Sin(n.Phase);
            for (int ring = 5; ring >= 1; ring--)
            {
                double t = ring / 5.0;
                double alpha = n.BaseOpacity * pulse * (1.0 - t) * 0.9 + 0.004;
                var brush = GetCachedBrush(primaryColor, alpha);
                context.DrawEllipse(brush, null, new Point(n.X, n.Y), n.Radius * t, n.Radius * t * 0.78);
            }
        }

        double maxDist = 110.0;
        double maxDistSq = maxDist * maxDist;

        // Draw connecting lines first (underneath particles)
        for (int i = 0; i < _particles.Count; i++)
        {
            var p1 = _particles[i];
            double lifeRatio1 = p1.Life / p1.MaxLife;
            double fadeOpacity1 = p1.Opacity * (lifeRatio1 < 0.2 ? lifeRatio1 / 0.2 : lifeRatio1 > 0.8 ? (1.0 - lifeRatio1) / 0.2 : 1.0);

            for (int j = i + 1; j < _particles.Count; j++)
            {
                var p2 = _particles[j];
                double dx = p1.X - p2.X;
                double dy = p1.Y - p2.Y;
                double distSq = dx * dx + dy * dy;

                if (distSq < maxDistSq)
                {
                    double dist = Math.Sqrt(distSq);
                    double distanceFactor = 1.0 - (dist / maxDist);
                    double lifeRatio2 = p2.Life / p2.MaxLife;
                    double fadeOpacity2 = p2.Opacity * (lifeRatio2 < 0.2 ? lifeRatio2 / 0.2 : lifeRatio2 > 0.8 ? (1.0 - lifeRatio2) / 0.2 : 1.0);

                    double lineOpacity = distanceFactor * Math.Min(fadeOpacity1, fadeOpacity2) * 0.45;
                    if (lineOpacity > 0.01)
                    {
                        var linePen = GetCachedPen(primaryColor, lineOpacity);
                        context.DrawLine(linePen, new Point(p1.X, p1.Y), new Point(p2.X, p2.Y));
                    }
                }
            }
        }

        // Draw particles on top
        for (int i = 0; i < _particles.Count; i++)
        {
            var p = _particles[i];
            double lifeRatio = p.Life / p.MaxLife;
            double fadeOpacity = p.Opacity * (lifeRatio < 0.2 ? lifeRatio / 0.2 : lifeRatio > 0.8 ? (1.0 - lifeRatio) / 0.2 : 1.0);

            if (fadeOpacity > 0.01)
            {
                var brush = GetCachedBrush(accentColor, fadeOpacity);
                context.DrawEllipse(brush, null, new Point(p.X, p.Y), p.Size / 2.0, p.Size / 2.0);
            }
        }
    }

    // ═══════════════════════════════════════
    //  MOD WORK / BROWSER & MANAGER
    // ═══════════════════════════════════════

    private void InitializeSearchMcVersions()
    {
        string activeVersion = ResolveMinecraftVersion();
        var versionList = new List<string> { activeVersion };
        var commonVersions = GameVersionPolicy.ModrinthGameVersions;
        
        foreach (var v in commonVersions)
        {
            if (!versionList.Contains(v)) versionList.Add(v);
        }
        
        versionList.Sort(GameVersionPolicy.CompareDescending);
        SearchModMcVersionDropdown.Items.Clear();
        SearchRpMcVersionDropdown.Items.Clear();
        
        foreach (var v in versionList)
        {
            SearchModMcVersionDropdown.Items.Add(v);
            SearchRpMcVersionDropdown.Items.Add(v);
        }
        
        int sel = versionList.IndexOf(activeVersion);
        SearchModMcVersionDropdown.SelectedIndex = sel >= 0 ? sel : 0;
        SearchRpMcVersionDropdown.SelectedIndex = sel >= 0 ? sel : 0;
        ModCategoryBox.ItemsSource = new[] { "All categories", "Adventure", "Cursed", "Decoration", "Economy", "Equipment", "Food", "Game Mechanics", "Magic", "Management", "Minigame", "Mobs", "Optimization", "Social", "Storage", "Technology", "Transportation", "Utility", "Worldgen" };
        ModCategoryBox.SelectedIndex = 0;
        RpCategoryBox.ItemsSource = new[] { "All categories", "16x", "32x", "64x", "128x", "Faithful", "Realistic", "Medieval", "Vanilla-like" };
        RpCategoryBox.SelectedIndex = 0;
    }

    // The browse tabs open with popular mods / resource packs of their source and version (Prism-style), never blank.
    // Each searches when it is first shown, or shown again after its version or filters changed while hidden.
    private bool _browseModsLoaded, _browseRpLoaded;

    private bool TabShown(TabItem tab) => ModsPage.IsVisible && ModsSubTabControl.SelectedItem == tab;

    private void EnsureBrowseLoaded()
    {
        if (!_browseModsLoaded && TabShown(ModsBrowseTab))
            _ = SearchBrowseAsync(ModSearchBox, ModSearchProvider, SearchModMcVersionDropdown, isResourcePack: false, BrowseModsList);
        if (!_browseRpLoaded && TabShown(PacksBrowseTab))
            _ = SearchBrowseAsync(RpSearchBox, RpSearchProvider, SearchRpMcVersionDropdown, isResourcePack: true, BrowseRpList);
    }

    /// <summary>Whether a browsed mod or resource pack is installed. The folders and the pack manifest are read once here,
    /// so build one check per result list, not one per result.</summary>
    private Func<ModSearchItem, bool> InstalledCheck(string mcVersion, bool isResourcePack)
    {
        if (isResourcePack)
        {
            var packs = Array.Empty<string>();
            try
            {
                string folder = SharedContentService.Instance.ResourcePacksDirectory;
                if (Directory.Exists(folder)) packs = Directory.GetFileSystemEntries(folder);
            }
            catch (Exception ex) when (ex is IOException or UnauthorizedAccessException) { }
            return item => ModSearchMatcher.MatchesResourcePack(item, packs);
        }

        // 1. The loaded inventory
        var inventory = _modInventory;

        // 2. The profile's mods directory on disk
        var jars = Array.Empty<string>();
        try
        {
            var (gameDirectory, _) = ModsTarget();
            string modsDir = Path.Combine(gameDirectory, "mods");
            if (Directory.Exists(modsDir))
                jars = Directory.EnumerateFiles(modsDir).Where(file => file.EndsWith(".jar", StringComparison.OrdinalIgnoreCase) ||
                    file.EndsWith(".jar.disabled", StringComparison.OrdinalIgnoreCase)).ToArray();
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException) { }

        // 3. The shipped pack manifest for this profile's Minecraft version
        var shipped = new List<ClientModInstaller.Entry>();
        try
        {
            string versionToCheck = string.IsNullOrWhiteSpace(mcVersion) ||
                mcVersion.Equals("all", StringComparison.OrdinalIgnoreCase) ||
                mcVersion.Equals("all versions", StringComparison.OrdinalIgnoreCase)
                ? ModsTarget().MinecraftVersion
                : mcVersion;
            string manifestPath = Path.Combine(AppContext.BaseDirectory, "game-mods", ClientModInstaller.PackVersion(AppContext.BaseDirectory, versionToCheck), "client-mods.json");
            if (File.Exists(manifestPath))
            {
                var manifest = ClientModInstaller.ReadManifest(File.ReadAllText(manifestPath));
                if (manifest?.Mods != null) shipped.AddRange(manifest.Mods);
            }
        }
        catch (Exception ex) when (ex is IOException or JsonException)
        {
        }

        return item => inventory?.Entries.Any(entry => ModSearchMatcher.MatchesInventoryEntry(item, entry)) == true ||
            jars.Any(file => ModSearchMatcher.MatchesJarFile(item, file)) ||
            shipped.Any(mod => ModSearchMatcher.MatchesManifestEntry(item, mod));
    }

    private static void UpdateBrowseButtonState(Button installBtn, bool isInstalled)
    {
        installBtn.Content = isInstalled ? "Installed" : "Install";
        Ico.SetName(installBtn, isInstalled ? "check" : "download");
        installBtn.IsEnabled = !isInstalled;
        installBtn.Classes.Remove(isInstalled ? "launch" : "action");
        if (!installBtn.Classes.Contains(isInstalled ? "action" : "launch"))
            installBtn.Classes.Add(isInstalled ? "action" : "launch");
    }

    private void RefreshBrowseInstalledStates()
    {
        if (!Dispatcher.UIThread.CheckAccess())
        {
            Dispatcher.UIThread.Post(RefreshBrowseInstalledStates);
            return;
        }

        if (BrowseModsList == null || BrowseModsList.Children.Count == 0) return;
        string mcVersion = SearchModMcVersionDropdown?.SelectedItem as string ?? ResolveMinecraftVersion();
        var installed = InstalledCheck(mcVersion, isResourcePack: false);
        foreach (var child in BrowseModsList.Children)
        {
            if (child is Border row && row.Tag is ModSearchItem item)
            {
                if (row.Child is Grid grid && grid.Children.Count > 2 &&
                    grid.Children[2] is StackPanel actionPanel &&
                    actionPanel.Children.Count > 0 &&
                    actionPanel.Children[0] is Button btn)
                {
                    if (btn.Content is string text && (text.EndsWith("...") || text.Contains("ing"))) continue;
                    UpdateBrowseButtonState(btn, installed(item));
                }
            }
        }
    }

    private void RefreshBrowseRpInstalledStates()
    {
        if (!Dispatcher.UIThread.CheckAccess())
        {
            Dispatcher.UIThread.Post(RefreshBrowseRpInstalledStates);
            return;
        }

        if (BrowseRpList == null || BrowseRpList.Children.Count == 0) return;
        string mcVersion = SearchRpMcVersionDropdown?.SelectedItem as string ?? ResolveMinecraftVersion();
        var installed = InstalledCheck(mcVersion, isResourcePack: true);
        foreach (var child in BrowseRpList.Children)
        {
            if (child is Border row && row.Tag is ModSearchItem item)
            {
                if (row.Child is Grid grid && grid.Children.Count > 2 &&
                    grid.Children[2] is StackPanel actionPanel &&
                    actionPanel.Children.Count > 0 &&
                    actionPanel.Children[0] is Button btn)
                {
                    if (btn.Content is string text && (text.EndsWith("...") || text.Contains("ing"))) continue;
                    UpdateBrowseButtonState(btn, installed(item));
                }
            }
        }
    }

    /// <summary>Downloads the newest matching file. Returns null on success, otherwise the reason it failed.</summary>
    private async Task<string?> DownloadModOrPackAsync(ModSearchItem item, string mcVersion, bool isResourcePack, IProgress<double> progress)
    {
        try
        {
            var catalog = Catalog();
            var file = await catalog.LatestFileAsync(item, isResourcePack ? ContentKind.ResourcePack : ContentKind.Mod, mcVersion, ContentCatalog.ModLoader(mcVersion));
            if (file == null)
            {
                Log($"[Installer] Could not find version file for {item.Name} on version {mcVersion}");
                return $"No file of {item.Name} for Minecraft {mcVersion} was found.";
            }
            if (file.Url.Length == 0) return $"The author of {item.Name} allows downloads only on {item.Provider}'s own site.";
            if (!isResourcePack) return await InstallBrowsedModAsync(item, file.Url, file.FileName, file.Sha512, file.Sha1, progress);
            // Resource packs go to the shared folder every version uses; an existing pack is never replaced (a taken name gets " (2)").
            var shared = SharedContentService.Instance;
            Log($"[Installer] Downloading {item.Name} to {shared.ResourcePacksDirectory} from {file.Url}");
            string final = await catalog.InstallAsync(file, shared.ResourcePacksDirectory, shared, progress);
            ContentFavorites.Shared.NoteFile(FavoriteItem.Project(ContentKind.ResourcePack, item), final);
            Log($"[Installer] Installed {item.Name} as '{final}'");
            return null;
        }
        catch (Exception ex)
        {
            Log($"[Installer Error] Failed to download {item.Name}: {ex.Message}");
            return ex.Message;
        }
    }

    private async void SearchMods_Click(object? sender, RoutedEventArgs e) =>
        await SearchBrowseAsync(ModSearchBox, ModSearchProvider, SearchModMcVersionDropdown, isResourcePack: false, BrowseModsList);

    private async void SearchRp_Click(object? sender, RoutedEventArgs e) =>
        await SearchBrowseAsync(RpSearchBox, RpSearchProvider, SearchRpMcVersionDropdown, isResourcePack: true, BrowseRpList);

    // Debounced live search for the Browse tabs: query ~450ms after the user stops typing,
    // so it updates automatically without an explicit Search button or hammering the API.
    private DispatcherTimer? _modSearchTimer;
    private DispatcherTimer? _rpSearchTimer;

    private void ModSearchBox_TextChanged(object? sender, TextChangedEventArgs e)
    {
        if (_modSearchTimer == null)
        {
            _modSearchTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(450) };
            _modSearchTimer.Tick += (s, _) => { _modSearchTimer!.Stop(); SearchMods_Click(null, new RoutedEventArgs()); };
        }
        _modSearchTimer.Stop();
        _modSearchTimer.Start();
    }

    private void RpSearchBox_TextChanged(object? sender, TextChangedEventArgs e)
    {
        if (_rpSearchTimer == null)
        {
            _rpSearchTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(450) };
            _rpSearchTimer.Tick += (s, _) => { _rpSearchTimer!.Stop(); SearchRp_Click(null, new RoutedEventArgs()); };
        }
        _rpSearchTimer.Stop();
        _rpSearchTimer.Start();
    }

    private static string FormatDownloadCount(long count)
    {
        if (count >= 1_000_000) return $"{count / 1_000_000.0:F1}M downloads";
        if (count >= 1_000) return $"{count / 1_000.0:F1}K downloads";
        return $"{count} downloads";
    }

    private static readonly System.Collections.Concurrent.ConcurrentDictionary<string, Bitmap> _browseIconCache = new();
    private static void CacheBrowseIcon(string url, Bitmap bmp)
    {
        if (_browseIconCache.Count >= 200)
        {
            var first = _browseIconCache.Keys.FirstOrDefault();
            if (first != null) _browseIconCache.TryRemove(first, out _);
        }
        _browseIconCache[url] = bmp;
    }

    private void RenderSearchResults(List<ModSearchItem> results, string mcVersion, bool isResourcePack, StackPanel listPanel)
    {
        if (results == null || results.Count == 0)
        {
            ShowSearchMessage(listPanel, $"No results found for Minecraft {mcVersion}.");
            return;
        }
        listPanel.Children.Clear();

        var template = this.FindResource("ModListItemTemplate") as DataTemplate;
        if (template == null) return;

        var installed = InstalledCheck(mcVersion, isResourcePack);
        foreach (var item in results)
        {
            var row = template.Build(item) as Border;
            if (row == null) continue;

            var grid = row.Child as Grid;
            if (grid == null) continue;

            // Retrieve components by layout hierarchy
            var iconFrame = grid.Children.Count > 0 ? grid.Children[0] as Border : null;
            var iconImage = iconFrame?.Child as Image;
            var detailsPanel = grid.Children.Count > 1 ? grid.Children[1] as StackPanel : null;
            var titleBlock = detailsPanel?.Children.Count > 0 ? detailsPanel.Children[0] as TextBlock : null;
            var descBlock = detailsPanel?.Children.Count > 1 ? detailsPanel.Children[1] as TextBlock : null;
            var metaPanel = detailsPanel?.Children.Count > 2 ? detailsPanel.Children[2] as StackPanel : null;
            var downloadsBlock = metaPanel?.Children.Count > 0 ? metaPanel.Children[0] as TextBlock : null;
            var badgesPanel = metaPanel?.Children.Count > 1 ? metaPanel.Children[1] as StackPanel : null;
            var actionPanel = grid.Children.Count > 2 ? grid.Children[2] as StackPanel : null;

            // Set Title & Description
            if (titleBlock != null) titleBlock.Text = item.Name;
            if (descBlock != null) descBlock.Text = item.Summary;

            // Set Downloads and Provider info
            string authorPart = string.IsNullOrEmpty(item.Author) || item.Author == "CurseForge Creator" ? "" : $"  ·  by {item.Author}";
            // A saved favorite carries no download count, and one starred on an installed file no project either.
            bool hasProject = item.Id.Length > 0;
            if (downloadsBlock != null) downloadsBlock.Text = !hasProject ? "Added from an installed file"
                : item.DownloadCount > 0 ? $"⬇ {FormatDownloadCount(item.DownloadCount)}  ·  {item.Provider}{authorPart}"
                : item.Provider + authorPart;

            // Fetch and set Icon Asynchronously (downscaled, decoded off UI thread, bounded cache)
            if (iconImage != null && !string.IsNullOrEmpty(item.IconUrl))
            {
                if (_browseIconCache.TryGetValue(item.IconUrl, out var cachedBmp))
                {
                    iconImage.Source = cachedBmp;
                }
                else
                {
                    _ = Task.Run(async () =>
                    {
                        try
                        {
                            var bytes = await _httpClient.GetByteArrayAsync(item.IconUrl);
                            using var ms = new MemoryStream(bytes);
                            var bmp = Bitmap.DecodeToWidth(ms, 96);
                            CacheBrowseIcon(item.IconUrl, bmp);
                            await Dispatcher.UIThread.InvokeAsync(() =>
                            {
                                iconImage.Source = bmp;
                            });
                        }
                        catch {}
                    });
                }
            }

            // Populate Category Badges
            if (badgesPanel != null)
            {
                badgesPanel.Children.Clear();
                foreach (var catName in item.Categories.Take(3))
                {
                    var badge = new Border
                    {
                        Background = new SolidColorBrush(Color.Parse("#303137")),
                        CornerRadius = new CornerRadius(4),
                        Padding = new Thickness(6, 2),
                        Margin = new Thickness(0, 0, 4, 0),
                        Child = new TextBlock
                        {
                            Text = catName,
                            Foreground = new SolidColorBrush(Color.Parse("#E27676")),
                            FontSize = 9,
                            FontWeight = FontWeight.Bold
                        }
                    };
                    badgesPanel.Children.Add(badge);
                }
            }

            // Determine installation state
            bool isInstalled = installed(item);

            // Create buttons
            var installBtn = new Button
            {
                Content = isInstalled ? "Installed" : "Install",
                IsEnabled = !isInstalled,
                Classes = { isInstalled ? "action" : "launch" },
                Height = 27,
                Padding = new Thickness(12, 0),
                HorizontalContentAlignment = Avalonia.Layout.HorizontalAlignment.Center,
                VerticalContentAlignment = Avalonia.Layout.VerticalAlignment.Center,
                Tag = item
            };
            Ico.SetName(installBtn, isInstalled ? "check" : "download");
            var progressBar = new ProgressBar { Minimum = 0, Maximum = 100, Value = 0, Height = 6, Width = 80, IsVisible = false, Foreground = new SolidColorBrush(Color.Parse("#C44343")) };
            
            if (actionPanel != null)
            {
                actionPanel.Children.Clear();
                actionPanel.Children.Add(installBtn);
                actionPanel.Children.Add(progressBar);
                // After the install button: RefreshBrowse(Rp)InstalledStates reads it as the first child.
                actionPanel.Children.Add(FavoriteStar.Create(FavoriteItem.Project(isResourcePack ? ContentKind.ResourcePack : ContentKind.Mod, item)));
                if (!hasProject) { actionPanel.Children.Remove(installBtn); actionPanel.Children.Remove(progressBar); }
            }

            installBtn.Click += async (s, e) =>
            {
                installBtn.IsEnabled = false;
                installBtn.Content = "Installing...";
                progressBar.IsVisible = true;

                // Nothing is deleted first: a mod update replaces only your own copy of the same Fabric id (UserModFiles).
                var progress = new Progress<double>(val =>
                {
                    progressBar.Value = val;
                });

                string? failure = await DownloadModOrPackAsync(item, mcVersion, isResourcePack, progress);
                Avalonia.Controls.ToolTip.SetTip(installBtn, failure);
                if (failure == null)
                {
                    installBtn.Content = "Installed";
                    Ico.SetName(installBtn, "check");
                    installBtn.Classes.Remove("launch");
                    installBtn.Classes.Add("action");
                    installBtn.IsEnabled = false;
                    progressBar.IsVisible = false;

                    if (!isResourcePack)
                        RefreshBrowseInstalledStates();
                    else
                        RefreshBrowseRpInstalledStates();
                }
                else
                {
                    installBtn.IsEnabled = true;
                    installBtn.Content = "Failed";
                    Ico.SetName(installBtn, "cross");
                    progressBar.IsVisible = false;
                    ModsStatus($"{item.Name}: {failure}", true);
                }
            };

            row.Tag = hasProject ? item : null; // no button state to refresh without a project
            listPanel.Children.Add(row);
        }
    }
}

public class ModSearchItem
{
    public string Id { get; set; } = "";
    public string Name { get; set; } = "";
    public string Summary { get; set; } = "";
    public string IconUrl { get; set; } = "";
    public string Author { get; set; } = "";
    public long DownloadCount { get; set; }
    public string Provider { get; set; } = ""; // "Modrinth" or "CurseForge"
    public string ProjectSlug { get; set; } = "";
    public List<string> Categories { get; set; } = new(); // NEW: M4 Categories support
    public string Version { get; set; } = ""; // NEW: M4 Version tracking for updates
}

public class AvaloniaMsalProvider : IAuthenticationProvider
{
    private readonly MsalOAuthBuilder _builder;
    private readonly Window _window;
    public Action? OnCancelRequested { get; set; }
    public TheLadsLauncher.Views.DeviceCodeLoginDialog? CurrentDialog { get; set; }

    public AvaloniaMsalProvider(MsalOAuthBuilder builder, Window window)
    {
        _builder = builder;
        _window = window;
    }

    public XboxAuthNet.Game.Authenticators.IAuthenticator Authenticate() => _builder.CodeFlow();

    public void CompleteDialog()
    {
        var dialog = CurrentDialog;
        CurrentDialog = null;
        dialog?.Complete();
    }

    public XboxAuthNet.Game.Authenticators.IAuthenticator AuthenticateInteractively() => _builder.DeviceCode(async deviceCodeResult =>
    {
        await Avalonia.Threading.Dispatcher.UIThread.InvokeAsync(() =>
        {
            CompleteDialog();
                var dialog = new TheLadsLauncher.Views.DeviceCodeLoginDialog(deviceCodeResult, () =>
                {
                    OnCancelRequested?.Invoke();
                });
                CurrentDialog = dialog;
                // A hidden (tray) owner cannot own the dialog, and a minimized one hides the code the player has to enter.
                if (!_window.IsVisible) _window.Show();
                if (_window.WindowState == WindowState.Minimized) _window.WindowState = WindowState.Normal;
                dialog.Show(_window);
        });
    });

    public XboxAuthNet.Game.Authenticators.IAuthenticator AuthenticateSilently() => _builder.Silent();
    public XboxAuthNet.Game.Authenticators.ISessionValidator CreateSessionValidator() => XboxAuthNet.Game.Authenticators.StaticValidator.Invalid;
    public XboxAuthNet.Game.Authenticators.IAuthenticator ClearSession() => _builder.ClearSession();
    public XboxAuthNet.Game.Authenticators.IAuthenticator Signout() => _builder.ClearSession();

}
