using TheLadsLauncher.Controls;
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Net.Http;
using System.Threading;
using System.Threading.Tasks;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Interactivity;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Threading;
using TheLadsLauncher.Models;
using TheLadsLauncher.Services;

namespace TheLadsLauncher.Views;

public partial class ExperiencesView : UserControl
{
    private sealed record RunningInstance(int Number, string Username, Process Process);

    private static readonly HttpClient Http = ExperiencesService.DefaultHttp;
    private static string DataDirectory => PathService.Instance.BaseDirectory;
    private static string ZeroSmpInstanceId => ExperiencesService.ActiveZeroSmpInstanceId();
    private MainWindow? Host => TopLevel.GetTopLevel(this) as MainWindow;

    public AccountSummary? CurrentAccountOverride { get; set; }
    public AccountSummary? CurrentAccount => CurrentAccountOverride ?? Host?.GetCurrentAccount();

    public static ExperiencesService.ExperienceButtonState GetButtonState(bool installed, bool isRunning = false, bool isBusy = false, bool allowMultiInstance = false)
        => ExperiencesService.GetZeroSmpButtonState(installed, isRunning, isBusy, allowMultiInstance);

    public static ExperiencesService.ExperienceButtonState GetLadsSmpRebornButtonState(bool installed, bool isRunning = false, bool isBusy = false, bool allowMultiInstance = false)
        => ExperiencesService.GetLadsSmpRebornButtonState(installed, isRunning, isBusy, allowMultiInstance);

    /// <summary>The controls and live state of one invite-only card; they all share the same handlers.</summary>
    private sealed class InviteCard
    {
        public required ExperienceDefinition Exp;
        public required Border Card, Badge, InstancesBar;
        public required TextBlock BadgeText, StatusText, DropdownText, ModsText;
        public required Button PlayBtn, CancelBtn, FolderBtn, ReinstallBtn, DropdownBtn;
        public required RamField RamBox;
        public required ProgressBar ProgressBar;
        public required WrapPanel QuickButtons;
        public required ComboBox AccountSelector;
        public readonly List<RunningInstance> Running = new();
        public CancellationTokenSource? Cts;
        public GraphicsRenderer.Relaunch? Relaunch; // the next PlayInvite restarts it for the shader toggle
        public readonly AutoRelaunchPolicy RelaunchPolicy = new(); // crash loop guard
        public string? CrashNote; // shown in front of the status lines of the relaunch after a crash
        public string InstanceId => ExperiencesService.ActiveInstanceId(Exp);
    }

    private readonly InviteCard[] _inviteCards;
    private readonly List<RunningInstance> _runningZeroSmp = new();
    private CancellationTokenSource? _zeroSmpCts;
    private bool _syncingAutoJoin;
    private bool _syncingAccounts;
    private string? _accessKey; // the account names last sent to the invite check
    private DateTime _accessCheckedUtc;
    private bool _raceRetry; // the next ZeroSmpPlay_Click is the launcher's own one retry after a known mod-loading race

    public static int BinaryMbToRamGb(int mb) =>
        Math.Clamp((int)Math.Round(mb / 1024.0), 1, 32);

    public static int RamGbToBinaryMb(decimal? value, int fallbackMb)
    {
        if (!value.HasValue) return fallbackMb;
        double v = (double)value.Value;
        int gb = v >= 1024.0
            ? Math.Clamp((int)Math.Round(v / 1024.0), 1, 32)
            : Math.Clamp((int)Math.Round(v), 1, 32);
        return gb * 1024;
    }

    private static void SetStatusText(TextBlock statusText, string? message)
    {
        string text = message ?? "";
        statusText.Text = text;
        statusText.IsVisible = !string.IsNullOrWhiteSpace(text);
    }

    // Posted behind the earlier progress reports, then announced so the Play page's card shows the same error.
    private void ReportFailure(TextBlock statusText, string message) => Dispatcher.UIThread.Post(() =>
    {
        SetStatusText(statusText, message);
        StateChanged?.Invoke();
    });

    private static bool HasRunningProcess(List<RunningInstance> list)
    {
        list.RemoveAll(i =>
        {
            try { return i.Process.HasExited; }
            catch { return true; }
        });
        return list.Count > 0;
    }

    /// <summary>The Experience games started here, and whether one is installing or launching: a launcher update
    /// must not restart over them, nor X close the launcher (their post-exit switches run here).</summary>
    internal IEnumerable<Process> RunningGames => _runningZeroSmp.Concat(_inviteCards.SelectMany(c => c.Running)).Select(i => i.Process);
    internal bool IsBusy => _zeroSmpCts != null || _inviteCards.Any(c => c.Cts != null);

    private static string FormatLoader(string? loader) =>
        string.IsNullOrEmpty(loader) ? "" : char.ToUpperInvariant(loader[0]) + loader[1..];

    private static int NextInstanceNumber(List<RunningInstance> list)
    {
        int n = 1;
        while (list.Any(i => i.Number == n)) n++;
        return n;
    }

