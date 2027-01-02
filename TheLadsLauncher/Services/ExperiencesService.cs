using System;
using System.Collections.Generic;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Net.Http;
using System.Security.Cryptography;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;

namespace TheLadsLauncher.Services;

/// <param name="PackArchiveUrl">Where fresh installs on other PCs download the pack archive (https; empty until it is hosted).
/// The archive is what tools/modpack-manager/export-pack.ps1 writes. <paramref name="PackArchiveSha256"/> is checked when set.</param>
/// <param name="ShadersOnDemand">Iris and its add-ons sit out until shaders are turned on in the game's Video settings, as on the
/// Lads 1.20.1 profiles (<see cref="GraphicsRenderer.PrepareAsync"/>).</param>
public sealed record ExperienceDefinition(
    string Id,
    string Title,
    string Subtitle,
    string Description,
    string McVersion,
    string Loader,
    string LoaderVersion,
    int ModCount,
    string ServerAddress,
    string IconAsset,
    int RecommendedRamMb,
    string PackArchiveUrl = "",
    string PackArchiveSha256 = "",
    bool InviteOnly = false,
    bool ShadersOnDemand = false,
    // The player's own Minecraft settings (options.txt, key binds), shared with the Lads Client profiles both ways.
    bool UsesMainSettings = false,
    // File names in the instance's resourcepacks folder that every launch turns on, lowest priority first.
    IReadOnlyList<string>? ForcedResourcePacks = null
);

/// <summary>
/// The official modpacks ("Experiences"). The pack source lives in the Lads data folder (THELADS_DIR aware), never in a fixed
/// user path:
/// <code>
/// &lt;data&gt;/experiences/&lt;id&gt;/pack.zip   the pack archive (downloaded from PackArchiveUrl, or dropped in by hand)
/// &lt;data&gt;/experiences/&lt;id&gt;/source/    the archive extracted: overrides/ (config, mods/, ...), all_mods/ (optional), pack.json, patches/
/// &lt;data&gt;/experiences/&lt;id&gt;/patches/   update-*.json patches to apply before the next launch (optional)
/// </code>
/// A ready-made source folder works without an archive.
/// </summary>
public static class ExperiencesService
{
    public static readonly ExperienceDefinition LadsSmpReborn = new(
        Id: "lads-smp-reborn-26.3",
        Title: "The Lads SMP Reborn",
        Subtitle: "Official The Lads Modpack",
        Description: "The Lads SMP is back! This time with fully custom mods, and more polished than ever!",
        McVersion: "26.3",
        Loader: "fabric",
        LoaderVersion: "0.20.1",
        ModCount: 353,
        ServerAddress: "",
        IconAsset: "avares://TheLadsLauncher/Assets/lads_smp_reborn_icon.png",
        RecommendedRamMb: 8192,
        PackArchiveUrl: "https://bot.arashyt.ca/packs/lads-smp-reborn-26.3-0.5.3.zip",
        PackArchiveSha256: "82158747C35EDF69F09105536BE1F72A160C7CF4DFA89DC9E198E37944B64B13",
        InviteOnly: true
    );

    public const string LadsSmpRebornDevId = "lads-smp-reborn-26.3-dev";

    public static readonly ExperienceDefinition ZeroSmp = new(
        Id: "zero-smp-1.20.1",
        Title: "Zero SMP",
        Subtitle: "Official The Lads Modpack",
        Description: "A modded SMP Owned by Vools, if you like re zero, this is your place hangout!",
        McVersion: "1.20.1",
        Loader: "forge",
        LoaderVersion: "47.4.10",
        ModCount: 137,
        ServerAddress: "nikzerosmp.my.pebble.host",
        IconAsset: "avares://TheLadsLauncher/Assets/zero_smp_icon.png",
        RecommendedRamMb: 6144,
        PackArchiveUrl: "https://bot.arashyt.ca/packs/zero-smp-1.20.1.zip",
        PackArchiveSha256: "DD70F98EF39D30B247CC2130119994EE90DB6459BEE5E09A2AB3596C353AD64D"
    );

    public const string ZeroSmpDevId = "zero-smp-1.20.1-dev";

    public static readonly ExperienceDefinition ArashRyleigh = new(
        Id: "arash-ryleigh-1.21.1",
        Title: "Sunflower MC",
        Subtitle: "Private Modpack",
        Description: "Our own cozy world: Cobblemon, cooking, building and exploring together.",
        McVersion: "1.21.1",
        Loader: "fabric",
        LoaderVersion: GameVersionPolicy.DefaultFabricLoader("1.21.1"),
        ModCount: 333,
        ServerAddress: "mypreciousreighleyissupercuteandlovable.arashyt.ca", // their own server: in the list from the first start
        IconAsset: "avares://TheLadsLauncher/Assets/arash_ryleigh_icon.png",
        RecommendedRamMb: 10240, // 6 GB fails: the pack holds 7.8 GB of live heap
        // A new pack build changes this one line (file name and checksum).
        PackArchiveUrl: "https://bot.arashyt.ca/packs/arash-ryleigh-1.21.1-1.0.53-ebe68ff1721a1bab.zip", PackArchiveSha256: "EBE68FF1721A1BABB2CECA6357077FC12E35BDA2C817717FA9749D89C7501117",
        InviteOnly: true,
        ShadersOnDemand: true
    );

    public static readonly ExperienceDefinition Recording = new(
        Id: "recording-26.4.1",
        Title: "Advancement Master",
        Subtitle: "Private Recording Server",
        Description: "100 million advancements, hardcore. One life.",
        McVersion: "26.4.1",
        Loader: "fabric",
        LoaderVersion: GameVersionPolicy.DefaultFabricLoader("26.4.1"),
        ModCount: 30,
        ServerAddress: "recording.arashyt.ca",
        IconAsset: "avares://TheLadsLauncher/Assets/recording_icon.png",
        RecommendedRamMb: 6144,
        // A new pack build changes this one line (file name and checksum).
        PackArchiveUrl: "https://bot.arashyt.ca/packs/recording-26.4.1-1.0.1-96948d8ae712e030.zip", PackArchiveSha256: "96948D8AE712E0301A89889EB02DF9F288A077AD38A3BA9A402F6466DA8D9898",
        InviteOnly: true,
        UsesMainSettings: true,
        ForcedResourcePacks: new[]
        {
            "bare-bones.zip", "ores-glow.zip", "icons.zip", "icons-ad-removal.zip", "sharpfonts-32x.zip",
            "hurt-sounds-2011.zip", "advancement-master-sounds.zip"
        }
    );

    public static readonly IReadOnlyList<ExperienceDefinition> AllExperiences = new[] { LadsSmpReborn, ZeroSmp, ArashRyleigh, Recording };

    public static bool IsDevLauncherEnvironment()
    {
        if (Environment.GetEnvironmentVariable("LADS_DEV_LAUNCHER") == "1") return true;
        if (File.Exists(Path.Combine(AppContext.BaseDirectory, ".lads-dev-launcher"))) return true;
        if (!string.Equals(System.Reflection.Assembly.GetEntryAssembly()?.GetName().Name, "TheLadsLauncher", StringComparison.OrdinalIgnoreCase))
            return false;
        for (var dir = new DirectoryInfo(AppContext.BaseDirectory); dir is { Exists: true }; dir = dir.Parent)
        {
            if (File.Exists(Path.Combine(dir.FullName, "TheLadsLauncher.csproj"))
                || File.Exists(Path.Combine(dir.FullName, "TheLadsLauncher", "TheLadsLauncher.csproj")))
                return true;
        }
        return false;
    }

