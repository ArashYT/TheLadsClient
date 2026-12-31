using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using Avalonia.Interactivity;
using CmlLib.Core.Auth;
using TheLadsLauncher.Models;
using TheLadsLauncher.Services;

namespace TheLadsLauncher;

// The Modpacks tab's needs from the window: the selected account's session, settings, the log and a confirm dialog.
public partial class MainWindow
{
    internal LauncherSettings ModpackSettings => settings;
    internal void ModpackLog(string message) => Log("[Modpacks] " + message);
    /// <summary>The launcher log's last lines, sent along with a game's logs ("Send logs to Lads").</summary>
    internal static string RecentLauncherLog() => GetRecentLogText(800);
    internal Task<bool> ConfirmModpackAsync(string title, string message, string confirm) =>
        ShowLadsDialogAsync(title, message, confirm, "Cancel", danger: true);

    internal Task<bool> ConfirmModpackAsync(string title, string message, string confirm, string cancel, bool danger = false) =>
        ShowLadsDialogAsync(title, message, confirm, cancel, danger);

    /// <summary>Asked for every new modpack: true with the Lads Core, false without it, null when the player backed out.</summary>
    internal async Task<bool?> AskLadsCoreAsync() => await ShowLadsChoiceAsync("Add the Lads Core to this modpack?",
        "The Lads Core is The Lads Client's own mod. It adds the Lads menu, on-screen info (FPS, coordinates, armour and more), "
        + "modules you can switch on and off, and performance improvements.\n\n"
        + "The modpack's own mods and worlds stay as they are. Without it, you get the pack as its maker built it.\n\n"
        + "You can change this later on the modpack's Overview tab.",
        new[] { ("Add Lads Core", false, true), ("No, leave it out", false, true) }) switch { 0 => true, 1 => false, _ => null };

    internal IReadOnlyList<AccountChoice> GetLaunchAccountChoices() =>
        LaunchAccountSelector?.Items.OfType<AccountChoice>().ToList() ?? new List<AccountChoice>();

    internal string SelectedLaunchAccountName => ResolveLaunchAccountName();

    internal void SelectLaunchAccount(string accountName)
    {
        if (string.IsNullOrWhiteSpace(accountName)) return;
        _launchAccountOverride = string.Equals(accountName, _selectedAccount, StringComparison.OrdinalIgnoreCase) ? "" : accountName;
        if (LaunchAccountSelector != null)
        {
            _populatingLaunchSelector = true;
            try
            {
                LaunchAccountSelector.SelectedItem = LaunchAccountSelector.Items
                    .OfType<AccountChoice>()
                    .FirstOrDefault(c => string.Equals(c.Name, accountName, StringComparison.OrdinalIgnoreCase));
            }
            finally
            {
                _populatingLaunchSelector = false;
            }
        }
        Log(string.IsNullOrEmpty(_launchAccountOverride)
            ? "[Launcher] Launch account set to main account."
            : $"[Launcher] Next launch will use alt account: {_launchAccountOverride} (main unchanged).");
    }

    private async void NavModpacks_Click(object? sender, RoutedEventArgs e)
    {
        if (ModpacksPage.IsVisible) ModpacksPage.ShowLibrary(); // pressed again inside a sub-screen (Add Content ...): back to the library
        NavigateTo("Modpacks");
        await ModpacksPage.LoadAsync();
    }

    /// <summary>The account Play would use, signed in as LaunchGame does: silently, then Microsoft's sign-in window when asked for.
    /// <paramref name="gameDirectory"/> (the launcher's own instances only, never another launcher's folder) also gets the in-game
    /// account switcher's list, as LaunchGame writes it for a profile: without it Core makes up an offline "LadsPlayer".</summary>
    internal async Task<MSession> ResolveModpackSessionAsync(CancellationToken token, string? gameDirectory = null)
    {
        var session = await SignInModpackAccountAsync(token);
        if (gameDirectory != null)
            await WriteLaunchAccountFilesAsync(session, GetAccountSummaries().Any(a => a.type == "offline"
                && string.Equals(a.username, session.Username, StringComparison.OrdinalIgnoreCase)), gameDirectory);
        return session;
    }

    public static MSession? ResolveOfflineModpackSession(string user, IEnumerable<AccountSummary> accounts, bool devOfflineAllowed)
    {
        if (accounts.Any(a => a.type == "offline" && string.Equals(a.username, user, StringComparison.OrdinalIgnoreCase)))
        {
            if (!devOfflineAllowed)
                throw new InvalidOperationException("Offline accounts are only available in debug builds. Sign in with a Microsoft account.");
            return AccountIdentity.CreateOfflineSession(user);
        }
        return null;
    }

