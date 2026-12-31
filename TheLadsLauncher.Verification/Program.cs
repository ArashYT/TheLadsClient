using System.Diagnostics;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using System.Text.RegularExpressions;
using CmlLib.Core;
using CmlLib.Core.ProcessBuilder;
using TheLadsLauncher.Services;

// Permanent QA rule (every QA, the whole time): the Core's QA progress bar. Every game this harness starts inherits these two (the main
// path below adds the run's probes and progress file); LADS_VERIFY_QABAR=0 is an explicit opt-out the harness itself never sets.
if (Environment.GetEnvironmentVariable("LADS_VERIFY_QABAR") != "0")
{
    Environment.SetEnvironmentVariable("LADS_QA_BAR", "1");
    Environment.SetEnvironmentVariable("LADS_QA_RUN", args.Length > 0 ? args[0].TrimStart('-') : "QA");
}
// Shader toggle QA: what the launcher does between two runs of a 26.3 modpack in a sandbox game folder (the game's relaunch request,
// then the renderer step of the next launch with jar renames). Prints the next launch's renderer, suspended mods and rejoin target.
if (args.Length == 3 && args[0] == "--renderer-step")
{
    var relaunch = GraphicsRenderer.TakeRelaunch(args[1], Console.WriteLine);
    var preference = GraphicsRenderer.Preference(args[1], args[2]);
    var suspended = await GraphicsRenderer.PrepareAsync(args[1], "26.3", preference, Console.WriteLine, renameJars: true);
    Console.WriteLine("RESULT " + JsonSerializer.Serialize(new { preference, suspended, reason = relaunch?.Reason, world = relaunch?.World, server = relaunch?.Server }));
    return 0;
}

// Modpacks tab QA (ModpackQa.cs): a real Modrinth modpack installed (and updated) in the sandbox, then started to its title screen.
if (args.Length >= 3 && args[0] == "--modpack") return await ModpackQa.RunAsync(args[1], Path.GetFullPath(args[2]), args[3..]);
// 1.9.11: the External tab's Play on fake CurseForge and Prism instances, started directly to the title screen (ExternalQa.cs).
if (args.Length >= 2 && args[0] == "--external") return await ExternalQa.RunAsync(Path.GetFullPath(args[1]), args[2..]);

// 1.8.5: --zero-smp <sandbox dir> [options]: a sandbox copy of the user's Zero SMP instance (Forge + Sinytra Connector) with the freshly built
// 1.20.1 Core, started through the launcher's own ModpackLauncher (ZeroSmpQa.cs). --mc1201 <repo root> [options]: the plain Fabric
// "The Lads Client 1.20.1" profile as a --title run with the QA world (Mc1201Qa.cs); both are described in README-1201.md.
if (args.Length >= 1 && args[0] == "--zero-smp") return await ZeroSmpQa.RunAsync(args[1..]);
if (args.Length >= 1 && args[0] == "--mc1201") args = Mc1201Qa.PrepareFor("1.20.1", args[1..]);
if (args.Length >= 1 && args[0] == "--mc1211") args = Mc1201Qa.PrepareFor("1.21.1", args[1..]);
if (args.Length >= 1 && args[0] == "--mc12111") args = Mc1201Qa.PrepareFor("1.21.11", args[1..]);
// LADS_VERIFY_ACCOUNT_PIPE=1: stands in for the launcher on the account switch pipe (a fake Microsoft token, which Mojang refuses; "account ms <name>").
if (Environment.GetEnvironmentVariable("LADS_VERIFY_ACCOUNT_PIPE") == "1")
    AccountSwitchPipe.StartListener(
        (request, _) => { Console.WriteLine($"[QA] account pipe: token asked for {request.Username} ({request.Type})"); return Task.FromResult(AccountTokenReply.Of(request.Type == "microsoft" ? "qa-fake-token" : "0")); },
        directory => Console.WriteLine($"[QA] account pipe: game switched in {directory}"));

// Explicit maintenance mode: prepare a profile's pinned pack without starting a game or reading accounts.
if (args.Length == 4 && args[0] == "--install-pack")
{
    string packVersion = args[1];
    if (!QaCapabilities.Supported.Contains(packVersion)) throw new ArgumentException("Unsupported pinned pack version.");
    using var installTimeout = new CancellationTokenSource(TimeSpan.FromMinutes(10));
    await BundledModInstaller.InstallAsync(Path.GetFullPath(args[2]), Path.GetFullPath(args[3]), packVersion, installTimeout.Token);
    await ClientModInstaller.InstallAsync(Path.GetFullPath(args[2]), Path.GetFullPath(args[3]), packVersion, Console.WriteLine, installTimeout.Token);
    Console.WriteLine("Profile pack prepared. No game or account sign-in was started.");
    return 0;
}

// Offline check of the loaded-list parsers against saved game logs (no game, no files written): Fabric's stdout block, or
// a Forge 1.8.9 logs\latest.log (recognised by FML's own lines).
if (args.Length >= 2 && args[0] == "--parse-log")
{
    int bad = 0;
    foreach (var file in args.Skip(1))
    {
        var lines = File.ReadAllLines(file);
        LoadedModList list = lines.Any(l => l.Contains("Forge Mod Loader", StringComparison.Ordinal)) ? new ForgeModList() : new FabricModList();
        foreach (var line in lines) list.Feed(line);
        bool ok = list.Parsed && list.Declared == list.Distinct;
        Console.WriteLine($"{(ok ? "OK " : "BAD")} {file}: {list.Name} declared {list.Declared}, {list.Top.Count} top-level, {list.Nested.Count} nested entries, {list.Distinct} distinct ids"
            + (list is ForgeModList forge ? $"; loaded {forge.LoadedMods?.ToString() ?? "-"}, OptiFine {(forge.OptiFineTweaker ? forge.OptiFine ?? "tweaker only" : "absent")}, {forge.Errors.Count} mixin/coremod errors" : ""));
        if (!ok) bad++;
    }
    return bad == 0 ? 0 : 1;
}

if (args.Length == 1 && args[0] == "--api")
{
    foreach (var property in typeof(MinecraftPath).GetProperties()) Console.WriteLine($"{property.Name}: {property.PropertyType} writable={property.CanWrite}");
    return 0;
}

string[] supportedVersions = QaCapabilities.Supported;
string Usage = $"Usage: dotnet run --project TheLadsLauncher.Verification -- <{string.Join('|', supportedVersions)}> <repository root> [--title|--settings|--pack-smoke] [--dir <qaDirName>] [--join <host:port>] [--script <file>] [--expect-core-disabled]\n"
    + "   or: ... -- --show-mods <version> <repository root> [--dir <qaDirName>]\n"
    + "   or: ... -- --set-mods <version> <repository root> <enable|disable> <id,id,...> [--dir <qaDirName>]\n"
    + "   or: ... -- --mc1201 [<repository root>] [--script <file>] [--remove-mods a,b] [--dir <name>] [--no-world] [--fresh-world] [--no-build|--build] [--core-jar <jar>] [--timeout-sec N] [--join <host:port>]\n"
    + "   or: ... -- --zero-smp <sandbox dir> [--script <file>] [--remove-mods a,b] [--no-world] [--fresh-world] [--no-build|--build] [--core-jar <jar>] [--timeout-sec N]";
var rest = args.ToList();
string? dirOption = null;
int dirIndex = rest.IndexOf("--dir");
if (dirIndex >= 0)
{
    if (dirIndex + 1 >= rest.Count) throw new ArgumentException(Usage);
    dirOption = rest[dirIndex + 1];
    rest.RemoveRange(dirIndex, 2);
}
string? joinOption = null;
int joinIndex = rest.IndexOf("--join");
if (joinIndex >= 0)
{
    if (joinIndex + 1 >= rest.Count) throw new ArgumentException(Usage);
    joinOption = rest[joinIndex + 1];
    rest.RemoveRange(joinIndex, 2);
}
string? scriptOption = null;
int scriptIndex = rest.IndexOf("--script");
if (scriptIndex >= 0)
{
    if (scriptIndex + 1 >= rest.Count) throw new ArgumentException(Usage);
    scriptOption = rest[scriptIndex + 1];
    rest.RemoveRange(scriptIndex, 2);
}
bool expectCoreDisabled = rest.Remove("--expect-core-disabled");
bool setMods = rest.FirstOrDefault() == "--set-mods", showMods = rest.FirstOrDefault() == "--show-mods";
if (setMods || showMods)
{
    if (rest.Count != (setMods ? 5 : 3) || !supportedVersions.Contains(rest[1]) || (setMods && rest[3] is not ("enable" or "disable")) || expectCoreDisabled)
        throw new ArgumentException(Usage);
    rest.RemoveAt(0);
}
else if (rest.Count is < 2 or > 3 || !supportedVersions.Contains(rest[0]) || (rest.Count == 3 && rest[2] is not ("--title" or "--settings" or "--pack-smoke")))
    throw new ArgumentException(Usage);
string version = rest[0];
string root = Path.GetFullPath(rest[1]);
string runMode = setMods || showMods ? "" : rest.ElementAtOrDefault(2) ?? "";
bool packSmoke = runMode == "--pack-smoke", titleVerification = runMode == "--title", settingsVerification = runMode == "--settings";
if (!File.Exists(Path.Combine(root, "TheLadsCore", "settings.gradle")))
    throw new ArgumentException($"'{root}' is not the repository root (TheLadsCore\\settings.gradle is missing).");
string verificationRoot = Path.Combine(root, "artifacts", "verification");
Directory.CreateDirectory(verificationRoot);
var harnessEnvironment = Environment.GetEnvironmentVariables().Keys.Cast<string>()
    .Where(name => name.StartsWith("LADS_", StringComparison.OrdinalIgnoreCase)).Order(StringComparer.OrdinalIgnoreCase)
    .Select(name => $"{name}={Environment.GetEnvironmentVariable(name)}").ToList();

// Sandbox: every folder this harness touches lies under artifacts\verification, never the real .minecraft or .theladsclient.
string? rootOverride = Env("LADS_VERIFY_GLOBAL_ROOT");
if (rootOverride != null && !Path.IsPathFullyQualified(rootOverride)) throw new ArgumentException("LADS_VERIFY_GLOBAL_ROOT must be an absolute path.");
string sharedRoot = Path.GetFullPath(rootOverride ?? Path.Combine(verificationRoot, "global-sandbox"));
if (!SafeFileOps.IsSameOrInside(sharedRoot, verificationRoot) || SafeFileOps.PathsEqual(sharedRoot, verificationRoot))
    throw new ArgumentException($"The shared-content sandbox '{sharedRoot}' must be a folder inside '{verificationRoot}'.");
Directory.CreateDirectory(sharedRoot);
RequireInside(sharedRoot, verificationRoot, "Shared-content sandbox root");
// 26.4.1 runs the 26.4 Core jar, so its log lines, QA folder rule and (without a manifest of its own) bundled pack are 26.4's.
string coreVersion = GameVersionPolicy.CoreBundleVersion(version);
// That Core opens the auto-world only in 26.4-title; every other 26.4.1 run keeps its own folder.
string dirName = dirOption ?? (titleVerification && Env("LADS_VERIFY_AUTO_WORLD") == "1" ? coreVersion + "-title"
    : setMods || showMods || titleVerification ? version + "-title"
    : packSmoke ? version + "-instance-pack" : settingsVerification ? version + "-settings" : version);
if (!Regex.IsMatch(dirName, @"\A[A-Za-z0-9][A-Za-z0-9._-]{0,63}\z"))
    throw new ArgumentException($"--dir must be a plain folder name under artifacts\\verification, not '{dirName}'.");
string directory = Path.Combine(verificationRoot, dirName);
if (SafeFileOps.IsSameOrInside(sharedRoot, directory) || SafeFileOps.IsSameOrInside(directory, sharedRoot))
    throw new ArgumentException($"The QA game folder '{directory}' and the shared sandbox '{sharedRoot}' must not contain each other.");

// Game-run options, validated before anything is written (the --set-mods/--show-mods modes ignore them).
var capabilities = QaCapabilities.For(version);
foreach (var (flag, available, feature) in new[] {
    ("LADS_VERIFY_V133", capabilities.Version133, "the 1.3.3 native Jade/API probe and its Jade QA addon"),
    ("LADS_VERIFY_V134", capabilities.Version134, "Vulkan (Minecraft " + version + " renders with OpenGL only) and the 1.3.4 renderer, gallery and Flashback probes"),
    ("LADS_VERIFY_REPLAY", capabilities.Replay, "the Flashback record/replay/export probe"),
    ("LADS_VERIFY_REQUESTS_ONLY", capabilities.RequestedFeatures, "the requested-feature probe suite"),
    ("LADS_VERIFY_RENDER_SCALE", capabilities.RenderScale, "the render scale probe"),
    ("LADS_VERIFY_WELCOME", capabilities.Welcome, "the welcome-screen probe") })
    if (!(setMods || showMods) && Env(flag) == "1" && !available)
        throw new ArgumentException($"{flag}=1 needs {feature}, which LadsCore does not have on {version}. Unset it for {version} runs.");
string? joinServer = joinOption ?? Env("LADS_VERIFY_JOIN");
if (joinServer != null && !Regex.IsMatch(joinServer, @"\A[A-Za-z0-9_.-]+(:[0-9]{1,5})?\z"))
    throw new ArgumentException($"--join must be <host> or <host:port>, not '{joinServer}'.");

// The FastQuit probe opens its own worlds from the title screen: never beside the auto-world QA (two drivers opening worlds at once).
bool autoWorldRequested = titleVerification && Env("LADS_VERIFY_AUTO_WORLD") == "1" && Env("LADS_VERIFY_FASTQUIT") == null && joinServer == null;
bool autoWorldVerification = autoWorldRequested && !expectCoreDisabled;
bool requestedFeaturesOnly = autoWorldVerification && Env("LADS_VERIFY_REQUESTS_ONLY") == "1";
// Probe script: LADS_VERIFY_SCRIPT=<file>, --script <file>, or LADS_VERIFY_SCRIPT_TEXT="wait 40;cmd /time set day;shot a".
string? scriptSource = scriptOption != null ? Path.GetFullPath(scriptOption) : Env("LADS_VERIFY_SCRIPT"), scriptText = Env("LADS_VERIFY_SCRIPT_TEXT");
bool scripted = scriptSource != null || scriptText != null;
if (scriptSource != null && !File.Exists(scriptSource)) throw new FileNotFoundException("LADS_VERIFY_SCRIPT does not exist: " + scriptSource);
bool renderScaleVerification = capabilities.RenderScale && !expectCoreDisabled && !requestedFeaturesOnly && titleVerification && (autoWorldVerification || Env("LADS_VERIFY_RENDER_SCALE") == "1");
// QA only: upstream mods left out of the staged pack, to get past a pack defect under diagnosis. Never the production manifest.
// (1.20.1's Faster Iris Shadow Mapper needed this until the manifest id was fixed from "fastershadowmapper" to its jar's "fism".)
var excludedMods = Ids(Env("LADS_VERIFY_EXCLUDE_MODS"));
excludedMods.Remove("none");
// The staged pack (which jars are installed) follows the env alone, so a Core-disabled run keeps the same mods folder.
bool nativePack = autoWorldRequested || Env("LADS_VERIFY_NATIVE_PORTS") == "1" || excludedMods.Count > 0;
bool nativePortsVerification = nativePack && !expectCoreDisabled;
bool menuCaptureVerification = autoWorldVerification && Env("LADS_VERIFY_CAPTURE_MENU") == "1";
bool hudCaptureVerification = autoWorldVerification && Env("LADS_VERIFY_CAPTURE_HUD") == "1";
// 1.21.x and 26.x: every Kill Banner skin, variant and kill count fired in the QA world and photographed (KillBannerCapture).
bool bannerCaptureVerification = autoWorldVerification && capabilities.KillBanner && Env("LADS_VERIFY_CAPTURE_KILLBANNER") == "1";
// Fabric versions: the kill streak in the QA world: rapid kills (banners 1 to 5, none dropped), server kill messages, the streak
// timer, Unlimited and death (KillStreakCapture). 1.8.9: LADS_VERIFY_189_FOCUS=killstreak (Probe172KillStreak).
bool killStreakCaptureVerification = autoWorldVerification && capabilities.KillBanner && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_KILLSTREAK") == "1";
// Fabric versions: the 1.7 Animations poses (sword block, bow, rod, eating, 2D dropped item, red armour) photographed (OldAnimationsCapture).
bool oldAnimCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_OLDANIM") == "1";
// Fabric versions: the 1.7.2 animation lane (swing while using items, damage tilt), tick-driven so it works minimized (Anim172Capture).
// 1.8.9: LADS_VERIFY_189_ONLY=anim (Probe172Anim).
bool anim172CaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_ANIM172") == "1";
// Fabric versions: Lads Zoom through the real key and scroll handlers, photographed, with every frame's FOV in zoom-fov.csv (ZoomCapture).
// 1.8.9's self-test (Probe160) always runs the same checks.
bool zoomCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_ZOOM") == "1";
// Fabric versions: Particle Core in a heavy particle scene (smoke, flames, explosions, potion swirls round a cluster), off and on with
// the view toward and away from it: frames, particle CPU time, particles alive/drawn/culled, then its rates, potion switches and
// module pages photographed (ParticleCoreCapture, writing screenshots/particle-core.json). 1.8.9: LADS_VERIFY_189_ONLY=particles;
// 1.20.1 (plain and Zero SMP): LADS_PARTICLE_CORE_CAPTURE=1 with a "wait" script (ParticleCoreCapture1201 stops the game itself).
bool particlesCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_PARTICLES") == "1";
// LADS_VERIFY_PARTICLES_ONLY=1: that capture alone, once the QA world is up (the other world probes neither gate it nor are required).
bool particlesOnly = particlesCaptureVerification && Env("LADS_VERIFY_PARTICLES_ONLY") == "1";
// 1.9.0: uploaded sounds (SoundsCapture, common SoundsQa): LADS_VERIFY_CAPTURE_SOUNDS=1 with LADS_VERIFY_SOUNDS=<folder of test MP3s>.
// 1.8.9: LADS_VERIFY_189_ONLY=sounds; 1.20.1 (plain and Zero SMP): the script verb "sounds".
bool soundsCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_SOUNDS") == "1";
// LADS_VERIFY_SOUNDS_ONLY=1: that capture alone once the QA world is up, as LADS_VERIFY_PARTICLES_ONLY.
bool soundsOnly = soundsCaptureVerification && Env("LADS_VERIFY_SOUNDS_ONLY") == "1";
// 1.9.1: the Hypixel modules and the real ping in the QA world, which counts as Hypixel for the run (HypixelCapture, common HypixelQa).
// 1.8.9: LADS_VERIFY_189_ONLY=hypixel; 1.20.1 (plain and Zero SMP): the script verb "hypixel". LADS_VERIFY_HYPIXEL_ONLY=1: that capture alone.
bool hypixelCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_HYPIXEL") == "1";
bool hypixelOnly = hypixelCaptureVerification && Env("LADS_VERIFY_HYPIXEL_ONLY") == "1";
// 1.9.1: the Action Bar module and kill banners above the action bar (ActionBarCapture, common ActionBarQa): LADS_VERIFY_CAPTURE_ACTIONBAR=1
// (LADS_VERIFY_ACTIONBAR_ONLY=1: that capture alone once the QA world is up). 1.8.9: LADS_VERIFY_189_ONLY=actionbar; 1.20.1: the script verb "actionbar".
bool actionBarCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_ACTIONBAR") == "1";
bool packsOnly = Env("LADS_VERIFY_PACKS") != null;
bool actionBarOnly = actionBarCaptureVerification && Env("LADS_VERIFY_ACTIONBAR_ONLY") == "1";
// 1.9.1: Wavy Capes and TNT Timer photographed in the QA world (WorldCapture). 1.20.1: the script verb "world191"; 1.8.9:
// LADS_VERIFY_189_ONLY=world191 (Probe191World). LADS_VERIFY_WORLD191_ONLY=1: that capture alone, as LADS_VERIFY_PARTICLES_ONLY.
bool world191CaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_WORLD191") == "1";
bool world191Only = world191CaptureVerification && Env("LADS_VERIFY_WORLD191_ONLY") == "1";
// 1.9.14: feature capture probe (F1914Capture, common F1914Qa): LADS_VERIFY_CAPTURE_F1914=1 (LADS_VERIFY_F1914_ONLY=1: that capture alone once the QA world is up).
// 1.8.9: LADS_VERIFY_189_ONLY=f1914.
bool f1914CaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_F1914") == "1";
bool f1914Only = f1914CaptureVerification && Env("LADS_VERIFY_F1914_ONLY") == "1";
// QA only: the friends + P2P scenario (common P2PQa) between two QA games, LADS_VERIFY_P2P=host|guest with LADS_P2P_PEER and
// LADS_SOCIAL_URL (a local dev social backend). 26.3: that capture alone once the QA world is up; 1.8.9: LADS_VERIFY_189_ONLY=p2p;
// 1.20.1: the script verb "p2p".
bool p2pCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_P2P") is "host" or "guest";
// 1.9.1 fixes lane (FixesCapture, common FixesQa): Fullbright at midnight and in a stone room, name tags with Text Shadow, the pause
// menu's Multiplayer (it leaves the QA world at its end, so it runs alone once the world is up). 1.8.9: LADS_VERIFY_189_ONLY=fixes;
// 1.20.1 (plain and Zero SMP): the script verb "fixes".
bool fixesCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_FIXES") == "1";
// 1.9.1: every file picker opened, checked (modern Explorer dialog, owned by the game) and photographed (common FileDialogsQa). It opens
// dialogs on the desktop: only on a machine nobody watches (the Legion QA box). 1.8.9: LADS_VERIFY_189_ONLY=dialogs; 1.20.1: "dialogs".
bool dialogsCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_DIALOGS") == "1";
bool fixesOnly = fixesCaptureVerification || dialogsCaptureVerification;
// Fabric versions: the player in a checkerboard-layered QA skin, from the front, SkinLayers on and off (SkinLayersCapture). 1.8.9's self-test does the same.
bool skinLayersCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_SKINLAYERS") == "1";
// Fabric versions: cheats turned on as World Options and Multiplayer Options do ("set"), "off", or what stayed after the
// world reopened ("check") (CheatsProbe). 1.8.9 runs its checks as a focused self-test: LADS_VERIFY_189_FOCUS (CoreProbe).
string? cheatsPhase = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal ? Env("LADS_VERIFY_CHEATS") : null;
if (cheatsPhase is not (null or "set" or "check" or "off")) throw new ArgumentException("LADS_VERIFY_CHEATS must be set, check or off.");
string? focus189 = autoWorldVerification && capabilities.Forge ? Env("LADS_VERIFY_189_FOCUS") : null;
if (focus189 != null && !Regex.IsMatch(focus189, @"\A[a-z0-9-]{1,40}\z")) throw new ArgumentException("LADS_VERIFY_189_FOCUS must be a plain step list name.");
// 1.8.9 benchmark (LADS_VERIFY_189_ONLY=perf, Probe173Perf): the one QA run allowed uncapped (FPS unlimited, VSync off) at render
// distance LADS_VERIFY_PERF_RD, 8 or 12 (user-approved exception, sandbox only, run alone); LADS_VERIFY_PERF_SECONDS per scene
// (default 60, at most 90); LADS_VERIFY_PERF_JFR=1 also records lads-qa\perf\perf.jfr.
bool perf189 = autoWorldVerification && capabilities.Forge && Env("LADS_VERIFY_189_ONLY") is "perf" or "players";
string perfRenderDistance = perf189 ? Env("LADS_VERIFY_PERF_RD") ?? "8" : "4";
if (perfRenderDistance is not ("4" or "8" or "12")) throw new ArgumentException("LADS_VERIFY_PERF_RD must be 8 or 12 (or 4, the QA default).");
if (!perf189 && (Env("LADS_VERIFY_PERF_RD") ?? Env("LADS_VERIFY_PERF_SECONDS") ?? Env("LADS_VERIFY_PERF_JFR") ?? Env("LADS_VERIFY_PERF_SCENES")) != null)
    throw new ArgumentException("LADS_VERIFY_PERF_* needs a 1.8.9 --title run with LADS_VERIFY_AUTO_WORLD=1 and LADS_VERIFY_189_ONLY=perf.");
