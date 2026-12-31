using System;
using System.IO;
using TheLadsLauncher.Services;
using Xunit;

namespace TheLadsLauncher.Tests;

public sealed class MainSettingsTests : IDisposable
{
    private readonly string _data = Directory.CreateTempSubdirectory("lads-main-settings-").FullName;
    public void Dispose() => Directory.Delete(_data, true);

    [Fact]
    public void AdvancementMasterFollowsTheMainSettingsBothWays()
    {
        var instance = new ModpackInstance { Id = ExperiencesService.Recording.Id, McVersion = "26.4.1", Directory = Path.Combine(_data, "instances", "rec") };
        Directory.CreateDirectory(instance.GameDirectory);
        var game = Path.Combine(instance.GameDirectory, "options.txt");
        File.WriteAllText(game, "version:5141\nfov:0.0\nentityShadows:true\nresourcePacks:[]\nkey_key.pack:key.keyboard.b\n");
        var shared = Path.Combine(_data, "shared", "options.txt");
        Directory.CreateDirectory(Path.GetDirectoryName(shared)!);
        File.WriteAllText(shared, "version:5136\nfov:0.5\nentityShadows:false\nresourcePacks:[\"vanilla\"]\n");

        ModpackLauncher.SyncMainOptionsToInstance(_data, instance);
        var options = GameOptionsService.ParseOptions(File.ReadAllText(game));
        Assert.Equal("0.5", options["fov"]);
        Assert.Equal("false", options["entityShadows"]);
        Assert.Equal("5141", options["version"]);
        Assert.Equal("[]", options["resourcePacks"]);
        Assert.Equal("key.keyboard.b", options["key_key.pack"]);

        File.WriteAllText(game, File.ReadAllText(game).Replace("fov:0.5", "fov:0.7"));
        ModpackLauncher.SyncMainOptionsFromInstance(_data, instance);
        Assert.Equal("0.7", GameOptionsService.ParseOptions(File.ReadAllText(shared))["fov"]);
    }
}
