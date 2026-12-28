using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Text.Json;
using System.Text.RegularExpressions;
using System.Threading;
using System.Threading.Tasks;
using System.Net.Http;
using CmlLib.Core;
using CmlLib.Core.ProcessBuilder;
using TheLadsLauncher.Models;

namespace TheLadsLauncher.Services;

public class LaunchService : ILaunchService
{
    private static LaunchService? _instance;
    public static LaunchService Instance => _instance ??= new LaunchService(
        PathService.Instance,
        ProfileService.Instance,
        JavaService.Instance,
        AuthService.Instance);

    private readonly IPathService _pathService;
    private readonly IProfileService _profileService;
    private readonly IJavaService _javaService;
    private readonly IAuthService _authService;
    private readonly SharedContentService _sharedContent;
    private readonly string _bundleRoot;
    private readonly OptiFineInstaller.Pin _optiFine;

    public LaunchService(
        IPathService pathService,
        IProfileService profileService,
        IJavaService javaService,
        IAuthService authService,
        string? bundleRoot = null,
        SharedContentService? sharedContent = null,
        OptiFineInstaller.Pin? optiFine = null)
    {
        _pathService = pathService;
        _profileService = profileService;
        _javaService = javaService;
        _authService = authService;
        _sharedContent = sharedContent ?? SharedContentService.Instance;
        _bundleRoot = bundleRoot ?? AppContext.BaseDirectory;
        _optiFine = optiFine ?? OptiFineInstaller.DefaultPin;
    }