string? perfSeconds = perf189 ? Env("LADS_VERIFY_PERF_SECONDS") : null;
if (perfSeconds != null && !Regex.IsMatch(perfSeconds, @"\A[1-9][0-9]?\z")) throw new ArgumentException("LADS_VERIFY_PERF_SECONDS must be 1 to 99.");
// Fabric versions: Toggle Sprint & Sneak in the QA world (walls, hits, hunger, items, water, sneaking, flying, death, keys), every tick's
// sprint packets in sprint-trace.csv (SprintCapture). 1.8.9's self-test runs the same checks (Probe170Sprint).
bool sprintCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_SPRINT") == "1";
// Fabric versions: the 1.7.0 HUD lane in the QA world (Hud170Capture). 1.8.9's self-test runs the same checks (Probe170Hud).
bool hud170CaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_HUD170") == "1";
// Fabric versions: runs of consecutive frames with the HUD hidden, the HUD FPS cap off and on, every HUD element in view (HudFlickerCapture).
// 1.8.9: LADS_VERIFY_189_ONLY=hudflicker (Probe172HudFlicker).
bool hudFlickerCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_HUDFLICKER") == "1";
// Fabric versions: the reset questions (HUD editor, module page) and Fullbright's slider with its menu open, through the real screens (UiCapture).
// 1.8.9: LADS_VERIFY_189_ONLY=ui (Probe172Ui). LADS_VERIFY_UI_CONTROL=defer runs the Fullbright part without the live lightmap update.
bool uiCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_UI") == "1";
// Fabric versions: Item Physics in a QA arena (ItemPhysicsCapture). 1.8.9's self-test runs the same checks: LADS_VERIFY_189_ONLY=itemphysics.
bool itemPhysicsCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_ITEMPHYSICS") == "1";
// Fabric versions: the survival and creative inventories with and without potion effects, centred (InventoryCapture). 1.8.9: LADS_VERIFY_189_FOCUS=inventory (ProbeInventory).
bool inventoryCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_INVENTORY") == "1";
// 1.9.1 (ItemsCapture, common ItemsQa): block entity items drawn everywhere, hotbar keys on mouse buttons in inventories, oversized
// tooltips scaled down. 1.8.9: LADS_VERIFY_189_ONLY=items; 1.20.1 (plain and Zero SMP): the script verb "items".
bool itemsCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_ITEMS") == "1";
// Fabric versions: the Lads title screen and its More screen photographed before the QA world opens (NativeWorldVerification).
// 1.8.9's self-test (CoreProbe) always captures them.
bool titleCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_TITLE") == "1";
// Fabric versions: IgnorePacketErrors, AutoReconnect (the QA world and a closed port), chat signing and Ctrl+R on the server list
// (ServerFeaturesCapture). 1.8.9's self-test (ProbeServer170) always runs the same checks.
bool serverCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_SERVER") == "1";
// Every version: Chat Heads with own, second-player and ranked server chat, photographed closed, open, aligned and off (Fabric:
// ChatHeadsCapture, which the world capture waits for; 1.8.9: ChatHeadsProbe189 alone in the self-test's QA world).
bool chatHeadsCaptureVerification = autoWorldVerification && Env("LADS_VERIFY_CAPTURE_CHATHEADS") == "1";
// Better F3 frames and Custom FOV values in the QA world (Fabric: F3FovCapture; 1.8.9: a focused self-test, Probe170F3Fov).
bool f3FovCaptureVerification = autoWorldVerification && Env("LADS_VERIFY_CAPTURE_F3FOV") == "1";
// 26.x: the AppleSkin module's food previews, food and durability tooltips and Crosshair Tweaks styles photographed (HudInfoCapture).
bool hudInfoCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_HUDINFO") == "1";
// Fabric versions: Raised and the paper doll in the QA world (RaisedDollCapture). 1.8.9's self-test runs the same (RaisedDollProbe189).
bool raisedCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_RAISED") == "1";
// Fabric versions: the 1.9.0 HUD layout (HudLayoutQa): a pre-1.9.0 layout at GUI scales 3 and 2, docked HUDs pushed, the Lads HUD's own
// scale and the hotbar snap in the HUD editor (HudLayoutCapture). 1.20.1: the "hudlayout" script step; 1.8.9: LADS_VERIFY_189_ONLY=hudlayout.
bool hudLayoutCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_HUDLAYOUT") == "1";
// Fabric versions: Lads Mouse Tweaks in a server chest through the screen's own mouse handlers (MouseTweaksCapture).
// 1.8.9's self-test (MouseTweaksProbe189) always runs the same checks.
bool mouseTweaksCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_MOUSETWEAKS") == "1";
// Fabric versions: Better Resolution photographed per setting with its FPS and GPU frame time (ResolutionCapture). 1.8.9: Probe170r.
bool resolutionCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_RESOLUTION") == "1";
// Fabric versions: Dynamic Lights at midnight with the module off and on, and a moving torch's frame rate (DynamicLightsCapture).
// 1.8.9's self-test (LightsProbe189) always checks that the module drives OptiFine's Dynamic Lights.
bool lightsCaptureVerification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_VERIFY_CAPTURE_LIGHTS") == "1";
// 26.x: Flashback Settings records into a Lads replay folder and times stock vs Lads exports of the same clip (FlashbackExportProbe).
bool flashbackVerification = autoWorldVerification && !capabilities.Forge && Env("LADS_VERIFY_FLASHBACK") == "1";
// 26.x: Async stress test (AsyncStressProbe): ~1700 mobs plus items in pens, tick time with Async off and on, behaviour checks.
bool asyncStressVerification = autoWorldVerification && !capabilities.Forge && Env("LADS_VERIFY_ASYNC") == "1";
// Built-in baked block entities (EBE remake) benchmark and pixel-parity frames (BakedBlockEntitiesProbe*): LADS_VERIFY_EBE=1,
// or =off to time the same run with -Dlads.ebe=false, =xmas to force the Christmas chest textures. 1.8.9 runs it as its
// self-test's focused path (LADS_VERIFY_189_ONLY=ebe, set here when LADS_VERIFY_EBE is).
string? ebeMode = autoWorldVerification ? Env("LADS_VERIFY_EBE") : null;
if (ebeMode is not (null or "1" or "off" or "xmas")) throw new ArgumentException("LADS_VERIFY_EBE must be 1, off or xmas.");
bool ebeVerification = ebeMode != null;
// 26.x: AppleSkin server payloads (saturation, exhaustion, natural regeneration) injected in the QA world (AppleSkinSyncCapture).
bool appleSkinSyncVerification = autoWorldVerification && !capabilities.Forge && Env("LADS_VERIFY_APPLESKIN_SYNC") == "1";
// Fabric versions: the 1.8.5 built-in render remakes (Flerovium item culling, Kerria animation cache) off and on: frame costs, pixel parity, F3+T (RenderProbe).
bool render185Verification = autoWorldVerification && !capabilities.Forge && Env("LADS_VERIFY_CAPTURE_RENDER185") == "1";
if (autoWorldVerification && dirName != coreVersion + "-title" && !capabilities.Minimal)
    throw new ArgumentException($"Auto-world QA runs only in {coreVersion}-title (LadsCore refuses any other folder).");
// Every version: FastQuit's scenarios from the title screen (FastQuitProbe*): LADS_VERIFY_FASTQUIT=run (ends by closing the game during a
// background save), verify (the next game checks what that save kept, and every region file), baseline (-Dlads.fastquit=false: vanilla times)
// or crash (the game crashes during a background save; verify then checks it), cycles (5x quit then rejoin / open another / open one while loaded).
string? fastQuitPhase = titleVerification && !expectCoreDisabled ? Env("LADS_VERIFY_FASTQUIT") : null;
if (fastQuitPhase is not (null or "run" or "verify" or "baseline" or "crash" or "cycles")) throw new ArgumentException("LADS_VERIFY_FASTQUIT must be run, verify, baseline, crash or cycles.");
string? sharedRole = Env("LADS_VERIFY_SHARED_ROLE"), runId = Env("LADS_VERIFY_RUN_ID"), modRequest = Env("LADS_VERIFY_MOD_REQUEST");
if (sharedRole is not (null or "create" or "observe")) throw new ArgumentException("LADS_VERIFY_SHARED_ROLE must be create or observe.");
if (runId != null && !Regex.IsMatch(runId, @"\A[A-Za-z0-9_-]{1,40}\z")) throw new ArgumentException("LADS_VERIFY_RUN_ID must be 1-40 letters, digits, '-' or '_'.");
if (sharedRole != null && runId == null) throw new ArgumentException("LADS_VERIFY_SHARED_ROLE needs LADS_VERIFY_RUN_ID.");
if (sharedRole != null && expectCoreDisabled) throw new ArgumentException("LADS_VERIFY_SHARED_ROLE needs LadsCore; it cannot run with --expect-core-disabled.");
// Core's create role waits for a loaded integrated world from an auto-world run; 1.21.x Core refuses create.
if (sharedRole == "create" && !(autoWorldVerification && capabilities.SharedCreate) && !(setMods || showMods))
    throw new ArgumentException("LADS_VERIFY_SHARED_ROLE=create needs a 26.x --title run with LADS_VERIFY_AUTO_WORLD=1.");
if (modRequest != null && !Regex.IsMatch(modRequest, @"\A[a-z][a-z0-9_-]{0,63}:(true|false)\z")) throw new ArgumentException("LADS_VERIFY_MOD_REQUEST must be <mod id>:<true|false>.");
if (modRequest != null && expectCoreDisabled) throw new ArgumentException("LADS_VERIFY_MOD_REQUEST needs LadsCore; it cannot run with --expect-core-disabled.");
// The 1.8.9 Core has none of the Fabric Core's QA hooks: only the --title smoke and its own self-test (LADS_VERIFY_AUTO_WORLD=1) run.
if (capabilities.Forge && !(setMods || showMods))
    foreach (var (asked, what) in new[] { (!titleVerification, "A run without --title"), (sharedRole != null, "LADS_VERIFY_SHARED_ROLE"),
        (modRequest != null, "LADS_VERIFY_MOD_REQUEST"), (Env("LADS_VERIFY_SKIN_NETWORK") == "1", "LADS_VERIFY_SKIN_NETWORK"),
        (Env("LADS_VERIFY_CAPTURE_MENU") == "1" || Env("LADS_VERIFY_CAPTURE_HUD") == "1", "LADS_VERIFY_CAPTURE_MENU/HUD") })
        if (asked) throw new ArgumentException($"{what} needs the Fabric Core's QA hooks, which LadsCore does not have on {version}. Run {version} with --title (and LADS_VERIFY_AUTO_WORLD=1 for its self-test).");
var expectAbsent = Ids(Env("LADS_VERIFY_EXPECT_ABSENT"));
var expectPresent = Ids(Env("LADS_VERIFY_EXPECT_PRESENT"));
if (expectCoreDisabled && !expectAbsent.Contains(BundledModInstaller.CoreModId)) expectAbsent.Add(BundledModInstaller.CoreModId);
// On 1.8.9 Forge's own mod list must name the Core (no Fabric Core report proves it was loaded there).
if (capabilities.Forge && !expectCoreDisabled && !expectPresent.Contains(BundledModInstaller.CoreModId)) expectPresent.Add(BundledModInstaller.CoreModId);
expectAbsent.AddRange(excludedMods.Where(id => !expectAbsent.Contains(id)));
if (setMods || showMods)
{
    if (!Directory.Exists(directory)) throw new DirectoryNotFoundException($"QA game folder '{directory}' does not exist; run the game once first.");
}
else Directory.CreateDirectory(directory);
RequireInside(directory, verificationRoot, "QA game folder");
// Anything that still resolves the launcher's default folders lands in the sandbox, never in %APPDATA%.
string launcherData = Path.Combine(verificationRoot, "harness-launcher-data");
Environment.SetEnvironmentVariable("THELADS_DIR", launcherData);
Environment.SetEnvironmentVariable(SharedContentService.RootEnvironmentVariable, sharedRoot);
// QA never reads the real Lunar Client folder: the game gets this sandbox (absent: Lunar is not installed).
string lunarRoot = Path.Combine(verificationRoot, "lunar-sandbox");
if (Directory.Exists(lunarRoot)) RequireInside(lunarRoot, verificationRoot, "Lunar Client sandbox");
Environment.SetEnvironmentVariable(GameOptionsService.LunarEnvironmentVariable, lunarRoot);
var shared = new SharedContentService(sharedRoot);

string scenario = Env("LADS_VERIFY_SCENARIO") ?? "adhoc";
if (!Regex.IsMatch(scenario, @"\A[A-Za-z0-9][A-Za-z0-9._-]{0,79}\z")) throw new ArgumentException("LADS_VERIFY_SCENARIO must be a plain name ([A-Za-z0-9._-]).");
string evidence = Path.Combine(root, "artifacts", "verification-1.2.3", scenario,
    $"{DateTime.Now:yyyyMMdd-HHmmss}-{(setMods ? "set-mods" : showMods ? "show-mods" : "game")}-{dirName}");
Directory.CreateDirectory(evidence);
Console.WriteLine($"Scenario {scenario}; QA folder {directory}; shared sandbox {sharedRoot}; evidence {evidence}");
var failures = new List<string>();
var summary = new List<string>
{
    "Scenario: " + scenario,
    "Command: dotnet run --project TheLadsLauncher.Verification -- " + string.Join(' ', args.Select(a => a.Contains(' ') ? $"\"{a}\"" : a)),
    "Started: " + DateTime.Now.ToString("O"),
    "Harness environment: " + (harnessEnvironment.Count == 0 ? "(no LADS_* variables)" : string.Join("; ", harnessEnvironment)),
    $"QA game folder: {directory}", $"Shared sandbox (LADS_GLOBAL_MINECRAFT_DIR): {sharedRoot}"
};

// Trip-wire: the real global folder must be byte-for-byte (by listing) the same after the run.
string realMinecraft = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), ".minecraft");
string tripBefore = Snapshot(realMinecraft);
await File.WriteAllTextAsync(Path.Combine(evidence, "tripwire-before.txt"), tripBefore);

if (setMods || showMods)
{
    try
    {
        // Same manifests as the folder's last game run (the native-ports QA pack stages its own).
        string bundle = Path.Combine(root, "TheLadsLauncher");
        string packMarker = Path.Combine(directory, ".lads-qa-pack-source");
        if (File.Exists(packMarker) && Path.GetFullPath(File.ReadAllText(packMarker).Trim()) is var recorded
            && SafeFileOps.IsSameOrInside(recorded, root) && Directory.Exists(recorded))
            bundle = recorded;
        Console.WriteLine("Mod manifests from: " + bundle);
        summary.Add("Mod manifests from: " + bundle);
        var inventoryService = new ModInventoryService();
        var inventory = await inventoryService.BuildAsync(bundle, directory, version);
        string table = InventoryTable(inventory);
        await File.WriteAllTextAsync(Path.Combine(evidence, "inventory-rows.txt"), table);
        if (showMods) Console.Write(table);
        else if (RunningGameMarker.IsRunning(directory))
            failures.Add("The QA game of this folder is running; --set-mods changes jars only while it is closed. Nothing was changed.");
        else
        {
            bool enable = rest[2] == "enable";
            var ids = rest[3].Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries);
            if (ids.Length == 0) throw new ArgumentException(Usage);
            var states = new ModStateService(RunningGameMarker.IsRunning);
            var plan = states.Plan(inventory, ids, enable);
            string planText = $"Plan: {(enable ? "enable" : "disable")} targets [{string.Join(", ", plan.TargetIds)}]\n"
                + $"  alsoDisable [{string.Join(", ", plan.AlsoDisable)}]\n  alsoEnable [{string.Join(", ", plan.AlsoEnable)}]\n"
                + string.Concat(plan.Warnings.Select(w => "  warning: " + w + "\n")) + string.Concat(plan.Blockers.Select(b => "  BLOCKER: " + b + "\n"));
            Console.Write(planText);
            summary.Add(planText.TrimEnd());
            await File.WriteAllTextAsync(Path.Combine(evidence, "plan.txt"), planText);
            await File.WriteAllTextAsync(Path.Combine(evidence, "mods-before.txt"), ModsListing(directory));
            if (plan.Blockers.Count > 0) failures.Add("REFUSED: the plan has blockers; nothing was changed.");
            else
            {
                var result = await states.ApplyAsync(directory, inventory, plan);
                string resultText = $"Result: success={result.Success} appliedToFiles={result.AppliedToFiles} restartRequired={result.RestartRequired}; {result.Message}";
                Console.WriteLine(resultText);
                summary.Add(resultText);
                if (!result.Success) failures.Add("Apply failed: " + result.Message);
                string after = ModsListing(directory);
                Console.Write("mods/ after the change (name, size, SHA-256):\n" + after);
                await File.WriteAllTextAsync(Path.Combine(evidence, "mods-after.txt"), after);
                CopyIfExists(Path.Combine(directory, ModPreferences.FileName), Path.Combine(evidence, "lads-mod-state.after.json"));
                await File.WriteAllTextAsync(Path.Combine(evidence, "inventory-rows-after.txt"),
                    InventoryTable(await inventoryService.BuildAsync(bundle, directory, version)));
            }
        }
    }
    catch (Exception e) when (e is not ArgumentException)
    {
        Console.WriteLine(e);
        failures.Add($"{e.GetType().Name}: {e.Message}");
    }
    return await FinishAsync(setMods ? "MODS SET PASS" : "MODS SHOW PASS", []);
}

