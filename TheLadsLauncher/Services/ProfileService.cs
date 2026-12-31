using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;
using TheLadsLauncher.Models;

namespace TheLadsLauncher.Services;

public class ProfileService : IProfileService
{
    private static ProfileService? _instance;
    public static ProfileService Instance => _instance ??= new ProfileService(PathService.Instance, SharedContentService.Instance);

    private readonly IPathService _pathService;
    private readonly SharedContentService _sharedContent;
    private readonly string _profilesConfigPath;
    private readonly List<LauncherProfile> _profiles = new();
    /// <summary>Saved profiles of a dropped version (<see cref="GameVersionPolicy.IsDropped"/>): written back to profiles.json as
    /// they were, never listed, launched or deleted.</summary>
    private readonly List<LauncherProfile> _dropped = new();
    private string _activeProfileId = GameVersionPolicy.DefaultMinecraftVersion;
    private bool _primaryParsed;
    public string? StartupWarning { get; private set; }

    // There is deliberately no constructor without the shared-content root: tests must pass a sandbox root.
    public ProfileService(IPathService pathService, SharedContentService sharedContent)
    {
        _pathService = pathService;
        _sharedContent = sharedContent;
        _profilesConfigPath = Path.Combine(_pathService.BaseDirectory, "profiles.json");
        LoadProfiles();
    }

    public IReadOnlyList<LauncherProfile> GetProfiles()
    {
        lock (_profiles)
        {
            return _profiles.ToList();
        }
    }

    public LauncherProfile? GetProfile(string id)
    {
        lock (_profiles)
        {
            return _profiles.FirstOrDefault(p => string.Equals(p.Id, id, StringComparison.OrdinalIgnoreCase));
        }
    }

    public LauncherProfile GetActiveProfile()
    {
        lock (_profiles)
        {
            var profile = _profiles.FirstOrDefault(p => string.Equals(p.Id, _activeProfileId, StringComparison.OrdinalIgnoreCase));
            if (profile != null) return profile;

            if (_profiles.Count > 0)
            {
                _activeProfileId = _profiles[0].Id;
                return _profiles[0];
            }

            var defaultProfile = CreateDefaultProfiles().First();
            _profiles.Add(defaultProfile);
            _activeProfileId = defaultProfile.Id;
            SaveProfilesToDisk();
            return defaultProfile;
        }
    }

    public void SetActiveProfile(string id)
    {
        lock (_profiles)
        {
            var exists = _profiles.Any(p => string.Equals(p.Id, id, StringComparison.OrdinalIgnoreCase));
            if (exists)
            {
                _activeProfileId = id;
                SaveProfilesToDisk();
            }
        }
    }

    public LauncherProfile CreateProfile(string name, string mcVersion, int javaMajor, bool isIsolated = false, string? fabricVersion = null)
    {
        var profile = new LauncherProfile
        {
            Id = Guid.NewGuid().ToString("N"),
            Name = name,
            MinecraftVersion = mcVersion,
            JavaMajorVersion = javaMajor,
            IsIsolated = isIsolated,
            FabricVersion = fabricVersion
        };

        lock (_profiles)
        {
            _profiles.Add(profile);
            SaveProfilesToDisk();
        }

        return profile;
    }

    public void AddProfile(LauncherProfile profile)
    {
        SaveProfile(profile);
    }

    public void SaveProfile(LauncherProfile profile)
    {
        lock (_profiles)
        {
            var index = _profiles.FindIndex(p => string.Equals(p.Id, profile.Id, StringComparison.OrdinalIgnoreCase));
            if (index >= 0)
            {
                _profiles[index] = profile;
            }
            else
            {
                _profiles.Add(profile);
            }
            SaveProfilesToDisk();
        }
    }

    public void SaveProfiles()
    {
        lock (_profiles)
        {
            SaveProfilesToDisk();
        }
    }

    public bool DeleteProfile(string id)
    {
        lock (_profiles)
        {
            // Do not delete if only one profile remains
            if (_profiles.Count <= 1) return false;

            var profile = _profiles.FirstOrDefault(p => string.Equals(p.Id, id, StringComparison.OrdinalIgnoreCase));
            if (profile != null)
            {
                _profiles.Remove(profile);
                if (string.Equals(_activeProfileId, id, StringComparison.OrdinalIgnoreCase))
                {
                    _activeProfileId = _profiles[0].Id;
                }
                SaveProfilesToDisk();
                return true;
            }
            return false;
        }
    }

    public Task SyncSharedToProfileAsync(LauncherProfile profile)
    {
        return PrepareProfileEnvironmentAsync(profile);
    }

    public Task PrepareProfileEnvironmentAsync(LauncherProfile profile) => PrepareProfileEnvironmentAsync(profile, null);