    public async Task<Process?> LaunchAsync(
        LauncherProfile profile,
        string username,
        LauncherSettings settings,
        IProgress<double>? progress = null,
        Action<string>? statusCallback = null,
        CancellationToken cancellationToken = default)
    {
        cancellationToken.ThrowIfCancellationRequested();
        if (GameVersionPolicy.IsPaused(profile.MinecraftVersion)) throw new InvalidOperationException(GameVersionPolicy.PausedMessage);
        if (GameVersionPolicy.IsComingNever(profile.MinecraftVersion)) throw new InvalidOperationException(GameVersionPolicy.ComingNeverMessage);
        var versionId = GameVersionPolicy.ResolveVersionId(profile);
        var usesFabric = !string.IsNullOrWhiteSpace(profile.FabricVersion);
        var usesForge = GameVersionPolicy.UsesForge(profile.MinecraftVersion); // ResolveVersionId refuses Fabric on these
        if (GameVersionPolicy.RequiresFabric(profile.MinecraftVersion) && !usesFabric)
            throw new InvalidOperationException($"The Lads Core for Minecraft {profile.MinecraftVersion} requires Fabric. Select a Fabric loader in this profile.");

        Action<string> report = message =>
        {
            if (statusCallback != null) statusCallback(message);
            else Trace.TraceWarning(message);
        };
        statusCallback?.Invoke("Preparing profile environment...");
        var prepared = await _profileService.PrepareProfileEnvironmentAsync(profile,
            statusCallback == null ? null : new Progress<string>(statusCallback), cancellationToken);
        foreach (var warning in prepared.Warnings) report(warning);
        cancellationToken.ThrowIfCancellationRequested();

        var gameDir = _pathService.GetProfileDirectory(profile);
        Directory.CreateDirectory(gameDir);
        await GraphicsRenderer.PrepareAsync(gameDir, profile.MinecraftVersion, GraphicsRenderer.Preference(gameDir, settings.GraphicsRenderer), report, cancellationToken);

        IReadOnlyList<string> loadedMods = Array.Empty<string>();
        if (usesFabric || usesForge)
        {
            statusCallback?.Invoke($"Installing bundled core for Minecraft {profile.MinecraftVersion}...");
            await BundledModInstaller.InstallAsync(_bundleRoot, gameDir, profile.MinecraftVersion, cancellationToken);
            if (await ClientModInstaller.InstallAsync(_bundleRoot, gameDir, profile.MinecraftVersion, statusCallback, cancellationToken,
                    optiFinePackRenderer: settings.OptiFinePackRenderer) is { } packNotice)
                report(packNotice);
            // Downloaded from optifine.net and verified; any failure only means the game starts without it.
            if (usesForge && await OptiFineInstaller.InstallAsync(_pathService.BaseDirectory, gameDir, _optiFine, statusCallback,
                    cancellationToken) is { } optiFineWarning)
                report(optiFineWarning);
            // As in MainWindow.LaunchGame: the in-game Mods view's snapshot, and the ids the running marker records as loaded.
            var inventoryService = new ModInventoryService();
            var inventory = await inventoryService.BuildAsync(_bundleRoot, gameDir, profile.MinecraftVersion, cancellationToken);
            await inventoryService.WriteSnapshotAsync(inventory, cancellationToken);
            loadedMods = ModInventoryView.EnabledJarIds(inventory);
            StartupBoost.SeedCache(_bundleRoot, _pathService.BaseDirectory, gameDir, profile.MinecraftVersion, settings, report);
        }

        statusCallback?.Invoke("Initializing Minecraft launcher...");
        var path = new MinecraftPath(gameDir);
        var launcher = new MinecraftLauncher(path);

        launcher.FileProgressChanged += (sender, args) =>
        {
            if (args.TotalTasks > 0)
            {
                var pct = (double)args.ProgressedTasks / args.TotalTasks * 100.0;
                progress?.Report(pct);
                statusCallback?.Invoke($"Downloading assets: {args.Name ?? "files"} ({pct:F0}%)...");
            }
        };

        statusCallback?.Invoke("Resolving game version...");

        // Install only the selected loader/version; never substitute an installed candidate.
        var vdir = Path.Combine(gameDir, "versions", versionId);
        var vjson = Path.Combine(vdir, versionId + ".json");
        if (usesFabric)
        {
            if (!File.Exists(vjson))
            {
                var loaderVer = versionId.Substring("fabric-loader-".Length,
                    versionId.Length - "fabric-loader-".Length - profile.MinecraftVersion.Length - 1);
                using var fabricHttp = new HttpClient(new LaunchCancellationHandler(cancellationToken));
                try
                {
                    cancellationToken.ThrowIfCancellationRequested();
                    statusCallback?.Invoke($"Installing Fabric {loaderVer} for MC {profile.MinecraftVersion}...");
                    var fabricInstaller = new CmlLib.Core.ModLoaders.FabricMC.FabricInstaller(fabricHttp);
                    var installedId = await fabricInstaller.Install(profile.MinecraftVersion, loaderVer, path);
                    cancellationToken.ThrowIfCancellationRequested();
                    if (installedId != versionId)
                        throw new InvalidOperationException($"Fabric installer returned '{installedId}' instead of '{versionId}'.");
                }
                catch (Exception) when (cancellationToken.IsCancellationRequested)
                {
                    throw new OperationCanceledException(cancellationToken);
                }
                catch (Exception ex)
                {
                    throw new InvalidOperationException($"Could not install Fabric {loaderVer} for Minecraft {profile.MinecraftVersion}. Retry after checking connectivity and the selected loader version.", ex);
                }
            }
            await CheckManifestAsync(vjson, versionId, profile.MinecraftVersion, "Fabric", cancellationToken);
        }
        else if (usesForge)
        {
            using var forgeHttp = new HttpClient(new LaunchCancellationHandler(cancellationToken));
            await InstallForgeAsync(launcher, gameDir, forgeHttp, statusCallback, cancellationToken);
        }

        var selectedVersion = await launcher.GetVersionAsync(versionId, cancellationToken);
        if (selectedVersion.Id != versionId)
            throw new InvalidDataException($"Resolved version '{selectedVersion.Id}' does not match selected version '{versionId}'.");
        var baseVersion = usesFabric || usesForge
            ? await launcher.GetVersionAsync(profile.MinecraftVersion, cancellationToken)
            : selectedVersion;
        int? manifestJava = int.TryParse(baseVersion.JavaVersion?.MajorVersion, out var major) ? major : null;
        // The profile's own value counts like the manifest's, then the policy applies its minimum and (1.8.9) maximum.
        var declaredJava = Math.Max(profile.JavaMajorVersion, manifestJava ?? 0);
        var requiredJava = GameVersionPolicy.GetRequiredJavaMajor(profile.MinecraftVersion, declaredJava > 0 ? declaredJava : null);
        var javaRule = GameVersionPolicy.DescribeJava(profile.MinecraftVersion, requiredJava);

        statusCallback?.Invoke($"Verifying Java {requiredJava} runtime...");
        string javaPath;
        if (!string.IsNullOrWhiteSpace(profile.CustomJavaPath))
            javaPath = profile.CustomJavaPath;
        else if (!string.IsNullOrWhiteSpace(settings.JavaPath) && !settings.AutoDetectJava)
            javaPath = settings.JavaPath;
        else
            javaPath = await _javaService.EnsureJavaAsync(requiredJava, progress, statusCallback, cancellationToken);

        cancellationToken.ThrowIfCancellationRequested();
        if (!File.Exists(javaPath))
            throw new FileNotFoundException($"Selected Java runtime '{javaPath}' does not exist. Minecraft {profile.MinecraftVersion} requires {javaRule}.", javaPath);
        var actualJava = _javaService.GetJavaMajorVersion(javaPath);
        if (!GameVersionPolicy.AcceptsJava(profile.MinecraftVersion, requiredJava, actualJava))
            throw new InvalidOperationException($"Selected Java runtime '{javaPath}' reports {actualJava?.ToString() ?? "an unknown version"}. Minecraft {profile.MinecraftVersion} requires {javaRule}.");

        statusCallback?.Invoke("Authenticating player session...");
        var session = await _authService.ResolveSessionAsync(username).WaitAsync(cancellationToken);
        cancellationToken.ThrowIfCancellationRequested();

        statusCallback?.Invoke($"Building launch arguments for {versionId}...");
        var launchOption = new MLaunchOption
        {
            Path = path,
            StartVersion = selectedVersion,
            Session = session,
            JavaPath = javaPath,
            MaximumRamMb = settings.MaxRamMb > 0 ? settings.MaxRamMb : 4096,
            MinimumRamMb = StartupHeapMb(settings.MinRamMb > 0 ? settings.MinRamMb : 512, settings.MaxRamMb > 0 ? settings.MaxRamMb : 4096),
            FullScreen = settings.FullscreenOnLaunch
        };

        if (!string.IsNullOrEmpty(settings.QuickLaunchServerIp))
        {
            launchOption.ServerIp = settings.QuickLaunchServerIp;
        }

        ConfigureCachedNativesDirectory(path, versionId, launchOption);
        EnsureSecurityJvmArguments(launchOption, requiredJava, gameDir, profile.MinecraftVersion);
        StartupBoost.Apply(launchOption, settings, gameDir, profile.MinecraftVersion, report, _bundleRoot, _pathService.BaseDirectory);
        EnsureLoadingScreenColors(launchOption, settings);

        statusCallback?.Invoke("Starting game process...");
        Process process;
        string installedMarker = Path.Combine(gameDir, "versions", versionId, ".lads-verified");
        if (!(settings.QuickLaunch && File.Exists(installedMarker)))
        {
            using var assetsHttp = new HttpClient(new LaunchCancellationHandler(cancellationToken));
            await SharedAssets.SeedAsync(launcher, versionId, _pathService.BaseDirectory, assetsHttp, report, cancellationToken);
        }
        if (settings.QuickLaunch && File.Exists(installedMarker))
        {
            try
            {
                process = await launcher.BuildProcessAsync(versionId, launchOption, cancellationToken);
                EnsureClassPathPresent(process, installedMarker);
            }
            catch (Exception ex) when (ex is not OperationCanceledException)
            {
                report($"Quick launch fallback to full verification: {ex.Message}");
                process = await launcher.InstallAndBuildProcessAsync(versionId, launchOption, cancellationToken);
                try { File.WriteAllText(installedMarker, DateTime.UtcNow.ToString("O")); } catch { }
            }
        }
        else
        {
            process = await launcher.InstallAndBuildProcessAsync(versionId, launchOption, cancellationToken);
            try { File.WriteAllText(installedMarker, DateTime.UtcNow.ToString("O")); } catch { }
        }

        MarkCachedNativesReady(path, versionId);

        GameSession.Configure(process.StartInfo, gameDir, _sharedContent.Root, profile.MinecraftVersion);
        process.EnableRaisingEvents = true;
        process.Exited += async (s, e) =>
        {
            try
            {
                // GameSession.Attach reconciles the server list on exit; only the settings sync is left here.
                var result = await _profileService.SyncProfileToSharedAsync(profile, reconcileServerList: false);
                foreach (var message in result.Messages.Concat(result.Warnings)) report(message);
                if (process.HasExited && process.ExitCode == 0)
                    StartupBoost.PromoteToSharedSeed(_pathService.BaseDirectory, gameDir, profile.MinecraftVersion, settings, report);
            }
            catch (Exception ex)
            {
                report($"Post-game shared sync failed for '{profile.Name}': {ex.Message}");
            }
        };

        try
        {
            cancellationToken.ThrowIfCancellationRequested();
            ProcessPriority.SetEfficiencyMode(false);
            process.Start();
        }
        catch
        {
            process.Dispose();
            throw;
        }
        GameSession.Attach(process, gameDir, loadedMods, report, _sharedContent);
        statusCallback?.Invoke($"Minecraft started with PID {process.Id}");

        return process;
    }