    public static string DevInstanceId(ExperienceDefinition exp) => $"{exp.Id}-dev";

    public static string ActiveInstanceId(ExperienceDefinition exp, bool? isDevLauncher = null) =>
        (isDevLauncher ?? IsDevLauncherEnvironment()) ? DevInstanceId(exp) : exp.Id;

    public static string ActiveLadsSmpRebornInstanceId(bool? isDevLauncher = null) =>
        ActiveInstanceId(LadsSmpReborn, isDevLauncher);

    public static string ActiveZeroSmpInstanceId(bool? isDevLauncher = null) =>
        ActiveInstanceId(ZeroSmp, isDevLauncher);

    public static string CanonicalPackId(string experienceOrInstanceId)
    {
        if (string.Equals(experienceOrInstanceId, ZeroSmpDevId, StringComparison.OrdinalIgnoreCase))
            return ZeroSmp.Id;
        if (string.Equals(experienceOrInstanceId, LadsSmpRebornDevId, StringComparison.OrdinalIgnoreCase))
            return LadsSmpReborn.Id;
        if (experienceOrInstanceId.EndsWith("-dev", StringComparison.OrdinalIgnoreCase))
            return experienceOrInstanceId[..^4];
        return experienceOrInstanceId;
    }

    /// <summary>An official Experience's instance (its dev copy too): shown under Play > Experiences, not in My Modpacks.</summary>
    public static bool IsExperienceInstance(string instanceId) =>
        AllExperiences.Any(e => string.Equals(e.Id, CanonicalPackId(instanceId), StringComparison.OrdinalIgnoreCase));

    public sealed record ExperienceButtonState(string Text, bool IsEnabled, string? Hint = null);

    public static ExperienceButtonState GetExperienceButtonState(ExperienceDefinition exp, bool installed, bool isRunning = false, bool isBusy = false, bool allowMultiInstance = false)
    {
        if (isBusy) return new ExperienceButtonState("Please wait...", false);
        if (isRunning && !allowMultiInstance) return new ExperienceButtonState("Game Running", false);
        if (installed) return new ExperienceButtonState("Play", true);
        return new ExperienceButtonState($"Install & Play {exp.Title}", true);
    }

    public static ExperienceButtonState GetLadsSmpRebornButtonState(bool installed, bool isRunning = false, bool isBusy = false, bool allowMultiInstance = false) =>
        GetExperienceButtonState(LadsSmpReborn, installed, isRunning, isBusy, allowMultiInstance);

    public static ExperienceButtonState GetZeroSmpButtonState(bool installed, bool isRunning = false, bool isBusy = false, bool allowMultiInstance = false) =>
        GetExperienceButtonState(ZeroSmp, installed, isRunning, isBusy, allowMultiInstance);

    public static string InstanceDirectory(string baseDirectory, string experienceId) =>
        Path.Combine(Modpacks.Root(baseDirectory), experienceId);

    public static string PackRoot(string baseDirectory, string experienceId) => Path.Combine(baseDirectory, "experiences", CanonicalPackId(experienceId));
    public static string PackArchivePath(string baseDirectory, string experienceId) => Path.Combine(PackRoot(baseDirectory, experienceId), "pack.zip");
    public static string PackSourceDirectory(string baseDirectory, string experienceId) => Path.Combine(PackRoot(baseDirectory, experienceId), "source");

    public static bool IsInstalled(string baseDirectory, string experienceId)
    {
        var dir = InstanceDirectory(baseDirectory, experienceId);
        var json = Path.Combine(dir, "instance.json");
        var modsDir = Path.Combine(dir, "minecraft", "mods");
        return File.Exists(json) && Directory.Exists(modsDir) && Directory.EnumerateFiles(modsDir, "*.jar").Any();
    }

    public static ModpackInstance? GetInstance(string baseDirectory, string experienceId) =>
        Modpacks.List(baseDirectory).FirstOrDefault(i => i.Id == experienceId);

    /// <summary>
    /// Seeds the dev launcher's Experience instance (&lt;id&gt;-dev) from the regular instance (&lt;id&gt;)
    /// once when the dev instance does not exist yet, keeping the two instances completely separate from then on.
    /// </summary>
    public static void EnsureDevExperienceSeeded(string baseDirectory, ExperienceDefinition exp)
    {
        try
        {
            var devId = DevInstanceId(exp);
            if (IsInstalled(baseDirectory, devId) || !IsInstalled(baseDirectory, exp.Id)) return;
            var srcDir = InstanceDirectory(baseDirectory, exp.Id);
            var dstDir = InstanceDirectory(baseDirectory, devId);
            Directory.CreateDirectory(dstDir);
            CopyDirectoryContents(srcDir, dstDir,
                skipSubdirs: new[] { ".mixin.out", "immersive_paintings_cache", "particular_cache" },
                skipFilePrefixes: new[] { "hs_err_pid" },
                skipFileExtensions: new[] { ".log" },
                skipFiles: new[] { "instance.json", RunningGameMarker.FileName });

            var srcInstance = GetInstance(baseDirectory, exp.Id);
            var defaultVersion = string.Equals(exp.Id, LadsSmpReborn.Id, StringComparison.OrdinalIgnoreCase) ? "0.2.1" : "1.0.0";
            var devInstance = new ModpackInstance
            {
                Id = devId,
                Name = $"{exp.Title} (Dev)",
                McVersion = srcInstance?.McVersion ?? exp.McVersion,
                Loader = srcInstance?.Loader ?? exp.Loader,
                LoaderVersion = srcInstance?.LoaderVersion ?? exp.LoaderVersion,
                IconPath = srcInstance?.IconPath ?? "icon.png",
                CreatedUtc = DateTime.UtcNow,
                Author = srcInstance?.Author ?? "The Lads",
                PackVersion = srcInstance?.PackVersion ?? defaultVersion,
                MaxRamMb = srcInstance is { MaxRamMb: > 0 } ? srcInstance.MaxRamMb : exp.RecommendedRamMb,
                Directory = dstDir
            };
            Modpacks.Save(devInstance);
        }
        catch { }
    }

    public static void EnsureDevLadsSmpRebornSeeded(string baseDirectory) =>
        EnsureDevExperienceSeeded(baseDirectory, LadsSmpReborn);

    public static void EnsureDevZeroSmpSeeded(string baseDirectory) =>
        EnsureDevExperienceSeeded(baseDirectory, ZeroSmp);

    /// <summary>
    /// Ensures the Experience's server (when configured) is present in the specified Minecraft game directory's servers.dat,
    /// creating or updating the entry idempotently and preserving other servers.
    /// </summary>
    public static bool EnsureExperienceServer(string gameDirectory, ExperienceDefinition exp)
    {
        if (string.IsNullOrWhiteSpace(exp.ServerAddress)) return false;
        var serversPath = Path.Combine(gameDirectory, "servers.dat");
        return ServerListService.EnsureServer(serversPath, exp.Title, exp.ServerAddress);
    }

