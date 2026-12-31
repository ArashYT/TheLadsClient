using TheLadsLauncher.Services;
using Xunit;

namespace TheLadsLauncher.Tests;

public sealed class ModReplacementsTests : IDisposable
{
    private readonly ModSandbox box = new();
    public void Dispose() => box.Dispose();

    [Fact]
    public async Task AVersionWithoutItsOwnPackInstallsItsCoreVersionsPack()
    {
        box.WriteManifest("26.4", new[] { box.Pin("alpha", ModSandbox.Jar("alpha")) });

        await box.Install("26.4.1");

        Assert.True(File.Exists(box.Mod("alpha-1.0.0.jar")));
        var inventory = await new ModInventoryService(_ => null).BuildAsync(box.Bundle, box.Game, "26.4.1");
        Assert.Equal(ModEntryStatus.Installed, inventory.Entries.Single(e => e.Id == "alpha").Status);
    }
}