    /// <summary>The -cp entries of a built game command line (CmlLib writes one Arguments string, -cp "a;b;c" or -cp a;b;c; an ArgumentList is handled too).</summary>
    public static IReadOnlyList<string> ClassPathEntries(ProcessStartInfo start)
    {
        string? value = null;
        var list = start.ArgumentList;
        int cp = list.IndexOf("-cp");
        if (cp >= 0 && cp + 1 < list.Count) value = list[cp + 1];
        else if (list.Count == 0)
        {
            var match = Regex.Match(start.Arguments ?? "", @"(?<=(^|\s)-cp\s+)(""[^""]*""|\S+)");
            if (match.Success) value = match.Value.Trim('"');
        }
        return value is null ? Array.Empty<string>() : value.Split(Path.PathSeparator, StringSplitOptions.RemoveEmptyEntries);
    }

    /// <summary>The classpath entries that are not there (one File.Exists each, no hashing); wildcard entries are skipped.</summary>
    public static List<string> MissingClassPathEntries(IEnumerable<string> entries) =>
        entries.Where(e => !e.EndsWith('*') && !File.Exists(e) && !Directory.Exists(e)).ToList();

    /// <summary>
    /// Quick launch trusts the <c>.lads-verified</c> marker, so a library jar deleted after the verification (NoClassDefFoundError
    /// org/lwjgl/util/freetype/FreeType on 26.3) was never fetched again. Right after BuildProcessAsync on the quick path: throws when a
    /// classpath jar is missing, after dropping the marker and the process. The callers' quick-launch catch then runs the full install,
    /// which downloads the jar and writes the marker again.
    /// </summary>
    public static void EnsureClassPathPresent(Process process, string verifiedMarker)
    {
        var missing = MissingClassPathEntries(ClassPathEntries(process.StartInfo));
        if (missing.Count == 0) return;
        process.Dispose();
        try { File.Delete(verifiedMarker); } catch { }
        throw new FileNotFoundException($"{missing.Count} library file(s) missing, e.g. {missing[0]}", missing[0]);
    }