    public static bool EnsureZeroSmpServer(string gameDirectory) =>
        EnsureExperienceServer(gameDirectory, ZeroSmp);

    /// <summary>Ensures the Zero SMP server is present in the instance's servers.dat under the given base directory.</summary>
    public static bool EnsureZeroSmpServerInstance(string baseDirectory) =>
        EnsureZeroSmpServer(Path.Combine(InstanceDirectory(baseDirectory, ZeroSmp.Id), "minecraft"));

    public static readonly HttpClient DefaultHttp = CreateDefaultHttp();

    private static readonly HashSet<string> AllowedDownloadHosts = new(StringComparer.OrdinalIgnoreCase)
    {
        "cdn.modrinth.com",
        "edge.forgecdn.net",
        "mediafilez.forgecdn.net",
        "github.com",
        "objects.githubusercontent.com",
        "raw.githubusercontent.com",
        "bot.arashyt.ca",
        "cdn.example.invalid"
    };

    public const string AccessEndpoint = "https://bot.arashyt.ca/experiences/";

    /// <summary>
    /// Whether an Experience may be shown for these Minecraft usernames. Invite-only Experiences ask the bot, whose list staff
    /// edit live with /smp_invite. The last answer is cached so the card stays right offline; never answered means hidden.
    /// </summary>
    public static async Task<bool> HasAccessAsync(string baseDirectory, ExperienceDefinition exp, IEnumerable<string> usernames, HttpClient? http = null, CancellationToken token = default) =>
        !exp.InviteOnly || await HasAccessAsync(baseDirectory, exp.Id, usernames, http, token);

    /// <summary>The bot's invite list <paramref name="inviteId"/> (an Experience id or another list name).</summary>
    public static async Task<bool> HasAccessAsync(string baseDirectory, string inviteId, IEnumerable<string> usernames, HttpClient? http = null, CancellationToken token = default)
    {
        var names = usernames.Where(n => !string.IsNullOrWhiteSpace(n)).Select(n => n.Trim().ToLowerInvariant()).Distinct().OrderBy(n => n, StringComparer.Ordinal).ToList();
        if (names.Count == 0) return false;
        var key = string.Join(",", names);
        var cache = Path.Combine(PackRoot(baseDirectory, inviteId), "access.json");
        try
        {
            var url = AccessEndpoint + Uri.EscapeDataString(inviteId) + "/access?" + string.Join("&", names.Select(n => "u=" + Uri.EscapeDataString(n)));
            using var cts = CancellationTokenSource.CreateLinkedTokenSource(token);
            cts.CancelAfter(TimeSpan.FromSeconds(10));
            using var doc = JsonDocument.Parse(await (http ?? DefaultHttp).GetStringAsync(url, cts.Token));
            var allowed = doc.RootElement.GetProperty("allowed").GetBoolean();
            // An uninvited player gets no folder for the private pack; a withdrawn invite drops the cached yes.
            if (allowed)
            {
                Directory.CreateDirectory(Path.GetDirectoryName(cache)!);
                File.WriteAllText(cache, JsonSerializer.Serialize(new { names = key, allowed }));
            }
            else if (File.Exists(cache)) File.Delete(cache);
            return allowed;
        }
        catch (OperationCanceledException) when (token.IsCancellationRequested) { throw; }
        catch
        {
            try
            {
                using var cached = JsonDocument.Parse(File.ReadAllText(cache));
                return cached.RootElement.GetProperty("names").GetString() == key && cached.RootElement.GetProperty("allowed").GetBoolean();
            }
            catch { return false; }
        }
    }

    private static HttpClient CreateDefaultHttp()
    {
        var client = new HttpClient { Timeout = TimeSpan.FromMinutes(10) };
        client.DefaultRequestHeaders.UserAgent.ParseAdd(LauncherHttp.UserAgent);
        return client;
    }

    /// <summary>Installs an Experience instance from a local pack zip file (copying it to the pack archive path first if needed).</summary>
    public static Task<ModpackInstance> InstallFromZipAsync(ExperienceDefinition exp, string zipPath, string baseDirectory, Action<string>? status, CancellationToken token, HttpClient? http = null, string? instanceIdOverride = null)
    {
        var archive = PackArchivePath(baseDirectory, exp.Id);
        Directory.CreateDirectory(Path.GetDirectoryName(archive)!);
        if (!SafeFileOps.PathsEqual(Path.GetFullPath(zipPath), Path.GetFullPath(archive)))
        {
            File.Copy(zipPath, archive, overwrite: true);
        }
        return InstallExperienceAsync(exp, baseDirectory, status, token, http, instanceIdOverride);
    }

    /// <summary>An update stopped before it touched the instance: the installed pack can still be played.</summary>
    public sealed class PackUpdateUnavailableException(string message, Exception? inner = null) : Exception(message, inner);

    /// <summary>Installs (or reinstalls over) an Experience instance from its pack source. Saves, options and the player's own files stay.
    /// With <paramref name="update"/>, an override file is copied only when it is missing or the pack changed it, so the player's edits stay.
    /// Runs off the caller's thread (it hashes and copies the whole pack): <paramref name="status"/> must be safe to call from any thread.</summary>
    public static Task<ModpackInstance> InstallExperienceAsync(ExperienceDefinition exp, string baseDirectory, Action<string>? status, CancellationToken token, HttpClient? http = null, string? instanceIdOverride = null, bool update = false) =>
        Task.Run(() => InstallExperienceCoreAsync(exp, baseDirectory, status, token, http, instanceIdOverride, update), token);

