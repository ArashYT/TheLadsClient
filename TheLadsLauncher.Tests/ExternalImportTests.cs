using TheLadsLauncher.Services;
using Xunit;

namespace TheLadsLauncher.Tests;

public sealed class ExternalImportTests : IDisposable
{
    private readonly string _root = Path.Combine(Path.GetTempPath(), "lads-import-" + Guid.NewGuid().ToString("N"));

    public void Dispose() { try { SafeFileOps.DeleteTree(_root); } catch (IOException) { } }

    private ExternalInstance Source()
    {
        var game = Path.Combine(_root, "curseforge", "Pack");
        foreach (var file in new[] { "mods/a.jar", "mods/b.jar.disabled", "saves/World/level.dat", "options.txt", "minecraftinstance.json", "logs/latest.log" })
        {
            var path = Path.Combine(game, file);
            Directory.CreateDirectory(Path.GetDirectoryName(path)!);
            File.WriteAllText(path, file);
        }
        return new ExternalInstance { Name = "Pack", Directory = game, GameDirectory = game, McVersion = "1.21.1", Loader = "fabric", LoaderVersion = "0.16.0", MaxRamMb = 6144 };
    }

    [Fact]
    public void CopiesTheGameFolderIntoMyModpacksAndLeavesTheOriginal()
    {
        var source = Source();
        var data = Path.Combine(_root, "data");
        ExternalImport.Import(data, source, null, CancellationToken.None);

        var imported = Assert.Single(Modpacks.List(data));
        Assert.Equal(("Pack", "1.21.1", "fabric", "0.16.0", 6144), (imported.Name, imported.McVersion, imported.Loader, imported.LoaderVersion, imported.MaxRamMb));
        foreach (var file in new[] { "mods/a.jar", "mods/b.jar.disabled", "saves/World/level.dat", "options.txt" })
            Assert.True(File.Exists(Path.Combine(imported.GameDirectory, file)), file);
        Assert.False(File.Exists(Path.Combine(imported.GameDirectory, "minecraftinstance.json")));
        Assert.False(Directory.Exists(Path.Combine(imported.GameDirectory, "logs")));
        Assert.True(File.Exists(Path.Combine(source.GameDirectory, "logs", "latest.log")));
    }

    [Fact]
    public void CancelledImportLeavesNothingBehind()
    {
        var data = Path.Combine(_root, "data");
        Assert.Throws<OperationCanceledException>(() => ExternalImport.Import(data, Source(), null, new CancellationToken(true)));
        Assert.Empty(Directory.GetDirectories(Modpacks.Root(data)));
    }
}