// ---- Game run ----
string stopRequest = Path.Combine(directory, ".lads-qa-stop");
if (File.Exists(stopRequest)) File.Delete(stopRequest); // title-only runs too: the run before left it, and it would stop this game during boot
string menuCaptureRequest = Path.Combine(directory, ".lads-qa-capture-menu");
if (autoWorldVerification && File.Exists(menuCaptureRequest)) File.Delete(menuCaptureRequest);
string hudCaptureRequest = Path.Combine(directory, ".lads-qa-capture-hud");
if (autoWorldVerification && File.Exists(hudCaptureRequest)) File.Delete(hudCaptureRequest);
string bannerCaptureRequest = Path.Combine(directory, ".lads-qa-capture-killbanner");
if (autoWorldVerification && File.Exists(bannerCaptureRequest)) File.Delete(bannerCaptureRequest);
string killStreakCaptureRequest = Path.Combine(directory, ".lads-qa-capture-killstreak");
if (autoWorldVerification && File.Exists(killStreakCaptureRequest)) File.Delete(killStreakCaptureRequest);
string oldAnimCaptureRequest = Path.Combine(directory, ".lads-qa-capture-oldanim");
if (autoWorldVerification && File.Exists(oldAnimCaptureRequest)) File.Delete(oldAnimCaptureRequest);
string anim172CaptureRequest = Path.Combine(directory, ".lads-qa-capture-anim172");
if (autoWorldVerification && File.Exists(anim172CaptureRequest)) File.Delete(anim172CaptureRequest);
string zoomCaptureRequest = Path.Combine(directory, ".lads-qa-capture-zoom");
if (autoWorldVerification && File.Exists(zoomCaptureRequest)) File.Delete(zoomCaptureRequest);
string particlesCaptureRequest = Path.Combine(directory, ".lads-qa-capture-particles");
string soundsCaptureRequest = Path.Combine(directory, ".lads-qa-capture-sounds");
if (autoWorldVerification && File.Exists(soundsCaptureRequest)) File.Delete(soundsCaptureRequest);
string hypixelCaptureRequest = Path.Combine(directory, ".lads-qa-capture-hypixel");
if (autoWorldVerification && File.Exists(hypixelCaptureRequest)) File.Delete(hypixelCaptureRequest);
string actionBarCaptureRequest = Path.Combine(directory, ".lads-qa-capture-actionbar");
if (autoWorldVerification && File.Exists(actionBarCaptureRequest)) File.Delete(actionBarCaptureRequest);
string world191CaptureRequest = Path.Combine(directory, ".lads-qa-capture-world191");
if (autoWorldVerification && File.Exists(world191CaptureRequest)) File.Delete(world191CaptureRequest);
string f1914CaptureRequest = Path.Combine(directory, ".lads-qa-capture-f1914");
string p2pCaptureRequest = Path.Combine(directory, ".lads-qa-capture-p2p");
if (autoWorldVerification && File.Exists(p2pCaptureRequest)) File.Delete(p2pCaptureRequest);
if (autoWorldVerification && File.Exists(f1914CaptureRequest)) File.Delete(f1914CaptureRequest);
string fixesCaptureRequest = Path.Combine(directory, ".lads-qa-capture-fixes"), dialogsCaptureRequest = Path.Combine(directory, ".lads-qa-capture-dialogs");
foreach (var request in new[] { fixesCaptureRequest, dialogsCaptureRequest }) if (autoWorldVerification && File.Exists(request)) File.Delete(request);
if (autoWorldVerification && File.Exists(particlesCaptureRequest)) File.Delete(particlesCaptureRequest);
string skinLayersCaptureRequest = Path.Combine(directory, ".lads-qa-capture-skinlayers");
if (autoWorldVerification && File.Exists(skinLayersCaptureRequest)) File.Delete(skinLayersCaptureRequest);
string cheatsRequest = Path.Combine(directory, ".lads-qa-cheats");
if (autoWorldVerification && File.Exists(cheatsRequest)) File.Delete(cheatsRequest);
if (cheatsPhase != null) File.WriteAllText(cheatsRequest, cheatsPhase);
string sprintCaptureRequest = Path.Combine(directory, ".lads-qa-capture-sprint");
if (autoWorldVerification && File.Exists(sprintCaptureRequest)) File.Delete(sprintCaptureRequest);
string hud170CaptureRequest = Path.Combine(directory, ".lads-qa-capture-hud170");
if (autoWorldVerification && File.Exists(hud170CaptureRequest)) File.Delete(hud170CaptureRequest);
string hudFlickerCaptureRequest = Path.Combine(directory, ".lads-qa-capture-hudflicker");
if (autoWorldVerification && File.Exists(hudFlickerCaptureRequest)) File.Delete(hudFlickerCaptureRequest);
string uiCaptureRequest = Path.Combine(directory, ".lads-qa-capture-ui");
if (autoWorldVerification && File.Exists(uiCaptureRequest)) File.Delete(uiCaptureRequest);
string itemPhysicsCaptureRequest = Path.Combine(directory, ".lads-qa-capture-itemphysics");
if (autoWorldVerification && File.Exists(itemPhysicsCaptureRequest)) File.Delete(itemPhysicsCaptureRequest);
string inventoryCaptureRequest = Path.Combine(directory, ".lads-qa-capture-inventory");
if (autoWorldVerification && File.Exists(inventoryCaptureRequest)) File.Delete(inventoryCaptureRequest);
string itemsCaptureRequest = Path.Combine(directory, ".lads-qa-capture-items");
if (autoWorldVerification && File.Exists(itemsCaptureRequest)) File.Delete(itemsCaptureRequest);
string serverCaptureRequest = Path.Combine(directory, ".lads-qa-capture-server");
if (autoWorldVerification && File.Exists(serverCaptureRequest)) File.Delete(serverCaptureRequest);
string f3FovCaptureRequest = Path.Combine(directory, ".lads-qa-capture-f3fov");
if (autoWorldVerification && File.Exists(f3FovCaptureRequest)) File.Delete(f3FovCaptureRequest);
string hudInfoCaptureRequest = Path.Combine(directory, ".lads-qa-capture-hudinfo");
if (autoWorldVerification && File.Exists(hudInfoCaptureRequest)) File.Delete(hudInfoCaptureRequest);
string raisedCaptureRequest = Path.Combine(directory, ".lads-qa-capture-raised");
if (autoWorldVerification && File.Exists(raisedCaptureRequest)) File.Delete(raisedCaptureRequest);
string hudLayoutCaptureRequest = Path.Combine(directory, ".lads-qa-capture-hudlayout");
if (autoWorldVerification && File.Exists(hudLayoutCaptureRequest)) File.Delete(hudLayoutCaptureRequest);
string mouseTweaksCaptureRequest = Path.Combine(directory, ".lads-qa-capture-mousetweaks");
if (autoWorldVerification && File.Exists(mouseTweaksCaptureRequest)) File.Delete(mouseTweaksCaptureRequest);
string resolutionCaptureRequest = Path.Combine(directory, ".lads-qa-capture-resolution");
if (autoWorldVerification && File.Exists(resolutionCaptureRequest)) File.Delete(resolutionCaptureRequest);
string lightsCaptureRequest = Path.Combine(directory, ".lads-qa-capture-lights");
if (autoWorldVerification && File.Exists(lightsCaptureRequest)) File.Delete(lightsCaptureRequest);
string asyncStressRequest = Path.Combine(directory, ".lads-qa-async");
if (autoWorldVerification && File.Exists(asyncStressRequest)) File.Delete(asyncStressRequest);
string appleSkinSyncRequest = Path.Combine(directory, ".lads-qa-appleskin-sync");
if (autoWorldVerification && File.Exists(appleSkinSyncRequest)) File.Delete(appleSkinSyncRequest);
string render185Request = Path.Combine(directory, ".lads-qa-capture-render185");
if (autoWorldVerification && File.Exists(render185Request)) File.Delete(render185Request);
if (autoWorldVerification)
    foreach (var flag in new[] { ".lads-qa-screenshots134", ".lads-qa-replay", ".lads-qa-replay-done", ".lads-qa-replay-failed",
        ".lads-qa-flashback", ".lads-qa-flashback-done", ".lads-qa-flashback-failed" })
        File.Delete(Path.Combine(directory, flag));
// Every run may wait for a QA slot and free RAM, and download the pack and Java first: an hour (the game's own time limits are the stopwatches below).
using var timeout = new CancellationTokenSource(TimeSpan.FromMinutes(60));
var ct = timeout.Token;

Process? process = null;
QaShared.Slot? qaSlot = null;
var exitHandled = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
string? optionsSync = Env("LADS_VERIFY_OPTIONS_SYNC");
if (optionsSync is not (null or "1" or "prepare")) throw new ArgumentException("LADS_VERIFY_OPTIONS_SYNC must be 1 or prepare.");
string sharedOptions = new PathService(launcherData).SharedOptionsFile;
string? lunarOptions = capabilities.Forge ? GameOptionsService.LunarOptions18() : null;
var sessionMessages = new List<string>();
var runStartUtc = DateTime.UtcNow;
string logPath = Path.Combine(directory, "production-smoke.log");
StreamWriter? log = null;
var logGate = new object();
bool initialized = false, tokenReceived = false, settingsProbePassed = false, nativeProbeFailed = false, renderScaleProbePassed = false, version133ProbePassed = false, renderer134Passed = false, screenshots134Passed = false, replay134Passed = false, screenshots134Requested = false, replay134Requested = false, flashbackPassed = false, flashbackRequested = false;
bool menuCaptureRequested = false, hudCaptureRequested = false, worldCapturesRequested = false, windowFound = false, snapshotInvalid = false;
bool resolutionCaptureRequested = false, render185Requested = false;
var passedMarkers = new System.Collections.Concurrent.ConcurrentDictionary<string, byte>(StringComparer.Ordinal);
// END markers whose FAILED line was logged instead ("Lads x capture END:" -> "Lads x capture FAILED"): that capture is settled, so one
// failure no longer ends the run before the other requested captures have finished. The run still fails (nativeProbeFailed, Require).
var failedCaptures = new System.Collections.Concurrent.ConcurrentDictionary<string, byte>(StringComparer.Ordinal);
string[] captureEnds = ["Lads menu capture END:", "Lads mods view capture END:", "Lads HUD capture END:", "Lads HUD editor probe END:",
    "Lads kill banner capture END:", "Lads kill streak capture END:", "Lads 1.7 animations capture END:", "Lads anim 1.7.2 capture END:", "Lads zoom capture END:", "Lads skin layers capture END:",
    "Lads sprint capture END:", "Lads HUD 1.7.0 capture END:", "Lads HUD flicker capture END:", "Lads UI capture END:", "Lads item physics capture END:", "Lads inventory capture END:", "Lads items END:", "Lads server features capture END:",
    "Lads F3/FOV capture END:", "Lads HUD info capture END:", "Lads raised capture END:", "Lads hud layout END:", "Lads mouse tweaks capture END:",
    "Lads resolution capture END:", "Lads dynamic lights capture END:", "Lads async stress probe END:", "Lads AppleSkin sync capture END:", "Lads Flashback probe END:", "Lads particle core capture END:", "Lads render 1.8.5 capture END:", "Lads EBE probe END:", "Lads sounds capture END:", "Lads hypixel capture END:", "Lads action bar capture END:", "Lads world191 capture END:", "Lads f1914 capture END:",
    "Lads fixes capture END:", "Lads dialogs capture END:", "Lads p2p QA END:"];
// A requested capture is settled once all its END markers passed or one of them failed; one not requested always is.
bool Settled(bool requested, params string[] ends) => !requested || ends.All(passedMarkers.ContainsKey) || ends.Any(failedCaptures.ContainsKey);
bool CapturesSettled(bool resolutionRequested) =>
    Settled(menuCaptureVerification, "Lads menu capture END:", "Lads mods view capture END:")
    && Settled(ebeVerification, "Lads EBE probe END:")
    && Settled(hudCaptureVerification, "Lads HUD capture END:", "Lads HUD editor probe END:")
    && Settled(bannerCaptureVerification, "Lads kill banner capture END:")
    && Settled(killStreakCaptureVerification, "Lads kill streak capture END:")
    && Settled(oldAnimCaptureVerification, "Lads 1.7 animations capture END:")
    && Settled(anim172CaptureVerification, "Lads anim 1.7.2 capture END:")
    && Settled(zoomCaptureVerification, "Lads zoom capture END:")
    && Settled(skinLayersCaptureVerification, "Lads skin layers capture END:")
    && Settled(sprintCaptureVerification, "Lads sprint capture END:")
    && Settled(hud170CaptureVerification, "Lads HUD 1.7.0 capture END:")
    && Settled(hudFlickerCaptureVerification, "Lads HUD flicker capture END:")
    && Settled(uiCaptureVerification, "Lads UI capture END:")
    && Settled(itemPhysicsCaptureVerification, "Lads item physics capture END:")
    && Settled(inventoryCaptureVerification, "Lads inventory capture END:")
    && Settled(itemsCaptureVerification, "Lads items END:")
    && Settled(serverCaptureVerification, "Lads server features capture END:")
    && Settled(f3FovCaptureVerification && !capabilities.Forge, "Lads F3/FOV capture END:")
    && Settled(hudInfoCaptureVerification, "Lads HUD info capture END:")
    && Settled(raisedCaptureVerification, "Lads raised capture END:")
    && Settled(hudLayoutCaptureVerification, "Lads hud layout END:")
    && Settled(mouseTweaksCaptureVerification, "Lads mouse tweaks capture END:")
    && Settled(resolutionRequested, "Lads resolution capture END:")
    && Settled(lightsCaptureVerification, "Lads dynamic lights capture END:")
    && Settled(asyncStressVerification, "Lads async stress probe END:")
    && Settled(appleSkinSyncVerification, "Lads AppleSkin sync capture END:")
    && Settled(particlesCaptureVerification, "Lads particle core capture END:")
    && Settled(soundsCaptureVerification, "Lads sounds capture END:")
    && Settled(hypixelCaptureVerification, "Lads hypixel capture END:")
    && Settled(actionBarCaptureVerification, "Lads action bar capture END:")
    && Settled(world191CaptureVerification, "Lads world191 capture END:")
    && Settled(f1914CaptureVerification, "Lads f1914 capture END:")
    && Settled(p2pCaptureVerification, "Lads p2p QA END:")
    && Settled(fixesCaptureVerification, "Lads fixes capture END:")
    && Settled(dialogsCaptureVerification, "Lads dialogs capture END:")
    && Settled(render185Requested, "Lads render 1.8.5 capture END:");
var inventorySnapshots = new Dictionary<string, JsonNode>(StringComparer.Ordinal);
var keyLines = new List<string>();
LoadedModList modList = capabilities.Forge ? new ForgeModList() : new FabricModList();
var forgeList = modList as ForgeModList;
// 1.8.9 prints log4j XML on stdout, so its plain-text logs\latest.log is read instead (deleted before the start: only this run's).
string gameLog = Path.Combine(directory, "logs", "latest.log");
long gameLogRead = 0;
string catalogFile = Path.Combine(directory, "lads-core-catalog.json");
TimeSpan? forgeTitleAt = null; // 1.8.9: when FML had loaded every mod and the Core ticked at the title screen
string? optiFineWarning = null, sandboxBefore = null;
string[] requiredTitleProbes = capabilities.TitleProbes;
string[] requiredWorldProbes = capabilities.WorldProbes;
if (requestedFeaturesOnly)
{
    requiredWorldProbes = ["Lads native feature probe END:", "Lads improvements probe END:", "Lads font reload probe END:", "Lads world capture END:", "Lads shared content probe END:"];
    Console.WriteLine("Focused requested-feature verification: legacy crosshair/render-scale suites are not part of this run.");
}
if (particlesOnly || soundsOnly || fixesOnly || hypixelOnly || actionBarOnly || world191Only || f1914Only || p2pCaptureVerification || packsOnly) requiredWorldProbes = ["Lads world capture END:"];
if (cheatsPhase != null) requiredWorldProbes = [.. requiredWorldProbes, "Lads cheats probe END:"];
// 1.9.11 emotes (EmoteCapture26), Fabric versions: LADS_QA_EMOTE=1 photographs the emote in the QA world; the run waits for it.
if (Env("LADS_QA_EMOTE") == "1" && !capabilities.Forge) requiredWorldProbes = [.. requiredWorldProbes, "Lads emote capture END:"];
// 1.8.5 input lane, Fabric versions: input-latency pacing and synthetic mouse evidence in the QA world (InputProbe26 / InputProbe1201).
bool inputVerification = autoWorldVerification && !capabilities.Forge && Env("LADS_VERIFY_INPUT") == "1", inputProbeFailed = false;
if (inputVerification) requiredWorldProbes = [.. requiredWorldProbes, "Lads input probe END:"];
if (scripted) requiredWorldProbes = [.. requiredWorldProbes, "Lads qa script END:"];
// 1.9.11: 1.7 Animations held and used items, both hands, module on and off (26.x Anim1911Capture26, LADS_QA_ANIM1911=1).
bool anim1911Verification = autoWorldVerification && !capabilities.Forge && !capabilities.Minimal && Env("LADS_QA_ANIM1911") == "1";
if (anim1911Verification) requiredWorldProbes = [.. requiredWorldProbes, "Lads anim 1.9.11 capture END:"];
if (ebeVerification && capabilities.Minimal) requiredWorldProbes = [.. requiredWorldProbes, "Lads EBE probe END:"];
if (capabilities.Minimal && !autoWorldVerification) requiredWorldProbes = scripted ? ["Lads qa script END:"] : []; // --no-world: the title screen and the script are the whole run (its END marker ends the run)
// Every run with LadsCore reports shared content and the mod inventory at the title screen (plus the in-game request when asked).
// The 1.8.9 Core has neither report: its runs are checked from logs\latest.log (Forge's mod list, OptiFine, the title screen).
// 1.9.1: LADS_VERIFY_CAPTURE_BIOMES=<shard>/<shards> (26.3): every biome photographed at six times of day for the Crosshair
// Tweaks preview backgrounds (BiomeCapture, its own normal-terrain world) without the title-screen probes; the run ends at its END marker.
// =ui: no captures; that page and the drawing editor photographed with every background (title screen, then in the world).
string? biomeCapture = Env("LADS_VERIFY_CAPTURE_BIOMES");
if (biomeCapture != null && (version != "26.3" || !Regex.IsMatch(biomeCapture, @"\A([0-9]+/[1-9][0-9]*|ui)\z")))
    throw new ArgumentException("LADS_VERIFY_CAPTURE_BIOMES takes <shard>/<shards> (e.g. 0/2) or ui and runs on 26.3 only.");
var requiredCore = new List<string>();
if (biomeCapture != null) requiredCore.Add("Lads biome capture END:");
if (fastQuitPhase != null) requiredCore.Add("Lads fast quit probe END:");
bool welcomeVerification = Env("LADS_VERIFY_WELCOME") == "1";
if (welcomeVerification) requiredCore.Add("Lads welcome probe END:");
// Every version: the Add Server screen names known servers (AddServerProbe), screenshots/addserver-*.png.
bool addServerVerification = titleVerification && !expectCoreDisabled && Env("LADS_VERIFY_ADDSERVER") == "1";
if (addServerVerification) requiredCore.Add("Lads add-server probe END:");
bool packsVerification = titleVerification && !expectCoreDisabled && Env("LADS_VERIFY_PACKS") != null;
if (packsVerification) requiredCore.Add("Lads packs probe END:");
if (!expectCoreDisabled && !capabilities.Forge && !capabilities.Minimal && !particlesOnly && !soundsOnly && !hypixelOnly && !actionBarOnly && !world191Only && !f1914Only && !p2pCaptureVerification && !fixesOnly && !packsOnly && fastQuitPhase == null && biomeCapture == null && joinServer == null) requiredCore.Add("Lads shared content probe END:");
if (modRequest != null) requiredCore.Add("Lads mod request probe END:");
string[] failureMarkers = ["Lads font reload probe FAILED", "Lads native feature probe FAILED", "Lads render scale probe FAILED", "Lads paper doll probe FAILED",
    "Lads native reconnect probe FAILED", "Lads dynamic FPS probe FAILED", "Lads background policy probe FAILED", "Lads auto-world QA FAILED",
    "Lads durability tooltip probe FAILED", "Lads native SignalLoss probe FAILED", "Lads tab tweaks probe FAILED", "Lads narrator probe FAILED",
    "Lads native screenshots probe FAILED", "Lads native crosshair probe FAILED", "Lads shared content probe FAILED",
    "Lads mod request probe FAILED", "Lads mods inventory snapshot FAILED", "Lads welcome probe FAILED", "Lads menu access probe FAILED",
    "Lads HUD pipeline probe FAILED", "Lads 1.8.9 core probe FAILED", "Lads cheats probe FAILED", "Lads zoom capture FAILED", "Lads sprint capture FAILED", "Lads add-server probe FAILED",
    "Lads HUD 1.7.0 capture FAILED", "Lads item physics capture FAILED", "Lads inventory capture FAILED", "Lads items FAILED",
    "Lads server features capture FAILED", "Lads chat heads capture FAILED", "Lads F3/FOV capture FAILED", "Lads HUD info capture FAILED",
    "Lads raised capture FAILED", "Lads raised title probe FAILED", "Lads hud layout FAILED", "Lads mouse tweaks capture FAILED", "Lads resolution capture FAILED",
    "Lads dynamic lights capture FAILED", "Lads Flashback probe FAILED", "Lads async stress probe FAILED",
    "Lads AppleSkin sync capture FAILED", "Lads qa script FAILED", "Lads qa step FAILED", "Lads render 1.8.5 capture FAILED", "Lads input probe FAILED", "Lads fast quit probe FAILED",
    "Mod resolution encountered an incompatible mod set", "Incompatible mods found", "Lads biome capture FAILED", "Lads packs probe FAILED"];
bool CoreChecksDone() { lock (logGate) return requiredCore.All(passedMarkers.ContainsKey) && (capabilities.Forge || capabilities.Minimal || inventorySnapshots.ContainsKey("title")); }

// ---- QA progress bar (Core QaProgress): the run's required probes go to the game as -Dthelads.qaProbes, what has passed and the end
// into <game folder>\.lads-qa-progress (the game reads it twice a second). A QA aid: never fails the run.
string QaLabel(string marker) => Regex.Replace(marker.Trim().TrimEnd(':'), @"\ALads |\s+END\z", "").Trim();
var qaProbes = requiredTitleProbes.Concat(requiredCore).Concat(requiredWorldProbes).Select(QaLabel).Distinct().ToList();
string qaProgressFile = Path.Combine(directory, ".lads-qa-progress");
string qaRunName = scenario != "adhoc" ? scenario : dirName;
void QaProgressWrite(bool finishing = false)
{
    try
    {
        var passed = qaProbes.Where(label => passedMarkers.Keys.Any(marker => QaLabel(marker) == label));
        string text = "passed=" + string.Join('|', passed) + "\nfailed=" + failedCaptures.Count + "\nfinishing=" + (finishing ? 1 : 0) + "\n";
        File.WriteAllText(qaProgressFile + ".tmp", text);
        File.Move(qaProgressFile + ".tmp", qaProgressFile, true);
    }
    catch (Exception) { }
}
if (Environment.GetEnvironmentVariable("LADS_VERIFY_QABAR") != "0") { try { File.Delete(qaProgressFile); } catch (Exception) { } }
// The Core writes its catalog on its first client tick, which 1.8.9 reaches with the title screen shown.
bool CatalogWritten() => File.Exists(catalogFile) && File.GetLastWriteTimeUtc(catalogFile) >= runStartUtc;
var jvmFlags = new List<string>();
bool shaderStep = Env("LADS_VERIFY_SHADERS") == "1" && GraphicsRenderer.SupportsShaderToggle(version) && !capabilities.Forge;
string? relaunchWorld = null, relaunchServer = null;