    private static async Task<ModpackInstance> InstallExperienceCoreAsync(ExperienceDefinition exp, string baseDirectory, Action<string>? status, CancellationToken token, HttpClient? http, string? instanceIdOverride, bool update)
    {
        var devId = DevInstanceId(exp);
        var instanceId = string.IsNullOrWhiteSpace(instanceIdOverride) ? exp.Id : instanceIdOverride;
        var instanceTitle = string.Equals(instanceId, devId, StringComparison.OrdinalIgnoreCase) ? $"{exp.Title} (Dev)" : exp.Title;
        var instDir = InstanceDirectory(baseDirectory, instanceId);
        var gameDir = Path.Combine(instDir, "minecraft");
        var modsDir = Path.Combine(gameDir, "mods");
        var rpDir = Path.Combine(gameDir, "resourcepacks");

        status?.Invoke(update ? $"Updating {instanceTitle} to the newest pack..." : $"Setting up {instanceTitle} instance...");
        // The jars this pack put into mods/ before, so the ones a newer pack left out can go. An instance without the record
        // (installed by an older launcher) is read from its extracted source, before a newer archive replaces that.
        var record = Path.Combine(instDir, PackModsFile);
        IEnumerable<string> previous;
        try
        {
            previous = File.Exists(record) ? File.ReadAllLines(record)
                : File.Exists(Path.Combine(instDir, "instance.json")) ? PackModNames(PackSourceDirectory(baseDirectory, exp.Id), gameDir)
                : Array.Empty<string>();
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException or JsonException or InvalidDataException
                                      or KeyNotFoundException or InvalidOperationException or ArgumentException)
        {
            previous = Array.Empty<string>(); // an unreadable record or old source: nothing is pruned this time
        }
        // What the installed pack's overrides were. Kept in the instance: the extracted source may already be newer (a stopped update, the other instance).
        var overridesRecord = Path.Combine(instDir, PackOverridesFile);
        var installedOverrides = update ? await InstalledOverridesAsync(baseDirectory, exp, instDir, token) : null;
        string source;
        try
        {
            source = await EnsurePackSourceAsync(baseDirectory, exp, http, status, token, requireArchive: update);
            // EnsurePackSourceAsync falls back to the cached pack when the download fails: that is no update.
            var cached = PackArchivePath(baseDirectory, exp.Id);
            if (update && !string.IsNullOrWhiteSpace(exp.PackArchiveSha256) && File.Exists(cached)
                && !(await FileSha256Async(cached, token)).Equals(exp.PackArchiveSha256.Trim(), StringComparison.OrdinalIgnoreCase))
                throw new InvalidDataException("The newest pack could not be downloaded.");
        }
        catch (Exception e) when (update && !token.IsCancellationRequested)
        {
            throw new PackUpdateUnavailableException(e.Message, e);
        }
        var current = PackModNames(source, gameDir);

        Directory.CreateDirectory(modsDir);
        Directory.CreateDirectory(rpDir);
        // Recorded before copying: an install that stops halfway must still know both sets.
        File.WriteAllLines(record, previous.Union(current, StringComparer.OrdinalIgnoreCase));
        status?.Invoke("Installing modpack files and configurations...");
        Dictionary<string, string> newOverrides = new();
        await Task.Run(() =>
        {
            var overrides = Path.Combine(source, "overrides");
            newOverrides = HashTree(overrides);
            if (Directory.Exists(overrides))
            {
                var iconSrc = Path.Combine(overrides, "icon.png");
                if (File.Exists(iconSrc))
                {
                    try { File.Copy(iconSrc, Path.Combine(instDir, "icon.png"), overwrite: true); } catch (IOException) { }
                }

                CopyDirectoryContents(overrides, gameDir, skipSubdirs: new[] { "mods", ".mixin.out", "immersive_paintings_cache", "particular_cache" },
                    skipFilePrefixes: new[] { "hs_err_pid" }, skipFileExtensions: new[] { ".log" }, skipFiles: new[] { "servers.dat" },
                    wanted: installedOverrides == null ? null : (file, dest) =>
                    {
                        var key = Path.GetRelativePath(overrides, file).Replace('\\', '/');
                        return !File.Exists(dest) || !installedOverrides.TryGetValue(key, out var was) || was != newOverrides[key];
                    });

                var overridesServers = Path.Combine(overrides, "servers.dat");
                var destServers = Path.Combine(gameDir, "servers.dat");
                if (!File.Exists(destServers) && File.Exists(overridesServers))
                {
                    try { File.Copy(overridesServers, destServers, overwrite: false); } catch { }
                }

                EnsureExperienceServer(gameDir, exp);

                var localMods = Path.Combine(overrides, "mods");
                if (Directory.Exists(localMods))
                {
                    foreach (var jar in Directory.EnumerateFiles(localMods, "*.jar"))
                        File.Copy(jar, Path.Combine(modsDir, Path.GetFileName(jar)), overwrite: true);
                }
            }

            var allMods = Path.Combine(source, "all_mods");
            if (Directory.Exists(allMods))
            {
                foreach (var jar in Directory.EnumerateFiles(allMods, "*.jar"))
                    File.Copy(jar, Path.Combine(modsDir, Path.GetFileName(jar)), overwrite: true);
                foreach (var zip in Directory.EnumerateFiles(allMods, "*.zip"))
                    File.Copy(zip, Path.Combine(rpDir, Path.GetFileName(zip)), overwrite: true);
            }
        }, token);

        if (File.Exists(Path.Combine(source, "modrinth.index.json")))
        {
            await InstallManifestFilesAsync(source, gameDir, http ?? DefaultHttp, status, token);
        }

        EnsureExperienceServer(gameDir, exp);

        // Only jars the pack itself put there: the player's own mods and the launcher's Core stay.
        foreach (var name in previous.Except(current, StringComparer.OrdinalIgnoreCase))
        {
            if (name != Path.GetFileName(name) || !name.EndsWith(".jar", StringComparison.OrdinalIgnoreCase)
                || name.IndexOfAny(Path.GetInvalidFileNameChars()) >= 0
                || name.Equals(ModpackCoreSync.BundledName, StringComparison.OrdinalIgnoreCase)) continue;
            foreach (var file in new[] { name, name + ".disabled" }) // one locked copy must not keep the other
            {
                try { File.Delete(Path.Combine(modsDir, file)); }
                catch (Exception e) when (e is IOException or UnauthorizedAccessException or ArgumentException) { }
            }
        }
        File.WriteAllLines(record, current);

        var pack = ReadPackInfo(source);
        var defaultVersion = string.Equals(exp.Id, LadsSmpReborn.Id, StringComparison.OrdinalIgnoreCase) ? "0.2.1" : "1.0.0";
        var instance = new ModpackInstance
        {
            Id = instanceId,
            Name = instanceTitle,
            McVersion = exp.McVersion,
            Loader = exp.Loader,
            LoaderVersion = exp.LoaderVersion,
            IconPath = "icon.png",
            CreatedUtc = DateTime.UtcNow,
            Author = "The Lads",
            PackVersion = pack.Version ?? defaultVersion,
            // A reinstall keeps a RAM choice above what the pack needs; a smaller one is raised to it.
            MaxRamMb = Math.Max(GetInstance(baseDirectory, instanceId)?.MaxRamMb ?? 0, exp.RecommendedRamMb),
            Directory = instDir
        };
        Modpacks.Save(instance);
        // The archive already contains what its patches change; they must not run again on top of the player's choices.
        foreach (var applied in pack.AppliedPatches) ModpackPatchEngine.RecordAppliedPatch(instDir, applied);
        if (pack.IncludeLadsCore
            && Environment.GetEnvironmentVariable(ModpackCoreSync.SkipEnvironmentVariable) != "1"
            && ModpackCoreSync.CoreJars(modsDir).Count == 0
            && ModpackCoreSync.FindBundledJar(exp.McVersion) is { } bundledCore
            && File.Exists(bundledCore))
        {
            try { File.Copy(bundledCore, Path.Combine(modsDir, ModpackCoreSync.BundledName), overwrite: true); }
            catch (Exception e) when (e is IOException or UnauthorizedAccessException) { }
        }
        ModpackCoreSync.Sync(instance, status: status);

        // Only now: after a stopped install the next update still compares with the pack that was complete.
        File.WriteAllLines(overridesRecord, newOverrides.Select(f => f.Value + " " + f.Key));

        // Last, so only a finished install counts. The hash of the archive really used: after a failed download that is the older one.
        if (!string.IsNullOrWhiteSpace(exp.PackArchiveSha256))
        {
            try
            {
                var shaFile = Path.Combine(instDir, PackShaFile);
                var archive = PackArchivePath(baseDirectory, exp.Id);
                if (File.Exists(archive)) File.WriteAllText(shaFile, await FileSha256Async(archive, CancellationToken.None)); // too late to cancel
                else File.Delete(shaFile); // installed from an extracted folder: no hash to record
            }
            catch (Exception e) when (e is IOException or UnauthorizedAccessException) { }
        }

        status?.Invoke($"{instanceTitle} instance ready.");
        return instance;
    }