    public ExperiencesView()
    {
        InitializeComponent();
        ZeroSmpServerText.Text = ExperiencesService.ZeroSmp.ServerAddress; // the one place the address is written down
        ZeroSmpModsText.Text = $"{ExperiencesService.ZeroSmp.ModCount} Mods";
        ZeroSmpRamBox.Committed += () => SaveRam(ZeroSmpRamBox, ZeroSmpInstanceId);
        _inviteCards = new[]
        {
            new InviteCard
            {
                Exp = ExperiencesService.LadsSmpReborn, Card = LadsSmpRebornCard, ModsText = LadsSmpRebornModsText,
                Badge = LadsSmpRebornStatusBadge, BadgeText = LadsSmpRebornStatusBadgeText, StatusText = LadsSmpRebornStatusText,
                RamBox = LadsSmpRebornRamBox, ProgressBar = LadsSmpRebornProgressBar, AccountSelector = LadsSmpRebornAccountSelector,
                PlayBtn = LadsSmpRebornPlayBtn, CancelBtn = LadsSmpRebornCancelBtn, FolderBtn = LadsSmpRebornFolderBtn, ReinstallBtn = LadsSmpRebornReinstallBtn,
                DropdownBtn = LadsSmpRebornInstancesDropdownBtn, DropdownText = LadsSmpRebornInstancesDropdownText,
                InstancesBar = LadsSmpRebornInstancesBar, QuickButtons = LadsSmpRebornInstancesQuickButtons,
            },
            new InviteCard
            {
                Exp = ExperiencesService.ArashRyleigh, Card = ArashRyleighCard, ModsText = ArashRyleighModsText,
                Badge = ArashRyleighStatusBadge, BadgeText = ArashRyleighStatusBadgeText, StatusText = ArashRyleighStatusText,
                RamBox = ArashRyleighRamBox, ProgressBar = ArashRyleighProgressBar, AccountSelector = ArashRyleighAccountSelector,
                PlayBtn = ArashRyleighPlayBtn, CancelBtn = ArashRyleighCancelBtn, FolderBtn = ArashRyleighFolderBtn, ReinstallBtn = ArashRyleighReinstallBtn,
                DropdownBtn = ArashRyleighInstancesDropdownBtn, DropdownText = ArashRyleighInstancesDropdownText,
                InstancesBar = ArashRyleighInstancesBar, QuickButtons = ArashRyleighInstancesQuickButtons,
            },
            new InviteCard
            {
                Exp = ExperiencesService.Recording, Card = RecordingCard, ModsText = RecordingModsText,
                Badge = RecordingStatusBadge, BadgeText = RecordingStatusBadgeText, StatusText = RecordingStatusText,
                RamBox = RecordingRamBox, ProgressBar = RecordingProgressBar, AccountSelector = RecordingAccountSelector,
                PlayBtn = RecordingPlayBtn, CancelBtn = RecordingCancelBtn, FolderBtn = RecordingFolderBtn, ReinstallBtn = RecordingReinstallBtn,
                DropdownBtn = RecordingInstancesDropdownBtn, DropdownText = RecordingInstancesDropdownText,
                InstancesBar = RecordingInstancesBar, QuickButtons = RecordingInstancesQuickButtons,
            },
        };
        foreach (var card in _inviteCards)
        {
            card.ModsText.Text = $"{card.Exp.ModCount} Mods"; // as the pin (the card said 225 since 1.9.10)
            ((Control)card.ModsText.Parent!).IsVisible = card.Exp.ModCount > 0; // the whole chip
            card.PlayBtn.Click += (_, _) => PlayInvite(card);
            card.CancelBtn.Click += (_, _) => Cancel(card.Cts, card.StatusText);
            card.FolderBtn.Click += (_, _) => OpenExperienceFolder(card.InstanceId, card.StatusText);
            card.ReinstallBtn.Click += (_, _) => ReinstallInvite(card);
            card.RamBox.Committed += () => SaveRam(card.RamBox, card.InstanceId);
            card.AccountSelector.SelectionChanged += (_, _) => SelectAccount(card.AccountSelector);
        }
        ArashRyleighJoinBtn.Click += (_, _) => PlayInvite(_inviteCards.First(c => c.Exp == ExperiencesService.ArashRyleigh), joinServer: true);
        // The Play page's cards mirror these cards; every status message (install steps, launch) reaches them through here.
        foreach (var text in _inviteCards.Select(c => c.StatusText).Append(ZeroSmpStatusText))
            text.GetObservable(TextBlock.TextProperty).Subscribe(new Avalonia.Reactive.AnonymousObserver<string?>(_ => StateChanged?.Invoke()));
    }

    /// <summary>Raised whenever an experience's installed/running/busy state or status message may have changed.</summary>
    public event Action? StateChanged;

    /// <summary>What the Play page's card for an experience shows. <paramref name="Message"/> is the install/launch step while busy.</summary>
    public sealed record HomeState(bool Visible, bool Installed, bool Running, bool Busy, string? PackVersion, string? Message, ExperiencesService.ExperienceButtonState Button, bool UpdateAvailable = false);

    internal HomeState GetHomeState(ExperienceDefinition exp)
    {
        var card = _inviteCards.FirstOrDefault(c => c.Exp.Id == exp.Id); // null: Zero SMP
        string instanceId = card?.InstanceId ?? ZeroSmpInstanceId;
        bool installed = ExperiencesService.IsInstalled(DataDirectory, instanceId);
        bool running = HasRunningProcess(card?.Running ?? _runningZeroSmp);
        bool busy = (card != null ? card.Cts : _zeroSmpCts) != null;
        var button = ExperiencesService.GetExperienceButtonState(exp, installed, running, busy, Host?.ModpackSettings.AllowMultiInstance == true);
        string? pack = installed ? ExperiencesService.GetInstance(DataDirectory, instanceId)?.PackVersion : null;
        string? message = (card?.StatusText ?? ZeroSmpStatusText).Text;
        return new HomeState(card?.Card.IsVisible ?? true, installed, running, busy, pack, message, button,
            installed && ExperiencesService.HasPackUpdate(DataDirectory, exp, instanceId));
    }

    /// <summary>The Play page's card button: the same handler as the Experiences card's own Play / Install button.</summary>
    internal void StartExperience(ExperienceDefinition exp)
    {
        RefreshState(); // the account selector the handler reads
        if (_inviteCards.FirstOrDefault(c => c.Exp.Id == exp.Id) is { } card) PlayInvite(card);
        else ZeroSmpPlay_Click(null, new RoutedEventArgs());
    }

    public async Task LoadAsync()
    {
        await Dispatcher.UIThread.InvokeAsync(() => RefreshState());
        await ShowZeroSmpPlayersAsync();
    }

    /// <summary>Players on Zero SMP right now, fetched again each time Experiences opens.</summary>
    private async Task ShowZeroSmpPlayersAsync()
    {
        ZeroSmpPlayersText.Text = "· checking…";
        var status = await ServerStatusService.RefreshAsync(ExperiencesService.ZeroSmp.ServerAddress);
        ZeroSmpStatusDot.Fill = Brush.Parse(status is { Online: true } ? "#50C878" : status == null ? "#7E808A" : "#C44343");
        ZeroSmpPlayersText.Text = status switch
        {
            { Online: true } s => $"· {s.Players:N0}{(s.MaxPlayers > 0 ? $" / {s.MaxPlayers:N0}" : "")} {(s.Players == 1 ? "player" : "players")} online",
            { Online: false } => "· offline",
            null => "", // neither status API answered: no claim either way
        };
    }

