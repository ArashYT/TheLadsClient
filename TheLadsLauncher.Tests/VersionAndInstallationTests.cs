using System.IO.Compression;
using System.Text.Json;
using TheLadsLauncher.Models;
using TheLadsLauncher.Services;
using Xunit;

namespace TheLadsLauncher.Tests;

public class VersionAndInstallationTests
{
    [Theory]
    [InlineData("1.20.1", "0.19.5", 17)]
    [InlineData("26.3", "0.19.5", 25)]
    [InlineData("26.4", "0.20.1", 25)]
    public void ExactVersionAndJavaRequirements(string version, string loader, int java)
    {
        var profile = new LauncherProfile { MinecraftVersion = version, FabricVersion = loader };
        Assert.Equal($"fabric-loader-{loader}-{version}", GameVersionPolicy.ResolveVersionId(profile));
        Assert.Equal(java, GameVersionPolicy.GetRequiredJavaMajor(version));
        profile.FabricVersion = $"fabric-loader-{loader}-1.21.1";
        Assert.Throws<ArgumentException>(() => GameVersionPolicy.ResolveVersionId(profile));
    }

    [Theory]
    [InlineData("../26.2")]
    [InlineData("26.2/other")]
    [InlineData("latest.release")]
    [InlineData("")]
    public void InvalidVersionCannotBecomeAnInstallPath(string version) =>
        Assert.Throws<ArgumentException>(() => GameVersionPolicy.ResolveVersionId(new LauncherProfile { MinecraftVersion = version }));

    [Fact]
    public void MissingRequestedProfileIsAddedWithoutReplacingSavedWorldLocations()
    {
        using var dir = new TestDirectory();
        string oldGame = Path.Combine(dir.Path, "existing-worlds");
        var saved = new { ActiveProfileId = "custom", Profiles = new[] {
            new LauncherProfile { Id = "custom", Name = "My world", MinecraftVersion = "1.21.11", FabricVersion = "0.16.9", JavaMajorVersion = 21, CustomGameDir = oldGame }
        }};
        File.WriteAllText(Path.Combine(dir.Path, "profiles.json"), JsonSerializer.Serialize(saved));
        var service = new ProfileService(new PathService(dir.Path), new SharedContentService(Path.Combine(dir.Path, "global")));
        Assert.Equal("custom", service.GetActiveProfile().Id);
        Assert.Equal(oldGame, service.GetProfile("custom")!.CustomGameDir);
        Assert.Contains(service.GetProfiles(), p => p.MinecraftVersion == "1.21.11" && p.JavaMajorVersion == 21);
        Assert.DoesNotContain(service.GetProfiles(), p => p.MinecraftVersion == "26.2"); // the built-in 26.2 entry is retired
    }

    [Fact]
    public void BuiltIn262ProfileIsNotListedAndARetired12111OneComesBack()
    {
        using var dir = new TestDirectory();
        var saved = new[] {
            new LauncherProfile { Id = "26.2", Name = "The Lads Client 26.2", MinecraftVersion = "26.2", FabricVersion = "0.19.5", JavaMajorVersion = 25 },
            new LauncherProfile { Id = "1.21.11", Name = "The Lads Client 1.21.11 (Legacy)", MinecraftVersion = "1.21.11", FabricVersion = "0.19.5", JavaMajorVersion = 21 },
            new LauncherProfile { Id = "26.3", MinecraftVersion = "26.3", FabricVersion = "0.19.5", JavaMajorVersion = 25 },
        };
        // As 1.13.24 - 1.16 saved it: the 1.21.11 entry already sits in the dropped list.
        File.WriteAllText(Path.Combine(dir.Path, "profiles.json"),
            JsonSerializer.Serialize(new { ActiveProfileId = "26.2", Profiles = new[] { saved[0], saved[2] }, DroppedProfiles = new[] { saved[1] } }));
        var paths = new PathService(dir.Path);
        string gameFolder = paths.GetProfileDirectory(saved[1]);
        Directory.CreateDirectory(gameFolder);
        File.WriteAllText(Path.Combine(gameFolder, "options.txt"), "fov:0.5\n");

        var service = new ProfileService(paths, new SharedContentService(Path.Combine(dir.Path, "global")));
        Assert.DoesNotContain(service.GetProfiles(), p => p.MinecraftVersion == "26.2");
        Assert.Equal("The Lads Client 1.21.11", service.GetProfile("1.21.11")!.Name);
        Assert.Equal(GameVersionPolicy.DefaultMinecraftVersion, service.GetActiveProfile().Id);
        Assert.Equal("fov:0.5\n", File.ReadAllText(Path.Combine(gameFolder, "options.txt"))); // the game folder is left alone
        // Kept in profiles.json's dropped list, not deleted, and not brought back by a second start.
        using var json = JsonDocument.Parse(File.ReadAllText(Path.Combine(dir.Path, "profiles.json")));
        Assert.Equal(1, json.RootElement.GetProperty("DroppedProfiles").GetArrayLength());
        var again = new ProfileService(paths, new SharedContentService(Path.Combine(dir.Path, "global")));
        Assert.DoesNotContain(again.GetProfiles(), p => p.MinecraftVersion == "26.2");
        Assert.Single(again.GetProfiles(), p => p.MinecraftVersion == "1.21.11");
        Assert.Equal(1, JsonDocument.Parse(File.ReadAllText(Path.Combine(dir.Path, "profiles.json"))).RootElement.GetProperty("DroppedProfiles").GetArrayLength());
    }