try
{
    sandboxBefore = Snapshot(sharedRoot);
    await File.WriteAllTextAsync(Path.Combine(evidence, "sandbox-before.txt"), sandboxBefore, ct);
    bool coreRequested = SharedContentService.IsCoreRequested(directory, out var stateFileError);
    if (stateFileError != null) Console.WriteLine("Mod choices: " + stateFileError);
    if (expectCoreDisabled && coreRequested)
        throw new InvalidOperationException($"--expect-core-disabled, but lads-mod-state.json does not disable theladscore. Run --set-mods {version} <root> disable theladscore --dir {dirName} first.");
    if (!expectCoreDisabled && !coreRequested)
        throw new InvalidOperationException($"LadsCore is disabled for {dirName}; pass --expect-core-disabled or run --set-mods {version} <root> enable theladscore --dir {dirName}.");

    // The same pre-launch order as the launcher: shared content, installers (which honour lads-mod-state.json), inventory snapshot.
    // The 1.8.9 Core does not read the shared server list, so 1.8.9 gets a synced copy.
    bool coreReadsServers = coreRequested && !capabilities.Forge;
    var prepared = await shared.PrepareProfileAsync(directory, "QA " + dirName, null, coreReadsServers, null, ct);
    if (LinkedOutside(directory, sharedRoot) is { } linked)
        throw new InvalidOperationException($"SANDBOX: {linked}. Nothing was started.");
    string preparedText = $"Shared content prepare (coreEnabled={coreReadsServers}): skipped={prepared.Skipped} renamed={prepared.Renamed} pending={prepared.Pending} "
        + $"report={prepared.ReportPath ?? "-"} backup={prepared.BackupPath ?? "-"}\n"
        + string.Concat(prepared.Messages.Select(m => "  message: " + m + "\n")) + string.Concat(prepared.Warnings.Select(w => "  warning: " + w + "\n"))
        + string.Concat(shared.GetStatus(directory).Select(s => $"  {s.Name}: {s.State} ({s.ProfilePath} -> {s.SharedPath}) {s.Detail}\n"));
    Console.Write(preparedText);
    await File.WriteAllTextAsync(Path.Combine(evidence, "shared-prepare.txt"), preparedText, ct);
    if (prepared.ReportPath != null) CopyIfExists(prepared.ReportPath, Path.Combine(evidence, "shared-prepare-report.jsonl"));

    var path = new MinecraftPath(directory);
    // Every worktree's runs share one machine-wide download cache (Minecraft assets and libraries, Java, Modrinth jars): see QaShared.
    string cache = Path.Combine(QaShared.CacheRoot, "mc");
    path.Assets = Path.Combine(cache, "assets");
    path.Library = Path.Combine(cache, "libraries");
    var launcher = new MinecraftLauncher(path);
    long lastProgress = 0;
    launcher.FileProgressChanged += (_, progress) =>
    {
        long now = Environment.TickCount64;
        if (now - Interlocked.Read(ref lastProgress) < 3000) return;
        Interlocked.Exchange(ref lastProgress, now);
        Console.WriteLine($"Install: {progress.ProgressedTasks}/{progress.TotalTasks}");
    };
    string bundleRoot = Path.Combine(root, "TheLadsLauncher");
    if (capabilities.Minimal || (version == "1.21.11" && Env("LADS_VERIFY_CORE_JAR") != null))
    {
        // Built Core from THIS worktree (rebuilt when its sources are newer for 1.20.1/1.21.1, or explicit --core-jar), staged beside the production manifest.
        string coreJar = QaShared.CoreJarForVersion(version, root, Env("LADS_VERIFY_CORE_JAR"), Env("LADS_VERIFY_BUILD") == "1", Env("LADS_VERIFY_NO_BUILD") == "1");
        bundleRoot = Path.Combine(verificationRoot, "core-bundle-" + dirName);
        foreach (var other in supportedVersions)
        {
            string production = Path.Combine(root, "TheLadsLauncher", "game-mods", other, "client-mods.json");
            string staged = Path.Combine(bundleRoot, "game-mods", other, "client-mods.json");
            Directory.CreateDirectory(Path.GetDirectoryName(staged)!);
            if (File.Exists(production)) File.Copy(production, staged, overwrite: true);
        }
        File.Copy(coreJar, Path.Combine(bundleRoot, "game-mods", version, "theladscore.jar"), overwrite: true);
        summary.Add("Core jar: " + coreJar + " (" + File.GetLastWriteTime(coreJar).ToString("O") + ")");
        if (Env("LADS_VERIFY_FRESH_WORLD") == "1" && Directory.Exists(Path.Combine(sharedRoot, "saves")))
            foreach (var old in Directory.EnumerateDirectories(Path.Combine(sharedRoot, "saves"), "LadsQA-" + dirName.Replace('.', '_')))
            { RequireInside(old, verificationRoot, "QA world to delete"); SafeFileOps.DeleteTree(old); Console.WriteLine("Fresh world: deleted " + old); }
    }
    await BundledModInstaller.InstallAsync(bundleRoot, directory, version, ct);
    string packSource = bundleRoot;
    string packVersion = File.Exists(Path.Combine(packSource, "game-mods", version, "client-mods.json")) ? version : coreVersion;
    if (nativePack)
    {
        var manifest = JsonNode.Parse(await File.ReadAllTextAsync(Path.Combine(packSource, "game-mods", packVersion, "client-mods.json"), ct))!.AsObject();
        var mods = manifest["mods"]!.AsArray();
        // Upstream mods the Core replaces: this manifest's retired entries "Replaced by native Lads Core functionality".
        var nativePorts = (manifest["retired"]?.AsArray() ?? []).Select(entry => entry!.AsObject())
            .Where(entry => entry["reason"]?.GetValue<string>().Contains("Replaced by native Lads Core functionality", StringComparison.Ordinal) == true)
            .Select(entry => entry["modId"]!.GetValue<string>()).ToList();
        for (int index = mods.Count - 1; index >= 0; index--)
            if (mods[index]?["modId"]?.GetValue<string>() is { } modId && (nativePorts.Contains(modId) || excludedMods.Contains(modId))) mods.RemoveAt(index);
        packSource = Path.Combine(root, "artifacts", "verification", "native-ports-pack");
        string stagedManifest = Path.Combine(packSource, "game-mods", packVersion, "client-mods.json");
        Directory.CreateDirectory(Path.GetDirectoryName(stagedManifest)!);
        await File.WriteAllTextAsync(stagedManifest, manifest.ToJsonString(new() { WriteIndented = true }), ct);
        // The other versions' production manifests, so the inventory's "unavailable" rows match a real launcher bundle.
        foreach (var other in supportedVersions.Where(v => v != packVersion))
        {
            string production = Path.Combine(root, "TheLadsLauncher", "game-mods", other, "client-mods.json");
            string staged = Path.Combine(packSource, "game-mods", other, "client-mods.json");
            Directory.CreateDirectory(Path.GetDirectoryName(staged)!);
            if (File.Exists(production)) File.Copy(production, staged, overwrite: true);
        }
        Console.WriteLine(nativePorts.Count > 0 ? $"Native port QA: staged pack without replaced {string.Join(", ", nativePorts)} upstream jars. Production manifest preserved."
            : $"Native port QA: the {version} manifest retires no upstream jar for native Lads Core functionality yet; staged it unchanged. Production manifest preserved.");
        if (excludedMods.Count > 0) Console.WriteLine($"QA pack: left out {string.Join(", ", excludedMods)} (LADS_VERIFY_EXCLUDE_MODS). This run does not test the production pack.");
    }
    if (Env("LADS_VERIFY_V134") == "1")
    {
        var renderer = Env("LADS_VERIFY_RENDERER") == "OpenGL" ? GraphicsRenderer.OpenGl : GraphicsRenderer.Vulkan;
        await File.WriteAllTextAsync(Path.Combine(directory, "options.txt"), "preferredGraphicsBackend:\"" + (renderer == GraphicsRenderer.Vulkan ? "vulkan" : "opengl") + "\"\n", ct);
        await GraphicsRenderer.PrepareAsync(directory, version, renderer, Console.WriteLine, ct);
    }
    // LADS_VERIFY_SHADERS=1 (1.20.1 and 26.x): the launcher's own renderer step before the pack install, as MainWindow/LaunchService take it before
    // every start: the relaunch request the game's shader toggle left (ApplyRendererRelaunch) names the world or server to come back to, the in-game
    // choice (lads-renderer-choice.json) or the launcher setting (LADS_VERIFY_RENDERER, default Vulkan = shaders off) picks the renderer, and
    // Iris and its dependents are suspended or brought back by the installer below. Run it again after the game quit to switch.
    if (shaderStep)
    {
        var relaunch = GraphicsRenderer.TakeRelaunch(directory, Console.WriteLine);
        (relaunchWorld, relaunchServer) = (relaunch?.World, relaunch?.Server);
        string shaderPreference = GraphicsRenderer.Preference(directory, Env("LADS_VERIFY_RENDERER"));
        var shaderSuspended = await GraphicsRenderer.PrepareAsync(directory, version, shaderPreference, Console.WriteLine, ct);
        string shaderLine = $"Shader step: relaunch {(relaunch == null ? "none" : $"{relaunch.Reason} world={relaunch.World ?? "-"} server={relaunch.Server ?? "-"}")}; preference {shaderPreference}; suspended [{string.Join(", ", shaderSuspended.Order())}]";
        Console.WriteLine(shaderLine);
        summary.Add(shaderLine);
    }
    List<string> packFiles = !capabilities.Minimal ? [] : JsonNode.Parse(await File.ReadAllTextAsync(Path.Combine(packSource, "game-mods", packVersion, "client-mods.json"), ct))!["mods"]!.AsArray()
        .Select(mod => mod!["fileName"]!.GetValue<string>()).ToList();
    // Only jars the pack still ships: a cached jar of a retired mod was retired again (one more copy in .lads-mod-cache\retired) every launch.
    if (capabilities.Minimal) QaShared.RestoreModJars(version, Path.Combine(directory, "mods"), packFiles);
    await ClientModInstaller.InstallAsync(packSource, directory, version, Console.WriteLine, ct);
    if (capabilities.Minimal) QaShared.RememberModJars(version, Path.Combine(directory, "mods"), packFiles);
    // Every mode: with --title it was silently ignored.
    foreach (var line in QaShared.RemoveMods(Path.Combine(directory, "mods"), Env("LADS_VERIFY_REMOVE_MODS"))) { Console.WriteLine(line); summary.Add(line); }
    foreach (var line in QaShared.AddMods(Path.Combine(directory, "mods"), Env("LADS_VERIFY_ADD_MODS"))) { Console.WriteLine(line); summary.Add(line); }
    if (Env("LADS_VERIFY_V133") == "1")
    {
        string addon = Path.Combine(root,"TheLadsCore","v26_3","build","verification","lads-jade-addon-qa.jar");
        File.Copy(addon,Path.Combine(directory,"mods","lads-jade-addon-qa.jar"),true);
    }
    // As LaunchService: OptiFine from optifine.net, checked against the pinned SHA-256 and cached in the sandbox launcher folder.
    // It fails open (the game starts without it); the verdict then says why OptiFine is missing.
    // LADS_VERIFY_OPTIFINE=m6: the M6_pre2 players get (OptiFineInstaller.DefaultPin) instead of the QA default M5.
    var optiFinePin = Env("LADS_VERIFY_OPTIFINE") == "m6" ? OptiFineInstaller.M6Pre2 : OptiFineInstaller.M5;
    if (capabilities.Forge && (optiFineWarning = await OptiFineInstaller.InstallAsync(launcherData, directory, optiFinePin, Console.WriteLine, ct)) != null)
    {
        Console.WriteLine("OptiFine: " + optiFineWarning);
        summary.Add("OptiFine: " + optiFineWarning);
    }
    foreach (string warning in await ModWelcomeSettings.PrepareAsync(directory, ct))
        throw new InvalidOperationException(warning);
    await File.WriteAllTextAsync(Path.Combine(directory, ".lads-qa-pack-source"), packSource, ct);
    var inventoryService = new ModInventoryService();
    var inventory = await inventoryService.BuildAsync(packSource, directory, version, ct);
    await inventoryService.WriteSnapshotAsync(inventory, ct);
    var loadedMods = ModInventoryView.EnabledJarIds(inventory);
    CopyIfExists(Path.Combine(directory, ".lads-mod-cache", "inventory.json"), Path.Combine(evidence, "launcher-inventory-snapshot.json"));
    await File.WriteAllTextAsync(Path.Combine(evidence, "inventory-rows.txt"), InventoryTable(inventory), ct);
    await File.WriteAllTextAsync(Path.Combine(evidence, "mods-listing.txt"), ModsListing(directory), ct);
    CopyIfExists(Path.Combine(directory, ModPreferences.FileName), Path.Combine(evidence, "lads-mod-state.before.json"));
    Console.WriteLine($"Launcher inventory: {ModInventoryView.CountsText(inventory.Counts)}; {loadedMods.Count} enabled jar ids recorded for the running marker.");

    var java = new JavaService(new PathService(QaShared.RuntimeData));
    int requiredJava = GameVersionPolicy.GetRequiredJavaMajor(version);
    string javaPath;
    using (await QaShared.LockAsync(Path.Combine(QaShared.CacheRoot, ".java.lock"), ct))
        javaPath = await java.EnsureJavaAsync(requiredJava, cancellationToken: ct);
    int? javaMajor = java.GetJavaMajorVersion(javaPath);
    Console.WriteLine($"Java: {javaMajor}; Minecraft: {version}");
    // As LaunchService: the version's Java or newer (1.8.9: 25, for 8to25).
    if (!GameVersionPolicy.AcceptsJava(version, requiredJava, javaMajor))
        throw new InvalidOperationException($"'{javaPath}' reports Java {javaMajor}; Minecraft {version} needs {GameVersionPolicy.DescribeJava(version, requiredJava)}.");
    using var http = new HttpClient();
    string id;
    if (capabilities.Forge)
    {
        // The launcher's own Forge path: Forge 11.15.1.2318 through CmlLib's Forge installer, then its manifest check.
        await LaunchService.InstallForgeAsync(launcher, directory, http, Console.WriteLine, ct);
        id = GameVersionPolicy.ForgeVersionId;
    }
    else
    {
        var fabric = new CmlLib.Core.ModLoaders.FabricMC.FabricInstaller(http);
        // 1.20.1: the pinned pack's Kotlin, JEI, TLib, Effectual, MRU and OBE need Fabric Loader >= 0.19.5 (ProfileService requires it too since 1.8.5).
        // Loader 0.16.10 has no -Dfabric.noGui (it opens its error window on the owner's screen when a mod is incompatible), so older loaders are refused.
        string loaderVersion = Env("LADS_VERIFY_LOADER") ?? GameVersionPolicy.DefaultFabricLoader(version); // 26.4: 0.20.1
        if (Version.Parse(loaderVersion) < new Version(0, 19, 5)) throw new ArgumentException($"LADS_VERIFY_LOADER {loaderVersion}: QA games need Fabric Loader 0.19.5 or newer (older loaders ignore -Dfabric.noGui and can open an error window on the owner's screen).");
        if (!Regex.IsMatch(loaderVersion, @"\A[0-9]+\.[0-9]+\.[0-9]+\z")) throw new ArgumentException("LADS_VERIFY_LOADER must look like 0.19.5.");
        id = await fabric.Install(version, loaderVersion, path);
        if (id != $"fabric-loader-{loaderVersion}-{version}") throw new InvalidOperationException("Fabric selected a different version.");
    }
    // LADS_VERIFY_QA_NAME: another offline QA player (its own offline UUID), e.g. a second game for the cosmetics relay QA.
    string qaName = Env("LADS_VERIFY_QA_NAME") ?? "LadsQA";
    if (!Regex.IsMatch(qaName, @"\A[A-Za-z0-9_]{3,16}\z")) throw new ArgumentException("LADS_VERIFY_QA_NAME must be 3-16 letters, digits or '_'.");
    var session = AccountIdentity.CreateOfflineSession(qaName);
    await AccountExportService.WriteLaunchAsync(directory, session, true, new[] { new AccountSummary(session.Username!, session.UUID!, "offline") });
    // A fresh options.txt every run, except with LADS_VERIFY_OPTIONS_SYNC or when relaunching/keeping options across restarts.
    bool keepOptions = optionsSync != null || Env("LADS_VERIFY_KEEP_OPTIONS") == "1" || Env("LADS_VERIFY_PACKS") == "relaunch" || Env("LADS_VERIFY_189_ONLY") == "packs_relaunch";
    string baseOptions = "fullscreen:false\nmaxFps:120\nrenderDistance:4\nsimulationDistance:4\nguiScale:2\ntutorialStep:none\n" + (Env("LADS_VERIFY_V134") == "1" ? "preferredGraphicsBackend:\"" + (Env("LADS_VERIFY_RENDERER") == "OpenGL" ? "opengl" : "vulkan") + "\"\n" : "");
    if (shaderStep && File.Exists(Path.Combine(directory, "options.txt")))
    {
        // The shader step wrote the launcher's backend choice into options.txt: keep it, add the QA base options around it.
        var have = File.ReadAllLines(Path.Combine(directory, "options.txt"));
        await File.WriteAllLinesAsync(Path.Combine(directory, "options.txt"), have.Concat(baseOptions.Split('\n', StringSplitOptions.RemoveEmptyEntries)
            .Where(line => !have.Any(h => h.StartsWith(line[..(line.IndexOf(':') + 1)], StringComparison.Ordinal)))), ct);
    }
    else if (!keepOptions || !File.Exists(Path.Combine(directory, "options.txt"))) await File.WriteAllTextAsync(Path.Combine(directory, "options.txt"), baseOptions, ct);
    // LADS_QA_EMOTE: the fresh options.txt put Xaero/ReplayMod back on B, so the Core's once-per-version "they gave B to Emotes" mark
    // (thelads_config.json emoteKeyClashResolved) goes too, or every emote run after the first fails its key check.
    if ((Env("LADS_QA_EMOTE") == "1" || Env("LADS_VERIFY_189_ONLY") == "emote") && !keepOptions) // 1.8.9's emote probe too
        foreach (string config in new[] { Path.Combine(directory, "thelads_config.json"), Path.Combine(directory, "shared", "thelads_config.json") })
            if (File.Exists(config) && JsonNode.Parse(await File.ReadAllTextAsync(config, ct)) is JsonObject settings && settings.Remove("emoteKeyClashResolved"))
                await File.WriteAllTextAsync(config, settings.ToJsonString(new() { WriteIndented = true }), ct);
    Console.WriteLine("Installing production dependencies...");
    // QA windows are tiles of the primary monitor (QaWindowGuard): the game opens at the tile's client size.
    bool tiled = Env("LADS_VERIFY_FOCUS") != "1" && Env("LADS_VERIFY_PLAYING") != "1" && Env("LADS_VERIFY_NO_RESIZE") != "1";
    // LADS_SHOWCASE_EMOTE=host|join or LADS_SHOWCASE_DIRECTOR=1: the recorded showcase owns the game: a 1080p window, none of the title probes, no early exit.
    bool showcase = Env("LADS_SHOWCASE_EMOTE") is "host" or "join" || Env("LADS_SHOWCASE_DIRECTOR") == "1";
    // LADS_VERIFY_FULLSCREEN=1: started as the launcher does with "Fullscreen on launch" (its default): --fullscreen and fullscreen:true.
    bool qaFullscreen = Env("LADS_VERIFY_FULLSCREEN") == "1";
    var windowSize = showcase ? new System.Drawing.Size(1920, 1080) : tiled ? QaWindowGuard.TileClient(1) : new System.Drawing.Size(titleVerification ? 1280 : 960, titleVerification ? 720 : 600);
    if (Env("LADS_SHOWCASE_WINDOW") is { } sw && sw.Length > 0)
    {
        var dims = sw.Split('@')[0].Split('x');
        if (dims.Length == 2 && int.TryParse(dims[0], out int swW) && int.TryParse(dims[1], out int swH))
            windowSize = new System.Drawing.Size(swW, swH);
    }
    int maxRam = int.TryParse(Env("LADS_VERIFY_MAX_RAM"), out var uMax) ? uMax : (perf189 ? 4096 : 2048);
    int minRam = int.TryParse(Env("LADS_VERIFY_MIN_RAM"), out var uMin) ? uMin : (perf189 ? 512 : 256);
    var launchOptions = new MLaunchOption
    {
        Session = session, JavaPath = javaPath, MaximumRamMb = maxRam, MinimumRamMb = minRam,
        FullScreen = qaFullscreen, ScreenWidth = windowSize.Width, ScreenHeight = windowSize.Height
    };
    // A renderer relaunch goes back where the player was, as MainWindow.LaunchGame does it.
    if (relaunchWorld != null) ModpackLauncher.JoinWorld(launchOptions, relaunchWorld);
    else if (relaunchServer != null) ModpackLauncher.JoinServer(launchOptions, relaunchServer);
    else if (joinServer != null) ModpackLauncher.JoinServer(launchOptions, joinServer);
    // The benchmark measures what players get: the launcher's own GC/heap flags for this Java (MainWindow and LaunchService add them).
    if (perf189) LaunchService.EnsureSecurityJvmArguments(launchOptions, javaMajor, directory, version);
    using (await QaShared.LockAsync(Path.Combine(QaShared.CacheRoot, ".mc.lock"), ct))
        process = await launcher.InstallAndBuildProcessAsync(id, launchOptions, ct);
    await QaShared.UnpinLadsNetworkAsync(sharedRoot, directory);
    if (Env("LADS_VERIFY_GC_PAUSE") is { } gcPause && int.TryParse(gcPause, out int pauseVal))
    {
        if (process.StartInfo.ArgumentList.Count > 0)
        {
            for (int i = 0; i < process.StartInfo.ArgumentList.Count; i++)
                if (process.StartInfo.ArgumentList[i].StartsWith("-XX:MaxGCPauseMillis=", StringComparison.Ordinal))
                    process.StartInfo.ArgumentList[i] = "-XX:MaxGCPauseMillis=" + pauseVal;
        }
        else if (!string.IsNullOrEmpty(process.StartInfo.Arguments))
        {
            process.StartInfo.Arguments = Regex.Replace(process.StartInfo.Arguments, @"-XX:MaxGCPauseMillis=\d+", "-XX:MaxGCPauseMillis=" + pauseVal);
        }
    }
    void AddJvm(string argument)
    {
        jvmFlags.Add(argument);
        if (process.StartInfo.ArgumentList.Count > 0) process.StartInfo.ArgumentList.Insert(0, argument);
        else
        {
            string formatted = argument.Contains(' ') && !argument.StartsWith("\"") ? $"\"{argument}\"" : argument;
            process.StartInfo.Arguments = formatted + " " + process.StartInfo.Arguments;
        }
    }
    if (!jvmFlags.Any(f => f.Contains("DisableExplicitGC", StringComparison.OrdinalIgnoreCase)) &&
        !process.StartInfo.Arguments.Contains("DisableExplicitGC", StringComparison.OrdinalIgnoreCase) &&
        !process.StartInfo.ArgumentList.Any(a => a.Contains("DisableExplicitGC", StringComparison.OrdinalIgnoreCase)))
    {
        AddJvm("-XX:+DisableExplicitGC");
    }
    if (!jvmFlags.Any(f => f.Contains("DisableAttachMechanism", StringComparison.OrdinalIgnoreCase)) &&
        !process.StartInfo.Arguments.Contains("DisableAttachMechanism", StringComparison.OrdinalIgnoreCase) &&
        !process.StartInfo.ArgumentList.Any(a => a.Contains("DisableAttachMechanism", StringComparison.OrdinalIgnoreCase)))
    {
        AddJvm("-XX:+DisableAttachMechanism");
    }
    // Permanent QA rule: every client QA run shows the Lads QA progress bar (Core QaProgress; step i/N, OK/SLOW/FAIL/CRASH, ETA). LADS_VERIFY_QABAR=0 turns it off
    // for a run whose frames must be bare (an explicit opt-out; the harness never sets it, benchmarks included).
    if (Env("LADS_VERIFY_QABAR") != "0")
    {
        AddJvm("-Dthelads.qaBar=1"); // benchmarks too (A/B pairs both have it); the bar's cost is a cached string and a few fills per frame
        AddJvm("-Dthelads.qaRun=" + qaRunName);
        AddJvm("-Dthelads.qaProgress=" + qaProgressFile);
        if (qaProbes.Count > 0) AddJvm("-Dthelads.qaProbes=" + string.Join('|', qaProbes));
        QaProgressWrite();
    }
    if (joinServer != null) AddJvm("-Dthelads.qaJoinServer=" + joinServer);
    if (scripted)
    {
        string scriptFile = Path.Combine(directory, ".lads-qa-script.txt");
        await File.WriteAllTextAsync(scriptFile, scriptSource != null ? await File.ReadAllTextAsync(scriptSource, ct) : string.Join('\n', scriptText!.Split(';', StringSplitOptions.TrimEntries)), ct);
        AddJvm("-Dthelads.qaScript=" + scriptFile);
        CopyIfExists(scriptFile, Path.Combine(evidence, "qa-script.txt"));
    }
    foreach (var boost in QaShared.BoostArguments(directory)) AddJvm(boost);
    // Two real frames of the Lads loading screen (startup), saved to the sandbox's screenshots folder.
    if (titleVerification) AddJvm("-Dthelads.verifyLoadingScreen=true");
    if (fastQuitPhase != null) AddJvm("-Dthelads.verifyFastQuit=" + fastQuitPhase);
    if (fastQuitPhase == "baseline") AddJvm("-Dlads.fastquit=false");
    // LADS_VERIFY_EXTRA_JVM="-Dlads.ixeris=false;-Dlads.reflex=false": the built-ins' kill switches (and nothing else) for a QA run.
    foreach (var extra in (Env("LADS_VERIFY_EXTRA_JVM") ?? "").Split(';', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries))
        AddJvm(Regex.IsMatch(extra, @"\A-Dlads\.[A-Za-z0-9.]{1,40}=[A-Za-z0-9._-]{1,40}\z") ? extra : throw new ArgumentException("LADS_VERIFY_EXTRA_JVM takes only -Dlads.<name>=<value> flags, not '" + extra + "'."));
    if (addServerVerification) AddJvm("-Dthelads.verifyAddServer=true");
    if (packsVerification) AddJvm("-Dthelads.verifyPacks=" + Env("LADS_VERIFY_PACKS"));
    if (ebeVerification)
    {
        AddJvm(capabilities.Forge ? "-Dthelads.verify189Only=ebe" : "-Dlads.ebe.probe=true");
        if (ebeMode == "off") AddJvm("-Dlads.ebe=false");
        if (ebeMode == "xmas") AddJvm("-Dlads.ebe.xmas=true");
    }
    if (capabilities.Forge)
    {
        // The 1.8.9 Core's one QA switch: its self-test (Lads menu on the title screen, in its own QA world and from the
        // pause-menu button, the 1.8.9 bridge, the launcher catalog). Every flag below is the Fabric Core's.
        if (autoWorldVerification) AddJvm("-Dthelads.verify189Core=true");
        // The 1.8.9 unfocused FPS cap (60) would hold the never-focused QA windows below the 120 FPS the probes expect; LADS_VERIFY_UNFOCUSED_CAP=1 tests it
        // (never in the uncapped benchmark).
        if (perf189 || Env("LADS_VERIFY_UNFOCUSED_CAP") != "1") AddJvm("-Dthelads.noUnfocusedCap=true");
        if (focus189 != null) AddJvm("-Dthelads.verify189Focus=" + focus189);
        if (chatHeadsCaptureVerification) AddJvm("-Dthelads.verifyChatHeads=true");
        if (f3FovCaptureVerification) AddJvm("-Dthelads.verify189F3Fov=true");
        // LADS_VERIFY_189_ONLY=170: only the 1.7.0 in-world checks (Probe170Sprint, Probe170Hud), straight in the QA world;
        // =itemphysics: only Item Physics (Probe170ItemPhysics); =raised: only Raised and the paper doll (RaisedDollProbe189);
        // =leave: only the QA world's final leave after its server stopped first (the 1.7.0 freeze regression check).
        // =hudflicker: only runs of frames with the HUD FPS cap off and on (Probe172HudFlicker). =170hud: the 1.7.0 HUD and Autohide checks without Sprint input. =perf: the 1.7.3 benchmark (Probe173Perf).
        // =quick: the 1.7.3 quick wins' per-frame costs (Probe173Quick); =unfocusedcap: the unfocused FPS cap (Probe173Cap).
        // =rx: the 1.7.3 rendering tweaks off and on, uncapped at render distance 8 and 12 (run alone), pixel parity, per-call costs (Probe173Rx).
        // =cull: only Entity Culling in a crowd behind a wall, including uncapped frame times at render distance 8 and 12 (Probe173Cull).
        // =anim: only swing while using items and the damage tilt (Probe172Anim).
        // =keybinds: side mouse buttons and lasting key binds, the phase in <game>\.lads-qa-keybinds (Probe172Keybinds).
        // =ui: only the reset questions and Fullbright's slider (Probe172Ui). =title: only the title layout at every GUI scale and More.
        if (autoWorldVerification && Env("LADS_VERIFY_189_ONLY") is "170" or "170hud" or "itemphysics" or "raised" or "leave" or "hudflicker" or "perf" or "quick" or "unfocusedcap" or "rx" or "cull" or "particles" or "anim" or "keybinds" or "ui" or "render185" or "title" or "players" or "ofdefaults" or "packs" or "packs_relaunch" or "f1914" or "p2p") AddJvm("-Dthelads.verify189Only=" + Env("LADS_VERIFY_189_ONLY"));
        if (perf189)
        {
            string perfFolder = Path.Combine(directory, "lads-qa", "perf");
            Directory.CreateDirectory(perfFolder);
            File.Delete(Path.Combine(perfFolder, "perf.json")); // only this run's results
            if (perfSeconds != null) AddJvm("-Dthelads.perfSeconds=" + perfSeconds);
            if (Env("LADS_VERIFY_PERF_SCENES") != null) AddJvm("-Dthelads.perfScenes=" + Env("LADS_VERIFY_PERF_SCENES"));
            if (Env("LADS_VERIFY_SKINLAYERS") != null) AddJvm("-Dthelads.skinlayers=" + Env("LADS_VERIFY_SKINLAYERS"));
            if (Env("LADS_VERIFY_SKINLAYERS_LOD") != null) AddJvm("-Dthelads.skinlayersLod=" + Env("LADS_VERIFY_SKINLAYERS_LOD"));
            if (Env("LADS_VERIFY_PERF_TERRAIN") == "1") AddJvm("-Dthelads.perfTerrain=true");
            if (Env("LADS_VERIFY_PERF_JFR") == "1") AddJvm("-XX:StartFlightRecording=settings=profile,filename=" + Path.Combine(perfFolder, "perf.jfr"));
        }
    }
    else if (capabilities.Minimal)
    {
        // 1.20.1: the one QA probe (QaProbe1201) and nothing of the 26.x suites.
        AddJvm("-Dfabric.noGui=true");
        if (relaunchWorld != null) AddJvm("-Dthelads.qaRejoin=true"); // the shader step's relaunch: the script starts back in that world
        if (autoWorldVerification) { AddJvm("-Dthelads.verifyAutoWorld=true"); AddJvm("-Dthelads.qaWorld=LadsQA-" + dirName.Replace('.', '_')); }
    }
    else
    {
        // A crash at startup exits with its log (the run fails) instead of opening Fabric Loader's error window on the user's screen.
        AddJvm("-Dfabric.noGui=true");
        // LADS_VERIFY_SHADERS: the game's own screens belong to the shader QA driver (ShaderToggleQa26): none of the harness's title probes, which would open
        // the world list and the like over it.
        if (!shaderStep && !showcase)
        {
            // Probe public settings APIs only in this isolated QA process, when its Lads menu opens.
            if (welcomeVerification) AddJvm("-Dthelads.verifyWelcome=true");
            // --join: the server's world is not a QA world; the in-world feature probes toggle modules and fail on server policies (LadsClientAPI QA)
            else if (fastQuitPhase == null && biomeCapture == null && joinServer == null) AddJvm("-Dthelads.verifyIntegrations=true"); // the FastQuit probe opens its own worlds
            if (!autoWorldVerification) { if (fastQuitPhase == null && biomeCapture == null && joinServer == null) AddJvm("-Dthelads.verifyInput=true"); }
            else
            {
                AddJvm("-Dthelads.verifyAutoWorld=true");
                AddJvm("-Dthelads.verifyDurabilityTooltip=true");
                AddJvm(requestedFeaturesOnly ? "-Dthelads.verifyRequestedFeaturesOnly=true" : "-Dthelads.verifyCrosshair=true");
            }
            if (titleVerification && !autoWorldVerification && fastQuitPhase == null && biomeCapture == null && joinServer == null) AddJvm("-Dthelads.verifyKillBannerPreview=true");
            if (settingsVerification)
            {
                AddJvm("-Dthelads.verifyAllIntegrationWrites=true");
                AddJvm("-Dthelads.verifyIntegrationWrites=true");
            }
            if (renderScaleVerification) AddJvm("-Dthelads.verifyRenderScale=true");
            if (Env("LADS_VERIFY_V133") == "1") AddJvm("-Dthelads.verify133=true");
            if (titleCaptureVerification) AddJvm("-Dthelads.verifyTitleCapture=true");
            // 26.x: with LADS_VERIFY_CAPTURE_TITLE=1, the title's Switch Versions button pressed and the screen photographed (NativeWorldVerification), then the game stops.
            if (titleCaptureVerification && Env("LADS_VERIFY_VERSION_SWITCH") == "1") AddJvm("-Dthelads.verifyVersionSwitch=true");
            if (Env("LADS_VERIFY_V134") == "1") { AddJvm("-Dthelads.verify134=true"); AddJvm("-Dthelads.verifyRenderer=" + (Env("LADS_VERIFY_RENDERER") == "OpenGL" ? "opengl" : "vulkan")); }
            if (Env("LADS_VERIFY_SKIN_NETWORK") == "1") AddJvm("-Dthelads.verifySkinNetwork=true");
            if (flashbackVerification) AddJvm("-Dthelads.verifyFlashback=true");
            if (nativePortsVerification) AddJvm("-Dthelads.verifyBackgroundPolicies=true");
            // it opens the world list at the title screen, as the FastQuit probe does; never on a --join run (that screen change aborts the connection)
            if (fastQuitPhase == null && biomeCapture == null && !fixesOnly && joinServer == null) AddJvm("-Dthelads.verifySharedContent=true");
            if (sharedRole != null) AddJvm("-Dthelads.sharedContentRole=" + sharedRole);
            if (runId != null) AddJvm("-Dthelads.sharedContentRunId=" + runId);
            AddJvm("-Dthelads.verifyModInventory=true");
            if (modRequest != null) AddJvm("-Dthelads.verifyModRequest=" + modRequest);
            if (biomeCapture != null) AddJvm("-Dthelads.verifyBiomeCapture=" + biomeCapture);
            if (chatHeadsCaptureVerification) AddJvm("-Dthelads.verifyChatHeads=true");
        }
    }
    // LADS_VERIFY_SERVER_WORLD=qa_hud etc.: the probes run on the shared LadsQA server (QaServer.cs) instead of a singleplayer world.
    if (autoWorldVerification && QaServer.World != null) AddJvm("-Dthelads.qaServer=" + QaServer.Address);
    process.StartInfo.UseShellExecute = false;
    process.StartInfo.CreateNoWindow = true;
    process.StartInfo.RedirectStandardOutput = true;
    process.StartInfo.RedirectStandardError = true;
    GameSession.Configure(process.StartInfo, directory, shared.Root, version);
    LaunchToken.Hide(process, directory, session.AccessToken); // QA's offline token goes through the same stdin hand-off as players'
    VersionSwitch.Prepare(directory, version); // as the launcher does before every start: the list the in-game Switch Versions screen reads
    // The Core's shared config (ClientPaths.getGlobalBaseDir) is THELADS_GLOBAL_DIR, else the owner's REAL %APPDATA%\\.theladsclient\\shared\\thelads_config.json
    // (read and saved: the owner's HUD layout and Discord RPC in QA games, QA module changes in the owner's config). QA games get their own folder: the game
    // folder, whose thelads_config.json QaDiscord.ForceOff prepared; the shared copy is dropped so every launch re-seeds from it.
    Directory.CreateDirectory(Path.Combine(directory, "shared"));
    File.Delete(Path.Combine(directory, "shared", "thelads_config.json"));
    process.StartInfo.Environment["THELADS_GLOBAL_DIR"] = directory;
    if (Env("LADS_VERIFY_LAUNCHER_EXE") is { } launcherExe) process.StartInfo.Environment["LADS_LAUNCHER_EXE"] = launcherExe; // the in-game import dialog's command: a built launcher, not this harness
    if (Env("LADS_SHOWCASE_DIRECTOR") == "1")
    {
        process.StartInfo.Environment["LADS_SHOWCASE_DIRECTOR"] = "1";
        AddJvm("-Dlads.showcase.director=1");
        if (Env("LADS_SHOWCASE_DIR") is { } sdir)
        {
            process.StartInfo.Environment["LADS_SHOWCASE_DIR"] = sdir;
            AddJvm("-Dlads.showcase.dir=" + sdir);
        }
        if (Env("LADS_SHOWCASE_SERVER") is { } srv)
        {
            process.StartInfo.Environment["LADS_SHOWCASE_SERVER"] = srv;
            AddJvm("-Dlads.showcase.server=" + srv);
        }
        if (Env("LADS_SHOWCASE_SPOT") is { } spot)
        {
            process.StartInfo.Environment["LADS_SHOWCASE_SPOT"] = spot;
            AddJvm("-Dlads.showcase.spot=" + spot);
        }
        if (Env("LADS_SHOWCASE_JOIN_CMD") is { } joinCmd)
        {
            process.StartInfo.Environment["LADS_SHOWCASE_JOIN_CMD"] = joinCmd;
            AddJvm("-Dlads.showcase.join_cmd=" + joinCmd);
        }
        if (Env("LADS_SHOWCASE_SECONDARY") is { } sec)
        {
            process.StartInfo.Environment["LADS_SHOWCASE_SECONDARY"] = sec;
            AddJvm("-Dlads.showcase.secondary=" + sec);
        }
    }
    if (Env("LADS_SHOWCASE_WINDOW") is { } swin)
    {
        process.StartInfo.Environment["LADS_SHOWCASE_WINDOW"] = swin;
        AddJvm("-Dthelads.showcaseWindow=" + swin);
    }
    if (Env("LADS_SHOWCASE_DIR") is { } scDir && !jvmFlags.Any(f => f.Contains("lads.showcase.dir=")))
    {
        process.StartInfo.Environment["LADS_SHOWCASE_DIR"] = scDir;
        AddJvm("-Dthelads.showcaseDir=" + scDir);
    }
    summary.Add("Core global config dir (THELADS_GLOBAL_DIR): " + directory);
    summary.Add($"Child environment: THELADS_DIR={directory}; {SharedContentService.RootEnvironmentVariable}={shared.Root}; {GameOptionsService.LunarEnvironmentVariable}={lunarRoot}");
    summary.Add("JVM QA flags: " + string.Join(' ', jvmFlags));
    log = new StreamWriter(logPath) { AutoFlush = true };
    void WriteLine(object sender, DataReceivedEventArgs e)
    {
        if (e.Data == null) return;
        lock (logGate)
        {
            if (log == null) return;
            log.WriteLine(e.Data);
            // 1.8.9's stdout is log4j XML: its lines are read from logs\latest.log instead (ReadGameLog).
            if (!capabilities.Forge) ReadLine(e.Data);
        }
    }
    // 1.8.9: the lines logs\latest.log gained since the last read, up to its last complete line.
    void ReadGameLog()
    {
        if (!capabilities.Forge || !File.Exists(gameLog)) return;
        using var added = new MemoryStream();
        using (var stream = new FileStream(gameLog, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete))
        {
            if (stream.Length < gameLogRead) gameLogRead = 0; // a new file
            stream.Position = gameLogRead;
            stream.CopyTo(added);
        }
        byte[] bytes = added.ToArray();
        int end = Array.LastIndexOf(bytes, (byte)'\n');
        if (end < 0) return;
        gameLogRead += end + 1;
        foreach (string line in Encoding.UTF8.GetString(bytes, 0, end).Split('\n')) ReadLine(line.TrimEnd('\r'));
    }
    // One game log line: the loaded-mods list, then init, probe, capture and snapshot markers (lock is re-entrant).
    void ReadLine(string line)
    {
        lock (logGate)
        {
            if (modList.Feed(line)) return;
            if (line.Contains($"TheLadsCore {coreVersion} initialized successfully")) initialized = true;
            if (line.Contains("[Lads] Session token received from the launcher.")) tokenReceived = true;
            if (line.Contains("Lads integration write probe END:") && Passed(line)) settingsProbePassed = true;
            if (failureMarkers.Any(line.Contains) && !(Env("LADS_VERIFY_KNOWN_FAILS") is { } known && known.Split('|').Any(line.Contains))) nativeProbeFailed = true; // a known failure need not end a script run
            if (line.Contains("Lads input probe FAILED")) inputProbeFailed = true;
            // 1.20.1: a Lads mixin that failed to apply (the config uses defaultRequire 0, so Mixin may only warn) fails the run.
            if (capabilities.Minimal && QaShared.MixinProblem(line)) { nativeProbeFailed = true; keyLines.Add("MIXIN PROBLEM: " + Clean(line)); }
            foreach (string end in captureEnds)
                if (line.Contains(end.Replace(" END:", " FAILED"))) failedCaptures.TryAdd(end, 0);
            if (line.Contains("Lads auto-world QA FAILED: menu screenshot") || line.Contains("Lads pause capture FAILED"))
            {
                failedCaptures.TryAdd("Lads menu capture END:", 0);
                failedCaptures.TryAdd("Lads mods view capture END:", 0);
            }
            if (line.Contains("Lads 1.3.4 screenshots probe END:") && Passed(line)) screenshots134Passed = true;
            if (line.Contains("Lads 1.3.4 replay probe END:") && Passed(line)) replay134Passed = true;
            if (line.Contains("Lads Flashback probe END:") && Passed(line)) flashbackPassed = true;
            if (line.Contains("Lads 1.3.4 renderer probe END:") && Passed(line)) renderer134Passed = true;
            if (line.Contains("Lads 1.3.3 probe END:") && Passed(line)) version133ProbePassed = true;
            foreach (string marker in requiredTitleProbes.Concat(requiredCore))
                if (line.Contains(marker) && Passed(line)) passedMarkers.TryAdd(marker, 0);
            foreach (string marker in requiredWorldProbes)
                if (line.Contains(marker) && Passed(line)) passedMarkers.TryAdd(marker, 0);
            // Every capture's END marker (captureEnds), so a capture added there can never be left waiting for the timeout.
            foreach (string marker in captureEnds.Append("Lads title capture END:").Append("Lads title More capture END:"))
                if (line.Contains(marker) && Passed(line)) passedMarkers.TryAdd(marker, 0);
            QaProgressWrite();
            if (line.Contains("Lads render scale probe END:") && Passed(line)) renderScaleProbePassed = true;
            const string snapshotMarker = "Lads mods inventory snapshot: ";
            int snapshotAt = line.IndexOf(snapshotMarker, StringComparison.Ordinal);
            if (snapshotAt >= 0)
            {
                string json = line[(snapshotAt + snapshotMarker.Length)..];
                int end = json.IndexOf("]]>", StringComparison.Ordinal);
                try
                {
                    var node = JsonNode.Parse(end >= 0 ? json[..end] : json)!;
                    inventorySnapshots[node["source"]?.GetValue<string>() ?? "unknown"] = node;
                    keyLines.Add($"Lads mods inventory snapshot ({node["source"]}): {node["rows"]?.AsArray().Count} rows, counts {node["counts"]?.ToJsonString()}");
                }
                catch (Exception parse) when (parse is JsonException or InvalidOperationException)
                {
                    snapshotInvalid = true;
                    keyLines.Add("Lads mods inventory snapshot is not valid JSON: " + parse.Message);
                }
            }
            bool key = line.Contains("probe END:") || line.Contains("probe FAILED") || line.Contains("capture END:") || line.Contains("capture FAILED")
                || line.Contains("Lads auto-world QA") || line.Contains("Lads shared content") || line.Contains("Lads mod request probe")
                || line.Contains("initialized successfully") || failureMarkers.Any(line.Contains)
                || (forgeList != null && (line.Contains("Forge Mod Loader has") || line.Contains("Loading tweaker ") || line.Contains("MIXIN Subsystem")));
            if (key && snapshotAt < 0) keyLines.Add(Clean(line));
            if (line.Contains("Lads integration write") || (key && snapshotAt < 0)) Console.WriteLine(Clean(line));
            else if (line.Contains("ERROR") || line.Contains("Exception") || line.Contains("Initializing TheLadsCore")) Console.WriteLine(line);
        }
    }
    process.OutputDataReceived += WriteLine;
    process.ErrorDataReceived += WriteLine;
    if (capabilities.Forge && File.Exists(gameLog)) File.Delete(gameLog); // only this run's lines are read
    // QA instances are muted and kept light (owner's standing rule): the owner may be using the computer meanwhile.
    // 120 FPS cap (VSync off so the cap is what applies), render/simulation distance 4, GUI scale 2 (1.8.9 ignores simulationDistance);
    // pauseOnLostFocus off: a pause menu when the owner clicks away would stop the integrated server and the probes' input.
    // The 1.8.9 benchmark alone runs uncapped (maxFps 260 is Unlimited) at its own render distance (perf189 above).
    bool ownerPlaying = Environment.GetEnvironmentVariable("LADS_VERIFY_PLAYING") == "1" || QaShared.PlayingMonitor != null; // 60 FPS cap while the owner plays and streams
    string[] qaForced = { "soundCategory_master:0.1", "soundCategory_music:0.0", perf189 ? "maxFps:260" : ownerPlaying ? "maxFps:60" : "maxFps:120", "enableVsync:false", "renderDistance:" + perfRenderDistance,
        "simulationDistance:4", "guiScale:2", "pauseOnLostFocus:false", "fullscreen:" + (qaFullscreen ? "true" : "false"),
        // An options.txt with its data version skips the DataFixer that switches the first-start accessibility screen off for old files.
        "onboardAccessibility:false",
        // 26.x caps an input-less window to 30 then 10 FPS ("afk"); QA windows never get input, so only a minimized one is limited.
        "inactivityFpsLimit:minimized" };
    string qaOptions = Path.Combine(directory, "options.txt");
    // LADS_VERIFY_OPTIONS_SYNC=1: the launcher's options.txt sync around the game, as ProfileService does for a profile that is not
    // isolated (the shared copy's controls; 1.8.9's other settings from Lunar's 1.8 profile when the Lunar sandbox has one, else the
    // shared copy; back to the shared copy after the exit, 1.8.9 with Lunar only the controls); =prepare: only the one before the
    // game, as when the launcher missed the game's exit.
    if (optionsSync != null)
    {
        GameOptionsService.SyncToInstance(sharedOptions, qaOptions, version, lunarOptions);
        CopyIfExists(qaOptions, Path.Combine(evidence, "options-after-launcher-sync.txt"));
        summary.Add($"Options sync ({optionsSync}): {sharedOptions}{(lunarOptions != null ? " (other settings: " + lunarOptions + ")" : "")} -> {qaOptions}");
    }
    var qaLines = File.Exists(qaOptions)
        ? File.ReadAllLines(qaOptions).Where(l => !qaForced.Any(f => l.StartsWith(f[..(f.IndexOf(':') + 1)], StringComparison.Ordinal))).ToList()
        : new List<string>();
    qaLines.AddRange(qaForced);
    string qaOptiFine = Path.Combine(directory, "optionsof.txt");
    if (Env("LADS_VERIFY_OPTIONS") is { } customOptions)
    {
        var ofUpdates = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
        foreach (var opt in customOptions.Split(new[] { ',', ';' }, StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries))
        {
            int colon = opt.IndexOf(':');
            if (colon <= 0) continue;
            string key = opt[..colon].Trim();
            string val = opt[(colon + 1)..].Trim();
            if (key.StartsWith("of", StringComparison.OrdinalIgnoreCase))
            {
                ofUpdates[key] = val;
            }
            else
            {
                qaLines.RemoveAll(l => l.StartsWith(key + ":", StringComparison.OrdinalIgnoreCase));
                qaLines.Add($"{key}:{val}");
            }
        }
        if (ofUpdates.Count > 0)
        {
            var ofMap = File.Exists(qaOptiFine) ? GameOptionsService.ParseOptions(File.ReadAllText(qaOptiFine)) : new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
            foreach (var (k, v) in ofUpdates) ofMap[k] = v;
            File.WriteAllText(qaOptiFine, GameOptionsService.SerializeOptions(ofMap));
            summary.Add($"Forced OptiFine options ({customOptions}): -> {qaOptiFine}");
        }
    }
    // LADS_VERIFY_RESOURCEPACKS=a.zip,b.zip: those packs copied into the sandbox and enabled (e.g. Fresh Animations for the embedded EMF/ETF).
    // 1.8.9 lists plain file names; the Fabric versions list pack ids.
    if (Env("LADS_VERIFY_RESOURCEPACKS") is { } packs)
    {
        var enabled = capabilities.Forge ? new List<string>() : new List<string> { "\"vanilla\"", "\"fabric\"" };
        foreach (var pack in packs.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries))
        {
            Directory.CreateDirectory(Path.Combine(directory, "resourcepacks"));
            File.Copy(pack, Path.Combine(directory, "resourcepacks", Path.GetFileName(pack)), overwrite: true);
            enabled.Add("\"" + (capabilities.Forge ? "" : "file/") + Path.GetFileName(pack) + "\"");
        }
        qaLines.RemoveAll(l => l.StartsWith("resourcePacks:", StringComparison.Ordinal));
        qaLines.Add("resourcePacks:[" + string.Join(",", enabled) + "]");
    }
    File.WriteAllLines(qaOptions, qaLines);
    // QA: the launch's OptiFine pack gate (what ClientModInstaller asks with the setting on Auto) on the packs this run enabled.
    if (capabilities.Forge && Env("LADS_VERIFY_RESOURCEPACKS") != null)
    {
        var gatePacks = OptiFinePacks.EnabledPacks(directory).Select(pack => Path.GetFileName(pack) + "=" + string.Join("/", OptiFinePacks.Features(pack)));
        string gate = $"Lads OptiFine pack gate (Auto): {OptiFinePacks.Notice(directory, version, OptiFinePacks.Auto) ?? "no notice, Ionium kept"} [{string.Join(", ", gatePacks)}]";
        Console.WriteLine(gate);
        keyLines.Add(gate);
    }
    CopyIfExists(qaOptiFine, Path.Combine(evidence, "optionsof-after-launcher-sync.txt"));
    GameOptionsService.EnsureDataVersion(directory, version); // as GameSession.Configure in the launcher: this options.txt is written after it
    QaDiscord.ForceOff(directory); // QA games never show on the owner's Discord (Essential's activity status, Lads DiscordRPC)
    var stopwatch = Stopwatch.StartNew();
    // 26.3 (SDL) shows its window without activating it; QaWindowGuard covers 1.8.9 (and moves every game window).
    if (Environment.GetEnvironmentVariable("LADS_VERIFY_FOCUS") != "1") process.StartInfo.Environment["SDL_WINDOW_ACTIVATE_WHEN_SHOWN"] = "0";
    // At most 3 QA games machine-wide, each with >= 4 GB free RAM (QaShared). Runs that need the game in front (LADS_VERIFY_FOCUS=1) are the exclusive .qa-game-lock ones.
    if (Environment.GetEnvironmentVariable("LADS_VERIFY_FOCUS") != "1")
        qaSlot = await QaShared.AcquireAsync(4, $"{version} {dirName}", ct);
    if (autoWorldVerification && QaServer.World != null) await QaServer.PrepareAsync(qaName, ct);
    stopwatch.Restart();
    process.Start();
    LaunchToken.Send(process);
    QaWindowGuard.Watch(process, qaSlot?.Number ?? 1);
    GameSession.Attach(process, directory, loadedMods, message => { lock (sessionMessages) sessionMessages.Add(message); }, shared,
        () => { exitHandled.TrySetResult(); return Task.CompletedTask; });
    process.BeginOutputReadLine();
    process.BeginErrorReadLine();
    Console.WriteLine($"Started QA game PID {process.Id}. Log: {logPath}");
    TimeSpan windowAt = TimeSpan.Zero;
    // Title runs without the 26.x auto-world end once every check the harness asserts has passed (they never did before, so
    // 1.21.x waited the full 540 s); the stop is a Kill, as for every non-auto-world run.
    bool earlyTitleExit = titleVerification && !autoWorldVerification && !shaderStep && !showcase; // the shader QA game quits itself (restart / quit)
    int loopSeconds = int.TryParse(Env("LADS_VERIFY_TIMEOUT_SEC"), out int overrideSeconds) ? overrideSeconds
        : perf189 ? 1140 : titleVerification ? (asyncStressVerification || particlesCaptureVerification || fastQuitPhase != null ? 900 : capabilities.Minimal && scripted ? 900 : 540) : 180;
    while (stopwatch.Elapsed < TimeSpan.FromSeconds(loopSeconds) && !process.HasExited)
    {
        process.Refresh();
        if (!windowFound && process.MainWindowHandle != IntPtr.Zero)
        {
            windowFound = true;
            windowAt = stopwatch.Elapsed;
            Console.WriteLine($"Game window detected at {stopwatch.Elapsed.TotalSeconds:F1}s; waiting for {(expectCoreDisabled ? modList.Name + "'s loaded mod list" : "UI verification")}.");
        }
        await Task.Delay(500, ct);
        ReadGameLog();
        // 1.8.9's title screen: FML loaded every mod and the Core ticked (its catalog export on the first client tick).
        if (forgeList != null && forgeTitleAt == null && forgeList.LoadedMods != null && (expectCoreDisabled || CatalogWritten()))
        {
            forgeTitleAt = stopwatch.Elapsed;
            Console.WriteLine($"Title screen at {stopwatch.Elapsed.TotalSeconds:F1}s: FML loaded {forgeList.LoadedMods} mods{(expectCoreDisabled ? "" : " and the Core ticked")}; watching it 10 s for errors.");
        }
        if (expectCoreDisabled)
        {
            // No LadsCore hooks exist in this process: the window and Fabric's loaded list are the whole signal.
            if (nativeProbeFailed || (windowFound && modList.Parsed && stopwatch.Elapsed - windowAt > TimeSpan.FromSeconds(15)
                && (forgeList == null || forgeTitleAt != null))) break;
            continue;
        }
        if (autoWorldVerification && requiredTitleProbes.Concat(requiredWorldProbes).All(passedMarkers.ContainsKey) && CoreChecksDone())
        {
            // Settled: passed, or failed (then the run fails at the end, after the other requested captures had their turn).
            bool menuDone = Settled(menuCaptureVerification, "Lads menu capture END:", "Lads mods view capture END:");
            bool hudDone = Settled(hudCaptureVerification, "Lads HUD capture END:", "Lads HUD editor probe END:");
            if (CapturesSettled(resolutionCaptureVerification))
            {
                if (Env("LADS_VERIFY_V134") == "1" && !screenshots134Passed)
                {
                    if (!screenshots134Requested)
                    {
                        await LockFiles.WriteAtomicallyAsync(Path.Combine(directory, ".lads-qa-screenshots134"), Encoding.UTF8.GetBytes("Verify the external gallery in this sandbox."), ct);
                        screenshots134Requested = true;
                        Console.WriteLine("Requesting 1.3.4 external screenshot gallery verification.");
                    }
                }
                else if (Env("LADS_VERIFY_REPLAY") == "1" && !replay134Passed)
                {
                    if (!replay134Requested)
                    {
                        await LockFiles.WriteAtomicallyAsync(Path.Combine(directory, ".lads-qa-replay"), Encoding.UTF8.GetBytes("Record, reopen and export this isolated QA world."), ct);
                        replay134Requested = true;
                        Console.WriteLine("Requesting real Flashback recording, replay and PNG export.");
                    }
                }
                else if (flashbackVerification && !flashbackPassed && !failedCaptures.ContainsKey("Lads Flashback probe END:"))
                {
                    if (!flashbackRequested)
                    {
                        await LockFiles.WriteAtomicallyAsync(Path.Combine(directory, ".lads-qa-flashback"), Encoding.UTF8.GetBytes("Record into the Lads replay folder and time stock vs Lads exports."), ct);
                        flashbackRequested = true;
                        Console.WriteLine("Requesting Flashback Settings recording and stock vs Lads exports.");
                    }
                }
                else break;
            }
            // The world captures hold items, keys and the zoom, which a screen opened by a world probe (the screenshots gallery,
            // the pause menu) cuts short: they are asked for once those probes have passed. The Core runs them one at a time and
            // opens the menu or HUD capture only between them.
            if (!worldCapturesRequested)
            {
                foreach (var (asked, request, text) in new[] {
                    (bannerCaptureVerification, bannerCaptureRequest, "Fire every kill banner skin in the QA world and capture its frames."),
                    (killStreakCaptureVerification, killStreakCaptureRequest, "Kill pigs in quick succession and check the kill streak in the QA world."),
                    (oldAnimCaptureVerification, oldAnimCaptureRequest, "Pose 1.7 Animations in the QA world and capture its frames."),
                    (anim172CaptureVerification, anim172CaptureRequest, "Check swing while using items and the damage tilt in the QA world."),
                    (zoomCaptureVerification, zoomCaptureRequest, "Drive Lads Zoom in the QA world and capture its frames."),
                    (particlesCaptureVerification, particlesCaptureRequest, "Run Particle Core in a heavy particle scene in the QA world and photograph its pages."),
                    (soundsCaptureVerification, soundsCaptureRequest, "Upload test sounds, land a combo on a pig and kill one with your own kill sound."),
                    (hypixelCaptureVerification, hypixelCaptureRequest, "Run the Hypixel modules and the real ping in the QA world (counted as Hypixel)."),
                    (actionBarCaptureVerification, actionBarCaptureRequest, "Show action bars with the Action Bar module off and on, and fire kill banners over them."),
                    (world191CaptureVerification, world191CaptureRequest, "Photograph Wavy Capes and TNT Timer in the QA world."),
                    (f1914CaptureVerification, f1914CaptureRequest, "Photograph and check 1.9.14 features in the QA world."),
                    (p2pCaptureVerification, p2pCaptureRequest, "Run the friends + P2P hosting scenario with the other QA game (P2PQa)."),
                    (fixesCaptureVerification, fixesCaptureRequest, "Photograph Fullbright, name tags and the pause menu's Multiplayer, then leave the world through it."),
                    (dialogsCaptureVerification, dialogsCaptureRequest, "Open, check, photograph and close every file picker."),
                    (skinLayersCaptureVerification, skinLayersCaptureRequest, "Photograph the player's 3D skin layers with SkinLayers on and off."),
                    (sprintCaptureVerification, sprintCaptureRequest, "Walk Toggle Sprint & Sneak through the QA world and log every tick's sprint packets."),
                    (hud170CaptureVerification, hud170CaptureRequest, "Capture the 1.7.0 HUD changes in the QA world."),
                    (hudFlickerCaptureVerification, hudFlickerCaptureRequest, "Capture runs of frames with the HUD FPS cap off and on."),
                    (uiCaptureVerification, uiCaptureRequest, "Answer the reset questions and drag Fullbright's slider with its menu open."),
                    (itemPhysicsCaptureVerification, itemPhysicsCaptureRequest, "Drop items in an Item Physics arena and capture its frames."),
                    (inventoryCaptureVerification, inventoryCaptureRequest, "Capture the inventories with and without potion effects in the QA world."),
                    (itemsCaptureVerification, itemsCaptureRequest, "Photograph block entity items, swap with hotbar keys on mouse buttons and fit oversized tooltips in the QA world."),
                    (serverCaptureVerification, serverCaptureRequest, "Check the multiplayer features in the QA world and capture their frames."),
                    (f3FovCaptureVerification && !capabilities.Forge, f3FovCaptureRequest, "Capture Better F3 frames and log Custom FOV values."),
                    (hudInfoCaptureVerification, hudInfoCaptureRequest, "Photograph food previews, tooltips and crosshair styles in the QA world."),
                    (raisedCaptureVerification, raisedCaptureRequest, "Capture Raised and the paper doll in the QA world."),
                    (hudLayoutCaptureVerification, hudLayoutCaptureRequest, "Load a pre-1.9.0 HUD layout and capture it across GUI scales, in the HUD editor and pushed."),
                    (mouseTweaksCaptureVerification, mouseTweaksCaptureRequest, "Drive Lads Mouse Tweaks in a QA chest and capture its frames."),
                    (lightsCaptureVerification, lightsCaptureRequest, "Light the QA world at midnight with Dynamic Lights and capture its frames."),
                    (asyncStressVerification, asyncStressRequest, "Stress Async with a pen of mobs in the QA world."),
                    (appleSkinSyncVerification, appleSkinSyncRequest, "Inject AppleSkin server payloads in the QA world and capture the food bar."),
                    (ebeVerification, Path.Combine(directory, ".lads-qa-ebe"), "Build baked block entities in the QA world, time and photograph them.") })
                    if (asked) await LockFiles.WriteAtomicallyAsync(request, Encoding.UTF8.GetBytes(text), ct);
                worldCapturesRequested = true;
            }
            if (!menuDone && !menuCaptureRequested)
            {
                await LockFiles.WriteAtomicallyAsync(menuCaptureRequest, Encoding.UTF8.GetBytes("Capture the native Lads mods menu after all world probes pass."), ct);
                menuCaptureRequested = true;
                Console.WriteLine("World probes passed; requesting actual Lads menu and Installed mods frames from the QA game.");
            }
            if (menuDone && !hudDone && !hudCaptureRequested)
            {
                await LockFiles.WriteAtomicallyAsync(hudCaptureRequest, Encoding.UTF8.GetBytes("Verify the native HUD editor and capture its completed framebuffer."), ct);
                hudCaptureRequested = true;
                Console.WriteLine("Requesting native HUD editor interaction checks and actual frame capture.");
            }
        }
        // Better Resolution's capture sets the same world-scale settings as the render scale probe, so it waits for that probe and the
        // other GPU frame probe; it also runs when an unrelated probe failed (e.g. 1.7 Animations' hand checks under an Iris shader pack).
        if (resolutionCaptureVerification && !resolutionCaptureRequested && passedMarkers.ContainsKey("Lads render scale probe END:")
            && passedMarkers.ContainsKey("Lads native screenshots probe END:") && (nativeProbeFailed || requiredWorldProbes.All(passedMarkers.ContainsKey)))
        {
            await LockFiles.WriteAtomicallyAsync(resolutionCaptureRequest, Encoding.UTF8.GetBytes("Photograph Better Resolution at each setting in the QA world."), ct);
            resolutionCaptureRequested = true;
        }
        // The 1.8.5 render capture builds its own scene in the sky and puts it back: asked for once the QA world capture passed and the
        // world probes settled (passed or failed), so an unrelated probe failure does not hide its evidence.
        if (render185Verification && !render185Requested && passedMarkers.ContainsKey("Lads world capture END:")
            && (nativeProbeFailed || requiredWorldProbes.All(passedMarkers.ContainsKey)))
        {
            await LockFiles.WriteAtomicallyAsync(render185Request, Encoding.UTF8.GetBytes("Measure and photograph the built-in render remakes off and on."), ct);
            render185Requested = true;
            Console.WriteLine("Requesting the 1.8.5 render capture (built-in Flerovium and Kerria remakes off and on).");
        }
        // Allow independent world/GPU probes to finish after a restored-state assertion fails.
        // The run still fails below; collecting their evidence avoids hiding subsequent defects.
        // Once the world captures were asked for, every requested one (and a requested Flashback probe) settles first.
        if (nativeProbeFailed && (!autoWorldVerification || capabilities.Forge || passedMarkers.ContainsKey("Lads native screenshots probe END:")
            || stopwatch.Elapsed > TimeSpan.FromSeconds(90))
            && Settled(render185Requested, "Lads render 1.8.5 capture END:")
            && (Settled(ebeVerification, "Lads EBE probe END:") || stopwatch.Elapsed > TimeSpan.FromSeconds(480))
            && (!worldCapturesRequested || (CapturesSettled(resolutionCaptureRequested) && (!flashbackRequested || flashbackPassed || failedCaptures.ContainsKey("Lads Flashback probe END:"))))
            // The input probe's measurements run on after an unrelated probe failed (they need the world for a few minutes).
            && (!inputVerification || inputProbeFailed || passedMarkers.ContainsKey("Lads input probe END:"))
            // A world191-only run still gets its own capture after an unrelated probe failed (26.3's World Play Time check is flaky).
            && (!world191Only && !f1914Only && !p2pCaptureVerification || worldCapturesRequested || stopwatch.Elapsed > TimeSpan.FromSeconds(300))
            // The 1.9.11 animation capture also gets its shots after an unrelated probe failed.
            && (!anim1911Verification || passedMarkers.ContainsKey("Lads anim 1.9.11 capture END:") || stopwatch.Elapsed > TimeSpan.FromSeconds(900))) break;
        if (earlyTitleExit && windowFound && initialized && CoreChecksDone() && modList.Parsed && (!scripted || passedMarkers.ContainsKey("Lads qa script END:"))
            && (!nativePortsVerification || requiredTitleProbes.All(passedMarkers.ContainsKey))
            && (forgeList == null || stopwatch.Elapsed - forgeTitleAt >= TimeSpan.FromSeconds(10))) break;
        if (!titleVerification && windowFound && initialized && (!settingsVerification || settingsProbePassed)
            && (!nativePortsVerification || requiredTitleProbes.All(passedMarkers.ContainsKey)) && CoreChecksDone()
            && stopwatch.Elapsed > TimeSpan.FromSeconds(20)) break;
    }
    ReadGameLog();
    bool exitedOnItsOwn = process.HasExited;
    if (exitedOnItsOwn) Console.WriteLine($"Game exit: {process.ExitCode}");
    lock (logGate)
    {
        void Require(bool ok, string message) { if (!ok) failures.Add(message); }
        Require(windowFound, "No game window was observed. Inspect production-smoke.log.");
        Require(!exitedOnItsOwn || process.ExitCode == 0 || fastQuitPhase == "crash", "Game exited with an error."); // crash: the FastQuit probe crashes the game on purpose
        Require(Env("LADS_VERIFY_V134") != "1" || screenshots134Passed, "1.3.4 external screenshot gallery probe did not finish.");
        Require(Env("LADS_VERIFY_REPLAY") != "1" || replay134Passed, "Flashback record/replay/export probe did not finish.");
        Require(!flashbackVerification || flashbackPassed, "Flashback Settings probe did not finish.");
        Require(Env("LADS_VERIFY_V134") != "1" || renderer134Passed, "1.3.4 actual renderer/Flashback probe did not finish.");
        Require(Env("LADS_VERIFY_V133") != "1" || version133ProbePassed, "1.3.3 native/API probe did not finish.");
        Require(!nativeProbeFailed, $"A runtime probe or {modList.Name} reported a failure (see the FAILED lines). Inspect {(capabilities.Forge ? @"logs\latest.log" : "production-smoke.log")}.");
        if (expectCoreDisabled)
        {
            Require(!initialized, "LadsCore initialized although it is disabled for this folder.");
            Require(!exitedOnItsOwn, "The game exited on its own before the harness stopped it.");
        }
        else
        {
            Require(initialized, $"LadsCore did not log 'TheLadsCore {coreVersion} initialized successfully'.");
            Require(tokenReceived || !process.StartInfo.Arguments.Contains(LaunchToken.Placeholder), "The access token went to the game's stdin but the Core did not log receiving it (SessionTokenMixin).");
            Require(requiredCore.All(passedMarkers.ContainsKey), "Missing passing END markers: " + string.Join(", ", requiredCore.Where(m => !passedMarkers.ContainsKey(m))));
            Require(capabilities.Forge || capabilities.Minimal || (inventorySnapshots.ContainsKey("title") && !snapshotInvalid), "The title-screen 'Lads mods inventory snapshot:' line was missing or not valid JSON.");
        }
        if (forgeList != null)
        {
            // 1.8.9, from logs\latest.log: the title screen, OptiFine and no mixin or coremod error. Nothing stops the game but the harness.
            Require(forgeList.LoadedMods != null, @"FML did not finish loading ('Forge Mod Loader has successfully loaded N mods' is not in logs\latest.log).");
            Require(expectCoreDisabled || CatalogWritten(), "The Core never ticked at the title screen: it did not write lads-core-catalog.json during this run.");
            // Ionium in Mods (on by default since 1.9.12): the launcher switches OptiFine off, so Ionium must be the loaded renderer.
            if (Directory.EnumerateFiles(Path.Combine(directory, "mods"), "*.jar")
                .Any(p => FabricModMetadata.ReadForgeJar(p)?.Id == OptiFineInstaller.IoniumModId))
                Require(!forgeList.OptiFineTweaker && forgeList.IoniumTweaker,
                    @"Ionium is on, but its tweaker was not installed with OptiFine switched off (logs\latest.log).");
            else
                Require(forgeList.OptiFineTweaker && forgeList.OptiFine != null,
                    @"OptiFine was not loaded (no OptiFine tweaker and FML detection in logs\latest.log)" + (optiFineWarning != null ? ": " + optiFineWarning : "."));
            Require(forgeList.Errors.Count == 0, @"Mixin or coremod errors in logs\latest.log: " + string.Join(" | ", forgeList.Errors.Take(3)));
            if (!expectCoreDisabled && fastQuitPhase is not ("run" or "crash")) Require(!exitedOnItsOwn, @"The game exited on its own before the harness stopped it (see logs\latest.log).");
            string forgeText = $"Forge (logs\\latest.log): FML loaded {forgeList.LoadedMods?.ToString() ?? "no"} mods, title screen {(forgeTitleAt is { } at ? $"at {at.TotalSeconds:F1}s" : "not reached")}, "
                + $"OptiFine {(forgeList.OptiFineTweaker ? forgeList.OptiFine ?? "tweaker without FML detection" : "not loaded")}, {forgeList.Errors.Count} mixin or coremod errors";
            Console.WriteLine(forgeText);
            keyLines.Add(forgeText);
        }
        Require(modList.Parsed, modList.NotFound);
        // Fabric's N counts distinct ids (a library nested in several jars is listed under each).
        Require(!modList.Parsed || modList.Declared == modList.Distinct,
            $"{modList.Name} declared {modList.Declared} mods but the harness parsed {modList.Distinct} distinct ids; the loaded-mods parse is incomplete.");
        foreach (var absent in expectAbsent)
        {
            if (modList.Top.ContainsKey(absent)) failures.Add($"Expected absent, but {modList.Name} loaded {absent} as a top-level mod.");
            foreach (var nested in modList.Nested.Where(n => n.Id == absent)) failures.Add($"Expected absent, but {modList.Name} loaded {absent} nested in {nested.Parent}.");
        }
        foreach (var present in expectPresent)
            Require(modList.Top.ContainsKey(present), $"Expected present, but {modList.Name} did not load {present} as a top-level mod.");
        if (modList.Parsed)
        {
            string listText = $"{modList.Name} loaded list: declared {modList.Declared}, {modList.Top.Count} top-level, {modList.Nested.Count} nested entries, {modList.Distinct} distinct ids; "
                + $"absent as expected: [{string.Join(", ", expectAbsent.Where(i => !modList.Top.ContainsKey(i) && modList.Nested.All(n => n.Id != i)))}]; "
                + $"present as expected: [{string.Join(", ", expectPresent.Where(modList.Top.ContainsKey))}]";
            Console.WriteLine(listText);
            keyLines.Add(listText);
        }
        Require(!settingsVerification || settingsProbePassed, "Runtime settings write probe did not pass. Inspect production-smoke.log.");
        Require(!nativePortsVerification || requiredTitleProbes.All(passedMarkers.ContainsKey),
            "Required native title probes did not all pass: " + string.Join(", ", requiredTitleProbes.Where(m => !passedMarkers.ContainsKey(m))));
        Require(!renderScaleVerification || renderScaleProbePassed, "Render scale GPU/world probe did not pass. Inspect production-smoke.log.");
        Require(autoWorldVerification || !scripted || passedMarkers.ContainsKey("Lads qa script END:"), "The script did not finish with 0 failed (Lads qa script END:).");
        Require(!autoWorldVerification || requiredWorldProbes.All(passedMarkers.ContainsKey),
            "Required world probes did not all pass: " + string.Join(", ", requiredWorldProbes.Where(m => !passedMarkers.ContainsKey(m))));
        Require(!menuCaptureVerification || (passedMarkers.ContainsKey("Lads menu capture END:") && passedMarkers.ContainsKey("Lads mods view capture END:")),
            "The requested native menu and Installed mods frames were not both captured.");
        Require(!hudCaptureVerification || (passedMarkers.ContainsKey("Lads HUD capture END:") && passedMarkers.ContainsKey("Lads HUD editor probe END:")),
            "The requested HUD editor interaction checks and native frame capture did not complete.");
        Require(!bannerCaptureVerification || passedMarkers.ContainsKey("Lads kill banner capture END:"),
            "The requested Kill Banner frames were not all captured.");
        Require(!anim172CaptureVerification || passedMarkers.ContainsKey("Lads anim 1.7.2 capture END:"),
            "The requested 1.7.2 swing while using and damage tilt checks did not pass. Inspect production-smoke.log.");
        Require(!killStreakCaptureVerification || passedMarkers.ContainsKey("Lads kill streak capture END:"),
            "The requested kill streak capture did not pass. Inspect production-smoke.log.");
        Require(!oldAnimCaptureVerification || passedMarkers.ContainsKey("Lads 1.7 animations capture END:"),
            "The requested 1.7 Animations frames were not all captured.");
        Require(!zoomCaptureVerification || passedMarkers.ContainsKey("Lads zoom capture END:"),
            "The requested Lads Zoom capture did not pass. Inspect production-smoke.log.");
        Require(!soundsCaptureVerification || passedMarkers.ContainsKey("Lads sounds capture END:"),
            "The requested uploaded-sounds capture did not pass. Inspect production-smoke.log.");
        Require(!hypixelCaptureVerification || passedMarkers.ContainsKey("Lads hypixel capture END:"),
            "The requested Hypixel capture did not pass. Inspect production-smoke.log.");
        Require(!actionBarCaptureVerification || passedMarkers.ContainsKey("Lads action bar capture END:"),
            "The requested action bar capture did not pass. Inspect production-smoke.log.");
        Require(!world191CaptureVerification || passedMarkers.ContainsKey("Lads world191 capture END:"),
            "The requested Wavy Capes and TNT Timer capture did not pass. Inspect production-smoke.log.");
        Require(!f1914CaptureVerification || passedMarkers.ContainsKey("Lads f1914 capture END:"),
            "The requested 1.9.14 features capture did not pass. Inspect production-smoke.log.");
        Require(!p2pCaptureVerification || passedMarkers.ContainsKey("Lads p2p QA END:"), "The friends + P2P scenario did not pass (Lads p2p QA END: ..., 0 failed). Inspect production-smoke.log.");
        Require(Env("LADS_VERIFY_189_ONLY") != "p2p" || passedMarkers.ContainsKey("Lads p2p QA END:"), "The 1.8.9 friends + P2P scenario did not pass (Lads p2p QA END: ..., 0 failed).");
        Require(Env("LADS_VERIFY_189_ONLY") != "f1914" || passedMarkers.ContainsKey("Lads f1914 capture END:"),
            "The requested 1.9.14 features capture did not pass on 1.8.9. Inspect logs\\latest.log.");
        Require(!fixesCaptureVerification || passedMarkers.ContainsKey("Lads fixes capture END:"),
            "The requested 1.9.1 fixes capture did not pass. Inspect production-smoke.log.");
        Require(!dialogsCaptureVerification || passedMarkers.ContainsKey("Lads dialogs capture END:"),
            "The requested file dialogs capture did not pass. Inspect production-smoke.log.");
        Require(!particlesCaptureVerification || passedMarkers.ContainsKey("Lads particle core capture END:"),
            "The requested Particle Core capture did not pass. Inspect production-smoke.log.");
        Require(!skinLayersCaptureVerification || passedMarkers.ContainsKey("Lads skin layers capture END:"),
            "The requested 3D skin layers frames were not both captured.");
        Require(!sprintCaptureVerification || passedMarkers.ContainsKey("Lads sprint capture END:"),
            "The requested Toggle Sprint & Sneak capture did not pass. Inspect production-smoke.log.");
        Require(!hud170CaptureVerification || passedMarkers.ContainsKey("Lads HUD 1.7.0 capture END:"),
            "The requested 1.7.0 HUD capture did not pass. Inspect production-smoke.log.");
        Require(!hudFlickerCaptureVerification || passedMarkers.ContainsKey("Lads HUD flicker capture END:"),
            "The requested HUD flicker frames were not all captured. Inspect production-smoke.log.");
        Require(!uiCaptureVerification || passedMarkers.ContainsKey("Lads UI capture END:"),
            "The requested reset-question and Fullbright capture did not pass. Inspect production-smoke.log.");
        Require(!itemPhysicsCaptureVerification || passedMarkers.ContainsKey("Lads item physics capture END:"),
            "The requested Item Physics capture did not pass. Inspect production-smoke.log.");
        Require(!inventoryCaptureVerification || passedMarkers.ContainsKey("Lads inventory capture END:"),
            "The requested inventory capture did not pass. Inspect production-smoke.log.");
        Require(!itemsCaptureVerification || passedMarkers.ContainsKey("Lads items END:"), "The 1.9.1 items capture did not pass (Lads items END: ..., 0 failed).");
        Require(!titleCaptureVerification || passedMarkers.ContainsKey("Lads title capture END:") && passedMarkers.ContainsKey("Lads title More capture END:"),
            "The requested title and More frames were not both captured. Inspect production-smoke.log.");
        Require(!serverCaptureVerification || passedMarkers.ContainsKey("Lads server features capture END:"),
            "The requested multiplayer features capture did not pass. Inspect production-smoke.log.");
        Require(!f3FovCaptureVerification || capabilities.Forge || passedMarkers.ContainsKey("Lads F3/FOV capture END:"),
            "The requested Better F3 / Custom FOV capture did not pass. Inspect production-smoke.log.");
        Require(!hudInfoCaptureVerification || passedMarkers.ContainsKey("Lads HUD info capture END:"),
            "The requested food, tooltip and crosshair frames were not all captured. Inspect production-smoke.log.");
        Require(!raisedCaptureVerification || passedMarkers.ContainsKey("Lads raised capture END:"),
            "The requested Raised and paper doll capture did not pass. Inspect production-smoke.log.");
        Require(!hudLayoutCaptureVerification || passedMarkers.ContainsKey("Lads hud layout END:"),
            "The requested HUD layout capture did not pass. Inspect production-smoke.log.");
        Require(!mouseTweaksCaptureVerification || passedMarkers.ContainsKey("Lads mouse tweaks capture END:"),
            "The requested Lads Mouse Tweaks capture did not pass. Inspect production-smoke.log.");
        Require(!resolutionCaptureVerification || passedMarkers.ContainsKey("Lads resolution capture END:"),
            "The requested Better Resolution capture did not pass. Inspect production-smoke.log.");
        Require(!lightsCaptureVerification || passedMarkers.ContainsKey("Lads dynamic lights capture END:"),
            "The requested Dynamic Lights capture did not pass. Inspect production-smoke.log.");
        Require(!asyncStressVerification || passedMarkers.ContainsKey("Lads async stress probe END:"),
            "The requested Async stress probe did not pass. Inspect production-smoke.log.");
        Require(!appleSkinSyncVerification || passedMarkers.ContainsKey("Lads AppleSkin sync capture END:"),
            "The requested AppleSkin server payload capture did not pass. Inspect production-smoke.log.");
        Require(!render185Verification || passedMarkers.ContainsKey("Lads render 1.8.5 capture END:"),
            "The requested 1.8.5 render capture did not pass. Inspect production-smoke.log.");
    }
}
catch (Exception e) // every failure after the trip-wire snapshot still reaches FinishAsync (trip-wire after, evidence)
{
    Console.WriteLine(e);
    failures.Add($"{e.GetType().Name}: {e.Message}");
}
finally
{
    if (process != null && IsRunning(process))
    {
        if ((autoWorldVerification || welcomeVerification) && !capabilities.Forge)
        {
            QaProgressWrite(true);
            await LockFiles.WriteAtomicallyAsync(stopRequest, Encoding.UTF8.GetBytes("Gracefully stop this isolated QA game."));
            using var exitTimeout = new CancellationTokenSource(TimeSpan.FromSeconds(15));
            try { await process.WaitForExitAsync(exitTimeout.Token); }
            catch (OperationCanceledException) { Console.WriteLine("QA graceful shutdown timed out; stopping only the QA process."); }
        }
        if (!process.HasExited)
        {
            Console.WriteLine(expectCoreDisabled ? "Stopping the QA game with Kill: LadsCore is disabled, so this process has no graceful-stop hook."
                : capabilities.Forge ? "Stopping the QA game with Kill: the 1.8.9 Core has no graceful-stop hook (its self-test saves and leaves its QA world first)."
                : "Stopping only the QA process (Kill).");
            process.Kill(entireProcessTree: true);
        }
    }
    // After Kill too: the parameterless wait drains the redirected output before the log closes (bounded first, in case Kill failed).
    if (process != null && HasStarted(process) && process.WaitForExit(60_000)) process.WaitForExit();
    qaSlot?.Dispose(); // the game is gone: its slot is free for the next one
    if (autoWorldVerification && QaServer.World != null && process != null && HasStarted(process)) await QaServer.ReleaseAsync();
}