    /// <summary>In the instance folder: the SHA-256 of the pack archive the install used.</summary>
    private const string PackShaFile = ".lads-pack-sha256";

    /// <summary>True when the installed pack is not the one this launcher names. An install from before the hash was recorded
    /// counts only when its pack version is lower than the one in the archive's file name; without both versions it does not.</summary>
    public static bool HasPackUpdate(string baseDirectory, ExperienceDefinition exp, string instanceId)
    {
        try
        {
            if (string.IsNullOrWhiteSpace(exp.PackArchiveSha256) || !IsInstalled(baseDirectory, instanceId)) return false;
            var shaFile = Path.Combine(InstanceDirectory(baseDirectory, instanceId), PackShaFile);
            if (File.Exists(shaFile))
                return !File.ReadAllText(shaFile).Trim().Equals(exp.PackArchiveSha256.Trim(), StringComparison.OrdinalIgnoreCase);

            // The id can hold a version of its own (the Minecraft one), so it is cut out before looking.
            var name = Path.GetFileName(exp.PackArchiveUrl).Replace(exp.Id, "", StringComparison.OrdinalIgnoreCase);
            var pinned = System.Text.RegularExpressions.Regex.Match(name, @"^-(\d+\.\d+\.\d+)");
            return pinned.Success
                && Version.TryParse(GetInstance(baseDirectory, instanceId)?.PackVersion, out var installed)
                && installed < Version.Parse(pinned.Groups[1].Value);
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException or ArgumentException or OverflowException) { return false; }
    }

    public static Task<ModpackInstance> InstallLadsSmpRebornAsync(string baseDirectory, Action<string>? status, CancellationToken token, HttpClient? http = null, string? instanceIdOverride = null) =>
        InstallExperienceAsync(LadsSmpReborn, baseDirectory, status, token, http, instanceIdOverride);

    public static Task<ModpackInstance> InstallZeroSmpAsync(string baseDirectory, Action<string>? status, CancellationToken token, HttpClient? http = null, string? instanceIdOverride = null) =>
        InstallExperienceAsync(ZeroSmp, baseDirectory, status, token, http, instanceIdOverride);

    /// <summary>Keeps the Lads Core of an installed Experience at the launcher's newest bundled build (nothing happens when the
    /// instance has no Core jar). <see cref="ModpackLauncher.PrepareAsync"/> does the same before every launch.</summary>
    public static bool SyncLadsCore(string baseDirectory, string experienceId)
    {
        var packId = CanonicalPackId(experienceId);
        var exp = AllExperiences.FirstOrDefault(e => e.Id == packId);
        return exp != null && ModpackCoreSync.Sync(Path.Combine(InstanceDirectory(baseDirectory, experienceId), "minecraft"), exp.McVersion);
    }

    /// <summary>The pack patches shipped with the launcher (tools/modpack-manager/patches, copied next to the exe): every launcher
    /// update brings the newest ones to installed packs, as it brings the newest Lads Core.</summary>
    public static string BundledPatchesDirectory => Path.Combine(AppContext.BaseDirectory, "modpack-patches");

    /// <summary>Applies every pack patch (update-*.json in &lt;pack root&gt;/patches, the extracted archive or
    /// <paramref name="bundledPatchesDirectory"/>) the instance has not had yet, oldest first, before the game starts. An instance
    /// without a patch record first adopts the patches it already reflects (<see cref="ModpackPatchEngine.AdoptReflectedPatches"/>).
    /// A failing patch stops the run and is retried at the next launch. Returns how many patches were applied.</summary>
    public static Task<int> ApplyPendingPatchesAsync(string baseDirectory, string experienceId, HttpClient? http, Action<string>? status, CancellationToken token,
        string? bundledPatchesDirectory = null) => Task.Run(async () =>
    {
        var instDir = InstanceDirectory(baseDirectory, experienceId);
        var packId = CanonicalPackId(experienceId);
        var dirs = new[] { Path.Combine(PackRoot(baseDirectory, packId), "patches"), Path.Combine(PackSourceDirectory(baseDirectory, packId), "patches"), bundledPatchesDirectory };
        var pending = ModpackPatchEngine.AdoptReflectedPatches(instDir, dirs.OfType<string>()
            .SelectMany(dir => ModpackPatchEngine.PendingPatches(dir, instDir, packId))
            .GroupBy(p => p.Version, StringComparer.OrdinalIgnoreCase).Select(g => g.First())
            .OrderBy(p => Version.TryParse(p.Version, out var v) ? v : new Version(0, 0)).ToList());
        int applied = 0;
        foreach (var patch in pending)
        {
            token.ThrowIfCancellationRequested();
            if (!await ModpackPatchEngine.ApplyPatchAsync(instDir, patch, http, status, token))
            {
                status?.Invoke($"Update {patch.Version} is incomplete, so newer updates wait for it.");
                break;
            }
            applied++;
        }
        return applied;
    }, token);

    /// <summary>In the instance folder: the file names of the jars the installed pack put into mods/.</summary>
    private const string PackModsFile = ".lads-pack-mods.txt";

    /// <summary>In the instance folder: "SHA-256 relative/path" of every file in the installed pack's overrides/.</summary>
    private const string PackOverridesFile = ".lads-pack-overrides.txt";

    private static Dictionary<string, string> HashTree(string root)
    {
        var hashes = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
        if (!Directory.Exists(root)) return hashes;
        foreach (var file in Directory.EnumerateFiles(root, "*", SearchOption.AllDirectories))
        {
            using var stream = File.OpenRead(file);
            hashes[Path.GetRelativePath(root, file).Replace('\\', '/')] = Convert.ToHexString(SHA256.HashData(stream));
        }
        return hashes;
    }

    /// <summary>The recorded overrides of the installed pack. An instance without the record (installed by an older launcher) gets one
    /// from the extracted source, before a newer archive replaces that. Null when unknown: then every file is copied.</summary>
    private static async Task<Dictionary<string, string>?> InstalledOverridesAsync(string baseDirectory, ExperienceDefinition exp, string instDir, CancellationToken token)
    {
        try
        {
            var record = Path.Combine(instDir, PackOverridesFile);
            if (File.Exists(record))
                return File.ReadAllLines(record).Select(l => l.Split(' ', 2)).ToDictionary(p => p[1], p => p[0], StringComparer.OrdinalIgnoreCase);

            var overrides = Path.Combine(PackSourceDirectory(baseDirectory, exp.Id), "overrides");
            if (!Directory.Exists(overrides)) return null;
            // An archive other than the installed one means the source may not be the installed pack's.
            var shaFile = Path.Combine(instDir, PackShaFile);
            var archive = PackArchivePath(baseDirectory, exp.Id);
            if (File.Exists(shaFile) && File.Exists(archive)
                && !File.ReadAllText(shaFile).Trim().Equals(await FileSha256Async(archive, token), StringComparison.OrdinalIgnoreCase))
                return null;
            var hashes = await Task.Run(() => HashTree(overrides), token);
            File.WriteAllLines(record, hashes.Select(f => f.Value + " " + f.Key)); // a retry must still find it
            return hashes;
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException or ArgumentException or IndexOutOfRangeException) { return null; }
    }

