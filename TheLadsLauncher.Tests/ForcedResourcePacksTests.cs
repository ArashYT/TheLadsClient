using System.Linq;
using TheLadsLauncher.Services;
using Xunit;

namespace TheLadsLauncher.Tests;

public sealed class ForcedResourcePacksTests
{
    private static readonly string[] Packs = { "low.zip", "high.zip" };
    private static string Force(string text, params string[] missing) =>
        GameOptionsService.ForceResourcePacks(text, Packs, p => !missing.Contains(p));

    [Fact]
    public void AnEmptyFileGetsTheTwoLines() => Assert.Equal(
        "resourcePacks:[\"vanilla\",\"fabric\",\"file/low.zip\",\"file/high.zip\"]\n",
        Force(""));

    [Theory]
    [InlineData("\n")]
    [InlineData("\r\n")]
    public void MissingLinesAreAddedWithTheFilesLineEndings(string newline)
    {
        var expected = string.Join(newline, "version:1", "fov:0.5", "resourcePacks:[\"vanilla\",\"fabric\",\"file/low.zip\",\"file/high.zip\"]", "");
        Assert.Equal(expected, Force($"version:1{newline}fov:0.5{newline}"));
        Assert.Equal(expected, Force($"version:1{newline}fov:0.5"));
    }

    [Fact]
    public void ForcedPacksMoveToTheTopAndUserPacksKeepTheirOrder() => Assert.Equal(
        "resourcePacks:[\"vanilla\",\"file/Mine.zip\",\"fabric\",\"file/Other's.zip\",\"file/low.zip\",\"file/high.zip\"]\r\n"
        + "incompatibleResourcePacks:[\"file/Mine.zip\"]\r\nlang:en_us\r\n",
        Force("resourcePacks:[\"file/high.zip\",\"vanilla\",\"file/Mine.zip\",\"file/low.zip\",\"fabric\",\"file/Other's.zip\"]\r\n"
            + "incompatibleResourcePacks:[\"file/Mine.zip\",\"file/high.zip\"]\r\nlang:en_us\r\n"));

    [Fact]
    public void AMissingPackIsSkippedAndTakenOffTheList() => Assert.Equal(
        "resourcePacks:[\"vanilla\",\"file/high.zip\"]\nincompatibleResourcePacks:[]\n",
        Force("resourcePacks:[\"vanilla\",\"file/low.zip\"]\nincompatibleResourcePacks:[\"file/low.zip\"]\n", "low.zip"));

    [Fact]
    public void ASecondRunChangesNothing()
    {
        var once = Force("version:1\nresourcePacks:[\"vanilla\",\"file/high.zip\"]\nlang:en_us\n");
        Assert.Equal(once, Force(once));
    }
}