// This independent addon belongs only to the opt-in compatibility probe.
if (Env("LADS_VERIFY_V133") == "1" && (process == null || !IsRunning(process)))
    File.Delete(Path.Combine(directory,"mods","lads-jade-addon-qa.jar"));

// Exit path: GameSession removes the running marker and reconciles the fallback server list, then signals here.
if (process != null && HasStarted(process))
{
    CopyIfExists(Path.Combine(directory, "options.txt"), Path.Combine(evidence, "options-after-game.txt"));
    if (optionsSync == "1") GameOptionsService.SyncFromInstance(Path.Combine(directory, "options.txt"), sharedOptions, version, controlsOnly: lunarOptions != null);
    CopyIfExists(sharedOptions, Path.Combine(evidence, "shared-options-after.txt"));
    bool handled = await Task.WhenAny(exitHandled.Task, Task.Delay(TimeSpan.FromSeconds(30))) == exitHandled.Task;
    if (!handled) failures.Add("GameSession's exit handler did not finish within 30 s (running marker removal and fallback server-list reconcile).");
    bool markerGone = !File.Exists(RunningGameMarker.PathFor(directory));
    if (!markerGone) failures.Add("The running marker was not removed after the game exited.");
    bool fallback = File.Exists(Path.Combine(directory, SharedContentService.ServersBaseFileName));
    string exitText = $"Exit path: handler {(handled ? "finished" : "TIMED OUT")}; running marker {(markerGone ? "removed" : "STILL PRESENT")}; "
        + (fallback ? $"fallback server-list copy ({(capabilities.Forge ? "the 1.8.9 Core does not read the shared list" : "LadsCore disabled")}) {(handled ? "passed to GameSession's reconcile into the shared servers.dat" : "NOT reconciled")}"
            : "no fallback server-list copy (LadsCore reads the shared servers.dat)")
        + string.Concat(sessionMessages.Select(m => "\n  session: " + m));
    Console.WriteLine(exitText);
    summary.Add(exitText);
}
lock (logGate) { log?.Dispose(); log = null; }
if (File.Exists(logPath)) File.Copy(logPath, Path.Combine(evidence, $"production-smoke-{scenario}.log"), overwrite: true);
if (capabilities.Forge) CopyIfExists(gameLog, Path.Combine(evidence, $"latest-{scenario}.log"));
// Catalog parity with 26.3: informational, or a failure with LADS_VERIFY_PARITY=1 (the release gate).
// 1.8.9's first-release scope is deliberately smaller (artifacts\1.4.0\PLAN-1.4.0.md): there it is only reported.
bool parityGate = Env("LADS_VERIFY_PARITY") == "1" && !capabilities.Forge;
if (!expectCoreDisabled && process != null && HasStarted(process))
{
    var parityLines = new List<string>();
    // 26.3 is the reference itself; the others compare with the newest 26.3 catalog a run left in this worktree.
    string? referencePath = version == "26.3" ? null : new[] {
            Path.Combine(verificationRoot, "26.3-title", "lads-core-catalog.json"),
            Path.Combine(verificationRoot, "26.3", "lads-core-catalog.json")
        }.FirstOrDefault(File.Exists);

    if (referencePath == null)
    {
        parityLines.Add(version == "26.3" ? "Lads catalog parity: 26.3 is the reference version." : $"Lads catalog parity: skipped on {version} (no 26.3 reference catalog: run 26.3 in this worktree first).");
        if (parityGate && version != "26.3") failures.Add(parityLines[^1]);
    }
    else
    {
        const string refVer = "26.3";
        if (capabilities.Forge)
            parityLines.Add($"Lads catalog parity: report only on {version}, whose first-release scope is deliberately smaller than {refVer}'s; LADS_VERIFY_PARITY does not apply.");
        try
        {
            var reference = CatalogSupport(referencePath);
            var current = CatalogSupport(Path.Combine(directory, "lads-core-catalog.json"));
            var builtIn = reference.Where(module => module.Value.Support == "builtIn").Select(module => module.Key).ToList();
            // Equivalent: built in, or an upstream mod this pack installs behind the module's Lads card.
            var missing = builtIn.Where(name => !current.TryGetValue(name, out var here) || !(here.Support == "builtIn" || here.Support == "external" && here.Label == "Installed mod"))
                .Select(name => current.TryGetValue(name, out var here) ? $"{name} ({here.Support}{(here.Support == "external" ? ": " + here.Label : "")})" : $"{name} (absent)").ToList();
            parityLines.Add($"Lads catalog parity END: {builtIn.Count} checks, {missing.Count} missing");
            if (missing.Count > 0)
            {
                parityLines.Add($"Lads catalog parity: built in on {refVer} but neither built in nor an installed external mod on {version}: {string.Join(", ", missing)}");
                if (parityGate) failures.Add($"LADS_VERIFY_PARITY=1: {missing.Count} of {builtIn.Count} modules built in on {refVer} are missing on {version}.");
            }
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException or JsonException or InvalidOperationException or KeyNotFoundException or NullReferenceException)
        {
            parityLines.Add($"Lads catalog parity FAILED: {e.GetType().Name}: {e.Message}");
            if (parityGate) failures.Add(parityLines[^1]);
        }
    }
    foreach (var line in parityLines) { Console.WriteLine(line); keyLines.Add(line); }
}
// Readable evidence: versions keep their "+" instead of +.
var evidenceJson = new JsonSerializerOptions { WriteIndented = true, Encoder = System.Text.Encodings.Web.JavaScriptEncoder.UnsafeRelaxedJsonEscaping };
if (modList.Top.Count > 0)
    await File.WriteAllTextAsync(Path.Combine(evidence, "loaded-mods.json"), new JsonObject
    {
        ["declared"] = modList.Declared,
        ["distinct"] = modList.Distinct,
        ["topLevel"] = new JsonObject(modList.Top.OrderBy(p => p.Key, StringComparer.Ordinal).Select(p => KeyValuePair.Create(p.Key, (JsonNode?)p.Value))),
        ["nested"] = new JsonArray(modList.Nested.Select(n => (JsonNode?)new JsonObject { ["id"] = n.Id, ["version"] = n.Version, ["parent"] = n.Parent }).ToArray())
    }.ToJsonString(evidenceJson));
