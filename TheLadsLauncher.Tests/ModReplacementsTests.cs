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

    private void Pack() => box.WriteManifest("26.3", new[]
    {
        box.Pin("sodium", ModSandbox.Jar("sodium")),
        box.Pin("addon", ModSandbox.Jar("addon", depends: new() { ["sodium"] = "*" })),
        box.Pin("other", ModSandbox.Jar("other"))
    });

    private void AddAntimatter(string suffix = "") => File.WriteAllBytes(box.Mod("antimatter.jar" + suffix), ModSandbox.Jar("antimatter"));

    private bool On(string id) => File.Exists(box.Mod(id + "-1.0.0.jar"));

    [Theory]
    [InlineData(false)] // Added to a fresh profile: nothing downloaded yet.
    [InlineData(true)]
    public async Task AntimatterLeavesOutWhatItReplacesUntilItIsGone(bool packAlreadyInstalled)
    {
        Pack();
        if (packAlreadyInstalled) await box.Install();
        AddAntimatter();

        await box.Install();
        await box.Install(); // The rule's own .disabled files must not read as the player's choice.

        Assert.False(On("sodium"));
        Assert.False(On("addon"));
        Assert.True(On("other"));
        Assert.Contains("Antimatter is installed: left out Mod sodium, Mod addon (it replaces them).", box.Messages);
        var inventory = await new ModInventoryService(_ => null).BuildAsync(box.Bundle, box.Game, "26.3");
        var row = inventory.Entries.Single(e => e.Id == "sodium");
        Assert.False(row.CanToggle);
        Assert.Contains("Antimatter", row.Note);

        File.Delete(box.Mod("antimatter.jar"));
        await box.Install();

        Assert.True(On("sodium"));
        Assert.True(On("addon"));
        Assert.False(File.Exists(Path.Combine(box.Cache, ModReplacements.Marker)));
    }

    [Fact]
    public async Task DisabledAntimatterReplacesNothingAndDisablingItRestores()
    {
        Pack();
        AddAntimatter(".disabled");
        await box.Install();
        Assert.True(On("sodium"));

        File.Move(box.Mod("antimatter.jar.disabled"), box.Mod("antimatter.jar"));
        await box.Install();
        Assert.False(On("sodium"));

        box.Choose(("antimatter", false));
        await box.Install();
        Assert.True(On("sodium"));
        Assert.True(On("addon"));
    }

    [Theory]
    [InlineData(true)] // Chosen in the launcher.
    [InlineData(false)] // Renamed by hand.
    public async Task ASodiumThePlayerDisabledStaysOff(bool savedChoice)
    {
        box.WriteManifest("26.3", new[] { box.Pin("sodium", ModSandbox.Jar("sodium")) });
        await box.Install();
        if (savedChoice) box.Choose(("sodium", false));
        else File.Move(box.Mod("sodium-1.0.0.jar"), box.Mod("sodium-1.0.0.jar.disabled"));
        AddAntimatter();
        await box.Install();

        File.Delete(box.Mod("antimatter.jar"));
        await box.Install();

        Assert.False(On("sodium"));
    }
}