    /// <summary>
    /// Installs Forge <see cref="GameVersionPolicy.ForgeBuild"/> for Minecraft 1.8.9 (and vanilla 1.8.9 with its libraries) unless
    /// its version manifest is there, then checks that manifest. MainWindow's launch uses it too. Done here rather than with
    /// CmlLib.Core.Installer.Forge, whose Install always opens Forge's adfoc.us page in the browser: the pinned official installer's
    /// install_profile.json versionInfo is the manifest, its universal jar the Forge library. The libraries point at
    /// maven.minecraftforge.net, not the retired files.minecraftforge.net/maven (byte for byte what CmlLib wrote).
    /// </summary>
    public static async Task InstallForgeAsync(MinecraftLauncher launcher, string gameDir, HttpClient http,
        Action<string>? statusCallback, CancellationToken cancellationToken)
    {
        const string versionId = GameVersionPolicy.ForgeVersionId;
        var manifest = Path.Combine(gameDir, "versions", versionId, versionId + ".json");
        if (!File.Exists(manifest))
        {
            statusCallback?.Invoke($"Installing Forge {GameVersionPolicy.ForgeBuild} for Minecraft {GameVersionPolicy.ForgeMinecraftVersion}...");
            try
            {
                await InstallForgeFilesAsync(gameDir, launcher.MinecraftPath.Library, http, cancellationToken);
                await launcher.GetAllVersionsAsync(cancellationToken); // pick up the new manifest
                await launcher.InstallAsync(versionId, cancellationToken);
            }
            catch (Exception) when (cancellationToken.IsCancellationRequested)
            {
                throw new OperationCanceledException(cancellationToken);
            }
            catch (Exception ex)
            {
                throw new InvalidOperationException($"Could not install Forge {GameVersionPolicy.ForgeBuild} for Minecraft {GameVersionPolicy.ForgeMinecraftVersion}. Retry after checking your connection.", ex);
            }
        }
        await CheckManifestAsync(manifest, versionId, GameVersionPolicy.ForgeMinecraftVersion, "Forge", cancellationToken);
        var text = await File.ReadAllTextAsync(manifest, cancellationToken);
        var upgraded = With8to25(text);
        if (upgraded == text)
            return;
        var temp = $"{manifest}.{Environment.ProcessId}.tmp"; // QA games share it: never leave a half-written manifest
        await File.WriteAllTextAsync(temp, upgraded, cancellationToken);
        try
        {
            File.Move(temp, manifest, overwrite: true);
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException && File.ReadAllText(manifest) == upgraded)
        {
            File.Delete(temp); // another launcher upgraded it first and still has it open
            return;
        }
        File.Delete(Path.Combine(Path.GetDirectoryName(manifest)!, ".lads-verified")); // quick launch would skip the new libraries
        await launcher.GetAllVersionsAsync(cancellationToken); // forget the parsed LaunchWrapper manifest
    }