foreach (var (source, node) in inventorySnapshots)
    await File.WriteAllTextAsync(Path.Combine(evidence, $"mods-inventory-snapshot-{source}.json"), node.ToJsonString(evidenceJson));
string screenshots = Path.Combine(directory, "screenshots");
if (Directory.Exists(screenshots))
    foreach (var png in new DirectoryInfo(screenshots).EnumerateFiles().Where(f => f.Extension is ".png" or ".csv" && f.LastWriteTimeUtc >= runStartUtc))
    {
        Directory.CreateDirectory(Path.Combine(evidence, "screenshots"));
        png.CopyTo(Path.Combine(evidence, "screenshots", png.Name), overwrite: true);
    }
CopyIfExists(Path.Combine(directory, ModPreferences.FileName), Path.Combine(evidence, "lads-mod-state.after.json"));
string sandboxAfter = Snapshot(sharedRoot);
await File.WriteAllTextAsync(Path.Combine(evidence, "sandbox-after.txt"), sandboxAfter);
if (LinkedOutside(directory, sharedRoot) is { } linkedAfter) failures.Add($"SANDBOX: after the run {linkedAfter}.");
string loadedText = $"{modList.Name} loaded {modList.Top.Count} top-level mods (declared {modList.Declared})"
    + (expectAbsent.Count > 0 ? $", none of [{string.Join(", ", expectAbsent)}]" : "")
    + (expectPresent.Count > 0 ? $", including [{string.Join(", ", expectPresent)}]" : "");