    [Fact]
    public void FreshInstallHasNoBuiltInProfilesFor262And12111()
    {
        using var dir = new TestDirectory();
        var service = new ProfileService(new PathService(dir.Path), new SharedContentService(Path.Combine(dir.Path, "global")));
        Assert.Equal(ProfileTools.PlayableVersions, service.GetProfiles().Select(p => p.MinecraftVersion).ToArray());
        Assert.Equal(GameVersionPolicy.DefaultMinecraftVersion, service.GetActiveProfile().Id);
        Assert.Contains("(Primary)", service.GetActiveProfile().Name);
    }

    [Fact]
    public void ExistingUserOn263Keeps263ActiveWhen264IsAdded()
    {
        using var dir = new TestDirectory();
        var saved = new[] {
            new LauncherProfile { Id = "26.3", Name = "The Lads Client 26.3 (Primary)", MinecraftVersion = "26.3", FabricVersion = "0.19.5", JavaMajorVersion = 25 },
            new LauncherProfile { Id = "1.20.1", Name = "The Lads Client 1.20.1", MinecraftVersion = "1.20.1", FabricVersion = "0.19.5", JavaMajorVersion = 17 }
        };
        File.WriteAllText(Path.Combine(dir.Path, "profiles.json"), JsonSerializer.Serialize(new { ActiveProfileId = "26.3", Profiles = saved }));
        var service = new ProfileService(new PathService(dir.Path), new SharedContentService(Path.Combine(dir.Path, "global")));
        Assert.Equal("26.3", service.GetActiveProfile().Id);
        var p264 = Assert.Single(service.GetProfiles(), p => p.MinecraftVersion == "26.4");
        Assert.Equal("0.20.1", p264.FabricVersion);
        if (GameVersionPolicy.DefaultMinecraftVersion == "26.4")
        {
            Assert.Equal("The Lads Client 26.3", service.GetProfile("26.3")!.Name);
            Assert.Equal("The Lads Client 26.4 (Primary)", p264.Name);
        }
    }