    /// <summary>
    /// Every profile, isolated or not, gets shared worlds, resource packs, shader packs and server list. IsIsolated only keeps
    /// the profile's own game settings (options.txt, keybinds) instead of syncing them through the launcher's shared folder.
    /// Minecraft 1.8.9 takes its settings other than the controls from Lunar Client's 1.8 profile instead when Lunar is installed
    /// (see SyncOptionsTo189): the controls are the same in every version.
    /// </summary>
    /// <param name="withoutSharedFolders">Only after the user chose to launch without shared worlds/packs this time
    /// (see <see cref="SharedContentUnavailableException"/>); not saved.</param>
    public async Task<SharedContentReport> PrepareProfileEnvironmentAsync(LauncherProfile profile, IProgress<string>? progress,
        CancellationToken cancellationToken = default, bool withoutSharedFolders = false)
    {
        var targetDir = _pathService.GetProfileDirectory(profile);
        var forge = GameVersionPolicy.UsesForge(profile.MinecraftVersion);
        if (forge) RefuseSharedGameFolder(profile, targetDir);
        Directory.CreateDirectory(targetDir);

        var coreEnabled = UsesCore(profile, targetDir, out var stateFileError);
        string? pinError = null;
        try { await ServerListService.PinLadsNetworkAsync(new ServerListTarget("", _sharedContent.ServersFile, _sharedContent.ServersLockFile)); }
        catch (Exception e) when (e is not OperationCanceledException) { pinError = $"The Lads Network was not pinned in the server list: {e.Message}"; }
        var report = await _sharedContent.PrepareProfileAsync(targetDir, profile.Name, LegacySharedServersFile, coreEnabled,
            progress, cancellationToken, shareFolders: !withoutSharedFolders);
        var warnings = report.Warnings.ToList();
        if (stateFileError != null) warnings.Add(stateFileError);
        if (pinError != null) warnings.Add(pinError);
        warnings.AddRange(await ModWelcomeSettings.PrepareAsync(targetDir, cancellationToken));
        try
        {
            new WorldCatalogService(_pathService.BaseDirectory).WriteGameSources(targetDir, _sharedContent.Root,
                WorldCatalogService.ProfileSources(GetProfiles(), _pathService));
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException or JsonException)
        { warnings.Add("World folder list could not be written: " + e.Message); }

        try
        {
            var screenshots = new ScreenshotCatalogService(_sharedContent.Root,
                discoverLaunchers: !Environment.GetCommandLineArgs().Any(a => a.StartsWith("--preview-", StringComparison.Ordinal)));
            screenshots.WriteGameSources(targetDir, GetProfiles().Select(p => new ScreenshotRoot(_pathService.GetProfileDirectory(p), "Lads · " + p.Name)), cancellationToken);
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException or JsonException)
        { warnings.Add("Screenshot folder list could not be written: " + e.Message); }

        // Shared settings and controls sync (options.txt and thelads_config.json)
        if (!profile.IsIsolated)
        {
            try
            {
                await Task.Run(() =>
                {
                    _pathService.EnsureDirectories();
                    // 1.9.0: every version's controls merged into the shared copy, once.
                    warnings.AddRange(SharedControls.MergeOnce(_pathService, SharedControls.Targets(GetProfiles())).Select(e => "Controls not merged: " + e));
                    // Settings → Controls changes made while this game ran, in case the launcher missed its exit.
                    SharedControls.ApplyPending(targetDir, profile.MinecraftVersion);
                    if (forge) SyncOptionsTo189(targetDir, profile.MinecraftVersion); // 1.8.9 has no renderer choice
                    else
                    {
                        // Game settings (options.txt, keybinds) follow the launcher's shared copy with smart cross-version keybind translation
                        GameOptionsService.SyncToInstance(_pathService.SharedOptionsFile, Path.Combine(targetDir, "options.txt"), profile.MinecraftVersion);
                        // What the launcher last wrote into options.txt (its renderer choice) travels with it.
                        SyncFileToInstance(SharedRendererOptionsState, Path.Combine(targetDir, GraphicsRenderer.OptionsStateFile));
                    }
                    // HUD layouts, client configuration and modules sync (the 1.8.9 Core reads the same thelads_config.json)
                    var sharedConfig = Path.Combine(_pathService.SharedDirectory, "thelads_config.json");
                    var targetConfig = Path.Combine(targetDir, "thelads_config.json");
                    if (File.Exists(sharedConfig)) SyncFileToInstance(sharedConfig, targetConfig);
                }, cancellationToken);
            }
            catch (Exception e) when (e is IOException or UnauthorizedAccessException)
            {
                warnings.Add($"Game settings (options.txt) were not synced: {e.Message}");
            }
        }
        SharedContentService.SyncLadsSettingsAcrossAllInstances(_pathService.BaseDirectory, targetDir, backgroundFanOut: true);
        // Authentication snapshots belong to the auth gateway, never timestamp-based sync.
        return report with { Warnings = warnings };
    }