string coreText = forgeList != null
    ? $"core initialized, {(forgeList.IoniumTweaker ? "Ionium (OptiFine off)" : "OptiFine " + (forgeList.OptiFine ?? "(missing)"))} loaded next to it, no mixin or coremod errors in logs\\latest.log"
        + (autoWorldVerification ? " and the Core's 1.8.9 self-test ended with 0 failed" : "")
    : capabilities.Minimal ? $"core initialized{(autoWorldVerification ? ", QA world loaded and photographed" : "")}{(scripted ? ", probe script finished with 0 failed" : "")}"
    : $"core initialized, {string.Join(", ", requiredCore.Select(m => m.TrimEnd(':')))} and the title inventory snapshot passed";
string passLine = expectCoreDisabled
    ? $"PRODUCTION SMOKE PASS (LadsCore disabled): correct version, native window observed, {loadedText}; stopped with Kill because no LadsCore hooks exist. Online sign-in is not exercised."
    : requestedFeaturesOnly
        ? $"PRODUCTION SMOKE PASS (requested-features only; the broader 26.x suites were not run): correct version, {coreText}, native window observed, {loadedText}. Online sign-in is not exercised."
        : $"PRODUCTION SMOKE PASS: correct version, {coreText}, native window observed, {loadedText}. Online sign-in is not exercised.";