    [Theory]
    [InlineData("latest.release", null, "0.20.1")]
    [InlineData("latest-release", "0.16.9", "0.20.1")]
    [InlineData("latest.release", "fabric-loader-0.16.9-latest.release", "fabric-loader-0.20.1-26.4.1")]
    [InlineData("latest-release", "fabric-loader-0.21.0-latest-release", "fabric-loader-0.21.0-26.4.1")]
    public void ReleaseAliasMigratesInPlaceToRequestedVersion(string alias, string? loader, string expectedLoader)
    {
        using var dir = new TestDirectory();
        string world = Path.Combine(dir.Path, "saved-world");
        var profile = new LauncherProfile { Id = "legacy-release", Name = "My release", MinecraftVersion = alias,
            FabricVersion = loader, JavaMajorVersion = 21, CustomGameDir = world, PackwizUrl = "https://example.com/custom/pack.toml" };
        string file = Path.Combine(dir.Path, "profiles.json");
        File.WriteAllText(file, JsonSerializer.Serialize(new { ActiveProfileId = profile.Id, Profiles = new[] { profile } }));

        var service = new ProfileService(new PathService(dir.Path), new SharedContentService(Path.Combine(dir.Path, "global")));
        var active = service.GetActiveProfile();
        Assert.Equal(profile.Id, active.Id);
        Assert.Equal(profile.Name, active.Name);
        Assert.Equal(world, active.CustomGameDir);
        Assert.Equal(profile.PackwizUrl, active.PackwizUrl);
        Assert.Equal("26.4.1", active.MinecraftVersion);
        Assert.Equal(25, active.JavaMajorVersion);
        Assert.Equal(expectedLoader, active.FabricVersion);
        Assert.EndsWith("-26.4.1", GameVersionPolicy.ResolveVersionId(active));
        string migrated = File.ReadAllText(file);
        var reloaded = new ProfileService(new PathService(dir.Path), new SharedContentService(Path.Combine(dir.Path, "global")));
        Assert.Equal(profile.Id, reloaded.GetActiveProfile().Id);
        Assert.Equal(migrated, File.ReadAllText(file));
    }

    [Theory]
    [InlineData("26.4", "0.19.5", "0.20.1")]
    [InlineData("26.4", "fabric-loader-0.19.5-26.4", "fabric-loader-0.20.1-26.4")]
    [InlineData("26.4", "0.20.1", "0.20.1")]
    [InlineData("26.3", "0.19.5", "0.19.5")]
    [InlineData("26.3", "fabric-loader-0.19.5-26.3", "fabric-loader-0.19.5-26.3")]
    [InlineData("1.20.1", "0.15.0", "0.19.5")]
    [InlineData("1.20.1", "0.16.10", "0.19.5")]
    [InlineData("1.20.1", "fabric-loader-0.15.0-1.20.1", "fabric-loader-0.19.5-1.20.1")]
    [InlineData("1.20.1", "fabric-loader-0.16.10-1.20.1", "fabric-loader-0.19.5-1.20.1")]
    public void SupportedCoreLoaderMinimumPreservesOtherLoaders(string mc, string loader, string expected)
    {
        using var dir = new TestDirectory();
        var profile = new LauncherProfile { Id = "saved", MinecraftVersion = mc, FabricVersion = loader,
            CustomGameDir = Path.Combine(dir.Path, "worlds") };
        File.WriteAllText(Path.Combine(dir.Path, "profiles.json"),
            JsonSerializer.Serialize(new { ActiveProfileId = profile.Id, Profiles = new[] { profile } }));
        var service = new ProfileService(new PathService(dir.Path), new SharedContentService(Path.Combine(dir.Path, "global")));
        Assert.Equal(expected, service.GetProfile(profile.Id)!.FabricVersion);
        // A paused version (26.2) keeps its saved profile, migrated, but never stays active: startup falls back to default.
        if (GameVersionPolicy.IsPaused(mc)) Assert.Equal(GameVersionPolicy.DefaultMinecraftVersion, service.GetActiveProfile().Id);
        else
        {
            Assert.Equal(profile.Id, service.GetActiveProfile().Id);
            Assert.Equal(profile.CustomGameDir, service.GetActiveProfile().CustomGameDir);
        }
    }

    [Theory]
    [InlineData("latest.snapshot")]
    [InlineData("latest-snapshot")]
    public void UnresolvedActiveAliasIsPreservedButValidDefaultBecomesActive(string alias)
    {
        using var dir = new TestDirectory();
        var profile = new LauncherProfile { Id = "saved-snapshot", MinecraftVersion = alias, FabricVersion = null,
            CustomGameDir = Path.Combine(dir.Path, "snapshot-worlds") };
        File.WriteAllText(Path.Combine(dir.Path, "profiles.json"),
            JsonSerializer.Serialize(new { ActiveProfileId = profile.Id, Profiles = new[] { profile } }));
        var service = new ProfileService(new PathService(dir.Path), new SharedContentService(Path.Combine(dir.Path, "global")));
        var preserved = service.GetProfile(profile.Id)!;
        Assert.Equal(alias, preserved.MinecraftVersion);
        Assert.Null(preserved.FabricVersion);
        Assert.Equal(profile.CustomGameDir, preserved.CustomGameDir);
        Assert.NotEqual(profile.Id, service.GetActiveProfile().Id);
        Assert.True(GameVersionPolicy.RequiresBundledCore(service.GetActiveProfile().MinecraftVersion));
        GameVersionPolicy.ResolveVersionId(service.GetActiveProfile());
        Assert.Equal(service.GetActiveProfile().Id, new ProfileService(new PathService(dir.Path), new SharedContentService(Path.Combine(dir.Path, "global"))).GetActiveProfile().Id);
    }