    public void RefreshState() => RefreshState(null);

    public void RefreshState(AccountSummary? accountOverride)
    {
        if (!Dispatcher.UIThread.CheckAccess())
        {
            Dispatcher.UIThread.Post(() => RefreshState(accountOverride));
            return;
        }

        if (accountOverride != null) CurrentAccountOverride = accountOverride;

        bool allowMultiInstance = Host?.ModpackSettings.AllowMultiInstance == true;

        // 1. Refresh the invite-only cards
        RefreshInviteAccess();
        foreach (var card in _inviteCards)
        {
            var id = card.InstanceId;
            if (string.Equals(id, ExperiencesService.DevInstanceId(card.Exp), StringComparison.OrdinalIgnoreCase))
            {
                ExperiencesService.EnsureDevExperienceSeeded(DataDirectory, card.Exp);
            }
            RefreshCardState(card.Exp, id, card.Running, card.Cts != null, allowMultiInstance, card.PlayBtn, card.CancelBtn,
                card.Badge, card.BadgeText, card.StatusText, card.RamBox, card.FolderBtn, card.ReinstallBtn,
                card.DropdownBtn, card.DropdownText, card.InstancesBar, card.QuickButtons, card.ProgressBar);
        }

        // Join Server: only once installed, and clickable exactly when Play is.
        ArashRyleighJoinBtn.IsVisible = ExperiencesService.IsInstalled(DataDirectory, ExperiencesService.ActiveInstanceId(ExperiencesService.ArashRyleigh));
        ArashRyleighJoinBtn.IsEnabled = ArashRyleighPlayBtn.IsEnabled;

        // 2. Refresh Zero SMP card
        var zeroId = ZeroSmpInstanceId;
        if (string.Equals(zeroId, ExperiencesService.ZeroSmpDevId, StringComparison.OrdinalIgnoreCase))
        {
            ExperiencesService.EnsureDevZeroSmpSeeded(DataDirectory);
        }
        RefreshCardState(
            ExperiencesService.ZeroSmp,
            zeroId,
            _runningZeroSmp,
            _zeroSmpCts != null,
            allowMultiInstance,
            ZeroSmpPlayBtn,
            ZeroSmpCancelBtn,
            ZeroSmpStatusBadge,
            ZeroSmpStatusBadgeText,
            ZeroSmpStatusText,
            ZeroSmpRamBox,
            ZeroSmpFolderBtn,
            ZeroSmpReinstallBtn,
            ZeroSmpInstancesDropdownBtn,
            ZeroSmpInstancesDropdownText,
            ZeroSmpInstancesBar,
            ZeroSmpInstancesQuickButtons,
            ZeroSmpProgressBar);

        ZeroSmpAutoJoinCheck.IsVisible = true;

        if (Host is { } host)
        {
            _syncingAutoJoin = true;
            ZeroSmpAutoJoinCheck.IsChecked = host.ModpackSettings.ZeroSmpAutoJoin;
            _syncingAutoJoin = false;

            foreach (var card in _inviteCards) SyncAccountSelector(host, card.AccountSelector);
            SyncAccountSelector(host, ZeroSmpAccountSelector);
        }
        StateChanged?.Invoke();
    }

    /// <summary>Invite-only: a card shows only when one of the Microsoft accounts is invited (/smp_invite on Discord).</summary>
    private void RefreshInviteAccess()
    {
        var names = Host?.GetAccountSummaries().Where(a => a.type == "microsoft").Select(a => a.username).ToList() ?? new List<string>();
        var key = string.Join(",", names.OrderBy(n => n, StringComparer.OrdinalIgnoreCase));
        if (key == _accessKey && DateTime.UtcNow - _accessCheckedUtc < TimeSpan.FromMinutes(1)) return;
        if (key != _accessKey)
        {
            // Other accounts than the ones last checked: hidden until the answer for these is in.
            foreach (var card in _inviteCards) card.Card.IsVisible = false;
            StateChanged?.Invoke();
        }
        _accessKey = key;
        _accessCheckedUtc = DateTime.UtcNow;
        foreach (var card in _inviteCards) CheckAccess(card, key, names);
    }

    private async void CheckAccess(InviteCard card, string key, List<string> names)
    {
        bool allowed;
        try { allowed = await ExperiencesService.HasAccessAsync(DataDirectory, card.Exp, names); }
        catch { allowed = false; }
        if (key == _accessKey) { card.Card.IsVisible = allowed; StateChanged?.Invoke(); }
    }

    private void RefreshCardState(
        ExperienceDefinition exp,
        string instanceId,
        List<RunningInstance> runningList,
        bool busy,
        bool allowMultiInstance,
        Button playBtn,
        Button cancelBtn,
        Border statusBadge,
        TextBlock statusBadgeText,
        TextBlock statusText,
        RamField ramBox,
        Button folderBtn,
        Button reinstallBtn,
        Button instancesDropdownBtn,
        TextBlock instancesDropdownText,
        Border instancesBar,
        WrapPanel instancesQuickButtons,
        ProgressBar progressBar)
    {
        bool installed = ExperiencesService.IsInstalled(DataDirectory, instanceId);
        bool running = HasRunningProcess(runningList);
        bool update = installed && ExperiencesService.HasPackUpdate(DataDirectory, exp, instanceId);

        var btnState = ExperiencesService.GetExperienceButtonState(exp, installed, running, busy, allowMultiInstance);
        playBtn.Content = btnState.Text;
        Ico.SetName(playBtn, installed ? "play" : "download");
        playBtn.IsEnabled = btnState.IsEnabled;

        if (running)
        {
            statusBadge.Background = Brush.Parse("#1D2A1F");
            statusBadge.BorderBrush = Brush.Parse("#386B42");
            statusBadgeText.Text = runningList.Count > 1 ? $"Running ({runningList.Count})" : "Running";
            statusBadgeText.Foreground = Brush.Parse("#85E89D");
        }
        else if (busy)
        {
            // operation status remains in statusText
        }
        else if (installed)
        {
            statusBadge.Background = Brush.Parse(update ? "#2A2419" : "#1D2A1F");
            statusBadge.BorderBrush = Brush.Parse(update ? "#4D3F22" : "#386B42");
            statusBadgeText.Text = update ? "Update available" : "Installed";
            statusBadgeText.Foreground = Brush.Parse(update ? "#E0A458" : "#85E89D");

            var instance = ExperiencesService.GetInstance(DataDirectory, instanceId);
            if (instance != null && instance.MaxRamMb > 0)
            {
                ramBox.Mb = instance.MaxRamMb;
            }
        }
        else
        {
            statusBadge.Background = Brush.Parse("#2A211D");
            statusBadge.BorderBrush = Brush.Parse("#6B3838");
            statusBadgeText.Text = "Not Installed";
            statusBadgeText.Foreground = Brush.Parse("#E88585");
        }

        statusText.IsVisible = !string.IsNullOrWhiteSpace(statusText.Text);
        cancelBtn.IsVisible = busy;
        cancelBtn.IsEnabled = busy;
        folderBtn.IsEnabled = installed && !busy;
        reinstallBtn.IsEnabled = installed && !busy && !running;
        ToolTip.SetTip(statusBadge, update && !running && !busy ? "Press Play to update. Your worlds and settings stay." : null);

        UpdateRunningInstancesUi(exp, runningList, busy, statusText, progressBar, instancesDropdownBtn, instancesDropdownText, instancesBar, instancesQuickButtons);
    }

