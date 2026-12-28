using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text.Json;
using System.Text.Json.Serialization;

namespace TheLadsLauncher.Services;

/// <summary>One favorited mod or pack, with what a Browse row needs to show it again without the network.
/// <see cref="Aliases"/> are the other names it is known by on disk: normalized file names and "mod:&lt;mod id&gt;".</summary>
public sealed record FavoriteItem
{
    public ContentKind Type { get; init; }
    public string Provider { get; init; } = "";
    public string Id { get; init; } = "";
    public string Title { get; init; } = "";
    public string Slug { get; init; } = "";
    public string IconUrl { get; init; } = "";
    public string Author { get; init; } = "";
    public string Summary { get; init; } = "";
    public List<string> Aliases { get; init; } = new();

    /// <summary>"modrinth:&lt;id&gt;" or "curseforge:&lt;id&gt;"; null without a project id.</summary>
    [JsonIgnore]
    public string? ProjectKey => Id.Length > 0 && Provider.Length > 0 ? Provider.Replace(" ", "").ToLowerInvariant() + ":" + Id : null;

    [JsonIgnore]
    public string Key => ProjectKey ?? "file:" + (Aliases.FirstOrDefault() ?? Title.ToLowerInvariant());

    public static FavoriteItem Project(ContentKind type, ModSearchItem item) => new()
    {
        Type = type, Provider = item.Provider ?? "", Id = item.Id ?? "", Title = item.Name ?? "", Slug = item.ProjectSlug ?? "",
        IconUrl = item.IconUrl ?? "", Author = item.Author ?? "", Summary = item.Summary ?? ""
    };

    /// <summary>An installed file or folder; <paramref name="id"/> only when the launcher already knows its project.</summary>
    public static FavoriteItem Installed(ContentKind type, string fileName, string title, string? id = null, string? provider = null,
        string? modId = null, string? author = null)
    {
        var aliases = new List<string>();
        if (ContentFavorites.NormalizeFileName(fileName) is { Length: > 0 } name) aliases.Add(name);
        if (!string.IsNullOrWhiteSpace(modId)) aliases.Add("mod:" + modId.ToLowerInvariant());
        if (string.IsNullOrWhiteSpace(id)) id = "";
        // Without a named provider the id's shape tells: CurseForge ids are numbers, Modrinth's are not.
        else if (string.IsNullOrWhiteSpace(provider)) provider = id.All(char.IsAsciiDigit) ? "CurseForge" : "Modrinth";
        return new FavoriteItem { Type = type, Provider = id.Length > 0 ? provider! : "", Id = id, Title = title, Author = author ?? "", Aliases = aliases };
    }

    public ModSearchItem ToSearchItem() => new()
    {
        Id = Id, Provider = Provider, Name = Title, ProjectSlug = Slug, IconUrl = IconUrl, Author = Author, Summary = Summary
    };

    /// <summary>Whether both mean the same content: the same project, or a shared file name / mod id.</summary>
    public bool Matches(FavoriteItem other) => Type == other.Type
        && (ProjectKey != null && string.Equals(ProjectKey, other.ProjectKey, StringComparison.OrdinalIgnoreCase)
            || Aliases.Any(other.Aliases.Contains));
}

/// <summary>The player's favorite mods, resource packs, shaders and data packs, in favorites.json of the launcher folder.
/// A file that cannot be read loads as empty (kept aside as .bad); writes go through a temp file.</summary>
public sealed class ContentFavorites
{
    private static ContentFavorites? _shared;
    private static readonly JsonSerializerOptions Json = new() { WriteIndented = true, Converters = { new JsonStringEnumConverter() } };

    private readonly string _path;
    private readonly List<FavoriteItem> _items;

    public static ContentFavorites Shared => _shared ??= new ContentFavorites(Path.Combine(PathService.Instance.BaseDirectory, "favorites.json"));

    /// <summary>Raised after every change, so a star shown twice stays in step.</summary>
    public event Action? Changed;

    public ContentFavorites(string path)
    {
        _path = path;
        _items = Load(path);
    }

    /// <summary>Lower-case file name without ".disabled" and the jar/zip extension.</summary>
    public static string NormalizeFileName(string? fileName)
    {
        string name = Path.GetFileName((fileName ?? "").Trim().TrimEnd('/', '\\')).ToLowerInvariant();
        foreach (var extension in new[] { ".disabled", ".jar", ".zip" })
            if (name.EndsWith(extension, StringComparison.Ordinal)) name = name[..^extension.Length];
        return name;
    }

    public bool IsFavorite(FavoriteItem item) => _items.Any(item.Matches);

    /// <summary>Adds or removes it; returns whether it is a favorite now.</summary>
    public bool Toggle(FavoriteItem item)
    {
        bool added = _items.RemoveAll(item.Matches) == 0;
        if (added) _items.Add(item with { Aliases = item.Aliases.ToList() });
        Save();
        return added;
    }

    /// <summary>Remembers the file a favorited project was installed as, so the installed list shows its star too.</summary>
    public void NoteFile(FavoriteItem item, string fileName)
    {
        string name = NormalizeFileName(fileName);
        if (name.Length == 0 || _items.FirstOrDefault(item.Matches) is not { } stored || stored.Aliases.Contains(name)) return;
        stored.Aliases.Add(name);
        Save();
    }

    /// <summary>The favorites of one type, by title.</summary>
    public IReadOnlyList<FavoriteItem> List(ContentKind type) =>
        _items.Where(i => i.Type == type).OrderBy(i => i.Title, StringComparer.CurrentCultureIgnoreCase).ToList();

    private static List<FavoriteItem> Load(string path)
    {
        try
        {
            if (!File.Exists(path)) return new();
            var items = JsonSerializer.Deserialize<List<FavoriteItem?>>(File.ReadAllText(path), Json);
            return items?.Where(i => i is { Aliases: not null, Id: not null, Provider: not null, Title: not null }).Select(i => i!).ToList() ?? new();
        }
        catch (JsonException)
        {
            try { File.Copy(path, path + ".bad", overwrite: true); } catch (Exception e) when (e is IOException or UnauthorizedAccessException) { }
            return new();
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException) { return new(); }
    }

    private void Save()
    {
        try
        {
            Directory.CreateDirectory(Path.GetDirectoryName(Path.GetFullPath(_path))!);
            string temp = _path + ".tmp";
            File.WriteAllText(temp, JsonSerializer.Serialize(_items, Json));
            File.Move(temp, _path, overwrite: true);
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException) { } // the star still holds until the launcher closes
        Changed?.Invoke();
    }
}
