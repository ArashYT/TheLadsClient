using System;
using System.Collections.Generic;
using System.Linq;
using TheLadsLauncher.Controls.Scenes;
using Xunit;
using Xunit.Abstractions;

namespace TheLadsLauncher.Tests;

public class SceneShuffleTests(ITestOutputHelper log)
{
    private static readonly string[] Ids = ["mining", "tnt", "minecart", "furnace", "portal"];

    [Fact]
    public void EveryBagHasEachSceneOnceAndNeverStartsWithTheLastShown()
    {
        for (int seed = 0; seed < 500; seed++)
        {
            var random = new Random(seed);
            var bag = new List<string>();
            string? last = null;
            for (int refill = 0; refill < 3; refill++)
            {
                var shown = new List<string>();
                for (int i = 0; i < Ids.Length; i++) shown.Add(SceneRegistry.Take(bag, i == 0 ? last : shown[^1], Ids, random));
                Assert.Equal(Ids.Order(), shown.Order());
                Assert.NotEqual(last, shown[0]);
                Assert.Empty(bag);
                last = shown[^1];
                if (seed == 0) log.WriteLine($"bag {refill + 1}: {string.Join(", ", shown)}");
            }
        }
    }

    [Fact]
    public void UnknownSavedIdsAreSkippedAndOneSceneStillWorks()
    {
        var bag = new List<string> { "gone", "tnt" };
        Assert.Equal("tnt", SceneRegistry.Take(bag, "mining", Ids, new Random(1)));
        Assert.Equal("mining", SceneRegistry.Take(new List<string> { "gone" }, "mining", ["mining"], new Random(1)));
    }
}