    [Fact]
    public void InvalidSupportedProfilesCannotPreventCreationOfSafeActiveDefault()
    {
        using var dir = new TestDirectory();
        var saved = new[] {
            new LauncherProfile { Id = "1.21.11", MinecraftVersion = "1.21.11", FabricVersion = "fabric-loader-0.19.5-26.2", CustomGameDir = "existing-world" },
            new LauncherProfile { Id = "26.2", MinecraftVersion = "26.2", FabricVersion = "custom-loader", CustomGameDir = "other-world" }
        };
        File.WriteAllText(Path.Combine(dir.Path, "profiles.json"),
            JsonSerializer.Serialize(new { ActiveProfileId = "1.21.11", Profiles = saved }));
        var service = new ProfileService(new PathService(dir.Path), new SharedContentService(Path.Combine(dir.Path, "global")));
        Assert.Equal(8, service.GetProfiles().Count); // the two saved ones (own game folders, so not retired) plus the 26.4, 26.4.1, 26.3, 1.21.1, 1.20.1 and 1.8.9 defaults
        Assert.Equal("existing-world", service.GetProfile("1.21.11")!.CustomGameDir);
        Assert.Equal(saved[0].FabricVersion, service.GetProfile("1.21.11")!.FabricVersion);
        Assert.Equal(saved[1].FabricVersion, service.GetProfile("26.2")!.FabricVersion);
        Assert.Equal(GameVersionPolicy.DefaultMinecraftVersion, service.GetActiveProfile().Id);
        Assert.Null(service.GetActiveProfile().CustomGameDir);
        GameVersionPolicy.ResolveVersionId(service.GetActiveProfile());
    }

    /// <summary>A built-in profile saved twice (seen on two PCs: 1.21.11 was kept twice while retired and came back twice)
    /// is listed once, and the file is cleaned up.</summary>
    [Fact]
    public void ProfileSavedTwiceIsListedOnce()
    {
        using var dir = new TestDirectory();
        LauncherProfile P(string v, int java, string? fabric = "0.20.1") => new() { Id = v, Name = "The Lads Client " + v, MinecraftVersion = v, FabricVersion = fabric, JavaMajorVersion = java };
        string file = Path.Combine(dir.Path, "profiles.json");
        File.WriteAllText(file, JsonSerializer.Serialize(new
        {
            ActiveProfileId = "1.21.11",
            Profiles = new[] { P("1.8.9", 25, null), P("1.21.11", 21), P("1.21.11", 21) },
            DroppedProfiles = new[] { P("26.2", 25), P("26.2", 25), P("1.21.1", 21), P("1.21.1", 21) },
            Shared189 = true
        }));

        var service = new ProfileService(new PathService(dir.Path), new SharedContentService(Path.Combine(dir.Path, "global")));
        Assert.Single(service.GetProfiles(), p => p.MinecraftVersion == "1.21.11");
        Assert.Single(service.GetProfiles(), p => p.MinecraftVersion == "1.21.1");
        Assert.Equal(service.GetProfiles().Count, service.GetProfiles().Select(p => p.Id).Distinct().Count());
        Assert.Equal("1.21.11", service.GetActiveProfile().Id);

        using var json = JsonDocument.Parse(File.ReadAllText(file));
        Assert.Single(json.RootElement.GetProperty("Profiles").EnumerateArray(), p => p.GetProperty("MinecraftVersion").GetString() == "1.21.11");
        Assert.Equal(1, json.RootElement.GetProperty("DroppedProfiles").GetArrayLength());
    }