    /// <summary>Startup pass over every profile folder whose game is not running (see SharedContentService.PrepareAllAsync).</summary>
    public Task<IReadOnlyDictionary<string, SharedContentReport>> PrepareAllProfilesSharedContentAsync(IProgress<string>? progress = null,
        CancellationToken cancellationToken = default)
    {
        SharedContentService.SyncLadsSettingsAcrossAllInstances(_pathService.BaseDirectory);
        var targets = GetProfiles().Select(p =>
        {
            var dir = _pathService.GetProfileDirectory(p);
            return (dir, p.Name, UsesCore(p, dir, out _));
        }).ToList();
        return _sharedContent.PrepareAllAsync(targets, LegacySharedServersFile, progress, cancellationToken);
    }

    /// <summary>Profiles whose game folder, links resolved, is not inside <paramref name="root"/>. The QA preview modes refuse to
    /// run while there are any: they migrate and link every profile folder, and a sandbox must never reach a real one.</summary>
    public IReadOnlyList<LauncherProfile> ProfilesOutside(string root)
    {
        var finalRoot = SafeFileOps.GetFinalPath(root);
        return GetProfiles().Where(p => !SafeFileOps.IsSameOrInside(SafeFileOps.GetFinalPath(_pathService.GetProfileDirectory(p)), finalRoot)).ToList();
    }

    /// <summary>After the game exits: options.txt back to the launcher's shared copy (unless isolated), then the fallback server-list reconcile.</summary>
    /// <param name="reconcileServerList">False when <see cref="GameSession.Attach"/> already reconciled the server list for this exit.</param>
    public async Task<SharedContentReport> SyncProfileToSharedAsync(LauncherProfile profile, bool reconcileServerList = true)
    {
        var targetDir = _pathService.GetProfileDirectory(profile);
        if (!Directory.Exists(targetDir)) return SharedContentReport.Empty;

        if (!profile.IsIsolated && GameVersionPolicy.UsesForge(profile.MinecraftVersion))
        {
            await Task.Run(() =>
            {
                _pathService.EnsureDirectories();
                // Controls changed while the game ran: Minecraft just wrote its old ones; they must not reach the shared copy.
                SharedControls.ApplyPending(targetDir, profile.MinecraftVersion);
                // Settings taken from Lunar never go back (Lunar is only read); the controls are the shared ones and do.
                GameOptionsService.SyncFromInstance(Path.Combine(targetDir, "options.txt"), _pathService.SharedOptionsFile, profile.MinecraftVersion,
                    controlsOnly: GameOptionsService.LunarOptions18(LunarRoot) != null);
                var sharedConfig = Path.Combine(_pathService.SharedDirectory, "thelads_config.json");
                var targetConfig = Path.Combine(targetDir, "thelads_config.json");
                if (File.Exists(targetConfig)) SyncFileFromInstance(targetConfig, sharedConfig);
            });
        }
        else if (!profile.IsIsolated)
        {
            await Task.Run(() =>
            {
                _pathService.EnsureDirectories();
                SharedControls.ApplyPending(targetDir, profile.MinecraftVersion);
                GameOptionsService.SyncFromInstance(Path.Combine(targetDir, "options.txt"), _pathService.SharedOptionsFile, profile.MinecraftVersion);
                SyncFileFromInstance(Path.Combine(targetDir, GraphicsRenderer.OptionsStateFile), SharedRendererOptionsState);
                var sharedConfig = Path.Combine(_pathService.SharedDirectory, "thelads_config.json");
                var targetConfig = Path.Combine(targetDir, "thelads_config.json");
                if (File.Exists(targetConfig)) SyncFileFromInstance(targetConfig, sharedConfig);
            });
        }
        SharedContentService.SyncLadsSettingsAcrossAllInstances(_pathService.BaseDirectory, targetDir);
        // Never restore instance account/profile snapshots over newer logins or removals.
        return reconcileServerList ? await _sharedContent.ReconcileFallbackServersAsync(targetDir) : SharedContentReport.Empty;
    }