    private static string[] PackModNames(string source, string gameDir)
    {
        var jars = new[] { Path.Combine(source, "overrides", "mods"), Path.Combine(source, "all_mods") }
            .Where(Directory.Exists).SelectMany(dir => Directory.EnumerateFiles(dir, "*.jar")).Select(f => Path.GetFileName(f));
        var index = Path.Combine(source, "modrinth.index.json");
        if (File.Exists(index))
        {
            using var stream = File.OpenRead(index);
            var mods = Path.GetFullPath(Path.Combine(gameDir, "mods"));
            jars = jars.Concat(Mrpack.ParseIndex(stream).Files.Where(f => !f.ClientUnsupported)
                .Select(f => Mrpack.SafePath(gameDir, f.Path))
                .Where(t => t.EndsWith(".jar", StringComparison.OrdinalIgnoreCase) && string.Equals(Path.GetDirectoryName(t), mods, StringComparison.OrdinalIgnoreCase))
                .Select(t => Path.GetFileName(t))).ToList();
        }
        return jars.Distinct(StringComparer.OrdinalIgnoreCase).ToArray();
    }

    /// <summary>The folder the install copies from: an extracted source, else the archive extracted, else the archive downloaded and
    /// extracted. Throws with the place to put the archive when none of these exists.</summary>
    public static async Task<string> EnsurePackSourceAsync(string baseDirectory, ExperienceDefinition exp, HttpClient? http, Action<string>? status, CancellationToken token, bool requireArchive = false)
    {
        var root = PackRoot(baseDirectory, exp.Id);
        var source = PackSourceDirectory(baseDirectory, exp.Id);
        var archive = PackArchivePath(baseDirectory, exp.Id);
        Directory.CreateDirectory(root);

        // requireArchive (an update): the extracted copy is the old pack, so a missing archive is downloaded again.
        if (!File.Exists(archive) && (requireArchive || !HasPackFiles(source)))
        {
            if (http == null || !Uri.TryCreate(exp.PackArchiveUrl, UriKind.Absolute, out var url) || url.Scheme != Uri.UriSchemeHttps)
                throw new FileNotFoundException(
                    $"The {exp.Title} pack is not available yet. Put its pack archive at '{archive}' (tools/modpack-manager/export-pack.ps1 writes it) and try again.", archive);
            await DownloadArchiveAsync(http, url, archive, exp.PackArchiveSha256, status, token);
        }
        // A launcher update pinned a newer pack than the cached one: download it. Offline (or the server not updated yet)
        // the cached pack keeps working.
        else if (File.Exists(archive) && http != null && !string.IsNullOrWhiteSpace(exp.PackArchiveSha256)
                 && Uri.TryCreate(exp.PackArchiveUrl, UriKind.Absolute, out var pinned) && pinned.Scheme == Uri.UriSchemeHttps
                 && !(await FileSha256Async(archive, token)).Equals(exp.PackArchiveSha256, StringComparison.OrdinalIgnoreCase))
        {
            try
            {
                status?.Invoke("Downloading the updated pack...");
                await DownloadArchiveAsync(http, pinned, archive, exp.PackArchiveSha256, status, token);
            }
            catch (Exception e) when (e is HttpRequestException or InvalidDataException or IOException or TimeoutException || (e is TaskCanceledException && !token.IsCancellationRequested))
            {
                status?.Invoke("Could not download the updated pack; using the one already downloaded.");
            }
        }

        // An archive newer than what was extracted from it replaces the extracted copy.
        if (File.Exists(archive))
        {
            var stamp = Path.Combine(source, ".extracted-from");
            var current = $"{new FileInfo(archive).Length}:{File.GetLastWriteTimeUtc(archive).Ticks}";
            if (!HasPackFiles(source) || !File.Exists(stamp) || File.ReadAllText(stamp) != current)
            {
                status?.Invoke("Unpacking the pack archive...");
                await Task.Run(() => ExtractArchive(archive, source, current), token);
            }
        }
        if (!HasPackFiles(source)) throw new InvalidDataException($"'{source}' has no overrides/, all_mods/, or modrinth.index.json: this is not a Lads pack archive.");
        return source;
    }

    private static bool HasPackFiles(string source) =>
        Directory.Exists(Path.Combine(source, "overrides"))
        || Directory.Exists(Path.Combine(source, "all_mods"))
        || File.Exists(Path.Combine(source, "modrinth.index.json"));

    private sealed class ProgressStream : Stream
    {
        private readonly Stream _inner;
        private readonly long _total;
        private readonly Action<string>? _status;
        private long _done;
        private int _lastMb = -1;

        public ProgressStream(Stream inner, long total, Action<string>? status)
        {
            _inner = inner;
            _total = total;
            _status = status;
        }

        public override void Write(byte[] buffer, int offset, int count)
        {
            _inner.Write(buffer, offset, count);
            Report(count);
        }

        public override async ValueTask WriteAsync(ReadOnlyMemory<byte> buffer, CancellationToken cancellationToken = default)
        {
            await _inner.WriteAsync(buffer, cancellationToken);
            Report(buffer.Length);
        }

        public override async Task WriteAsync(byte[] buffer, int offset, int count, CancellationToken cancellationToken)
        {
            await _inner.WriteAsync(buffer, offset, count, cancellationToken);
            Report(count);
        }

        private void Report(int bytes)
        {
            _done += bytes;
            if ((int)(_done >> 20) is var mb && mb != _lastMb)
            {
                _lastMb = mb;
                _status?.Invoke(_total > 0 ? $"Downloading the pack... {mb}/{_total >> 20} MB" : $"Downloading the pack... {mb} MB");
            }
        }

        public override bool CanRead => false;
        public override bool CanSeek => false;
        public override bool CanWrite => _inner.CanWrite;
        public override long Length => _inner.Length;
        public override long Position { get => _inner.Position; set => _inner.Position = value; }
        public override void Flush() => _inner.Flush();
        public override Task FlushAsync(CancellationToken cancellationToken) => _inner.FlushAsync(cancellationToken);
        public override int Read(byte[] buffer, int offset, int count) => throw new NotSupportedException();
        public override long Seek(long offset, SeekOrigin origin) => throw new NotSupportedException();
        public override void SetLength(long value) => _inner.SetLength(value);
    }

    private static async Task DownloadArchiveAsync(HttpClient http, Uri url, string archive, string sha256, Action<string>? status, CancellationToken token)
    {
        if (string.IsNullOrWhiteSpace(sha256))
            throw new InvalidDataException("A published SHA-256 checksum is required to download the pack archive.");

        var part = archive + ".part";
        try
        {
            using (var response = await http.GetAsync(url, HttpCompletionOption.ResponseHeadersRead, token))
            {
                response.EnsureSuccessStatusCode();
                long total = response.Content.Headers.ContentLength ?? (1L << 31);
                await using var input = await response.Content.ReadAsStreamAsync(token);
                await using var fileOutput = new FileStream(part, FileMode.Create, FileAccess.Write, FileShare.None, 81920, useAsync: true);
                await using var progressOutput = new ProgressStream(fileOutput, response.Content.Headers.ContentLength ?? 0, status);
                await ClientModInstaller.CopyWithStallTimeoutAsync(input, progressOutput, total > 0 ? total : (1L << 31), TimeSpan.FromSeconds(60), Path.GetFileName(archive), token);
            }
            string actual = await FileSha256Async(part, token);
            if (!actual.Equals(sha256, StringComparison.OrdinalIgnoreCase))
            {
                File.Delete(part);
                throw new InvalidDataException($"The downloaded pack does not match its published checksum (expected {sha256}, got {actual}).");
            }
            File.Move(part, archive, overwrite: true);
        }
        catch
        {
            try { if (File.Exists(part)) File.Delete(part); } catch { }
            throw;
        }
    }