    /// <summary>1.17.0 brings Minecraft 1.21.1 back: a 1.21.1 profile that 1.6.0-1.16 kept in DroppedProfiles comes back
    /// with its CustomGameDir and game folder untouched, and its "(Legacy)" suffix cleaned up.</summary>
    [Fact]
    public void Retired1211ProfileComesBackWithItsGameFolderIntact()
    {
        using var dir = new TestDirectory();
        string world = Path.Combine(dir.Path, "my-1.21.1-game");
        Directory.CreateDirectory(Path.Combine(world, "saves", "Old World"));
        File.WriteAllText(Path.Combine(world, "options.txt"), "fov:0.5\n");
        var dropped1211 = new LauncherProfile { Id = "1.21.1", Name = "The Lads Client 1.21.1 (Legacy)", MinecraftVersion = "1.21.1", FabricVersion = "0.19.5", JavaMajorVersion = 21, CustomGameDir = world };
        var saved = new[] {
            new LauncherProfile { Id = "1.8.9", Name = "The Lads Client 1.8.9", MinecraftVersion = "1.8.9", JavaMajorVersion = 25 }
        };
        string file = Path.Combine(dir.Path, "profiles.json");
        File.WriteAllText(file, JsonSerializer.Serialize(new { ActiveProfileId = "1.8.9", Profiles = saved, DroppedProfiles = new[] { dropped1211 } }));

        var service = new ProfileService(new PathService(dir.Path), new SharedContentService(Path.Combine(dir.Path, "global")));
        var restored = service.GetProfile("1.21.1");
        Assert.NotNull(restored);
        Assert.Equal("The Lads Client 1.21.1", restored!.Name);
        Assert.Equal(world, restored.CustomGameDir);
        Assert.True(Directory.Exists(Path.Combine(world, "saves", "Old World")));
        Assert.Equal("fov:0.5\n", File.ReadAllText(Path.Combine(world, "options.txt")));

        using var json = JsonDocument.Parse(File.ReadAllText(file));
        Assert.False(json.RootElement.TryGetProperty("DroppedProfiles", out var droppedProp) && droppedProp.ValueKind == JsonValueKind.Array && droppedProp.GetArrayLength() > 0);
        var again = new ProfileService(new PathService(dir.Path), new SharedContentService(Path.Combine(dir.Path, "global")));
        Assert.Single(again.GetProfiles(), p => p.MinecraftVersion == "1.21.1");
    }

    /// <summary>26.2 is paused (2026-10-08): its saved profile stays as it was and is still listed, but it is never the active
    /// profile at startup, never offered on the Play screen and never launched.</summary>
    [Fact]
    public async Task PausedVersionProfileIsKeptButNeverActiveOrLaunched()
    {
        using var dir = new TestDirectory();
        string world = Path.Combine(dir.Path, "my-26.2-game");
        Directory.CreateDirectory(Path.Combine(world, "saves", "Old World"));
        File.WriteAllText(Path.Combine(world, "options.txt"), "fov:0.5\n");
        var saved = new LauncherProfile { Id = "26.2", Name = "The Lads Client 26.2", MinecraftVersion = "26.2", FabricVersion = "0.19.5", JavaMajorVersion = 25, CustomGameDir = world };
        string file = Path.Combine(dir.Path, "profiles.json");
        File.WriteAllText(file, JsonSerializer.Serialize(new { ActiveProfileId = saved.Id, Profiles = new[] { saved } }));

        var shared = new SharedContentService(Path.Combine(dir.Path, "global"));
        var paths = new PathService(dir.Path);
        var service = new ProfileService(paths, shared);
        Assert.Equal(GameVersionPolicy.DefaultMinecraftVersion, service.GetActiveProfile().MinecraftVersion); // startup falls back to the default; nothing is deleted
        Assert.Equal((world, "0.19.5"), (service.GetProfile("26.2")!.CustomGameDir, service.GetProfile("26.2")!.FabricVersion));
        Assert.DoesNotContain("26.2", ProfileTools.PlayableVersions);
        Assert.DoesNotContain("26.2", ProfileTools.FilterVersions);
        Assert.True(GameVersionPolicy.IsPaused("26.2") && !GameVersionPolicy.IsPaused("26.3") && !GameVersionPolicy.IsPaused("26.4"));

        // Preset import for a paused version is refused.
        var preset = new ProfileTools.Preset(1, "The Lads Client 26.2", "26.2", "0.19.5", new() { ["options.txt"] = "fov:0.5\n" });
        var importEx = Assert.Throws<InvalidOperationException>(() => ProfileTools.Import(preset, paths.ProfilesDirectory));
        Assert.Equal(GameVersionPolicy.PausedMessage, importEx.Message);

        // Not launchable: refused before the launch touches any file.
        var launch = new LaunchService(paths, service, new JavaService(paths), new AuthService(paths), null, shared);
        Assert.Equal(GameVersionPolicy.PausedMessage, (await Assert.ThrowsAsync<InvalidOperationException>(
            () => launch.LaunchAsync(service.GetProfile("26.2")!, "LadsQA", new LauncherSettings()))).Message);

        using var json = JsonDocument.Parse(File.ReadAllText(file));
        var kept = json.RootElement.GetProperty("Profiles").EnumerateArray().Single(p => p.GetProperty("Id").GetString() == "26.2");
        Assert.Equal(("26.2", world), (kept.GetProperty("MinecraftVersion").GetString(), kept.GetProperty("CustomGameDir").GetString()));
        Assert.Equal("fov:0.5\n", File.ReadAllText(Path.Combine(world, "options.txt")));
        Assert.True(Directory.Exists(Path.Combine(world, "saves", "Old World")));
        string after = File.ReadAllText(file);
        Assert.Equal(GameVersionPolicy.DefaultMinecraftVersion, new ProfileService(paths, shared).GetActiveProfile().MinecraftVersion);
        Assert.Equal(after, File.ReadAllText(file)); // a second start changes nothing
    }