    /// <summary>A 1.8.9 (Forge) profile must not use the global folder or a Fabric profile's game folder: Forge and Fabric mods
    /// cannot share a mods folder.</summary>
    private void RefuseSharedGameFolder(LauncherProfile profile, string gameDirectory)
    {
        var folder = SafeFileOps.GetFinalPath(gameDirectory);
        var other = SafeFileOps.PathsEqual(SafeFileOps.GetFinalPath(_sharedContent.Root), folder) ? $"the global Minecraft folder '{_sharedContent.Root}'"
            : GetProfiles().FirstOrDefault(p => !GameVersionPolicy.UsesForge(p.MinecraftVersion)
                && SafeFileOps.PathsEqual(SafeFileOps.GetFinalPath(_pathService.GetProfileDirectory(p)), folder)) is { } fabric ? $"'{fabric.Name}'" : null;
        if (other != null)
            throw new InvalidOperationException($"'{profile.Name}' uses the same game folder as {other} ('{gameDirectory}'). Minecraft {profile.MinecraftVersion} runs on Forge, and Forge and Fabric mods cannot share a mods folder, so it needs a game folder of its own. Nothing was changed.");
    }

    /// <summary>Lunar Client's folder (only ever read). Tests pass a sandbox.</summary>
    public string LunarRoot { get; init; } = GameOptionsService.LunarRoot();

    /// <summary>1.8.9's controls (keybinds translated to 1.8 key codes) come from the launcher's shared copy like every version's; its
    /// other game settings from Lunar Client's 1.8 profile when Lunar is installed, else from the shared copy too. Lunar's OptiFine
    /// settings (optionsof.txt) are copied in once.</summary>
    private void SyncOptionsTo189(string targetDir, string minecraftVersion)
    {
        var lunar = GameOptionsService.LunarOptions18(LunarRoot);
        GameOptionsService.SyncToInstance(_pathService.SharedOptionsFile, Path.Combine(targetDir, "options.txt"), minecraftVersion, lunar);
        var optiFine = Path.Combine(targetDir, "optionsof.txt");
        var lunarOptiFine = Path.Combine(LunarRoot, "profiles", "1.8", "optionsof.txt");
        if (lunar != null && !File.Exists(optiFine) && File.Exists(lunarOptiFine)) File.Copy(lunarOptiFine, optiFine);
        else if (lunar == null) GameOptionsService.EnsureDefaultOptions18(targetDir);
    }

    private string SharedRendererOptionsState => Path.Combine(Path.GetDirectoryName(_pathService.SharedOptionsFile)!, GraphicsRenderer.OptionsStateFile);

    // Kept only as the old launcher's list: it is merged into the shared servers.dat once, never written again.
    private string LegacySharedServersFile => Path.Combine(_pathService.SharedDirectory, "servers.dat");

    /// <summary>LadsCore reads the shared server list itself only on the Fabric versions it is enabled for; the 1.8.9 Core does not,
    /// so a 1.8.9 profile gets the launcher's synced copy.</summary>
    private static bool UsesCore(LauncherProfile profile, string gameDirectory, out string? stateFileError)
    {
        stateFileError = null;
        return GameVersionPolicy.RequiresFabric(profile.MinecraftVersion) && !string.IsNullOrWhiteSpace(profile.FabricVersion)
            && SharedContentService.IsCoreRequested(gameDirectory, out stateFileError);
    }

    private static void SyncFileToInstance(string sharedFile, string instanceFile)
    {
        if (!File.Exists(sharedFile))
        {
            if (File.Exists(instanceFile))
            {
                File.Copy(instanceFile, sharedFile, true);
            }
            return;
        }

        if (!File.Exists(instanceFile))
        {
            File.Copy(sharedFile, instanceFile, true);
            return;
        }

        var sharedTime = File.GetLastWriteTimeUtc(sharedFile);
        var instanceTime = File.GetLastWriteTimeUtc(instanceFile);
        if (sharedTime > instanceTime)
        {
            File.Copy(sharedFile, instanceFile, true);
        }
        else if (instanceTime > sharedTime)
        {
            File.Copy(instanceFile, sharedFile, true);
        }
    }

    private static void SyncFileFromInstance(string instanceFile, string sharedFile)
    {
        if (!File.Exists(instanceFile)) return;

        if (!File.Exists(sharedFile))
        {
            File.Copy(instanceFile, sharedFile, true);
            return;
        }

        var instanceTime = File.GetLastWriteTimeUtc(instanceFile);
        var sharedTime = File.GetLastWriteTimeUtc(sharedFile);
        if (instanceTime >= sharedTime)
        {
            File.Copy(instanceFile, sharedFile, true);
        }
    }

    private static string ReadProfilesFileWithRetry(string path)
    {
        for (int i = 0; i < 3; i++)
        {
            try
            {
                return File.ReadAllText(path);
            }
            catch (Exception ex) when (i < 2 && (ex is IOException or UnauthorizedAccessException))
            {
                Thread.Sleep(50);
            }
        }
        return File.ReadAllText(path);
    }