    private static void Cancel(CancellationTokenSource? source, TextBlock statusText)
    {
        if (source is { IsCancellationRequested: false })
        {
            SetStatusText(statusText, "Cancelling...");
            source.Cancel();
        }
    }

    private void ZeroSmpCancel_Click(object? sender, RoutedEventArgs e) => Cancel(_zeroSmpCts, ZeroSmpStatusText);

    private void SaveRam(RamField ramBox, string instanceId)
    {
        var instance = ExperiencesService.GetInstance(DataDirectory, instanceId);
        if (instance == null || instance.MaxRamMb == ramBox.Mb) return;
        instance.MaxRamMb = ramBox.Mb;
        Modpacks.Save(instance);
    }

    private void SyncAccountSelector(MainWindow host, ComboBox? selector)
    {
        if (selector == null) return;
        _syncingAccounts = true;
        try
        {
            var choices = host.GetLaunchAccountChoices();
            var existing = selector.Items.OfType<AccountChoice>().ToList();
            if (!existing.SequenceEqual(choices))
            {
                selector.Items.Clear();
                foreach (var choice in choices)
                {
                    selector.Items.Add(choice);
                }
            }
            string selectedName = host.SelectedLaunchAccountName;
            selector.SelectedItem = choices.FirstOrDefault(c => string.Equals(c.Name, selectedName, StringComparison.OrdinalIgnoreCase));
        }
        finally
        {
            _syncingAccounts = false;
        }
    }

    private void ZeroSmpAccountSelector_SelectionChanged(object? sender, SelectionChangedEventArgs e) => SelectAccount(ZeroSmpAccountSelector);

    private void SelectAccount(ComboBox? selector)
    {
        if (_syncingAccounts || Host is not { } host) return;
        if (selector?.SelectedItem is AccountChoice { Name: var name })
        {
            host.SelectLaunchAccount(name);
        }
    }

    private void UpdateRunningInstancesUi(
        ExperienceDefinition exp,
        List<RunningInstance> runningList,
        bool busy,
        TextBlock statusText,
        ProgressBar progressBar,
        Button? dropdownBtn,
        TextBlock? dropdownText,
        Border? instancesBar,
        WrapPanel? quickButtons)
    {
        if (dropdownBtn == null || dropdownBtn.Flyout is not MenuFlyout menu || instancesBar == null || quickButtons == null || dropdownText == null)
            return;

        var ordered = runningList.OrderBy(i => i.Number).ToList();
        bool anyOpen = ordered.Count > 0;

        dropdownBtn.IsVisible = anyOpen;
        instancesBar.IsVisible = anyOpen;
        menu.Items.Clear();
        quickButtons.Children.Clear();

        if (!anyOpen) return;

        dropdownText.Text = $"Instances Open ({ordered.Count})";

        var headerLabel = new TextBlock
        {
            Text = $"Instances Open ({ordered.Count}):",
            FontSize = 12,
            FontWeight = FontWeight.SemiBold,
            Foreground = Brush.Parse("#85E89D"),
            VerticalAlignment = VerticalAlignment.Center,
            Margin = new Thickness(0, 2, 10, 2)
        };
        quickButtons.Children.Add(headerLabel);

        foreach (var inst in ordered)
        {
            var captured = inst;
            var menuItem = new MenuItem
            {
                Header = $"Close Instance {captured.Number} ({captured.Username})"
            };
            menuItem.Click += (_, _) => CloseInstance(exp, runningList, busy, statusText, progressBar, captured);
            menu.Items.Add(menuItem);

            var quickBtn = new Button
            {
                Classes = { "action" },
                Content = $"Close Instance {captured.Number} ({captured.Username})",
                Height = 28,
                FontSize = 11,
                Padding = new Thickness(10, 0),
                Margin = new Thickness(0, 2, 8, 2)
            };
            Ico.SetName(quickBtn, "cross-small");
            quickBtn.Click += (_, _) => CloseInstance(exp, runningList, busy, statusText, progressBar, captured);
            quickButtons.Children.Add(quickBtn);
        }

        if (ordered.Count > 1)
        {
            menu.Items.Add(new Separator());
        }

        var closeAllItem = new MenuItem
        {
            Header = ordered.Count > 1 ? $"Close All ({ordered.Count} Instances)" : "Close All"
        };
        closeAllItem.Click += (_, _) => CloseAllInstances(exp, runningList, busy, statusText, progressBar);
        menu.Items.Add(closeAllItem);

        var closeAllBtn = new Button
        {
            Classes = { "action" },
            Content = ordered.Count > 1 ? $"Close All ({ordered.Count})" : "Close All",
            Height = 28,
            FontSize = 11,
            Foreground = Brush.Parse("#FF8A8A"),
            Padding = new Thickness(10, 0),
            Margin = new Thickness(0, 2, 0, 2)
        };
        Ico.SetName(closeAllBtn, "cross-small");
        closeAllBtn.Click += (_, _) => CloseAllInstances(exp, runningList, busy, statusText, progressBar);
        quickButtons.Children.Add(closeAllBtn);
    }