    private static async Task<string> FileSha256Async(string path, CancellationToken token)
    {
        await using var stream = File.OpenRead(path);
        return Convert.ToHexString(await SHA256.HashDataAsync(stream, token));
    }

    private sealed record JarOverlayEntry(string Path, string OverlayZipPath, string OverlaySha256, string? PatchedSha1, string? PatchedSha512);

    private static async Task InstallManifestFilesAsync(string source, string gameDir, HttpClient http, Action<string>? status, CancellationToken token)
    {
        var indexPath = Path.Combine(source, "modrinth.index.json");
        if (!File.Exists(indexPath)) return;

        MrpackIndex index;
        await using (var stream = File.OpenRead(indexPath))
            index = Mrpack.ParseIndex(stream);

        var files = index.Files.Where(f => !f.ClientUnsupported).Select(f => (File: f, Target: Mrpack.SafePath(gameDir, f.Path))).ToList();
        if (files.DistinctBy(f => f.Target, StringComparer.OrdinalIgnoreCase).Count() != files.Count)
            throw new InvalidDataException("The modpack lists the same file twice.");

        var overlays = ReadJarOverlays(source);
        int done = 0;

        await Parallel.ForEachAsync(files, new ParallelOptions { MaxDegreeOfParallelism = 8, CancellationToken = token }, async (item, ct) =>
        {
            var target = !File.Exists(item.Target) && File.Exists(item.Target + ".disabled") ? item.Target + ".disabled" : item.Target;
            var relKey = item.File.Path.Replace('\\', '/');

            if (overlays.TryGetValue(relKey, out var overlay))
            {
                VerifyFileSha256(overlay.OverlayZipPath, overlay.OverlaySha256);
                bool alreadyPatched = File.Exists(target)
                    && (Mrpack.HashMatches(target, overlay.PatchedSha1, overlay.PatchedSha512)
                        || OverlayEntriesMatch(target, overlay.OverlayZipPath));

                if (!alreadyPatched)
                {
                    if (!(File.Exists(target) && Mrpack.HashMatches(target, item.File.Sha1, item.File.Sha512)))
                        await DownloadManifestFileAsync(http, item.File, target, ct);
                    ApplyJarOverlay(target, overlay.OverlayZipPath, overlay.OverlaySha256);
                }
            }
            else
            {
                if (!(File.Exists(target) && Mrpack.HashMatches(target, item.File.Sha1, item.File.Sha512)))
                    await DownloadManifestFileAsync(http, item.File, target, ct);
            }

            int current = Interlocked.Increment(ref done);
            status?.Invoke($"Downloading modpack files ({current}/{files.Count}): {Path.GetFileName(item.File.Path)}");
        });
    }

    private static async Task DownloadManifestFileAsync(HttpClient http, MrpackFile file, string target, CancellationToken token)
    {
        if (file.Sha1 == null && file.Sha512 == null)
            throw new InvalidDataException($"'{file.Path}' has no cryptographic hash in the modpack.");
        Directory.CreateDirectory(Path.GetDirectoryName(target)!);
        var temp = $"{target}.{Guid.NewGuid():N}.download";
        Exception? last = null;
        foreach (var url in file.Downloads)
        {
            if (!Uri.TryCreate(url, UriKind.Absolute, out var uri) || uri.Scheme != Uri.UriSchemeHttps || !AllowedDownloadHosts.Contains(uri.Host))
            {
                last = new InvalidDataException($"'{url}' is not an allowed https download URL.");
                continue;
            }
            for (int attempt = 1; attempt <= 3; attempt++)
            {
                try
                {
                    using (var response = await http.GetAsync(uri, HttpCompletionOption.ResponseHeadersRead, token))
                    {
                        response.EnsureSuccessStatusCode();
                        await using var input = await response.Content.ReadAsStreamAsync(token);
                        await using var output = new FileStream(temp, FileMode.Create, FileAccess.Write, FileShare.None, 81920, useAsync: true);
                        await ClientModInstaller.CopyWithStallTimeoutAsync(input, output, file.Size ?? (1L << 31), TimeSpan.FromSeconds(60), file.Path, token);
                    }
                    if (!Mrpack.HashMatches(temp, file.Sha1, file.Sha512))
                        throw new InvalidDataException($"'{file.Path}' does not match the modpack's hash.");
                    File.Move(temp, target, overwrite: true);
                    return;
                }
                catch (InvalidDataException e)
                {
                    last = e;
                    break;
                }
                catch (Exception e) when (e is HttpRequestException or IOException or TimeoutException && !token.IsCancellationRequested)
                {
                    last = e;
                    if (attempt < 3) await Task.Delay(250 * attempt, token);
                }
                finally
                {
                    if (File.Exists(temp))
                    {
                        try { File.Delete(temp); } catch { }
                    }
                }
            }
        }
        throw new InvalidDataException($"Could not download '{file.Path}': {last?.Message ?? "the modpack gives no download for it."}", last);
    }

    private static Dictionary<string, JarOverlayEntry> ReadJarOverlays(string source)
    {
        var map = new Dictionary<string, JarOverlayEntry>(StringComparer.OrdinalIgnoreCase);
        var manifestPath = Path.Combine(source, "jar-overlays", "manifest.json");
        if (!File.Exists(manifestPath)) return map;

        using var doc = JsonDocument.Parse(File.ReadAllText(manifestPath));
        if (!doc.RootElement.TryGetProperty("overlays", out var list) || list.ValueKind != JsonValueKind.Array)
            return map;

        foreach (var item in list.EnumerateArray())
        {
            var relPath = item.TryGetProperty("path", out var p) && p.ValueKind == JsonValueKind.String ? p.GetString() : null;
            var overlayRel = item.TryGetProperty("overlayZip", out var oz) && oz.ValueKind == JsonValueKind.String ? oz.GetString() : null;
            var overlaySha256 = item.TryGetProperty("overlaySha256", out var os) && os.ValueKind == JsonValueKind.String ? os.GetString() : null;
            if (string.IsNullOrWhiteSpace(relPath) || string.IsNullOrWhiteSpace(overlayRel) || string.IsNullOrWhiteSpace(overlaySha256))
                throw new InvalidDataException("Invalid entry in jar-overlays/manifest.json.");

            var overlayFullPath = Mrpack.SafePath(source, overlayRel);
            var patchedSha1 = item.TryGetProperty("patchedSha1", out var s1) && s1.ValueKind == JsonValueKind.String ? s1.GetString() : null;
            var patchedSha512 = item.TryGetProperty("patchedSha512", out var s512) && s512.ValueKind == JsonValueKind.String ? s512.GetString() : null;
            map[relPath.Replace('\\', '/')] = new JarOverlayEntry(relPath.Replace('\\', '/'), overlayFullPath, overlaySha256, patchedSha1, patchedSha512);
        }
        return map;
    }

