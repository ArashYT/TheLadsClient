using System.Diagnostics;
using System.IO;
using System.Linq;
using TheLadsLauncher.Services;
using Xunit;

namespace TheLadsLauncher.Tests;

public class QuickLaunchClassPathTests
{
    [Fact]
    public void MissingClassPathEntries_ReportsOnlyDeletedJars()
    {
        string dir = Path.Combine(Path.GetTempPath(), "lads-cp-" + Path.GetRandomFileName());
        Directory.CreateDirectory(dir);
        try
        {
            string present = Path.Combine(dir, "lwjgl.jar");
            string gone = Path.Combine(dir, "lwjgl-freetype.jar");
            File.WriteAllText(present, "x");

            var start = new ProcessStartInfo { Arguments = $"-Xmx2G -cp \"{present}{Path.PathSeparator}{gone}\" net.minecraft.client.main.Main" };
            var entries = LaunchService.ClassPathEntries(start);

            Assert.Equal(2, entries.Count);
            Assert.Equal(new[] { gone }, LaunchService.MissingClassPathEntries(entries).ToArray());
            Assert.Empty(LaunchService.MissingClassPathEntries(new[] { present }));
        }
        finally { Directory.Delete(dir, true); }
    }
}