    private async void CloseInstance(ExperienceDefinition exp, List<RunningInstance> runningList, bool busy, TextBlock statusText, ProgressBar progressBar, RunningInstance inst)
    {
        if (Host is { } host && !await host.ConfirmModpackAsync("Close Instance", $"Close {exp.Title} Instance {inst.Number} ({inst.Username})?\n\nUnsaved progress may be lost if closed forcefully.", "Close"))
            return;

        Host?.ModpackLog($"Closing {exp.Title} Instance {inst.Number} ({inst.Username}, PID {inst.Process.Id})...");
        SetStatusText(statusText, $"Closing Instance {inst.Number} ({inst.Username})...");

        _ = Task.Run(async () =>
        {
            bool closed = false;
            try
            {
                closed = inst.Process.CloseMainWindow();
            }
            catch { }
            if (!closed)
            {
                GameSession.Cancel(inst.Process);
            }
            else
            {
                for (int i = 0; i < 60; i++)
                {
                    if (inst.Process.HasExited) break;
                    await Task.Delay(500);
                }
                if (!inst.Process.HasExited)
                {
                    GameSession.Cancel(inst.Process);
                }
            }
            Host?.ModpackLog($"Closed {exp.Title} Instance {inst.Number} ({inst.Username}, PID {inst.Process.Id}).");
        });
    }

    private async void CloseAllInstances(ExperienceDefinition exp, List<RunningInstance> runningList, bool busy, TextBlock statusText, ProgressBar progressBar)
    {
        var toClose = runningList.ToList();
        if (toClose.Count == 0) return;
        string msg = toClose.Count > 1
            ? $"Close all {toClose.Count} {exp.Title} instances?\n\nUnsaved progress may be lost if closed forcefully."
            : $"Close {exp.Title} instance?\n\nUnsaved progress may be lost if closed forcefully.";
        if (Host is { } host && !await host.ConfirmModpackAsync("Close All Instances", msg, "Close All"))
            return;

        SetStatusText(statusText, toClose.Count > 1 ? $"Closing all {toClose.Count} {exp.Title} instances..." : $"Closing {exp.Title} instance...");

        _ = Task.Run(async () =>
        {
            var graceful = new List<RunningInstance>();
            foreach (var inst in toClose)
            {
                bool closed = false;
                try
                {
                    closed = inst.Process.CloseMainWindow();
                }
                catch { }
                if (!closed)
                {
                    GameSession.Cancel(inst.Process);
                }
                else
                {
                    graceful.Add(inst);
                }
            }
            for (int i = 0; i < 60; i++)
            {
                if (graceful.All(inst => inst.Process.HasExited)) break;
                await Task.Delay(500);
            }
            foreach (var inst in graceful)
            {
                if (!inst.Process.HasExited)
                {
                    GameSession.Cancel(inst.Process);
                }
            }
            foreach (var inst in toClose)
            {
                Host?.ModpackLog($"Closed {exp.Title} Instance {inst.Number} ({inst.Username}, PID {inst.Process.Id}).");
            }
        });
    }

    private void ZeroSmpAutoJoin_Changed(object? sender, RoutedEventArgs e)
    {
        if (_syncingAutoJoin || Host is not { } host) return;
        host.ModpackSettings.ZeroSmpAutoJoin = ZeroSmpAutoJoinCheck.IsChecked == true;
        host.ModpackSettings.Save();
    }

    /// <summary>Play brings an outdated pack up to date first. Null: the new pack could not be fetched, so the installed one starts.</summary>
    private async Task<ModpackInstance?> UpdatePackAsync(ExperienceDefinition exp, string instanceId, Action<string> report, CancellationToken token)
    {
        try
        {
            report($"Updating {exp.Title} to the newest pack...");
            return await ExperiencesService.InstallExperienceAsync(exp, DataDirectory, report, token, Http, instanceId, update: true);
        }
        catch (ExperiencesService.PackUpdateUnavailableException error)
        {
            Host?.ModpackLog($"{exp.Title} update failed, starting the installed version: {error.InnerException ?? error}");
            return null;
        }
    }

    private const string UpdateLaterNote = " The pack update failed and will be tried again next time.";

    private static async Task EnsureDefenderExclusionAsync(MainWindow host, ModpackInstance instance, Action<string> report, CancellationToken token)
    {
        if (!OperatingSystem.IsWindows() || instance.IsExternal) return;

        try
        {
            var settings = host.ModpackSettings;
            string choice = settings.DefenderExclusionChoice ?? "";
            if (string.Equals(choice, "no", StringComparison.OrdinalIgnoreCase)) return;

            string gameDir = instance.GameDirectory;
            if (!DefenderExclusion.IsSafeTarget(gameDir, DataDirectory)) return;
            if (settings.DefenderExcludedPaths.Any(p => !string.IsNullOrWhiteSpace(p) && SafeFileOps.PathsEqual(p, gameDir))) return;

            string modsDir = Path.Combine(gameDir, "mods");
            if (!Directory.Exists(modsDir) || Directory.EnumerateFiles(modsDir, "*.jar").Take(100).Count() < 100) return;

            if (!await Task.Run(DefenderExclusion.IsRealtimeProtectionOn, token)) return;

            if (string.IsNullOrEmpty(choice))
            {
                bool confirmed = await host.ConfirmModpackAsync(
                    "Faster loading",
                    "Windows Defender scans every mod file the first time the game starts after an install or update. Excluding this pack's folder makes that start about 10 seconds faster. Files in that folder will no longer be scanned. Windows will ask for permission once.",
                    "Exclude folder",
                    "Not now",
                    danger: false);

                if (!confirmed)
                {
                    settings.DefenderExclusionChoice = "no";
                    settings.Save();
                    return;
                }

                settings.DefenderExclusionChoice = "yes";
                settings.Save();
            }
            else if (!string.Equals(choice, "yes", StringComparison.OrdinalIgnoreCase))
            {
                return;
            }

            if (await DefenderExclusion.AddAsync(gameDir, DataDirectory))
            {
                string fullPath = Path.TrimEndingDirectorySeparator(Path.GetFullPath(gameDir));
                if (!settings.DefenderExcludedPaths.Any(p => !string.IsNullOrWhiteSpace(p) && SafeFileOps.PathsEqual(p, fullPath)))
                    settings.DefenderExcludedPaths.Add(fullPath);
                settings.Save();
                host.ModpackLog($"Added Windows Defender exclusion for '{fullPath}'.");
            }
            else
            {
                settings.DefenderExclusionChoice = "no";
                settings.Save();
                string message = $"Could not add Windows Defender exclusion for '{gameDir}'; continuing launch.";
                report(message);
                host.ModpackLog(message);
            }
        }
        catch (OperationCanceledException)
        {
            throw;
        }
        catch (Exception ex)
        {
            string message = $"Windows Defender exclusion skipped: {ex.Message}";
            report(message);
            host.ModpackLog(message);
        }
    }

