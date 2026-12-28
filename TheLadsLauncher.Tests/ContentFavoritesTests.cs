using System.IO;
using TheLadsLauncher.Services;
using Xunit;

namespace TheLadsLauncher.Tests;

public sealed class ContentFavoritesTests : IDisposable
{
    private readonly string _dir = Directory.CreateTempSubdirectory("lads-favorites-").FullName;
    private string Store => Path.Combine(_dir, "favorites.json");

    public void Dispose() => Directory.Delete(_dir, recursive: true);

    private static FavoriteItem Sodium(ContentKind type = ContentKind.Mod) => FavoriteItem.Project(type,
        new ModSearchItem { Id = "AANobbMI", Provider = "Modrinth", Name = "Sodium", Author = "jelly", Summary = "Faster", IconUrl = "https://example/i.png" });

    [Fact]
    public void Toggle_adds_then_removes()
    {
        var favorites = new ContentFavorites(Store);
        Assert.True(favorites.Toggle(Sodium()));
        Assert.True(favorites.IsFavorite(Sodium()));
        Assert.False(favorites.Toggle(Sodium()));
        Assert.Empty(favorites.List(ContentKind.Mod));
    }

    [Fact]
    public void Favorites_survive_a_reload_with_what_a_row_needs()
    {
        var favorites = new ContentFavorites(Store);
        favorites.Toggle(Sodium());
        favorites.NoteFile(Sodium(), "C:/x/mods/Sodium-Fabric-0.6.jar.disabled");

        var reloaded = new ContentFavorites(Store);
        var item = Assert.Single(reloaded.List(ContentKind.Mod));
        Assert.Equal("modrinth:AANobbMI", item.Key);
        Assert.Equal(("Sodium", "jelly", "Faster", "https://example/i.png"), (item.Title, item.Author, item.Summary, item.IconUrl));
        Assert.True(reloaded.IsFavorite(FavoriteItem.Installed(ContentKind.Mod, "sodium-fabric-0.6.jar", "Sodium")));
        Assert.False(File.Exists(Store + ".tmp"));
    }

    [Fact]
    public void Keys_are_normalized()
    {
        Assert.Equal("faithful 32x", ContentFavorites.NormalizeFileName(" C:/packs/Faithful 32x.ZIP "));
        Assert.Equal("sodium-0.6", ContentFavorites.NormalizeFileName("Sodium-0.6.jar.disabled"));
        Assert.Equal("file:sodium", FavoriteItem.Installed(ContentKind.Mod, "Sodium.jar", "Sodium").Key);
        Assert.Equal("curseforge:394468", FavoriteItem.Installed(ContentKind.Mod, "a.jar", "A", "394468").Key);
        Assert.Equal("modrinth:AANobbMI", FavoriteItem.Installed(ContentKind.Mod, "a.jar", "A", "AANobbMI").Key);
    }

    [Fact]
    public void An_installed_mod_with_a_project_id_shows_its_favorited_project()
    {
        var favorites = new ContentFavorites(Store);
        favorites.Toggle(Sodium());
        Assert.True(favorites.IsFavorite(FavoriteItem.Installed(ContentKind.Mod, "other-name.jar", "Sodium", "AANobbMI")));
    }

    [Fact]
    public void Types_are_separate()
    {
        var favorites = new ContentFavorites(Store);
        favorites.Toggle(Sodium(ContentKind.ResourcePack));
        Assert.False(favorites.IsFavorite(Sodium()));
        Assert.False(favorites.IsFavorite(Sodium(ContentKind.DataPack)));
        Assert.Single(favorites.List(ContentKind.ResourcePack));
    }

    [Fact]
    public void A_corrupt_file_loads_empty_and_is_kept_aside()
    {
        File.WriteAllText(Store, "{ not json");
        var favorites = new ContentFavorites(Store);
        Assert.Empty(favorites.List(ContentKind.Mod));
        Assert.True(File.Exists(Store + ".bad"));
        Assert.True(favorites.Toggle(Sodium()));
        Assert.Single(new ContentFavorites(Store).List(ContentKind.Mod));
    }
}