    [Fact]
    public async Task ComingNever1710VersionCannotBeLaunchedOrActive()
    {
        using var dir = new TestDirectory();
        string file = Path.Combine(dir.Path, "profiles.json");
        var p1710 = new LauncherProfile { Id = "1.7.10", Name = "The Lads Client 1.7.10", MinecraftVersion = "1.7.10", JavaMajorVersion = 8 };
        File.WriteAllText(file, JsonSerializer.Serialize(new { ActiveProfileId = p1710.Id, Profiles = new[] { p1710 } }));

        var shared = new SharedContentService(Path.Combine(dir.Path, "global"));
        var paths = new PathService(dir.Path);
        var service = new ProfileService(paths, shared);
        Assert.Equal(GameVersionPolicy.DefaultMinecraftVersion, service.GetActiveProfile().MinecraftVersion); // falls back to default

        var launch = new LaunchService(paths, service, new JavaService(paths), new AuthService(paths), null, shared);
        var ex = await Assert.ThrowsAsync<InvalidOperationException>(() => launch.LaunchAsync(p1710, "LadsQA", new LauncherSettings()));
        Assert.Equal(GameVersionPolicy.ComingNeverMessage, ex.Message);
    }

    [Fact]
    public async Task ReturningGameDoesNotResurrectRemovedSharedAccount()
    {
        using var dir = new TestDirectory();
        var paths = new PathService(dir.Path);
        var profiles = new ProfileService(paths, new SharedContentService(Path.Combine(dir.Path, "global")));
        var profile = profiles.GetActiveProfile();
        string game = paths.GetProfileDirectory(profile);
        Directory.CreateDirectory(game);
        File.WriteAllText(paths.AccountsFile, "[]");
        File.WriteAllText(paths.SharedAccountsFile, "[]");
        File.WriteAllText(Path.Combine(game, "lads_accounts.json"), "[{\"username\":\"Removed\"}]");
        await profiles.SyncProfileToSharedAsync(profile);
        Assert.Equal("[]", File.ReadAllText(paths.AccountsFile));
        Assert.Equal("[]", File.ReadAllText(paths.SharedAccountsFile));
    }