    private async void PlayInvite(InviteCard card, bool joinServer = false)
    {
        var relaunch = card.Relaunch;
        card.Relaunch = null;
        var crashNote = card.CrashNote;
        card.CrashNote = null;
        if (Host is not { } host) return;
        if (!card.Card.IsVisible) return; // not invited, or the check for these accounts is still running
        if (card.Cts != null) return;
        if (HasRunningProcess(card.Running) && !host.ModpackSettings.AllowMultiInstance) return;

        var exp = card.Exp;
        var instanceId = card.InstanceId;
        if (string.Equals(instanceId, ExperiencesService.DevInstanceId(exp), StringComparison.OrdinalIgnoreCase))
        {
            ExperiencesService.EnsureDevExperienceSeeded(DataDirectory, exp);
        }

        bool installed = ExperiencesService.IsInstalled(DataDirectory, instanceId);
        card.Cts = new CancellationTokenSource();
        var token = card.Cts.Token;

        card.ProgressBar.IsVisible = true;
        card.ProgressBar.Value = 0;
        SetStatusText(card.StatusText, crashNote ?? ""); // an old "Failed:" must not show as the busy line
        RefreshState();

        void Report(string message) => Dispatcher.UIThread.Post(() => SetStatusText(card.StatusText, crashNote == null ? message : $"{crashNote} {message}"));

        try
        {
            ModpackInstance? instance = null;
            string updateNote = "";
            if (installed && !HasRunningProcess(card.Running) && ExperiencesService.HasPackUpdate(DataDirectory, exp, instanceId))
            {
                instance = await UpdatePackAsync(exp, instanceId, Report, token);
                if (instance == null) updateNote = UpdateLaterNote;
            }
            if (!installed)
            {
                Report($"Installing {exp.Title} isolated instance...");
                instance = await ExperiencesService.InstallExperienceAsync(exp, DataDirectory, Report, token, Http, instanceId);
            }
            else
            {
                instance ??= ExperiencesService.GetInstance(DataDirectory, instanceId)
                           ?? await ExperiencesService.InstallExperienceAsync(exp, DataDirectory, Report, token, Http, instanceId);
            }

            card.RamBox.Commit();
            instance.MaxRamMb = card.RamBox.Mb;
            Modpacks.Save(instance);

            await ExperiencesService.ApplyPendingPatchesAsync(DataDirectory, instance.Id, Http, Report, token, ExperiencesService.BundledPatchesDirectory);
            // Patched mods can need a newer Fabric Loader than the one the instance was installed with.
            if (instance.LoaderVersion != exp.LoaderVersion)
            {
                instance.LoaderVersion = exp.LoaderVersion;
                Modpacks.Save(instance);
            }

            Report("Signing in...");
            var session = await host.ResolveModpackSessionAsync(token, instance.GameDirectory);

            await EnsureDefenderExclusionAsync(host, instance, Report, token);

            Report($"Preparing Minecraft {exp.McVersion} & Fabric {exp.LoaderVersion}...");
            var process = await ModpackLauncher.LaunchAsync(DataDirectory, instance, session, host.ModpackSettings, JavaService.Instance, Http, Report, token,
                relaunch?.Server ?? (joinServer && relaunch == null ? exp.ServerAddress : null), relaunch?.World);
            var launchedUtc = DateTime.UtcNow;
            InstanceAnalyticsService.RecordLaunch(instance.Directory, instance.Id);

            int instNumber = NextInstanceNumber(card.Running);
            var runningInst = new RunningInstance(instNumber, session.Username ?? "Player", process);
            card.Running.Add(runningInst);
            process.EnableRaisingEvents = true;
            process.Exited += (_, _) => Dispatcher.UIThread.Post(() =>
            {
                DateTime? start = null;
                try { start = process.StartTime.ToUniversalTime(); } catch { }
                var sessionDuration = start != null ? DateTime.UtcNow - start.Value : (DateTime.UtcNow - launchedUtc);
                InstanceAnalyticsService.RecordSessionExit(instance.Directory, instance.Id, sessionDuration);
                if (host.ModpackSettings.SyncScreenshotsToGlobal)
                    _ = Task.Run(() => InstanceScreenshots.Move(instance, SharedContentService.Instance.ScreenshotsDirectory));
                card.Running.Remove(runningInst);
                bool wasCancelled = GameSession.WasCancelled(process);
                int code = process.ExitCode;
                host.ModpackLog($"{exp.Title} Instance {instNumber} ({runningInst.Username}) closed (exit code {code}).");
                if (code == 0 && ModpackLauncher.ShouldUseStartupBoost(instance))
                {
                    var boostSettings = host.ModpackSettings;
                    var seedKey = ModpackLauncher.StartupBoostSeedKey(instance);
                    _ = Task.Run(() => StartupBoost.PromoteToSharedSeed(DataDirectory, instance.GameDirectory, instance.McVersion, boostSettings, host.ModpackLog, seedKey));
                }
                if (!wasCancelled)
                {
                    SetStatusText(card.StatusText, code == 0
                        ? $"Instance {instNumber} ({runningInst.Username}) closed."
                        : $"Instance {instNumber} ({runningInst.Username}) closed with exit code {code}. See logs in Open Folder.");
                }
                if (!HasRunningProcess(card.Running) && card.Cts == null) card.ProgressBar.IsVisible = false;
                RefreshState();
                host.ApplyNextAccountRequest(instance.GameDirectory);
                host.ApplyNextVersionRequest(instance.GameDirectory);
                // Closed from the in-game shader toggle: start again on the other renderer, back in the world or on the server.
                if (!wasCancelled && GraphicsRenderer.TakeRelaunch(instance.GameDirectory, host.ModpackLog) is { } next)
                {
                    card.Relaunch = next;
                    PlayInvite(card);
                }
                // A crash: start the same pack again, within the same loop guard as the client profiles.
                else if (!wasCancelled && AutoRelaunchPolicy.IsEnabledFor(host.ModpackSettings, exp == ExperiencesService.ArashRyleigh))
                {
                    var uptime = AutoRelaunchPolicy.CalculateUptime(start);
                    if (!CrashReporter.IsRealCrash(instance.GameDirectory, code, start?.ToLocalTime() ?? launchedUtc.ToLocalTime(), uptime, TimeSpan.FromSeconds(20))) return;
                    bool relaunchNow = card.RelaunchPolicy.ShouldRelaunch(uptime, wasCancelled, DateTimeOffset.UtcNow, out var reason);
                    host.ModpackLog($"{exp.Title} [Crash Detection] {reason}");
                    if (!relaunchNow) return;
                    card.CrashNote = $"Relaunched after a crash (exit code {code}).";
                    PlayInvite(card, joinServer); // a crash after Join Server rejoins
                }
            });

            Report($"{exp.Title} Instance {instNumber} started as {session.Username}!{updateNote}");
            host.ModpackLog($"Started {exp.Title} Instance {instNumber} (Fabric {exp.LoaderVersion}, Minecraft {exp.McVersion}) PID {process.Id}.");
            RefreshState();
        }
        catch (OperationCanceledException)
        {
            Report("Action cancelled.");
        }
        catch (Exception error)
        {
            ReportFailure(card.StatusText, "Failed: " + error.Message);
            host.ModpackLog($"{exp.Title} error: {error}");
        }
        finally
        {
            card.Cts?.Dispose();
            card.Cts = null;
            if (!HasRunningProcess(card.Running)) card.ProgressBar.IsVisible = false;
            RefreshState();
        }
    }

