using TheLadsLauncher.Views;
using Xunit;

namespace TheLadsLauncher.Tests;

public class ModpackVersionSearchTests
{
    private static readonly string[] All = { "26.3", "1.21.11", "1.20.6", "1.20.1", "1.8.9" };

    [Theory]
    [InlineData(null)]
    [InlineData("")]
    [InlineData("   ")]
    public void An_empty_query_keeps_every_version(string? query) => Assert.Equal(All, ModpacksView.FilterVersions(All, query));

    [Fact]
    public void Versions_containing_the_text_stay_in_their_order()
    {
        Assert.Equal(new[] { "1.20.6", "1.20.1" }, ModpacksView.FilterVersions(All, "1.20"));
        Assert.Equal(new[] { "26.3" }, ModpacksView.FilterVersions(All, "26"));
    }

    [Fact]
    public void Spaces_around_the_query_are_ignored() => Assert.Equal(new[] { "1.8.9" }, ModpacksView.FilterVersions(All, "  8.9 "));

    [Fact]
    public void No_match_is_empty() => Assert.Empty(ModpacksView.FilterVersions(All, "3.99"));
}