    /// <summary>A running game asks to switch to another account in place (AccountSwitchPipe): a fresh token, silently (no sign-in window
    /// pops up over the game), or why not. The refresh token never leaves the launcher.</summary>
    private async Task<AccountTokenReply> ResolveSwitchTokenAsync(AccountSwitchRequest request, CancellationToken token)
    {
        if (request.Type != "microsoft")
            return IsDevOfflineAllowed ? AccountTokenReply.Of("0") : AccountTokenReply.Refuse("Offline accounts are only available in debug builds.");
        var account = loginHandler.AccountManager.GetAccounts().OfType<CmlLib.Core.Auth.Microsoft.Sessions.JEGameAccount>()
            .FirstOrDefault(a => string.Equals(a.Profile?.Username, request.Username, StringComparison.OrdinalIgnoreCase)
                && string.Equals(a.Profile?.UUID?.Replace("-", ""), request.Uuid.Replace("-", ""), StringComparison.OrdinalIgnoreCase));
        if (account == null) return AccountTokenReply.Refuse($"{request.Username} is no longer saved in the launcher.");
        try
        {
            var session = await loginHandler.AuthenticateSilently(account, token);
            return string.IsNullOrEmpty(session.AccessToken)
                ? AccountTokenReply.Refuse($"The launcher could not sign in {request.Username}.")
                : AccountTokenReply.Of(session.AccessToken);
        }
        catch (Exception error) when (MicrosoftAccountService.NeedsInteractiveLogin(error))
        {
            return AccountTokenReply.Refuse($"Sign in to {request.Username} again in the launcher.");
        }
        catch (Exception error)
        {
            Log($"[Accounts] Could not refresh {request.Username} for the running game: {MicrosoftAccountService.DescribeError(error)}");
            return AccountTokenReply.Refuse($"The launcher could not refresh {request.Username}. Check your connection.");
        }
    }

    /// <summary>A running game's switcher removes a saved account (AccountSwitchPipe): the Accounts page's removal, the game asked its player first.
    /// An account already gone counts as done. An empty error means done.</summary>
    private async Task<AccountTokenReply> RemoveAccountForGameAsync(AccountSwitchRequest request)
    {
        if (_addingAccount || _launching) return AccountTokenReply.Refuse("The launcher is busy. Try again in a moment.");
        var saved = GetAccountSummaries().FirstOrDefault(a => a.type == request.Type
            && string.Equals(a.username, request.Username, StringComparison.OrdinalIgnoreCase)
            && string.Equals(a.uuid.Replace("-", ""), request.Uuid.Replace("-", ""), StringComparison.OrdinalIgnoreCase));
        if (saved == null)
        {
            LoadAccounts();
            return AccountTokenReply.Refuse("");
        }
        return await RemoveAccountAsync(saved.username, saved.type == "offline")
            ? AccountTokenReply.Refuse("")
            : AccountTokenReply.Refuse($"The launcher could not remove {saved.username}. Try again.");
    }

    private async Task<MSession> SignInModpackAccountAsync(CancellationToken token)
    {
        if (string.IsNullOrWhiteSpace(_selectedAccount)) throw new InvalidOperationException("Add or select an account on the Accounts page first.");
        string user = ResolveLaunchAccountName();
        if (ResolveOfflineModpackSession(user, GetAccountSummaries(), IsDevOfflineAllowed) is { } offlineSession)
            return offlineSession;
        if (!Guid.TryParse(settings.MicrosoftClientId, out var clientId) || clientId == Guid.Empty)
            throw new InvalidOperationException("Configure your approved Microsoft application ID in Settings before launching a Microsoft account.");
        var account = loginHandler.AccountManager.GetAccounts()
            .FirstOrDefault(a => (a as CmlLib.Core.Auth.Microsoft.Sessions.JEGameAccount)?.Profile?.Username == user)
            ?? throw new InvalidOperationException("The selected account is no longer saved. Add it again before launching.");
        try
        {
            try { return await loginHandler.AuthenticateSilently(account, token); }
            catch (Exception silent) when (MicrosoftAccountService.NeedsInteractiveLogin(silent) && !token.IsCancellationRequested && _authCts == null)
            {
                _authCts = CancellationTokenSource.CreateLinkedTokenSource(token);
                _authCts.CancelAfter(TimeSpan.FromMinutes(16));
                try { return await loginHandler.AuthenticateInteractively(account, cancellationToken: _authCts.Token); }
                finally
                {
                    _msalProvider?.CompleteDialog();
                    _authCts?.Dispose();
                    _authCts = null;
                }
            }
        }
        catch (Exception error) when (!token.IsCancellationRequested && error is not InvalidOperationException)
        {
            throw new InvalidOperationException(MicrosoftAccountService.DescribeError(error), error);
        }
    }