    private async void ReinstallInvite(InviteCard card)
    {
        if (Host is not { } host) return;
        bool confirmed = await host.ConfirmModpackAsync(
            $"Reinstall {card.Exp.Title}",
            "This will re-copy the modpack mods and default configurations. Your singleplayer worlds in saves/ will NOT be deleted.",
            "Reinstall");

        if (!confirmed) return;

        card.Cts = new CancellationTokenSource();
        card.ProgressBar.IsVisible = true;
        SetStatusText(card.StatusText, ""); // an old "Failed:" must not show as the busy line
        RefreshState();

        void Report(string message) => Dispatcher.UIThread.Post(() => SetStatusText(card.StatusText, message));

        try
        {
            Report($"Reinstalling {card.Exp.Title}...");
            await ExperiencesService.InstallExperienceAsync(card.Exp, DataDirectory, Report, card.Cts.Token, Http, card.InstanceId);
            Report($"{card.Exp.Title} reinstalled successfully.");
        }
        catch (OperationCanceledException)
        {
            Report("Action cancelled.");
        }
        catch (Exception ex)
        {
            ReportFailure(card.StatusText, "Reinstall failed: " + ex.Message);
        }
        finally
        {
            card.Cts?.Dispose();
            card.Cts = null;
            card.ProgressBar.IsVisible = false;
            RefreshState();
        }
    }

