using System;
using System.Collections.Generic;
using System.Linq;

namespace TheLadsLauncher.Controls.Scenes;

/// <summary>Every startup scene, and the shuffle bag that picks one per launch.</summary>
public static class SceneRegistry
{
    /// <summary>Set to a scene id to force it (QA); the bag is left alone.</summary>
    public const string ForceVariable = "LADS_QA_SCENE";
    /// <summary>"--startup-scene &lt;id&gt;": the relaunched launcher carries on with the scene the bridge was showing.</summary>
    public const string SceneArg = "--startup-scene";

    // Adding a scene is one line here.
    public static readonly StartupScene[] All =
    [
        new MiningScene(),
        new BlockLogoScene(),
        new DayNightScene(),
        new FurnaceScene(),
        new CraftingScene(),
        new PortalScene(),
        new OreToBarScene(),
        new TntScene(),
        new MinecartScene(),
        new RedstoneScene(),
        new ParkourScene(),
    ];

    public static StartupScene? Find(string? id) => All.FirstOrDefault(s => s.Id == id);

    /// <summary>The scene for this launch; only a plain launch takes one out of the bag (and saves it).</summary>
    public static StartupScene Choose(string[] args, LauncherSettings settings)
    {
        if (Find(Environment.GetEnvironmentVariable(ForceVariable)) is { } forced) return forced;
        int index = Array.IndexOf(args, SceneArg);
        if (index >= 0 && index + 1 < args.Length && Find(args[index + 1]) is { } carried) return carried;
        // An update from a launcher that only had the pickaxe passes its block and no scene.
        if (args.Contains(UpdateBridge.MiningCycleArg) && !args.Contains(SceneArg) && Find("mining") is { } mining) return mining;
        var bag = new List<string>(settings.StartupSceneBag);
        string id = Take(bag, settings.LastStartupScene, All.Select(s => s.Id).ToArray(), Random.Shared);
        settings.StartupSceneBag = bag;
        settings.LastStartupScene = id;
        settings.Save();
        return Find(id)!;
    }

    /// <summary>Takes the next id out of <paramref name="bag"/>; an empty bag is refilled with every id in a random order that does not
    /// start with <paramref name="last"/>. Ids no scene has any more are dropped.</summary>
    public static string Take(List<string> bag, string? last, IReadOnlyList<string> ids, Random random)
    {
        bag.RemoveAll(id => !ids.Contains(id));
        if (bag.Count == 0)
        {
            var order = ids.ToArray();
            random.Shuffle(order);
            if (order.Length > 1 && order[0] == last)
            {
                int other = random.Next(1, order.Length);
                (order[0], order[other]) = (order[other], order[0]);
            }
            bag.AddRange(order);
        }
        string next = bag[0];
        bag.RemoveAt(0);
        return next;
    }
}