    /// <summary>--preview-modpacks &lt;outputDir&gt; (sandbox only; Program.Main refuses it otherwise): the tab's screens, then exit.</summary>
    private async Task RunModpacksPreviewAsync(string output)
    {
        Directory.CreateDirectory(output);
        NavigateTo("Modpacks");
        await ModpacksPage.LoadAsync();
        await Task.Delay(1500);
        SaveWindowScreenshot(Path.Combine(output, "modpacks-grid.png"));
        ModpacksPage.ShowCreate();
        await Task.Delay(500);
        SaveWindowScreenshot(Path.Combine(output, "modpacks-create.png"));
        ModpacksPage.PressCreateEmpty();
        await Task.Delay(300);
        SaveWindowScreenshot(Path.Combine(output, "modpacks-create-error.png"));
        ModpacksPage.FillCreate("Survival with friends", "quilt");
        await Task.Delay(300);
        SaveWindowScreenshot(Path.Combine(output, "modpacks-create-filled.png"));
        ModpacksPage.FillCreate("Old school", "forge");
        await Task.Delay(300);
        SaveWindowScreenshot(Path.Combine(output, "modpacks-create-forge.png"));
        ModpacksPage.HideCreate();
        ModpacksPage.ShowBrowse();
        for (int i = 0; i < 40 && !ModpacksPage.BrowseLoaded; i++) await Task.Delay(500);
        await Task.Delay(2500); // icons
        SaveWindowScreenshot(Path.Combine(output, "modpacks-browse.png"));
        ModpacksPage.ShowExternal(); // LADS_EXTERNAL_ROOTS points the scan at sandbox instances
        await Task.Delay(3000);
        SaveWindowScreenshot(Path.Combine(output, "modpacks-external.png"));
        await ModpacksPage.PressImportAsync();
        await Task.Delay(1000);
        SaveWindowScreenshot(Path.Combine(output, "modpacks-imported.png"));
        if (Modpacks.List(_pathService.BaseDirectory).FirstOrDefault() is { } first)
        {
            ModpacksPage.OpenManage(first);
            await Task.Delay(4000); // Modrinth's version list
            SaveWindowScreenshot(Path.Combine(output, "modpacks-manage.png"));
            ModpacksPage.ShowManageOverview(); // the instance settings card (Lads Core toggle)
            await Task.Delay(800);
            SaveWindowScreenshot(Path.Combine(output, "modpacks-overview.png"));
            ModpacksPage.PressAddContent();
            await Task.Delay(4000); // Modrinth's search
            SaveWindowScreenshot(Path.Combine(output, "modpacks-addcontent.png"));
            // Paging: scrolling to the end loads the next page by itself.
            for (int page = 1; page <= 2; page++)
            {
                int before = ModpacksPage.AddContentShown;
                ModpacksPage.ScrollAddContentToEnd();
                await Task.Delay(300);
                for (int i = 0; i < 40 && (ModpacksPage.AddContentBusy || ModpacksPage.AddContentShown == before); i++) await Task.Delay(250);
                File.AppendAllText(Path.Combine(output, "preview.log"), $"Add Content page {page + 1}: {before} -> {ModpacksPage.AddContentShown} rows ({ModpacksPage.AddContentCountText}){Environment.NewLine}");
            }
            await Task.Delay(2500); // icons
            SaveWindowScreenshot(Path.Combine(output, "modpacks-addcontent-paged.png"));
        }
        // LADS_PREVIEW_MODPACK_PLAY=<instance id>: Play pressed on that instance (the selected account, a real game; QA holds the
        // machine-wide game lock), captured while it runs, then closed as a player closes it.
        if (Environment.GetEnvironmentVariable("LADS_PREVIEW_MODPACK_PLAY") is { Length: > 0 } playId
            && Modpacks.List(_pathService.BaseDirectory).FirstOrDefault(i => i.Id == playId) is { } played)
        {
            ModpacksPage.OpenManage(played);
            ModpacksPage.PressPlay();
            for (int i = 0; i < 600 && ModpacksPage.RunningGame(played.Id) == null && !ModpacksPage.ManageStatusText.Contains("failed"); i++) await Task.Delay(500);
            Console.WriteLine("Play: " + ModpacksPage.ManageStatusText);
            SaveWindowScreenshot(Path.Combine(output, "modpacks-play-started.png"));
            if (ModpacksPage.RunningGame(played.Id) is { } game)
            {
                await Task.Delay(45000);
                SaveWindowScreenshot(Path.Combine(output, "modpacks-running.png"));
                game.CloseMainWindow();
                if (!game.WaitForExit(45000)) game.Kill(entireProcessTree: true);
                await Task.Delay(1500);
                Console.WriteLine("Closed: " + ModpacksPage.ManageStatusText);
                SaveWindowScreenshot(Path.Combine(output, "modpacks-after-exit.png"));
            }
        }
        Close();
    }
}
