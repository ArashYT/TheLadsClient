using System.Text.Json.Nodes;
using TheLadsLauncher.Services;
using Xunit;

namespace TheLadsLauncher.Tests;

public sealed class ModWelcomeSettingsTests
{
    [Fact]
    public async Task FreshProfileDisablesBothIntroductionsAndSecondLaunchDoesNotRewrite()
    {
        using var dir = new TestDirectory();
        Assert.Empty(await ModWelcomeSettings.PrepareAsync(dir.Path));
        string fancy = Path.Combine(dir.Path, "config", "fancymenu", "options.txt");
        string mce = Path.Combine(dir.Path, "config", "Modpack Core Essentials", "custom_window.json");
        Assert.Contains("##[tutorial]\nB:show_welcome_screen = 'false';", File.ReadAllText(fancy));
        Assert.Contains("##[customization]\nB:modpack_mode = 'true';", File.ReadAllText(fancy));
        Assert.Equal("NEVER", JsonNode.Parse(File.ReadAllText(mce))!["welcomeMode"]!.GetValue<string>());
        string mce2 = Path.Combine(dir.Path, "config", "modpackcoreessentials", "config.json");
        Assert.Equal("NEVER", JsonNode.Parse(File.ReadAllText(mce2))!["welcomeMode"]!.GetValue<string>());
        var paths = new[] { fancy, mce, mce2 };
        var bytes = paths.Select(File.ReadAllBytes).ToArray();
        var stamp = DateTime.UtcNow.AddDays(-1);
        foreach (var path in paths) File.SetLastWriteTimeUtc(path, stamp);
        Assert.Empty(await ModWelcomeSettings.PrepareAsync(dir.Path));
        for (int i = 0; i < paths.Length; i++)
        {
            Assert.Equal(bytes[i], File.ReadAllBytes(paths[i]));
            Assert.Equal(stamp, File.GetLastWriteTimeUtc(paths[i]));
        }
        Assert.False(Directory.Exists(Path.Combine(dir.Path, "essential")));
    }

    [Fact]
    public async Task ExistingPreferencesAndEssentialConsentSurviveLegacyWelcomeMigration()
    {
        using var dir = new TestDirectory();
        string fancy = Path.Combine(dir.Path, "config", "fancymenu", "options.txt");
        string mce = Path.Combine(dir.Path, "config", "Modpack Core Essentials", "custom_window.json");
        string consent = Path.Combine(dir.Path, "essential", "onboarding.json");
        const string original = "##[general]\r\nB:force_fullscreen = 'true';\r\n##[tutorial]\r\nB:show_welcome_screen = 'true';\r\n# my comment\r\n";
        Write(fancy, original);
        Write(mce, "{\"windowTitle\":\"My pack\",\"welcomeMode\":\"EVERY_LAUNCH\",\"showWelcomeOnStartup\":true,\"showWelcomeEveryTime\":true,\"custom\":{\"keep\":42}}");
        Write(consent, "{\"accepted_tos\":false}");
        Assert.Empty(await ModWelcomeSettings.PrepareAsync(dir.Path));
        Assert.Equal(original.Replace("show_welcome_screen = 'true'", "show_welcome_screen = 'false'")
            + "\r\n##[customization]\r\nB:modpack_mode = 'true';\r\n", File.ReadAllText(fancy));
        var json = JsonNode.Parse(File.ReadAllText(mce))!;
        Assert.Equal("NEVER", json["welcomeMode"]!.GetValue<string>());
        Assert.False(json["showWelcomeOnStartup"]!.GetValue<bool>());
        Assert.False(json["showWelcomeEveryTime"]!.GetValue<bool>());
        Assert.Equal("My pack", json["windowTitle"]!.GetValue<string>());
        Assert.Equal(42, json["custom"]!["keep"]!.GetValue<int>());
        Assert.Equal("{\"accepted_tos\":false}", File.ReadAllText(consent));
    }

    [Fact]
    public async Task FancyMenuModpackModeIsTurnedOnInPlace()
    {
        using var dir = new TestDirectory();
        string fancy = Path.Combine(dir.Path, "config", "fancymenu", "options.txt");
        const string original = "##[customization]\nB:modpack_mode = 'false';\nB:show_customization_overlay = 'true';\n##[tutorial]\nB:show_welcome_screen = 'false';\n";
        Write(fancy, original);
        Assert.Empty(await ModWelcomeSettings.PrepareAsync(dir.Path));
        Assert.Equal(original.Replace("modpack_mode = 'false'", "modpack_mode = 'true'"), File.ReadAllText(fancy));
    }