    /// <summary>The 8to25 1.2.2 jar and the libraries its launcher JSONs (launcher-json/ in its repository) use instead of
    /// LaunchWrapper's, ASM 5's and vanilla 1.8.9's older ones. Pinned like the Forge installer.</summary>
    private static readonly (string Name, string Url, string Sha1, long Size)[] EightTo25Libraries =
    {
        ("me.oondanomala.eightto25:8to25:1.2.2", "https://github.com/Oondanomala/8to25/releases/download/1.2.2/8to25-1.2.2.jar", "3e902233662cb45f0c2669b7f603dc410fabc043", 2326559),
        ("com.gtnewhorizons.retrofuturabootstrap:RetroFuturaBootstrap:1.1.2", "https://nexus.gtnewhorizons.com/repository/public/", "de0931c86a3979f246d731f349a70c0bc8ea0b8a", 186584),
        ("net.lenni0451:Reflect:1.6.4", "https://maven.minecraftforge.net/", "4e167252fee0377fe8e22b862cfa174519c82649", 237639),
        ("net.lenni0451.commons:unchecked:1.9.2", "https://maven.minecraftforge.net/", "21bc260b57ffdb90348f2e2b8c193308a2778861", 9108),
        ("org.ow2.asm:asm:9.10.1", "https://maven.minecraftforge.net/", "ada2141c0cc52ee8f5c48cd5fa4ce0e794f22236", 126151),
        ("org.ow2.asm:asm-commons:9.10.1", "https://maven.minecraftforge.net/", "4229e4c55fd8e01c23f9fe9884075cc628aacc50", 74840),
        ("org.ow2.asm:asm-tree:9.10.1", "https://maven.minecraftforge.net/", "e244332a17564c1d1572449399a842de35881be2", 51958),
        ("org.ow2.asm:asm-analysis:9.10.1", "https://maven.minecraftforge.net/", "8d49f14d51f632cb1d87c88d1ceaf50db0d8af1b", 35140),
        ("org.ow2.asm:asm-util:9.10.1", "https://maven.minecraftforge.net/", "7bb9d450e8d4cbf9f9e04096c44bbfe7fba80b15", 95628),
        ("org.apache.commons:commons-lang3:3.18.0", "https://maven.minecraftforge.net/", "fb14946f0e39748a6571de0635acbe44e7885491", 702952),
        ("commons-io:commons-io:2.20.0", "https://libraries.minecraft.net/", "36f3474daec2849c149e877614e7f979b2082cd2", 563971),
        ("commons-codec:commons-codec:1.19.0", "https://libraries.minecraft.net/", "8c0dbe3ae883fceda9b50a6c76e745e548073388", 374716),
        ("com.google.code.gson:gson:2.13.2", "https://libraries.minecraft.net/", "48b8230771e573b54ce6e867a9001e75977fe78e", 289901),
        ("org.apache.commons:commons-compress:1.28.0", "https://libraries.minecraft.net/", "e482f2c7a88dac3c497e96aa420b6a769f59c8d7", 1117221),
    };

    /// <summary>
    /// Forge 1.8.9's manifest as 8to25 (LGPL-3.0, github.com/Oondanomala/8to25) needs it to run on Java 25: RetroFuturaBootstrap
    /// instead of LaunchWrapper (which casts the system class loader to URLClassLoader, gone since Java 9), 8to25's libraries
    /// instead of LaunchWrapper, ASM 5 and vanilla's commons/gson (a child manifest's library replaces the parent's with the same
    /// group:artifact). RFB finds 8to25's plugins on the classpath; its Mixin still loads the 0.7.11-era mixins and OptiFine.
    /// Idempotent: an upgraded manifest comes back unchanged.
    /// </summary>
    public static string With8to25(string forgeManifest)
    {
        static string Key(string? name) => name is null ? "" : string.Join(':', name.Split(':').Take(2));
        var replaced = EightTo25Libraries.Select(l => Key(l.Name)).Append("net.minecraft:launchwrapper").Append("org.ow2.asm:asm-all").ToHashSet();
        var root = System.Text.Json.Nodes.JsonNode.Parse(forgeManifest)!.AsObject();
        var libraries = new System.Text.Json.Nodes.JsonArray();
        foreach (var library in root["libraries"]!.AsArray())
            if (!replaced.Contains(Key(library?["name"]?.GetValue<string>())))
                libraries.Add(library!.DeepClone());
        foreach (var (name, url, sha1, size) in EightTo25Libraries)
        {
            var parts = name.Split(':');
            var path = $"{parts[0].Replace('.', '/')}/{parts[1]}/{parts[2]}/{parts[1]}-{parts[2]}.jar";
            libraries.Add(new System.Text.Json.Nodes.JsonObject
            {
                ["name"] = name,
                ["downloads"] = new System.Text.Json.Nodes.JsonObject
                {
                    ["artifact"] = new System.Text.Json.Nodes.JsonObject
                    {
                        ["path"] = path, ["url"] = url.EndsWith('/') ? url + path : url, ["sha1"] = sha1, ["size"] = size
                    }
                }
            });
        }
        root["libraries"] = libraries;
        root["mainClass"] = "com.gtnewhorizons.retrofuturabootstrap.Main";
        root["arguments"] = new System.Text.Json.Nodes.JsonObject
        {
            ["jvm"] = new System.Text.Json.Nodes.JsonArray("-Djava.system.class.loader=com.gtnewhorizons.retrofuturabootstrap.RfbSystemClassLoader",
                "--enable-native-access=ALL-UNNAMED", "-Dfile.encoding=UTF-8")
        };
        return root.ToJsonString(new JsonSerializerOptions { WriteIndented = true });
    }

    private const string ForgeInstallerUrl = "https://maven.minecraftforge.net/net/minecraftforge/forge/1.8.9-11.15.1.2318-1.8.9/forge-1.8.9-11.15.1.2318-1.8.9-installer.jar";
    private const string ForgeInstallerSha256 = "f9fdf4945ca02d73ec6cc46300942f4e199e4add068877d517157b3677563656";

