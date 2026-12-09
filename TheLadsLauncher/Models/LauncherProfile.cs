using System;
using System.Text.Json.Serialization;

namespace TheLadsLauncher.Models;

public class LauncherProfile
{
    public string Id { get; set; } = Guid.NewGuid().ToString("N");
    public string Name { get; set; } = "Default Profile";
    public string MinecraftVersion { get; set; } = Services.GameVersionPolicy.DefaultMinecraftVersion;
    public string? FabricVersion { get; set; } = Services.GameVersionPolicy.DefaultFabricLoader(Services.GameVersionPolicy.DefaultMinecraftVersion);
    public int JavaMajorVersion { get; set; } = 25;
    public string? CustomJavaPath { get; set; }
    public bool IsIsolated { get; set; } = false;
    public string? CustomGameDir { get; set; }
    public string? PackwizUrl { get; set; }
    public DateTime? LastPlayed { get; set; }
    public string IconKey { get; set; } = "default";
    public string? IconColor { get; set; }
    public string? IconSecondaryColor { get; set; }
    public string? CustomIconPath { get; set; }
    public bool IsFavorite { get; set; }
    public bool LocalResourcePacks { get; set; } = false;

    public override string ToString() => $"{(IsFavorite ? "★ " : "")}{Name} ({MinecraftVersion})";
}
