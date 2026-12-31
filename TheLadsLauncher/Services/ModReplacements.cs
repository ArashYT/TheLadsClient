using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;

namespace TheLadsLauncher.Services;

/// <summary>A mod the player adds that does the work of bundled ones: while it is enabled those are left out of the launch.
/// Nothing is saved as the player's choice; <see cref="Marker"/> remembers what was on, so it comes back without that mod.</summary>
internal static class ModReplacements
{
    /// <summary>In .lads-mod-cache: the ids this rule switched off that would otherwise be on, one per line.</summary>
    public const string Marker = "switched-off-by-replacement";

    private static readonly (string Mod, string Name, string[] Replaces)[] Rules =
    [
        ("antimatter", "Antimatter", ["sodium", "sodium-extra", "reeses-sodium-options", "iris", "euphoria_patcher",
            "lithium", "c2me", "scalablelux", "badoptimizations"])
    ];

    /// <summary>Bundled id to leave out, with the name of the mod that replaces it. <paramref name="jars"/> are the jars in Mods:
    /// a saved choice for the replacing mod beats its file name.</summary>
    public static Dictionary<string, string> Find(IReadOnlyCollection<(FabricModInfo Info, bool Disabled)> jars,
        Func<string, bool?> choice, IReadOnlyCollection<string> bundled)
    {
        var replaced = new Dictionary<string, string>(StringComparer.Ordinal);
        foreach (var rule in Rules)
        {
            var copies = jars.Where(j => j.Info.Id == rule.Mod).ToList();
            if (copies.Count == 0 || !(choice(rule.Mod) ?? copies.Any(j => !j.Disabled))) continue;
            foreach (var id in rule.Replaces.Where(bundled.Contains)) replaced.TryAdd(id, rule.Name);
        }
        AddDependents(replaced, jars.Select(j => j.Info).ToList(), bundled);
        return replaced;
    }

    /// <summary>Adds the bundled mods that need something only a left-out mod provides.</summary>
    public static void AddDependents(Dictionary<string, string> replaced, IReadOnlyCollection<FabricModInfo> mods,
        IReadOnlyCollection<string> bundled)
    {
        static IEnumerable<string> Ids(FabricModInfo mod) =>
            FabricModMetadata.ClientModules(mod).SelectMany(m => m.Provides.Append(m.Id)).Append(mod.Id);
        for (var added = replaced.Count > 0; added;)
        {
            added = false;
            var staying = mods.Where(m => !replaced.ContainsKey(m.Id)).SelectMany(Ids).ToHashSet(StringComparer.Ordinal);
            var gone = mods.Where(m => replaced.ContainsKey(m.Id)).SelectMany(Ids).Concat(replaced.Keys)
                .Where(id => !staying.Contains(id)).ToHashSet(StringComparer.Ordinal);
            foreach (var mod in mods.Where(m => bundled.Contains(m.Id) && !replaced.ContainsKey(m.Id)))
            {
                var needed = FabricModMetadata.ClientModules(mod).SelectMany(m => m.Depends.Keys).FirstOrDefault(gone.Contains);
                if (needed == null) continue;
                replaced[mod.Id] = replaced.GetValueOrDefault(needed) ?? replaced.Values.First();
                added = true;
            }
        }
    }

    public static HashSet<string> ReadSwitchedOff(string cache)
    {
        var path = Path.Combine(cache, Marker);
        return (File.Exists(path) ? File.ReadAllLines(path) : []).ToHashSet(StringComparer.Ordinal);
    }
}