    private static async Task InstallForgeFilesAsync(string gameDir, string libraries, HttpClient http, CancellationToken cancellationToken)
    {
        const string versionId = GameVersionPolicy.ForgeVersionId;
        var bytes = await http.GetByteArrayAsync(ForgeInstallerUrl, cancellationToken);
        if (Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(bytes)).ToLowerInvariant() != ForgeInstallerSha256)
            throw new InvalidDataException("The downloaded Forge installer does not match the pinned SHA-256.");
        using var zip = new System.IO.Compression.ZipArchive(new MemoryStream(bytes));
        using var profile = JsonDocument.Parse(zip.GetEntry("install_profile.json")!.Open());
        var install = profile.RootElement.GetProperty("install");
        var manifest = profile.RootElement.GetProperty("versionInfo").GetRawText().Replace("http://files.minecraftforge.net/maven/", "https://maven.minecraftforge.net/");
        // Into the launcher's library folder (the harness shares one): there CmlLib finds it, never downloading the jar Forge's maven lacks.
        var library = Path.Combine(libraries, "net", "minecraftforge", "forge", "1.8.9-11.15.1.2318-1.8.9", "forge-1.8.9-11.15.1.2318-1.8.9.jar");
        if (install.GetProperty("target").GetString() != versionId || install.GetProperty("path").GetString() != "net.minecraftforge:forge:1.8.9-11.15.1.2318-1.8.9")
            throw new InvalidDataException("The Forge installer describes a different version.");
        Directory.CreateDirectory(Path.GetDirectoryName(library)!);
        try
        {
            System.IO.Compression.ZipFileExtensions.ExtractToFile(zip.GetEntry(install.GetProperty("filePath").GetString()!)!, library, overwrite: true);
        }
        catch (IOException) when (File.Exists(library))
        {
            // Another launcher or QA game has the library open. Always rewriting it (above) still repairs a partly written copy.
        }
        // The manifest last: InstallForgeAsync takes an existing manifest as an installed Forge.
        var versionDir = Path.Combine(gameDir, "versions", versionId);
        Directory.CreateDirectory(versionDir);
        await File.WriteAllTextAsync(Path.Combine(versionDir, versionId + ".json"), manifest, cancellationToken);
    }

    /// <summary>A loader's version manifest must be exactly the selected version, on top of the selected Minecraft version.</summary>
    private static async Task CheckManifestAsync(string manifest, string versionId, string minecraftVersion, string loader,
        CancellationToken cancellationToken)
    {
        using var json = JsonDocument.Parse(await File.ReadAllTextAsync(manifest, cancellationToken));
        var root = json.RootElement;
        if (!root.TryGetProperty("id", out var id) || id.GetString() != versionId
            || !root.TryGetProperty("inheritsFrom", out var parent) || parent.GetString() != minecraftVersion)
            throw new InvalidDataException($"{loader} manifest '{manifest}' does not match the selected version '{versionId}'. Repair this version before launching.");
    }

    internal sealed class LaunchCancellationHandler : DelegatingHandler
    {
        private readonly CancellationToken _launchCancellation;

        public LaunchCancellationHandler(CancellationToken cancellationToken) : base(new HttpClientHandler()) =>
            _launchCancellation = cancellationToken;

        protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken cancellationToken)
        {
            using var linked = CancellationTokenSource.CreateLinkedTokenSource(_launchCancellation, cancellationToken);
            linked.Token.ThrowIfCancellationRequested();
            return await base.SendAsync(request, linked.Token);
        }
    }

    /// <summary>
    /// Reuses an existing extracted natives directory when the .lads-natives-ok marker and at least one .dll are present,
    /// skipping redundant ZipFile extraction on every warm launch.
    /// </summary>
    public static void ConfigureCachedNativesDirectory(MinecraftPath minecraftPath, string versionId, MLaunchOption options)
    {
        if (minecraftPath == null || string.IsNullOrWhiteSpace(versionId) || options == null) return;
        var nativesDir = Path.Combine(minecraftPath.Versions, versionId, "natives");
        var marker = Path.Combine(nativesDir, ".lads-natives-ok");
        try
        {
            if (File.Exists(marker) && Directory.Exists(nativesDir) && Directory.EnumerateFiles(nativesDir, "*.dll", SearchOption.AllDirectories).Any())
            {
                options.NativesDirectory = nativesDir;
            }
        }
        catch (IOException) { }
    }

    /// <summary>
    /// Marks the version's extracted natives directory as verified after a successful process build.
    /// </summary>
    public static void MarkCachedNativesReady(MinecraftPath minecraftPath, string versionId)
    {
        if (minecraftPath == null || string.IsNullOrWhiteSpace(versionId)) return;
        var nativesDir = Path.Combine(minecraftPath.Versions, versionId, "natives");
        var marker = Path.Combine(nativesDir, ".lads-natives-ok");
        try
        {
            if (Directory.Exists(nativesDir) && Directory.EnumerateFiles(nativesDir, "*.dll", SearchOption.AllDirectories).Any())
            {
                File.WriteAllText(marker, versionId);
            }
        }
        catch (IOException) { }
    }

    /// <summary>
    /// Validates JVM arguments against agent injection and ensures security and performance flags
    /// (-XX:+DisableAttachMechanism, -XX:+DisableExplicitGC, and version-aware low-pause GC)
    /// are set without duplicates.
    /// </summary>
    public static void EnsureSecurityJvmArguments(MLaunchOption options, int? javaMajorVersion = null, string? gameDirectory = null, string? minecraftVersion = null)
    {
        ValidateJvmArguments(options.ExtraJvmArguments);

        var jvmArgs = options.ExtraJvmArguments ?? Array.Empty<MArgument>();
        var list = new List<MArgument>(jvmArgs);

        if (!list.Any(a => a.Values.Any(v => v.Contains("DisableExplicitGC", StringComparison.OrdinalIgnoreCase))))
        {
            list.Add(MArgument.FromCommandLine("-XX:+DisableExplicitGC"));
        }

        if (!list.Any(a => a.Values.Any(v => v.Contains("DisableAttachMechanism", StringComparison.OrdinalIgnoreCase))))
        {
            list.Add(MArgument.FromCommandLine("-XX:+DisableAttachMechanism"));
        }

        if (javaMajorVersion.HasValue && javaMajorVersion.Value > 0)
        {
            var resolvedVersion = minecraftVersion ?? options.StartVersion?.InheritsFrom ?? options.StartVersion?.Id;
            foreach (var flag in BuildOptimizedJvmArguments(javaMajorVersion.Value, gameDirectory, resolvedVersion))
            {
                string? propPrefix = flag.StartsWith("-D", StringComparison.Ordinal) && flag.IndexOf('=') is int eq && eq > 2
                    ? flag[..(eq + 1)]
                    : null;
                bool alreadyPresent = list.Any(a => a.Values.Any(v =>
                    string.Equals(v, flag, StringComparison.OrdinalIgnoreCase)
                    || (propPrefix != null && v.StartsWith(propPrefix, StringComparison.OrdinalIgnoreCase))));
                if (!alreadyPresent)
                {
                    list.Add(MArgument.FromCommandLine(flag));
                }
            }
        }

        options.ExtraJvmArguments = list.ToArray();
    }

    private static readonly Regex LoadingScreenHexColorRegex = new(@"^#?[0-9A-Fa-f]{6,8}$", RegexOptions.Compiled);

    public static bool IsValidLoadingScreenColor(string? color) =>
        !string.IsNullOrWhiteSpace(color) && LoadingScreenHexColorRegex.IsMatch(color.Trim());

    public static void EnsureLoadingScreenColors(MLaunchOption options, LauncherSettings settings)
    {
        var jvmArgs = options.ExtraJvmArguments ?? Array.Empty<MArgument>();
        var list = new List<MArgument>(jvmArgs);
        if (IsValidLoadingScreenColor(settings.LoadingScreenBgColor))
            list.Add(MArgument.FromCommandLine($"-Dthelads.loadingBg={settings.LoadingScreenBgColor!.Trim()}"));
        if (IsValidLoadingScreenColor(settings.LoadingScreenBarColor))
            list.Add(MArgument.FromCommandLine($"-Dthelads.loadingBar={settings.LoadingScreenBarColor!.Trim()}"));
        if (IsValidLoadingScreenColor(settings.LoadingScreenGlowColor))
            list.Add(MArgument.FromCommandLine($"-Dthelads.loadingGlow={settings.LoadingScreenGlowColor!.Trim()}"));
        options.ExtraJvmArguments = list.ToArray();
    }

    /// <summary>
    /// Builds version-aware low-pause GC JVM arguments while respecting user MinRamMb.
    /// </summary>
    public static IReadOnlyList<string> BuildOptimizedJvmArguments(int javaMajorVersion, string? gameDirectory = null, string? minecraftVersion = null)
    {
        // Java 8 (1.8.9) keeps the pause-tuned set benchmarked for it. Java 17+ (Fabric versions) favours load time: a larger young
        // generation and a looser pause goal mean fewer collections while a resource reload allocates; no string deduplication
        // (background CPU, no startup gain), no fixed 32M regions or 20% reserve (they waste heap), and a big code cache so the JIT
        // is not stalled by flushes with many mods.
        var flags = javaMajorVersion < 17
            ? new List<string>
            {
                "-XX:+IgnoreUnrecognizedVMOptions",
                "-XX:+UnlockExperimentalVMOptions",
                "-XX:+UseG1GC",
                "-XX:+ParallelRefProcEnabled",
                "-XX:G1NewSizePercent=20",
                "-XX:G1ReservePercent=20",
                "-XX:MaxGCPauseMillis=35",
                "-XX:G1HeapRegionSize=32M",
                "-XX:+UseStringDeduplication"
            }
            : new List<string>
            {
                "-XX:+IgnoreUnrecognizedVMOptions",
                "-XX:+UnlockExperimentalVMOptions",
                "-XX:+UseG1GC",
                "-XX:+ParallelRefProcEnabled",
                "-XX:G1NewSizePercent=30",
                "-XX:G1MaxNewSizePercent=40",
                "-XX:MaxGCPauseMillis=50",
                "-XX:ReservedCodeCacheSize=512m",
                "-XX:-UsePerfData"
            };

        bool isForge189 = minecraftVersion != null &&
            (minecraftVersion == GameVersionPolicy.ForgeMinecraftVersion
             || minecraftVersion.Contains("1.8.9", StringComparison.OrdinalIgnoreCase)
             || GameVersionPolicy.UsesForge(minecraftVersion));

        // Compact object headers (JEP 450) alter 64-bit object memory layout, causing native
        // Access Violations (0xC0000005) in Forge 1.8.9 / RFB / 8to25 / LaunchWrapper bytecode transformers.
        if (javaMajorVersion >= 25 && !isForge189)
        {
            flags.Add("-XX:+UseCompactObjectHeaders");
        }
        else if (javaMajorVersion < 17)
        {
            flags.Add("-Xshare:auto");
        }

        // OSHI (MC 1.17+ / Java 17+) reads the Windows System Event Log backwards during CrashReport.preload()
        // just to query boot time. Clearing oshi.os.windows.eventlog skips ReadEventLogW and falls back to
        // GetTickCount64 immediately.
        if (OperatingSystem.IsWindows() && javaMajorVersion >= 17 && !isForge189)
        {
            flags.Add("-Doshi.os.windows.eventlog=");
        }

        if (!string.IsNullOrWhiteSpace(gameDirectory) && Directory.Exists(gameDirectory))
        {
            try
            {
                foreach (var strayJsa in Directory.EnumerateFiles(gameDirectory, "*appcds-jdk*.jsa", SearchOption.TopDirectoryOnly))
                {
                    try { File.Delete(strayJsa); } catch { }
                }
            }
            catch { }
        }

        return flags;
    }

    /// <summary>The initial heap (-Xms): at least 2 GB (never above the maximum), so the heap does not grow in many steps while the
    /// game loads. The old 512 MB default is treated as unset.</summary>
    public static int StartupHeapMb(int minMb, int maxMb) => Math.Min(maxMb, Math.Max(minMb, 2048));

    /// <summary>
    /// Checks JVM arguments for unexpected agent options (-javaagent, -agentpath, -agentlib).
    /// Cheat injectors use dynamic or command-line agents to modify bytecode at runtime.
    /// </summary>
    public static void ValidateJvmArguments(IEnumerable<MArgument>? arguments)
    {
        if (arguments == null) return;
        foreach (var arg in arguments)
        {
            foreach (var val in arg.Values)
            {
                ValidateJvmArgument(val);
            }
        }
    }

    /// <summary>
    /// Checks a single JVM argument value. Refuses unexpected agent flags (-javaagent, -agentpath, -agentlib).
    /// </summary>
    public static void ValidateJvmArgument(string? argument)
    {
        if (string.IsNullOrWhiteSpace(argument)) return;
        var trimmed = argument.Trim();
        if (IsDisallowedAgentFlag(trimmed))
        {
            throw new InvalidOperationException($"External JVM agent or code-loading option '{trimmed}' is not permitted. Java agents (-javaagent, -agentpath, -agentlib), argument files (@file) and boot class path, module patch or class loader overrides are blocked for client integrity.");
        }
    }

    /// <summary>
    /// Checks a raw JVM argument command-line string. Refuses unexpected agent flags.
    /// </summary>
    public static void ValidateJvmArguments(string? commandLine)
    {
        if (string.IsNullOrWhiteSpace(commandLine)) return;
        var tokens = commandLine.Split(new[] { ' ', '\t', '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries);
        foreach (var token in tokens)
        {
            ValidateJvmArgument(token);
        }
    }

    /// <summary>JVM options that load an agent or other code, or more options from a file nobody checks (an @argfile, a VM options or flags
    /// file); -Xrun&lt;lib&gt; is the old -agentlib.</summary>
    private static readonly string[] DisallowedJvmPrefixes =
    {
        "-javaagent", "-agentpath", "-agentlib", "-xrun", "-xdebug",
        "@", "-xx:vmoptionsfile", "-xx:flags=",
        "-xbootclasspath", "--patch-module", "-djava.system.class.loader"
    };

    public static bool IsDisallowedAgentFlag(string arg)
    {
        if (string.IsNullOrWhiteSpace(arg)) return false;
        var lower = arg.Trim().ToLowerInvariant();
        return DisallowedJvmPrefixes.Any(prefix => lower.StartsWith(prefix, StringComparison.Ordinal))
            // Turning the attach mechanism back on would let a running program load an agent: only the launcher's own "+" form.
            || (lower.Contains("disableattachmechanism") && lower != "-xx:+disableattachmechanism");
    }
}

