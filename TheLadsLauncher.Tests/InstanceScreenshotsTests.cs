using System;
using System.IO;
using TheLadsLauncher.Services;
using Xunit;

namespace TheLadsLauncher.Tests;

public class InstanceScreenshotsTests
{
    [Fact]
    public void MovesIntoTheGlobalFolderAndKeepsBothOnANameClash()
    {
        var root = Directory.CreateTempSubdirectory("lads-shots-").FullName;
        try
        {
            var instance = new ModpackInstance { Id = "a", Directory = Path.Combine(root, "a") };
            var source = Directory.CreateDirectory(Path.Combine(instance.GameDirectory, "screenshots")).FullName;
            var global = Directory.CreateDirectory(Path.Combine(root, "global")).FullName;
            File.WriteAllText(Path.Combine(source, "new.png"), "new");
            File.WriteAllText(Path.Combine(source, "copied.png"), "same");
            File.WriteAllText(Path.Combine(global, "copied.png"), "same");
            File.WriteAllText(Path.Combine(source, "clash.png"), "instance");
            File.WriteAllText(Path.Combine(global, "clash.png"), "global");

            Assert.Equal(3, InstanceScreenshots.Move(instance, global));

            Assert.Empty(Directory.GetFiles(source));
            Assert.Equal(4, Directory.GetFiles(global).Length);
            Assert.Equal("global", File.ReadAllText(Path.Combine(global, "clash.png")));
            Assert.Equal("instance", File.ReadAllText(Path.Combine(global, "clash (2).png")));
        }
        finally { Directory.Delete(root, true); }
    }

    [Fact]
    public void LeavesAnotherLaunchersInstanceAlone()
    {
        var root = Directory.CreateTempSubdirectory("lads-shots-").FullName;
        try
        {
            var instance = new ModpackInstance { Id = "x", ExternalGameDirectory = root };
            var file = Path.Combine(Directory.CreateDirectory(Path.Combine(root, "screenshots")).FullName, "a.png");
            File.WriteAllText(file, "a");

            Assert.Equal(0, InstanceScreenshots.Move(instance, Path.Combine(root, "global")));
            Assert.True(File.Exists(file));
        }
        finally { Directory.Delete(root, true); }
    }
}