if (excludedMods.Count > 0) passLine = passLine.Replace("PRODUCTION SMOKE PASS", $"PRODUCTION SMOKE PASS (QA pack without {string.Join(", ", excludedMods)}, not the production pack)");
return await FinishAsync(passLine, keyLines);

async Task<int> FinishAsync(string passLine, IReadOnlyList<string> logLines)
{
    string tripAfter = Snapshot(realMinecraft);
    await File.WriteAllTextAsync(Path.Combine(evidence, "tripwire-after.txt"), tripAfter);
    if (tripAfter != tripBefore)
    {
        var before = tripBefore.Split('\n').ToHashSet();
        var after = tripAfter.Split('\n').ToHashSet();
        // The owner plays on this PC while QA runs: its own servers.dat, screenshots and new worlds trip the wire. A change is a failure only with
        // LADS_VERIFY_TRIPWIRE=strict (run it while the owner is away); otherwise it is reported as a warning (the sandbox env and link checks still apply).
        string change = "the real %APPDATA%\\.minecraft changed during this run: "
            + string.Join("; ", before.Except(after).Select(l => "- " + l).Concat(after.Except(before).Select(l => "+ " + l)));
        if (Env("LADS_VERIFY_TRIPWIRE") == "strict") failures.Add("TRIP-WIRE: " + change);
        else { Console.WriteLine("TRIP-WIRE WARNING (not a failure; the owner may be playing; LADS_VERIFY_TRIPWIRE=strict makes it one): " + change); summary.Add("TRIP-WIRE WARNING: " + change); }
    }
    else Console.WriteLine($"Trip-wire: {realMinecraft} unchanged (top-level entries, servers.dat SHA-256, saves/resourcepacks/shaderpacks entries).");
    string verdict = failures.Count == 0 ? passLine : "FAIL: " + string.Join(" | ", failures);
    summary.Add("Finished: " + DateTime.Now.ToString("O"));
    summary.Add("Result: " + verdict);
    summary.Add("Key log lines:");
    summary.AddRange(logLines.Select(l => "  " + (l.Length > 400 ? l[..400] + "..." : l)));
    summary.Add("Evidence files:");
    summary.AddRange(Directory.EnumerateFiles(evidence, "*", SearchOption.AllDirectories).Order(StringComparer.OrdinalIgnoreCase)
        .Select(f => $"  {Path.GetRelativePath(evidence, f)} ({new FileInfo(f).Length} bytes)"));
    await File.WriteAllLinesAsync(Path.Combine(evidence, "summary.txt"), summary);
    // The running RESULTS.md: one section per run, the same text as summary.txt (command, env, result, key lines, files).
    string results = Path.Combine(root, "artifacts", "verification-1.2.3", "RESULTS.md");
    try
    {
        if (!File.Exists(results))
            await File.WriteAllTextAsync(results, "# 1.2.3 verification results\n\nOne section per harness run, appended by TheLadsLauncher.Verification. "
                + "Evidence folders are relative to artifacts/verification-1.2.3.\n");
        await File.AppendAllTextAsync(results, $"\n## {scenario}: {Path.GetRelativePath(Path.GetDirectoryName(results)!, evidence).Replace('\\', '/')}\n\n"
            + $"**{(failures.Count == 0 ? "PASS" : "FAIL")}**\n\n```text\n{string.Join("\n", summary)}\n```\n");
    }
    catch (IOException e) { Console.WriteLine($"RESULTS.md was not updated ({e.Message}); the same text is in summary.txt."); }
    Console.WriteLine(failures.Count == 0 ? passLine
        : (setMods ? "MODS SET FAIL" : showMods ? "MODS SHOW FAIL" : "PRODUCTION SMOKE FAIL") + ":\n  " + string.Join("\n  ", failures));
    Console.WriteLine("Evidence: " + evidence);
    return failures.Count == 0 ? 0 : 1;
}

static string? Env(string name) => Environment.GetEnvironmentVariable(name) is { Length: > 0 } value ? value.Trim() : null;

static List<string> Ids(string? value) => (value ?? "").Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries).Distinct().ToList();

// ", 0 failed" never matches "10 failed" or "1 failed"; every END format ("N passed, 0 failed", "N checks passed, 0 failed", "N passed, M skipped, 0 failed") has it.
static bool Passed(string line) => line.Contains(", 0 failed", StringComparison.Ordinal);

static string Clean(string line)
{
    int start = line.IndexOf("<![CDATA[", StringComparison.Ordinal);
    string text = start >= 0 ? line[(start + 9)..] : line.Trim();
    int end = text.IndexOf("]]>", StringComparison.Ordinal);
    return end >= 0 ? text[..end] : text;
}

static bool IsRunning(Process process) => HasStarted(process) && !process.HasExited;

static bool HasStarted(Process process)
{
    try { _ = process.Id; return true; }
    catch (InvalidOperationException) { return false; }
}

static void RequireInside(string path, string parent, string what)
{
    string real = SafeFileOps.GetFinalPath(path), realParent = SafeFileOps.GetFinalPath(parent);
    if (!SafeFileOps.IsSameOrInside(real, realParent) || SafeFileOps.PathsEqual(real, realParent))
        throw new ArgumentException($"{what} '{path}' resolves to '{real}', which is not inside '{realParent}'. QA only uses folders under artifacts\\verification.");
}

static void CopyIfExists(string source, string destination)
{
    if (File.Exists(source)) File.Copy(source, destination, overwrite: true);
}

// A shared folder of the game folder that links outside the sandbox shared root: "saves -> <target>", or null when none does.
static string? LinkedOutside(string gameDirectory, string sharedRoot)
{
    var root = SafeFileOps.GetFinalPath(sharedRoot);
    var links = SharedContentService.SharedFolders.Select(folder => Path.Combine(gameDirectory, folder)).Where(SafeFileOps.IsLink)
        .Where(link => SafeFileOps.GetLinkTarget(link) is not { } target || !SafeFileOps.IsSameOrInside(SafeFileOps.GetFinalPath(target), root))
        .Select(link => $"{Path.GetFileName(link)} -> {SafeFileOps.GetLinkTarget(link) ?? "?"}").ToList();
    return links.Count == 0 ? null : $"the QA game folder links outside the shared sandbox '{sharedRoot}': {string.Join(", ", links)}";
}

// Read-only listing: top-level names, sizes and mtimes; servers.dat SHA-256; saves/resourcepacks/shaderpacks entry names and mtimes.
static string Snapshot(string folder)
{
    var top = new DirectoryInfo(folder);
    if (!top.Exists) return $"{folder}\tabsent\n";
    var lines = new List<string> { "root\t" + folder };
    static string Size(FileSystemInfo entry) => entry is FileInfo file ? file.Length.ToString() : "dir";
    foreach (var entry in top.EnumerateFileSystemInfos().OrderBy(e => e.Name, StringComparer.OrdinalIgnoreCase))
        lines.Add($"top\t{entry.Name}\t{Size(entry)}\t{entry.LastWriteTimeUtc:O}{(entry.LinkTarget != null ? "\tlink -> " + entry.LinkTarget : "")}");
    string servers = Path.Combine(folder, "servers.dat");
    lines.Add("servers.dat\t" + (File.Exists(servers) ? SafeFileOps.Sha256(servers) : "absent"));
    foreach (var name in new[] { "saves", "resourcepacks", "shaderpacks" })
    {
        var sub = new DirectoryInfo(Path.Combine(folder, name));
        if (!sub.Exists) { lines.Add(name + "\tabsent"); continue; }
        foreach (var entry in sub.EnumerateFileSystemInfos().OrderBy(e => e.Name, StringComparer.OrdinalIgnoreCase))
            lines.Add($"{name}\t{entry.Name}\t{Size(entry)}\t{entry.LastWriteTimeUtc:O}");
    }
    return string.Join("\n", lines) + "\n";
}

// Each module's catalog support ("builtIn", "external", "pending", "unavailable") and label, by module name.
static Dictionary<string, (string Support, string Label)> CatalogSupport(string file) =>
    JsonNode.Parse(File.ReadAllText(file))!["modules"]!.AsArray().Select(module => module!.AsObject())
        .ToDictionary(module => module["name"]!.GetValue<string>(), module => (module["support"]!.GetValue<string>(), module["label"]?.GetValue<string>() ?? ""), StringComparer.Ordinal);

static string ModsListing(string gameDirectory)
{
    var mods = new DirectoryInfo(Path.Combine(gameDirectory, "mods"));
    if (!mods.Exists) return "mods folder absent\n";
    var text = new StringBuilder();
    foreach (var file in mods.EnumerateFiles().OrderBy(f => f.Name, StringComparer.OrdinalIgnoreCase))
        text.Append($"{file.Name}\t{file.Length}\t{SafeFileOps.Sha256(file.FullName)}\n");
    return text.ToString();
}

static string InventoryTable(ModInventory inventory)
{
    var text = new StringBuilder($"Inventory {inventory.MinecraftVersion} for {inventory.GameDirectory}: {ModInventoryView.CountsText(inventory.Counts)}\n")
        .Append("id\townership\tstatus\tenabledOnDisk\trequested\tfileName\n");
    void Row(ModInventoryEntry entry, int depth)
    {
        text.Append($"{new string(' ', depth * 2)}{entry.Id}\t{entry.Ownership}\t{entry.Status}\t{entry.EnabledOnDisk}\t{entry.RequestedEnabled}\t{entry.FileName ?? "-"}\n");
        foreach (var child in entry.Children) Row(child, depth + 1);
    }
    foreach (var entry in inventory.Entries) Row(entry, 0);
    return text.ToString();
}

/// <summary>What LadsCore can verify on each version: the markers each run requires and the probes an env flag may ask for.
/// 1.21.x gains entries as the 1.3.5 units port features; the 26.x lists are the ones every 26.x run already required.
/// <see cref="Forge"/>: 1.8.9, whose Core is a Forge mod read from logs\latest.log with only its own self-test as a world probe.</summary>
sealed record QaCapabilities(bool SharedCreate, bool RenderScale, bool Welcome, bool Version133, bool Version134, bool Replay,
    bool RequestedFeatures, string[] TitleProbes, string[] WorldProbes)
{
    public static readonly string[] Supported = ["1.8.9", "1.20.1", "1.21.1", "1.21.11", "26.3", "26.4", "26.4.1"];

    public bool Forge { get; init; }
    /// <summary>1.20.1 and 1.21.1: Fabric Cores with QaProbe (title, QA world, script, screenshots), none of the 26.x probes, snapshots or shared-content reports.</summary>
    public bool Minimal { get; init; }
    /// <summary>The Kill Banner skins exist in the Fabric Cores (1.21.x and 26.x), not on 1.8.9.</summary>
    public bool KillBanner { get; init; }

    public static QaCapabilities For(string version) => version is "1.20.1" or "1.21.1"
        ? new(false, false, false, false, false, false, false, [], ["Lads world capture END:"]) { Minimal = true }
        : version is "26.3" or "26.4" or "26.4.1" or "1.21.11" // 26.4 (default since 12-09) & 1.21.11 (ported from 26.x): same probes (Vulkan on 26.x only)
        ? new(true, true, true, true, GraphicsRenderer.SupportsVulkan(version), true, true,
            ["Lads raised title probe END:", "Lads native reconnect probe END:", "Lads background policy probe END:", "Lads native SignalLoss probe END:", "Lads narrator probe END:"],
            ["Lads native feature probe END:", "Lads food probe END:",
                "Lads paper doll probe END:", "Lads render scale probe END:", "Lads world capture END:",
                "Lads durability tooltip probe END:", "Lads tab tweaks probe END:", "Lads clumps server probe END:", "Lads native screenshots probe END:", "Lads native crosshair probe END:",
                "Lads shared content probe END:"]) { KillBanner = true }
        // 1.8.9 (Forge): the C1 Core self-test (menu key, pause-menu button, bridge in its own QA world, launcher catalog) is its one probe.
        : GameVersionPolicy.UsesForge(version)
            ? new(false, false, false, false, false, false, false, [], ["Lads 1.8.9 core probe END:"]) { Forge = true }
        : throw new ArgumentException($"Unsupported version {version}.");
}

/// <summary>The mods a loader reported loading, from the game's log lines.</summary>
abstract class LoadedModList
{
    public abstract string Name { get; }
    /// <summary>The failure when the list never appeared.</summary>
    public abstract string NotFound { get; }
    public int? Declared { get; protected set; }
    public bool Parsed { get; protected set; }
    public Dictionary<string, string> Top { get; } = new(StringComparer.Ordinal);
    public List<(string Id, string Version, string Parent)> Nested { get; } = new();
    public int Distinct => Top.Keys.Union(Nested.Select(n => n.Id)).Count();

    /// <summary>True when the line was part of the list (its first line or an entry) and needs no other reading.</summary>
    public abstract bool Feed(string line);
}

/// <summary>Forge 1.8.9's FML lines in logs\latest.log: "has identified N mods to load", the mod ids in "Attempting connection
/// with missing mods [mcp, FML, Forge, theladscore] at CLIENT" (every loaded mod, FML's wording), "has successfully loaded N
/// mods" (the title screen is next), OptiFine's tweaker and FML's detection of it, and mixin or coremod errors. Versions come
/// from the integrated server's "Client attempting to join with N mods : id@version,..." when a world is opened.</summary>
sealed class ForgeModList : LoadedModList
{
    private static readonly Regex Identified = new(@"Forge Mod Loader has identified (\d+) mods to load");
    private static readonly Regex Loaded = new(@"Forge Mod Loader has successfully loaded (\d+) mods");
    private static readonly Regex List = new(@"Attempting connection with missing mods \[([^\]]*)\] at CLIENT");
    private static readonly Regex Versions = new(@"attempting to join with \d+ mods : (.*)$");
    private static readonly Regex Tweaker = new(@"Loading tweaker optifine\.OptiFineForgeTweaker from (\S+)");
    private static readonly Regex Detected = new(@"Forge Mod Loader has detected optifine (\S+),");
    private static readonly Regex Error = new(@"InvalidMixinException|MixinApplyError|MixinTransformerError|Mixin apply failed|Critical injection failure|InjectionError|MixinPrepareError"
        + @"|/(?:ERROR|FATAL)\]: .*(?:[Mm]ixin|[Cc]oremod|TheLadsCore|theladscore|Lads )|Failed to load coremod|has failed to load correctly");

    public override string Name => "Forge";
    public override string NotFound => @"FML's mod list ('Attempting connection with missing mods [...] at CLIENT') was not found in logs\latest.log.";
    /// <summary>N of "has successfully loaded N mods": FML finished and the title screen follows.</summary>
    public int? LoadedMods { get; private set; }
    public bool OptiFineTweaker { get; private set; }
    /// <summary>Ionium's tweaker was installed (it is not an FML mod, so it is not in the mod list).</summary>
    public bool IoniumTweaker { get; private set; }
    /// <summary>The OptiFine FML detected ("OptiFine_1.8.9_HD_U_M5"), or null.</summary>
    public string? OptiFine { get; private set; }
    public List<string> Errors { get; } = new();

    public override bool Feed(string line)
    {
        if (Identified.Match(line) is { Success: true } identified) Declared = int.Parse(identified.Groups[1].Value);
        else if (Loaded.Match(line) is { Success: true } loaded) LoadedMods = int.Parse(loaded.Groups[1].Value);
        else if (Tweaker.IsMatch(line)) OptiFineTweaker = true;
        else if (line.Contains("Installing tweaker org.taumc.ionium.launch.IoniumTweaker", StringComparison.Ordinal)) IoniumTweaker = true;
        else if (Detected.Match(line) is { Success: true } detected) OptiFine = detected.Groups[1].Value;
        // Mixin 0.8 names a config without "minVersion" at ERROR level. Without Essential, Resourcify logs
        // "Mixin apply failed ... OptifineGuiOFMixin" (harmless optional mixin; Resourcify functions normally).
        else if (Error.IsMatch(line) && !line.Contains("does not specify \"minVersion\"", StringComparison.Ordinal)
            && !line.Contains("OptifineGuiOFMixin", StringComparison.Ordinal)
            && !line.Contains("OptifineGuiShadersAccessor", StringComparison.Ordinal)) Errors.Add(line.Trim());
        else if (Versions.Match(line) is { Success: true } versions)
            foreach (var part in versions.Groups[1].Value.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries))
                if (part.Split('@') is [var id, var version] && Top.ContainsKey(id)) Top[id] = version;
        if (Parsed || List.Match(line) is not { Success: true } list) return false;
        foreach (var id in list.Groups[1].Value.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)) Top.TryAdd(id, "");
        Parsed = Top.Count > 0;
        return Parsed;
    }
}

/// <summary>Fabric's "Loading N mods:" block: top-level jars and the jar-in-jar mods under them. N counts distinct ids
/// (a library nested in several jars is listed under each). Nesting is 3 characters for the first level, then 5 per level.</summary>
sealed class FabricModList : LoadedModList
{
    private static readonly Regex Start = new(@"Loading (\d+) mods:\s*$");
    private static readonly Regex Entry = new(@"^\t(?<indent>[ |]*)(?:- |[|\\]-- )(?<id>[^\s\]]+)(?: (?<version>.*?))?(?:\]\]>.*)?$");
    private readonly List<string> stack = new();
    private bool inList;

    public override string Name => "Fabric";
    public override string NotFound => "Fabric's 'Loading N mods:' list was not found in the game output.";

    /// <summary>True when the line was part of the block (its first line or an entry).</summary>
    public override bool Feed(string line)
    {
        if (inList)
        {
            var entry = Entry.Match(line);
            if (!entry.Success)
            {
                inList = false;
                Parsed = Top.Count > 0;
                return false;
            }
            int indent = entry.Groups["indent"].Length, depth = indent == 0 ? 0 : (indent + 2) / 5;
            string id = entry.Groups["id"].Value, version = entry.Groups["version"].Value;
            if (stack.Count > depth) stack.RemoveRange(depth, stack.Count - depth);
            if (depth == 0) Top.TryAdd(id, version);
            else Nested.Add((id, version, stack.Count > 0 ? stack[^1] : "?"));
            stack.Add(id);
            if (line.Contains("]]>", StringComparison.Ordinal)) { inList = false; Parsed = true; }
            return true;
        }
        if (Parsed || Start.Match(line) is not { Success: true } start) return false;
        Declared = int.Parse(start.Groups[1].Value);
        inList = true;
        return true;
    }
}