    [Theory]
    [InlineData("{ broken config")]
    [InlineData("[]")]
    [InlineData("null")]
    public async Task InvalidConfigIsPreservedAndOtherModStillPrepared(string broken)
    {
        using var dir = new TestDirectory();
        string mce = Path.Combine(dir.Path, "config", "Modpack Core Essentials", "custom_window.json");
        Write(mce, broken);
        Assert.Single(await ModWelcomeSettings.PrepareAsync(dir.Path));
        Assert.Equal(broken, File.ReadAllText(mce));
        Assert.Contains("show_welcome_screen = 'false'", File.ReadAllText(Path.Combine(dir.Path, "config", "fancymenu", "options.txt")));
    }

    [Fact]
    public async Task ProfilePreparationDoesNotCreateEssentialFolder()
    {
        using var dir = new TestDirectory();
        var paths = new PathService(Path.Combine(dir.Path, "launcher"));
        var profiles = new ProfileService(paths, new SharedContentService(Path.Combine(dir.Path, "global")));
        var profile = profiles.CreateProfile("Custom", "26.3", 25, false, "0.19.5");
        string game = paths.GetProfileDirectory(profile);
        await profiles.PrepareProfileEnvironmentAsync(profile, null);
        Assert.False(Directory.Exists(Path.Combine(game, "essential")));
    }

    [Fact]
    public async Task SkinLayersLodDefault8CreatedOnFreshProfile()
    {
        using var dir = new TestDirectory();
        Assert.Empty(await ModWelcomeSettings.PrepareAsync(dir.Path));
        string skinlayers = Path.Combine(dir.Path, "config", "skinlayers.json");
        Assert.True(File.Exists(skinlayers));
        var json = JsonNode.Parse(File.ReadAllText(skinlayers))!;
        Assert.Equal(8, json["renderDistanceLOD"]!.GetValue<int>());
    }

    [Fact]
    public async Task SkinLayersDefault14MigratedTo8()
    {
        using var dir = new TestDirectory();
        string skinlayers = Path.Combine(dir.Path, "config", "skinlayers.json");
        Write(skinlayers, "{\n  \"enableHat\": true,\n  \"renderDistanceLOD\": 14,\n  \"fastRender\": true\n}");
        Assert.Empty(await ModWelcomeSettings.PrepareAsync(dir.Path));
        var json = JsonNode.Parse(File.ReadAllText(skinlayers))!;
        Assert.Equal(8, json["renderDistanceLOD"]!.GetValue<int>());
        Assert.True(json["enableHat"]!.GetValue<bool>());
        Assert.True(json["fastRender"]!.GetValue<bool>());
    }

    [Fact]
    public async Task SkinLayersCustomLodPreserved()
    {
        using var dir = new TestDirectory();
        string skinlayers = Path.Combine(dir.Path, "config", "skinlayers.json");
        Write(skinlayers, "{\n  \"renderDistanceLOD\": 12\n}");
        Assert.Empty(await ModWelcomeSettings.PrepareAsync(dir.Path));
        var json = JsonNode.Parse(File.ReadAllText(skinlayers))!;
        Assert.Equal(12, json["renderDistanceLOD"]!.GetValue<int>());
    }

    [Fact]
    public async Task SkinLayersMigrationFlagPreventsSecondMigration()
    {
        using var dir = new TestDirectory();
        string skinlayers = Path.Combine(dir.Path, "config", "skinlayers.json");
        Write(skinlayers, "{\n  \"renderDistanceLOD\": 14\n}");
        string ladsConfig = Path.Combine(dir.Path, "thelads_config.json");
        Write(ladsConfig, "{\n  \"skinLayersLodOnDefault\": true\n}");
        Assert.Empty(await ModWelcomeSettings.PrepareAsync(dir.Path));
        var json = JsonNode.Parse(File.ReadAllText(skinlayers))!;
        Assert.Equal(14, json["renderDistanceLOD"]!.GetValue<int>());
    }

    private static void Write(string path, string text)
    {
        Directory.CreateDirectory(Path.GetDirectoryName(path)!);
        File.WriteAllText(path, text);
    }
}