    [Fact]
    public async Task CorrectBundleReplacesOnlyCoreAndPreservesItsBackup()
    {
        using var dir = new TestDirectory();
        string bundle = Path.Combine(dir.Path, "bundle");
        string game = Path.Combine(dir.Path, "game");
        string source = Path.Combine(bundle, "game-mods", "26.3", "theladscore.jar");
        CreateMod(source, "theladscore", "26.3");
        string old = Path.Combine(game, "mods", "old-core.jar");
        CreateMod(old, "theladscore", "1.21.1");
        byte[] oldBytes = File.ReadAllBytes(old);
        string other = Path.Combine(game, "mods", "other.jar");
        CreateMod(other, "othermod", "26.3");
        byte[] otherBytes = File.ReadAllBytes(other);
        Assert.True(await BundledModInstaller.InstallAsync(bundle, game, "26.3"));
        Assert.False(File.Exists(old));
        Assert.Equal(otherBytes, File.ReadAllBytes(other));
        Assert.Equal(oldBytes, File.ReadAllBytes(Directory.GetFiles(Path.Combine(game, "mods-disabled"), "old-core.jar", SearchOption.AllDirectories).Single()));
        string installed = Path.Combine(game, "mods", "theladscore.jar");
        DateTime stamp = File.GetLastWriteTimeUtc(installed);
        Assert.False(await BundledModInstaller.InstallAsync(bundle, game, "26.3"));
        Assert.Equal(stamp, File.GetLastWriteTimeUtc(installed));
    }

    [Fact]
    public async Task WrongBundleFailsBeforeTouchingExistingMods()
    {
        using var dir = new TestDirectory();
        string source = Path.Combine(dir.Path, "game-mods", "26.3", "theladscore.jar");
        CreateMod(source, "theladscore", "1.21.1");
        string game = Path.Combine(dir.Path, "game");
        await Assert.ThrowsAsync<InvalidDataException>(() => BundledModInstaller.InstallAsync(dir.Path, game, "26.3"));
        Assert.False(Directory.Exists(game));
    }

    [Fact]
    public async Task MissingRequiredBundleDoesNotLaunchVanillaSilently()
    {
        using var dir = new TestDirectory();
        await Assert.ThrowsAsync<FileNotFoundException>(() => BundledModInstaller.InstallAsync(dir.Path, Path.Combine(dir.Path, "game"), "26.3"));
    }

    [Fact]
    public async Task AForeignJarNamedLikeCoreIsNeverOverwritten()
    {
        using var dir = new TestDirectory();
        CreateMod(Path.Combine(dir.Path, "game-mods", "26.3", "theladscore.jar"), "theladscore", "26.3");
        string game = Path.Combine(dir.Path, "game");
        string foreign = Path.Combine(game, "mods", "theladscore.jar");
        CreateMod(foreign, "othermod", "26.3");
        byte[] before = File.ReadAllBytes(foreign);
        await Assert.ThrowsAsync<IOException>(() => BundledModInstaller.InstallAsync(dir.Path, game, "26.3"));
        Assert.Equal(before, File.ReadAllBytes(foreign));
    }

    [Theory]
    [InlineData("26.4")]
    [InlineData("26.4.1")]
    public async Task A264CoreDeclaringTheHotfixInstallsForBoth(string version)
    {
        using var dir = new TestDirectory();
        string source = Path.Combine(dir.Path, "game-mods", "26.4", "theladscore.jar");
        Directory.CreateDirectory(Path.GetDirectoryName(source)!);
        using (var zip = ZipFile.Open(source, ZipArchiveMode.Create))
        using (var writer = new StreamWriter(zip.CreateEntry("fabric.mod.json").Open()))
            writer.Write(JsonSerializer.Serialize(new { schemaVersion = 1, id = "theladscore", version = "test", depends = new { minecraft = ">=26.4 <=26.4.1" } }));

        string game = Path.Combine(dir.Path, "game");
        Assert.True(await BundledModInstaller.InstallAsync(dir.Path, game, version));
        Assert.True(File.Exists(Path.Combine(game, "mods", "theladscore.jar")));
    }

    private static void CreateMod(string path, string id, string version)
    {
        Directory.CreateDirectory(Path.GetDirectoryName(path)!);
        using var zip = ZipFile.Open(path, ZipArchiveMode.Create);
        using var writer = new StreamWriter(zip.CreateEntry("fabric.mod.json").Open());
        writer.Write(JsonSerializer.Serialize(new { schemaVersion = 1, id, version = "test", depends = new { minecraft = version } }));
    }