    private static void VerifyFileSha256(string filePath, string expectedSha256)
    {
        if (string.IsNullOrWhiteSpace(expectedSha256) || !File.Exists(filePath))
            throw new InvalidDataException($"Overlay archive '{filePath}' is missing or has no checksum.");
        using var stream = File.OpenRead(filePath);
        var actual = Convert.ToHexString(SHA256.HashData(stream));
        if (!actual.Equals(expectedSha256, StringComparison.OrdinalIgnoreCase))
            throw new InvalidDataException($"Overlay archive '{Path.GetFileName(filePath)}' failed SHA-256 verification.");
    }

    private static bool OverlayEntriesMatch(string targetJar, string overlayZipPath)
    {
        try
        {
            using var jarZip = ZipFile.OpenRead(targetJar);
            using var overlayZip = ZipFile.OpenRead(overlayZipPath);
            foreach (var entry in overlayZip.Entries)
            {
                if (entry.FullName.EndsWith('/')) continue;
                var jarEntry = jarZip.GetEntry(entry.FullName);
                if (jarEntry == null || jarEntry.Length != entry.Length) return false;
                using var s1 = entry.Open();
                using var s2 = jarEntry.Open();
                using var ms1 = new MemoryStream();
                using var ms2 = new MemoryStream();
                s1.CopyTo(ms1);
                s2.CopyTo(ms2);
                if (!ms1.GetBuffer().AsSpan(0, (int)ms1.Length).SequenceEqual(ms2.GetBuffer().AsSpan(0, (int)ms2.Length)))
                    return false;
            }
            return true;
        }
        catch
        {
            return false;
        }
    }

    private static void ApplyJarOverlay(string targetJar, string overlayZipPath, string expectedOverlaySha256)
    {
        VerifyFileSha256(overlayZipPath, expectedOverlaySha256);
        var staged = $"{targetJar}.{Guid.NewGuid():N}.overlay.tmp";
        try
        {
            File.Copy(targetJar, staged, overwrite: true);
            using (var jarZip = ZipFile.Open(staged, ZipArchiveMode.Update))
            using (var overlayZip = ZipFile.OpenRead(overlayZipPath))
            {
                foreach (var entry in overlayZip.Entries)
                {
                    var name = entry.FullName.Replace('\\', '/');
                    if (name.EndsWith('/')) continue;
                    if (name.StartsWith('/') || name.Contains(".."))
                        throw new InvalidDataException($"Unsafe entry '{name}' in jar overlay.");
                    jarZip.GetEntry(entry.FullName)?.Delete();
                    jarZip.GetEntry(name)?.Delete();
                    var dst = jarZip.CreateEntry(name, CompressionLevel.Optimal);
                    using var srcStream = entry.Open();
                    using var dstStream = dst.Open();
                    srcStream.CopyTo(dstStream);
                }
            }
            File.Move(staged, targetJar, overwrite: true);
        }
        finally
        {
            if (File.Exists(staged))
            {
                try { File.Delete(staged); } catch { }
            }
        }
    }

    /// <summary>Extracts next to the target and renames, so an interrupted run never leaves a half source behind.</summary>
    private static void ExtractArchive(string archive, string source, string stamp)
    {
        var staging = source + ".tmp";
        SafeFileOps.DeleteTree(staging);
        Directory.CreateDirectory(staging);
        using (var zip = ZipFile.OpenRead(archive))
        {
            foreach (var entry in zip.Entries)
            {
                var name = entry.FullName.Replace('\\', '/');
                if (name.EndsWith('/')) continue;
                var target = Mrpack.SafePath(staging, name); // refuses ../ and absolute entries
                Directory.CreateDirectory(Path.GetDirectoryName(target)!);
                entry.ExtractToFile(target, overwrite: true);
            }
        }
        File.WriteAllText(Path.Combine(staging, ".extracted-from"), stamp);
        SafeFileOps.DeleteTree(source);
        Directory.Move(staging, source);
    }

    private sealed record PackInfo(string? Version, IReadOnlyList<string> AppliedPatches, bool IncludeLadsCore = false);

    private static PackInfo ReadPackInfo(string source)
    {
        try
        {
            using var json = JsonDocument.Parse(File.ReadAllText(Path.Combine(source, "pack.json")));
            var root = json.RootElement;
            var version = root.TryGetProperty("packVersion", out var v) && v.ValueKind == JsonValueKind.String ? v.GetString() : null;
            var applied = root.TryGetProperty("appliedPatches", out var a) && a.ValueKind == JsonValueKind.Array
                ? a.EnumerateArray().Where(e => e.ValueKind == JsonValueKind.String).Select(e => e.GetString()!).ToList() : new List<string>();
            bool includeLadsCore = root.TryGetProperty("includeLadsCore", out var lc) && lc.ValueKind == JsonValueKind.True;
            return new PackInfo(version, applied, includeLadsCore);
        }
        catch (Exception e) when (e is IOException or JsonException or UnauthorizedAccessException) { return new PackInfo(null, Array.Empty<string>()); }
    }

    private static void CopyDirectoryContents(string source, string target, string[] skipSubdirs, string[] skipFilePrefixes, string[] skipFileExtensions, string[]? skipFiles = null,
        Func<string, string, bool>? wanted = null)
    {
        Directory.CreateDirectory(target);
        foreach (var dir in Directory.EnumerateDirectories(source))
        {
            var name = Path.GetFileName(dir);
            if (skipSubdirs.Contains(name, StringComparer.OrdinalIgnoreCase)) continue;
            CopyDirectoryRecursive(dir, Path.Combine(target, name), wanted);
        }
        foreach (var file in Directory.EnumerateFiles(source))
        {
            var name = Path.GetFileName(file);
            if (name.Equals("icon.png", StringComparison.OrdinalIgnoreCase)) continue;
            if (skipFiles != null && skipFiles.Contains(name, StringComparer.OrdinalIgnoreCase)) continue;
            if (skipFilePrefixes.Any(p => name.StartsWith(p, StringComparison.OrdinalIgnoreCase))) continue;
            if (skipFileExtensions.Any(e => name.EndsWith(e, StringComparison.OrdinalIgnoreCase))) continue;
            var dest = Path.Combine(target, name);
            if (wanted?.Invoke(file, dest) != false) File.Copy(file, dest, overwrite: true);
        }
    }

    private static void CopyDirectoryRecursive(string source, string target, Func<string, string, bool>? wanted)
    {
        Directory.CreateDirectory(target);
        foreach (var dir in Directory.EnumerateDirectories(source))
            CopyDirectoryRecursive(dir, Path.Combine(target, Path.GetFileName(dir)), wanted);
        foreach (var file in Directory.EnumerateFiles(source))
        {
            var dest = Path.Combine(target, Path.GetFileName(file));
            if (wanted?.Invoke(file, dest) != false) File.Copy(file, dest, overwrite: true);
        }
    }
}