    private async void ZeroSmpPlay_Click(object? sender, RoutedEventArgs e)
    {
        if (Host is not { } host) return;
        if (_zeroSmpCts != null) return;
        if (HasRunningProcess(_runningZeroSmp) && !host.ModpackSettings.AllowMultiInstance) return;
        bool retry = _raceRetry;
        _raceRetry = false;

        var instanceId = ZeroSmpInstanceId;
        if (string.Equals(instanceId, ExperiencesService.ZeroSmpDevId, StringComparison.OrdinalIgnoreCase))
        {
            ExperiencesService.EnsureDevZeroSmpSeeded(DataDirectory);
        }

        bool installed = ExperiencesService.IsInstalled(DataDirectory, instanceId);
        _zeroSmpCts = new CancellationTokenSource();
        var token = _zeroSmpCts.Token;

        ZeroSmpProgressBar.IsVisible = true;
        ZeroSmpProgressBar.Value = 0;
        SetStatusText(ZeroSmpStatusText, ""); // an old "Failed:" must not show as the busy line
        RefreshState();

        void Report(string message) => Dispatcher.UIThread.Post(() => SetStatusText(ZeroSmpStatusText, message));

        try
        {
            ModpackInstance? instance = null;
            string updateNote = "";
            if (installed && !HasRunningProcess(_runningZeroSmp) && ExperiencesService.HasPackUpdate(DataDirectory, ExperiencesService.ZeroSmp, instanceId))
            {
                instance = await UpdatePackAsync(ExperiencesService.ZeroSmp, instanceId, Report, token);
                if (instance == null) updateNote = UpdateLaterNote;
            }
            if (!installed)
            {
                Report("Installing Zero SMP isolated instance...");
                instance = await ExperiencesService.InstallZeroSmpAsync(DataDirectory, Report, token, Http, instanceId);
            }
            else
            {
                instance ??= ExperiencesService.GetInstance(DataDirectory, instanceId)
                           ?? await ExperiencesService.InstallZeroSmpAsync(DataDirectory, Report, token, Http, instanceId);
            }

            // Save user RAM setting if changed
            ZeroSmpRamBox.Commit();
            instance.MaxRamMb = ZeroSmpRamBox.Mb;
            Modpacks.Save(instance);

            // Pack patches (new mods, retired mods, key defaults, config) not applied yet, the launcher's bundled ones included; the Lads Core in the pack is brought to this
            // launcher's build by ModpackLauncher before the game starts.
            await ExperiencesService.ApplyPendingPatchesAsync(DataDirectory, instance.Id, Http, Report, token, ExperiencesService.BundledPatchesDirectory);

            ExperiencesService.EnsureZeroSmpServer(instance.GameDirectory);

            Report("Signing in...");
            var session = await host.ResolveModpackSessionAsync(token, instance.GameDirectory);

            await EnsureDefenderExclusionAsync(host, instance, Report, token);

            Report($"Preparing Minecraft {ExperiencesService.ZeroSmp.McVersion} & {FormatLoader(ExperiencesService.ZeroSmp.Loader)} {ExperiencesService.ZeroSmp.LoaderVersion}...");
            string? joinServer = host.ModpackSettings.ZeroSmpAutoJoin ? ExperiencesService.ZeroSmp.ServerAddress : null;
            var process = await ModpackLauncher.LaunchAsync(DataDirectory, instance, session, host.ModpackSettings, JavaService.Instance, Http, Report, token, joinServer);
            var launchedUtc = DateTime.UtcNow;
            InstanceAnalyticsService.RecordLaunch(instance.Directory, instance.Id);

            int instNumber = NextInstanceNumber(_runningZeroSmp);
            var runningInst = new RunningInstance(instNumber, session.Username ?? "Player", process);
            _runningZeroSmp.Add(runningInst);
            process.EnableRaisingEvents = true;
            process.Exited += (_, _) => Dispatcher.UIThread.Post(() =>
            {
                DateTime? start = null;
                try { start = process.StartTime.ToUniversalTime(); } catch { }
                var sessionDuration = start != null ? DateTime.UtcNow - start.Value : (DateTime.UtcNow - launchedUtc);
                InstanceAnalyticsService.RecordSessionExit(instance.Directory, instance.Id, sessionDuration);
                if (host.ModpackSettings.SyncScreenshotsToGlobal)
                    _ = Task.Run(() => InstanceScreenshots.Move(instance, SharedContentService.Instance.ScreenshotsDirectory));
                _runningZeroSmp.Remove(runningInst);
                bool wasCancelled = GameSession.WasCancelled(process);
                int code = process.ExitCode;
                host.ModpackLog($"Zero SMP Instance {instNumber} ({runningInst.Username}) closed (exit code {code}).");
                if (!wasCancelled)
                {
                    SetStatusText(ZeroSmpStatusText, code == 0
                        ? $"Instance {instNumber} ({runningInst.Username}) closed."
                        : $"Instance {instNumber} ({runningInst.Username}) closed with exit code {code}. See logs in Open Folder.");
                }
                if (!HasRunningProcess(_runningZeroSmp) && _zeroSmpCts == null) ZeroSmpProgressBar.IsVisible = false;
                RefreshState();
                host.ApplyNextAccountRequest(instance.GameDirectory); // in-game account switcher
                host.ApplyNextVersionRequest(instance.GameDirectory); // closed from the in-game Switch Versions screen
                // Forge's parallel mod loading lost a known race (ModLoadingRace): start once more rather than leave the player at a crash.
                if (!wasCancelled && !retry && ModLoadingRace.FindSince(instance.GameDirectory, launchedUtc) is { } race)
                {
                    host.ModpackLog($"Zero SMP hit a known mod-loading race: {race}. Starting it once more.");
                    _raceRetry = true;
                    ZeroSmpPlay_Click(null, new RoutedEventArgs());
                }
            });

            Report($"Zero SMP Instance {instNumber} started as {session.Username}!{updateNote}");
            host.ModpackLog($"Started Zero SMP Instance {instNumber} ({FormatLoader(ExperiencesService.ZeroSmp.Loader)} {ExperiencesService.ZeroSmp.LoaderVersion}, Minecraft {ExperiencesService.ZeroSmp.McVersion}) PID {process.Id}."
                + (joinServer == null ? "" : $" Auto-join: --quickPlayMultiplayer {ModpackLauncher.QuickPlayServer(process)}."));
            RefreshState();
        }
        catch (OperationCanceledException)
        {
            Report("Action cancelled.");
        }
        catch (Exception error)
        {
            ReportFailure(ZeroSmpStatusText, "Failed: " + error.Message);
            host.ModpackLog($"Zero SMP error: {error}");
        }
        finally
        {
            _zeroSmpCts?.Dispose();
            _zeroSmpCts = null;
            if (!HasRunningProcess(_runningZeroSmp)) ZeroSmpProgressBar.IsVisible = false;
            RefreshState();
        }
    }

    private void ZeroSmpFolder_Click(object? sender, RoutedEventArgs e) =>
        OpenExperienceFolder(ZeroSmpInstanceId, ZeroSmpStatusText);

    private static void OpenExperienceFolder(string instanceId, TextBlock statusText)
    {
        var gameDir = Path.Combine(ExperiencesService.InstanceDirectory(DataDirectory, instanceId), "minecraft");
        if (!Directory.Exists(gameDir)) gameDir = ExperiencesService.InstanceDirectory(DataDirectory, instanceId);
        if (!Directory.Exists(gameDir)) Directory.CreateDirectory(gameDir);

        try
        {
            Process.Start(new ProcessStartInfo
            {
                FileName = gameDir,
                UseShellExecute = true
            });
        }
        catch (Exception ex)
        {
            SetStatusText(statusText, "Could not open folder: " + ex.Message);
        }
    }

    private async void ZeroSmpReinstall_Click(object? sender, RoutedEventArgs e)
    {
        if (Host is not { } host) return;
        bool confirmed = await host.ConfirmModpackAsync(
            "Reinstall Zero SMP",
            "This will re-copy the modpack mods and default configurations. Your singleplayer worlds in saves/ will NOT be deleted.",
            "Reinstall");

        if (!confirmed) return;

        _zeroSmpCts = new CancellationTokenSource();
        ZeroSmpProgressBar.IsVisible = true;
        SetStatusText(ZeroSmpStatusText, ""); // an old "Failed:" must not show as the busy line
        RefreshState();

        void Report(string message) => Dispatcher.UIThread.Post(() => SetStatusText(ZeroSmpStatusText, message));

        try
        {
            Report("Reinstalling Zero SMP...");
            await ExperiencesService.InstallZeroSmpAsync(DataDirectory, Report, _zeroSmpCts.Token, Http, ZeroSmpInstanceId);
            Report("Zero SMP reinstalled successfully.");
        }
        catch (OperationCanceledException)
        {
            Report("Action cancelled.");
        }
        catch (Exception ex)
        {
            ReportFailure(ZeroSmpStatusText, "Reinstall failed: " + ex.Message);
        }
        finally
        {
            _zeroSmpCts?.Dispose();
            _zeroSmpCts = null;
            ZeroSmpProgressBar.IsVisible = false;
            RefreshState();
        }
    }
}