    [Fact]
    public void VersionSortingOrderIsStrictlyDescending()
    {
        var unsorted = new[] { "1.8.9", "1.21.11", "26.2", "26.3", "26.1.2", "27.0", "1.7.10", "1.20.1", "26.1" };
        var list = unsorted.ToList();
        list.Sort(GameVersionPolicy.CompareDescending);

        Assert.Equal(new[] { "27.0", "26.3", "26.2", "26.1.2", "26.1", "1.21.11", "1.20.1", "1.8.9", "1.7.10" }, list);
    }

    [Theory]
    [InlineData("26.4", "26.4.1")] // the old primary was selected: moves to the new one
    [InlineData("26.3", "26.3")]   // any other choice stays
    public void SavedPrimaryMovesToTheNewPrimaryOnce(string active, string expected)
    {
        using var dir = new TestDirectory();
        var saved = new[] {
            new LauncherProfile { Id = "26.4", Name = "The Lads Client 26.4 (Primary)", MinecraftVersion = "26.4", FabricVersion = "0.20.1", JavaMajorVersion = 25 },
            new LauncherProfile { Id = "26.3", Name = "The Lads Client 26.3", MinecraftVersion = "26.3", FabricVersion = "0.19.5", JavaMajorVersion = 25 }
        };
        File.WriteAllText(Path.Combine(dir.Path, "profiles.json"), JsonSerializer.Serialize(new { ActiveProfileId = active, Profiles = saved }));
        var shared = new SharedContentService(Path.Combine(dir.Path, "global"));
        var service = new ProfileService(new PathService(dir.Path), shared);
        Assert.Equal(expected, service.GetActiveProfile().Id);
        service.SetActiveProfile("26.4");
        Assert.Equal("26.4", new ProfileService(new PathService(dir.Path), shared).GetActiveProfile().Id);
    }

    [Fact]
    public void Hotfix2641RunsThe264CoreOnJava25AndLoader0201()
    {
        Assert.Equal("26.4", GameVersionPolicy.CoreBundleVersion("26.4.1"));
        Assert.Equal("26.4", GameVersionPolicy.CoreBundleVersion("26.4"));
        Assert.Equal("26.3", GameVersionPolicy.CoreBundleVersion("26.3"));
        Assert.Equal(25, GameVersionPolicy.GetRequiredJavaMajor("26.4.1"));
        Assert.Equal("0.20.1", GameVersionPolicy.DefaultFabricLoader("26.4.1"));
        Assert.True(GraphicsRenderer.SupportsVulkan("26.4.1"));
        Assert.True(StartupBoost.Supports("26.4.1"));
        // Has a built-in profile of its own, on the 26.4 core.
        Assert.True(GameVersionPolicy.RequiresBundledCore("26.4.1"));
        Assert.Contains("26.4.1", ProfileTools.PlayableVersions);
    }

    [Fact]
    public void Hotfix2641IsThePrimaryProfile()
    {
        using var dir = new TestDirectory();
        var service = new ProfileService(new PathService(dir.Path), new SharedContentService(Path.Combine(dir.Path, "global")));
        var profile = Assert.Single(service.GetProfiles(), p => p.Id == "26.4.1");
        Assert.Equal("26.4.1", profile.MinecraftVersion);
        Assert.Equal("0.20.1", profile.FabricVersion);
        Assert.Equal(25, profile.JavaMajorVersion);
        Assert.Equal("26.4.1", service.GetActiveProfile().Id);
        Assert.Equal("The Lads Client 26.4.1 (Primary)", profile.Name);
    }

    [Fact]
    public void ModrinthGameVersionsAreSortedDescending()
    {
        var versions = GameVersionPolicy.ModrinthGameVersions;
        Assert.NotEmpty(versions);
        Assert.Equal("26.4.1", versions[0]);
        Assert.Equal("1.7.10", versions[^1]);

        for (int i = 0; i < versions.Length - 1; i++)
        {
            int cmp = GameVersionPolicy.CompareDescending(versions[i], versions[i + 1]);
            Assert.True(cmp <= 0, $"{versions[i]} should rank before or equal to {versions[i + 1]} in descending order");
        }
    }
}