    private bool TryLoadProfiles(string path)
    {
        if (!File.Exists(path)) return false;

        string json;
        try
        {
            json = ReadProfilesFileWithRetry(path);
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
        {
            if (path == _profilesConfigPath)
            {
                // Do not replace an unreadable user profile file with defaults.
                throw new InvalidDataException($"Could not load '{path}'. Existing profiles were left intact; repair or restore this file before continuing.", ex);
            }
            return false;
        }

        if (string.IsNullOrWhiteSpace(json)) return false;

        ProfilesData? container;
        try
        {
            container = JsonSerializer.Deserialize<ProfilesData>(json);
        }
        catch (JsonException)
        {
            return false;
        }

        if (container?.Profiles == null || container.Profiles.Count == 0 || container.Profiles.Any(p => p == null))
            return false;

        _profiles.Clear();
        _profiles.AddRange(container.Profiles);
        _dropped.Clear();
        _dropped.AddRange(container.DroppedProfiles ?? new());
        // The built-in 26.2 entry is retired (1.13.24): not listed, game folder and settings untouched.
        // 1.21.11 and 1.21.1 are supported again: entries retired while they were not come back as they were saved.
        var restored = _dropped.Where(p => p.MinecraftVersion is "1.21.11" or "1.21.1").ToList();
        _profiles.AddRange(restored);
        _dropped.RemoveAll(restored.Contains);
        var dropped = _profiles.Where(p => GameVersionPolicy.IsDropped(p.MinecraftVersion) || GameVersionPolicy.IsRetiredBuiltIn(p)).ToList();
        _dropped.AddRange(dropped);
        _profiles.RemoveAll(dropped.Contains);
        _activeProfileId = container.ActiveProfileId ?? _profiles.FirstOrDefault()?.Id ?? "";
        var changed = dropped.Count > 0 || restored.Count > 0;
        // Whoever plays the previous built-in primary moves on to the new one, once: the migration below takes its "(Primary)" off.
        var wasOnOldPrimary = _profiles.Any(p => p.Id == _activeProfileId && p.Name == "The Lads Client 26.4 (Primary)" && !p.IsIsolated);
        foreach (var savedProfile in _profiles)
            changed |= MigrateSavedProfile(savedProfile);
        // The same entry saved twice (a retired built-in that was kept twice and came back twice): one is enough.
        changed |= RemoveRepeatedProfiles(_profiles) | RemoveRepeatedProfiles(_dropped);
        // Before 1.4.8 every 1.8.9 profile was forced to keep its own settings; it shares them now, like any profile
        // (once: the user may isolate it again).
        if (!container.Shared189)
        {
            foreach (var forge in _profiles.Where(p => GameVersionPolicy.UsesForge(p.MinecraftVersion)))
                forge.IsIsolated = false;
            changed = true;
        }
        foreach (var added in CreateDefaultProfiles())
        {
            if (_profiles.Any(p => p.MinecraftVersion == added.MinecraftVersion))
                continue;
            // A user may already use the default ID for a different profile/world.
            if (_profiles.Any(p => string.Equals(p.Id, added.Id, StringComparison.OrdinalIgnoreCase)))
                added.Id = added.MinecraftVersion + "-" + Guid.NewGuid().ToString("N");
            _profiles.Add(added);
            changed = true;
        }
        if (wasOnOldPrimary && _profiles.FirstOrDefault(p => p.MinecraftVersion == GameVersionPolicy.DefaultMinecraftVersion && IsValidStartupProfile(p)) is { } primary)
        {
            _activeProfileId = primary.Id;
            changed = true;
        }
        var active = _profiles.FirstOrDefault(p => string.Equals(p.Id, _activeProfileId, StringComparison.OrdinalIgnoreCase));
        if (active == null || !IsValidStartupProfile(active))
        {
            // Keep unresolved aliases/custom profiles for the user to repair, but
            // never pass one to startup's exact-version resolver as the active profile.
            // The default version first, then any Fabric profile, as before 1.8.9 had a bundled Core: never switch a
            // player to 1.8.9 by surprise.
            var defaultVersion = CreateDefaultProfiles().First().MinecraftVersion;
            var fallback = _profiles.FirstOrDefault(p => p.MinecraftVersion == defaultVersion && IsValidStartupProfile(p))
                ?? _profiles.FirstOrDefault(p => GameVersionPolicy.RequiresFabric(p.MinecraftVersion) && IsValidStartupProfile(p));
            if (fallback == null)
            {
                fallback = CreateDefaultProfiles().First();
                if (_profiles.Any(p => string.Equals(p.Id, fallback.Id, StringComparison.OrdinalIgnoreCase)))
                    fallback.Id += "-" + Guid.NewGuid().ToString("N");
                _profiles.Add(fallback);
            }
            _activeProfileId = fallback.Id;
            changed = true;
        }
        if (changed)
            SaveProfilesToDisk();
        return true;
    }

    private void LoadProfiles()
    {
        if (File.Exists(_profilesConfigPath))
        {
            if (TryLoadProfiles(_profilesConfigPath))
            {
                _primaryParsed = true;
                try { File.Copy(_profilesConfigPath, _profilesConfigPath + ".bak", true); }
                catch (IOException) { }
                return;
            }

            _primaryParsed = false;
            string bakPath = _profilesConfigPath + ".bak";
            if (File.Exists(bakPath) && TryLoadProfiles(bakPath))
            {
                StartupWarning = $"Your profiles configuration was damaged and was automatically restored from backup ({Path.GetFileName(bakPath)}).";
                SaveProfilesToDisk();
                return;
            }

            try
            {
                string corruptPath = _profilesConfigPath + ".corrupt-" + DateTime.UtcNow.ToString("yyyyMMddHHmmss");
                File.Copy(_profilesConfigPath, corruptPath, true);
                StartupWarning = $"Your profiles configuration was corrupt and could not be loaded. Default profiles have been restored. Your corrupted file was preserved as '{Path.GetFileName(corruptPath)}'.";
            }
            catch
            {
                StartupWarning = "Your profiles configuration was corrupt and could not be loaded. Default profiles have been restored.";
            }
        }

        // Populate default multi-version profiles
        _primaryParsed = false;
        _profiles.Clear();
        _profiles.AddRange(CreateDefaultProfiles());
        _activeProfileId = GameVersionPolicy.DefaultMinecraftVersion;
        SaveProfilesToDisk();
    }

    /// <summary>The name of the profile that always follows the newest supported Minecraft version.</summary>
    public const string LatestReleaseName = "Latest Release";

    /// <summary>The highest Minecraft version among the bundled profiles.</summary>
    public static string NewestVersion => CreateDefaultProfiles()
        .Select(p => p.MinecraftVersion).OrderByDescending(v => Version.Parse(v)).First();

    private static bool MigrateSavedProfile(LauncherProfile profile)
    {
        var changed = false;
        if (profile.MinecraftVersion == "26.2" && profile.Name is "The Lads Client 26.2 (Next-Gen)" or "The Lads Client 26.2 (Primary)")
        {
            profile.Name = "The Lads Client 26.2";
            changed = true;
        }
        if (profile.MinecraftVersion == "26.3" && profile.Name == "The Lads Client 26.3 (Primary)" && GameVersionPolicy.DefaultMinecraftVersion != "26.3")
        {
            profile.Name = "The Lads Client 26.3";
            changed = true;
        }
        if (profile.MinecraftVersion == "26.4" && profile.Name == "The Lads Client 26.4 (Primary)" && GameVersionPolicy.DefaultMinecraftVersion != "26.4")
        {
            profile.Name = "The Lads Client 26.4";
            changed = true;
        }
        if (profile.MinecraftVersion == "26.4.1" && profile.Name == "The Lads Client 26.4.1" && GameVersionPolicy.DefaultMinecraftVersion == "26.4.1")
        {
            profile.Name = "The Lads Client 26.4.1 (Primary)";
            changed = true;
        }
        if (profile.MinecraftVersion == "1.21.11" && profile.Name is "The Lads Client 1.21.11 (Stable)" or "The Lads Client 1.21.11 (Legacy)")
        {
            profile.Name = "The Lads Client 1.21.11";
            changed = true;
        }
        if (profile.MinecraftVersion == "1.21.1" && profile.Name is "The Lads Client 1.21.1 (Stable)" or "The Lads Client 1.21.1 (Legacy)")
        {
            profile.Name = "The Lads Client 1.21.1";
            changed = true;
        }
        var newest = NewestVersion;
        if (profile.MinecraftVersion is "latest.release" or "latest-release"
            || (profile.Name == LatestReleaseName && profile.MinecraftVersion != newest && (GameVersionPolicy.RequiresFabric(profile.MinecraftVersion) || GameVersionPolicy.IsPaused(profile.MinecraftVersion))))
        {
            var oldVersion = profile.MinecraftVersion;
            profile.MinecraftVersion = newest;
            profile.JavaMajorVersion = GameVersionPolicy.GetRequiredJavaMajor(newest);
            if (string.IsNullOrWhiteSpace(profile.FabricVersion))
                profile.FabricVersion = GameVersionPolicy.DefaultFabricLoader(newest);
            else if (profile.FabricVersion.StartsWith("fabric-loader-", StringComparison.Ordinal)
                && profile.FabricVersion.EndsWith("-" + oldVersion, StringComparison.Ordinal))
                profile.FabricVersion = profile.FabricVersion.Substring(0, profile.FabricVersion.Length - oldVersion.Length) + newest;
            changed = true;
        }

        if (GameVersionPolicy.RequiresFabric(profile.MinecraftVersion) && !string.IsNullOrWhiteSpace(profile.FabricVersion))
        {
            var loader = profile.FabricVersion;
            var fullId = loader.StartsWith("fabric-loader-", StringComparison.Ordinal);
            var suffix = "-" + profile.MinecraftVersion;
            if (fullId && loader.EndsWith(suffix, StringComparison.Ordinal)
                && loader.Length > "fabric-loader-".Length + suffix.Length)
                loader = loader.Substring("fabric-loader-".Length, loader.Length - "fabric-loader-".Length - suffix.Length);
            // Parse only numeric releases; retain custom builds and mismatched full IDs.
            var minimumLoader = GameVersionPolicy.DefaultFabricLoader(profile.MinecraftVersion); // 26.4 needs >= 0.20.1; 26.3 & 1.20.1 need >= 0.19.5
            if (Version.TryParse(loader, out var parsed) && parsed < Version.Parse(minimumLoader))
            {
                profile.FabricVersion = fullId ? "fabric-loader-" + minimumLoader + suffix : minimumLoader;
                changed = true;
            }
        }

        // These two URLs were generated by earlier defaults and verified to return 404. The third is The Lads' own pre-1.2 pack
        // (the old launcher default): it would put back standalone mods the launcher pack removed or Core now provides.
        // Exact comparisons intentionally preserve custom hosts, paths and query strings.
        if (profile.PackwizUrl is
            "https://raw.githubusercontent.com/ArashYT/TheLadsClient/main/Packwiz/26.2/pack.toml" or
            "https://raw.githubusercontent.com/ArashYT/TheLadsClient/main/Packwiz/1.21.1/pack.toml" or
            "https://raw.githubusercontent.com/ArashYT/TheLadsClient/main/Packwiz/pack.toml")
        {
            profile.PackwizUrl = null;
            changed = true;
        }

        if (profile.MinecraftVersion is "1.20.1" or "1.21.1" or "1.21.11" or "26.3" or "26.4" or "26.4.1")
        {
            var requiredJava = GameVersionPolicy.GetRequiredJavaMajor(profile.MinecraftVersion);
            if (profile.JavaMajorVersion < requiredJava)
            {
                profile.JavaMajorVersion = requiredJava;
                changed = true;
            }
        }

        // 1.8.9 runs on Forge, on Java 25 through 8to25.
        if (GameVersionPolicy.UsesForge(profile.MinecraftVersion)
            && (profile.FabricVersion != null || profile.JavaMajorVersion != GameVersionPolicy.GetRequiredJavaMajor(profile.MinecraftVersion)))
        {
            profile.FabricVersion = null;
            // A custom Java chosen before 1.9.11 had to be Java 8, which 8to25 cannot start: back to the launcher's own Java 25.
            if (profile.JavaMajorVersion < GameVersionPolicy.GetRequiredJavaMajor(profile.MinecraftVersion))
                profile.CustomJavaPath = null;
            profile.JavaMajorVersion = GameVersionPolicy.GetRequiredJavaMajor(profile.MinecraftVersion);
            changed = true;
        }
        return changed;
    }

    /// <summary>Drops entries that repeat an earlier one: same id, Minecraft version and game folder. The first stays.</summary>
    private static bool RemoveRepeatedProfiles(List<LauncherProfile> profiles)
    {
        var seen = new HashSet<(string, string, string)>();
        return profiles.RemoveAll(p => !seen.Add((p.Id.ToLowerInvariant(), p.MinecraftVersion, p.CustomGameDir ?? ""))) > 0;
    }

    private static bool IsValidStartupProfile(LauncherProfile profile)
    {
        try
        {
            GameVersionPolicy.ResolveVersionId(profile);
            // A paused or coming-never version can be saved and kept, but never the active profile: startup falls back to 26.3.
            return !GameVersionPolicy.IsPaused(profile.MinecraftVersion)
                && !GameVersionPolicy.IsComingNever(profile.MinecraftVersion)
                && (!GameVersionPolicy.RequiresFabric(profile.MinecraftVersion) || !string.IsNullOrWhiteSpace(profile.FabricVersion));
        }
        catch (ArgumentException)
        {
            return false;
        }
    }

    private static List<LauncherProfile> CreateDefaultProfiles()
    {
        var profiles = new List<LauncherProfile>
        {
            new()
            {
                Id = "26.4",
                Name = GameVersionPolicy.DefaultMinecraftVersion == "26.4" ? "The Lads Client 26.4 (Primary)" : "The Lads Client 26.4",
                MinecraftVersion = "26.4",
                FabricVersion = GameVersionPolicy.DefaultFabricLoader("26.4"),
                JavaMajorVersion = 25,
                IsIsolated = false,
                PackwizUrl = null,
                IconKey = "stable"
            },
            new()
            {
                Id = "26.4.1",
                Name = GameVersionPolicy.DefaultMinecraftVersion == "26.4.1" ? "The Lads Client 26.4.1 (Primary)" : "The Lads Client 26.4.1",
                MinecraftVersion = "26.4.1",
                FabricVersion = GameVersionPolicy.DefaultFabricLoader("26.4.1"),
                JavaMajorVersion = 25,
                IsIsolated = false,
                PackwizUrl = null,
                IconKey = "stable"
            },
            new()
            {
                Id = "26.3",
                Name = GameVersionPolicy.DefaultMinecraftVersion == "26.3" ? "The Lads Client 26.3 (Primary)" : "The Lads Client 26.3",
                MinecraftVersion = "26.3",
                FabricVersion = GameVersionPolicy.DefaultFabricLoader("26.3"),
                JavaMajorVersion = 25,
                IsIsolated = false,
                PackwizUrl = null,
                IconKey = "stable"
            },
            new()
            {
                Id = "1.21.11",
                Name = "The Lads Client 1.21.11",
                MinecraftVersion = "1.21.11",
                FabricVersion = GameVersionPolicy.DefaultFabricLoader("1.21.11"),
                JavaMajorVersion = 21,
                IsIsolated = false,
                PackwizUrl = null,
                IconKey = "stable"
            },
            new()
            {
                Id = "1.21.1",
                Name = "The Lads Client 1.21.1",
                MinecraftVersion = "1.21.1",
                FabricVersion = GameVersionPolicy.DefaultFabricLoader("1.21.1"),
                JavaMajorVersion = 21,
                IsIsolated = false,
                PackwizUrl = null,
                IconKey = "stable"
            },
            new()
            {
                Id = "1.20.1",
                Name = "The Lads Client 1.20.1",
                MinecraftVersion = "1.20.1",
                FabricVersion = GameVersionPolicy.DefaultFabricLoader("1.20.1"),
                JavaMajorVersion = 17,
                IsIsolated = false,
                PackwizUrl = null,
                IconKey = "stable"
            },
            // Forge, on Java 25 through 8to25.
            new()
            {
                Id = "1.8.9", Name = "The Lads Client 1.8.9", MinecraftVersion = "1.8.9",
                FabricVersion = null, JavaMajorVersion = 25, IsIsolated = false, PackwizUrl = null
            }
        };
        return profiles
            .OrderByDescending(p => string.Equals(p.MinecraftVersion, GameVersionPolicy.DefaultMinecraftVersion, StringComparison.Ordinal))
            .ToList();
    }

    private void SaveProfilesToDisk()
    {
        try
        {
            var data = new ProfilesData
            {
                ActiveProfileId = _activeProfileId,
                Profiles = _profiles.ToList(),
                DroppedProfiles = _dropped.Count > 0 ? _dropped.ToList() : null,
                Shared189 = true
            };
            var options = new JsonSerializerOptions { WriteIndented = true };
            var json = JsonSerializer.Serialize(data, options);
            var dir = Path.GetDirectoryName(_profilesConfigPath);
            if (!string.IsNullOrEmpty(dir)) Directory.CreateDirectory(dir);
            string temp = _profilesConfigPath + "." + Guid.NewGuid().ToString("N") + ".tmp";
            try
            {
                File.WriteAllText(temp, json);
                if (_primaryParsed && File.Exists(_profilesConfigPath))
                {
                    try { File.Copy(_profilesConfigPath, _profilesConfigPath + ".bak", true); }
                    catch (IOException) { }
                }
                File.Move(temp, _profilesConfigPath, true);
                _primaryParsed = true;
            }
            finally
            {
                if (File.Exists(temp))
                {
                    try { File.Delete(temp); } catch { }
                }
            }
        }
        catch { }
    }

    private class ProfilesData
    {
        public string? ActiveProfileId { get; set; }
        public List<LauncherProfile>? Profiles { get; set; }
        /// <summary>The 1.8.9 profiles' forced IsIsolated was cleared (1.4.8).</summary>
        public bool Shared189 { get; set; }
        /// <summary>Profiles of versions the launcher dropped (1.21.1 in 1.6.0), kept as they were saved.</summary>
        [System.Text.Json.Serialization.JsonIgnore(Condition = System.Text.Json.Serialization.JsonIgnoreCondition.WhenWritingNull)]
        public List<LauncherProfile>? DroppedProfiles { get; set; }
    }
}
