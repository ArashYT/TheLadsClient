using System.Text;
using SkiaSharp;
using TheLadsLauncher;
using TheLadsLauncher.Services;
using Xunit;

namespace TheLadsLauncher.Tests;

public sealed class ReleaseNoteMediaTests
{
    private const string Branch = "https://raw.githubusercontent.com/ArashYT/TheLadsClient/patch-media/";

    [Theory]
    [InlineData("1.16.0/before-after.png")]
    [InlineData("1.17.5/emotes.webp")]
    [InlineData("1.0.0/a_b.JPG")]
    [InlineData("1.0.0/a.jpeg")]
    [InlineData("1.0.0/a.gif")]
    public void ReadsPictureLinesOfThePatchMediaBranch(string path)
    {
        Assert.True(ReleaseNotes.TryParseMedia($"![Before (1.15.4) and after]({Branch}{path})", out string caption, out string url));
        Assert.Equal("Before (1.15.4) and after", caption);
        Assert.Equal(Branch + path, url);
    }

    [Theory]
    [InlineData("![x](https://example.com/patch-media/1.0.0/a.png)")]
    [InlineData("![x](https://raw.githubusercontent.com/Someone/TheLadsClient/patch-media/1.0.0/a.png)")]
    [InlineData("![x](http://raw.githubusercontent.com/ArashYT/TheLadsClient/patch-media/1.0.0/a.png)")]
    [InlineData("![x](" + Branch + "1.0.0/../../main/a.png)")]
    [InlineData("![x](" + Branch + "1.0.0/%2e%2e/a.png)")]
    [InlineData("![x](" + Branch + "1.0.0\\a.png)")]
    [InlineData("![x](" + Branch + "1.0.0/a.png?raw=1)")]
    [InlineData("![x](" + Branch + "1.0.0/a.png#top)")]
    [InlineData("![x](" + Branch + "1.0.0/a.mp4)")]
    [InlineData("![x](" + Branch + "1.0.0/a.exe)")]
    [InlineData("![x](" + Branch + "C:/a.png)")]
    [InlineData("![x](" + Branch + "1.0.0/a.png) and more")]
    [InlineData("A line of text about " + Branch + "1.0.0/a.png")]
    [InlineData("- A bullet")]
    public void RefusesEverythingElse(string line)
    {
        Assert.False(ReleaseNotes.TryParseMedia(line, out string caption, out string url));
        Assert.Equal("", caption + url);
    }

    [Fact]
    public void EveryPictureInTheShippedNotesIsAccepted()
    {
        var folder = new DirectoryInfo(AppContext.BaseDirectory);
        while (folder != null && !Directory.Exists(Path.Combine(folder.FullName, "docs", "releases"))) folder = folder.Parent;
        Assert.NotNull(folder);
        var lines = Directory.GetFiles(Path.Combine(folder!.FullName, "docs", "releases"), "*.md")
            .SelectMany(File.ReadAllLines).Select(l => l.Trim()).Where(l => l.StartsWith("![")).ToList();
        Assert.NotEmpty(lines);
        Assert.All(lines, l => Assert.True(ReleaseNotes.TryParseMedia(l, out _, out _), l));
    }

    [Fact]
    public void StepsThroughAnAnimatedWebpInOrderAndStartsAgain()
    {
        SKColor[] colors = { SKColors.Red, SKColors.Lime, SKColors.Blue };
        int[] durations = { 16, 17, 250 };
        string file = Path.Combine(Path.GetTempPath(), $"lads-note-{Guid.NewGuid():N}.webp");
        File.WriteAllBytes(file, AnimatedWebp(colors, durations));
        try
        {
            using var clip = ReleaseClipStepper.Open(file)!;
            Assert.Equal((3, 32, 16), (clip.FrameCount, clip.Width, clip.Height));
            for (int step = 0; step < 7; step++) // two loops and a frame
            {
                int i = step % 3;
                Assert.True(clip.Decode(i));
                Assert.Equal(colors[i], clip.Output().GetPixel(5, 5));
                Assert.Equal(durations[i], clip.Duration(i));
            }
        }
        finally { File.Delete(file); }
    }

    [Fact]
    public void ShrinksWidePicturesToThePresentedWidth()
    {
        string file = Path.Combine(Path.GetTempPath(), $"lads-note-{Guid.NewGuid():N}.png");
        using (var bitmap = new SKBitmap(2560, 600))
        {
            bitmap.Erase(SKColors.Red);
            using var data = bitmap.Encode(SKEncodedImageFormat.Png, 100);
            File.WriteAllBytes(file, data.ToArray());
        }
        try
        {
            using var clip = ReleaseClipStepper.Open(file)!;
            Assert.True(clip.Decode(0));
            var shown = clip.Output();
            Assert.Equal((1, 1280, 300), (clip.FrameCount, shown.Width, shown.Height));
            Assert.Equal(SKColors.Red, shown.GetPixel(640, 150));
        }
        finally { File.Delete(file); }
    }

    [Fact]
    public void PruneDropsTheLongestUnreadFilesButNeverTheNewDownload()
    {
        var root = Directory.CreateTempSubdirectory("lads-media-").FullName;
        try
        {
            string[] names = { "new", "old", "middle", "recent" };
            for (int i = 0; i < names.Length; i++)
            {
                string path = Path.Combine(root, names[i]);
                File.WriteAllBytes(path, new byte[100]);
                File.SetLastAccessTimeUtc(path, DateTime.UtcNow.AddDays(-10 + i));
            }
            ReleaseNoteMedia.Prune(root, Path.Combine(root, "new"), 250);
            Assert.Equal(new[] { "new", "recent" }, Directory.GetFiles(root).Select(Path.GetFileName).Order());
        }
        finally { Directory.Delete(root, true); }
    }

    // SkiaSharp makes still WebPs; the animation is their frames in a RIFF container (VP8X + ANIM + one ANMF each).
    private static byte[] AnimatedWebp(SKColor[] colors, int[] durations)
    {
        const int width = 32, height = 16;
        static byte[] Int24(int v) => new[] { (byte)v, (byte)(v >> 8), (byte)(v >> 16) };
        static byte[] Chunk(string type, byte[] body) => Encoding.ASCII.GetBytes(type).Concat(BitConverter.GetBytes(body.Length))
            .Concat(body).Concat(new byte[body.Length & 1]).ToArray();
        var riff = new List<byte>(Encoding.ASCII.GetBytes("WEBP"));
        riff.AddRange(Chunk("VP8X", new byte[] { 0x02, 0, 0, 0 }.Concat(Int24(width - 1)).Concat(Int24(height - 1)).ToArray()));
        riff.AddRange(Chunk("ANIM", new byte[6]));
        for (int i = 0; i < colors.Length; i++)
        {
            using var bitmap = new SKBitmap(width, height);
            bitmap.Erase(colors[i]);
            using var pixels = bitmap.PeekPixels();
            using var still = pixels.Encode(new SKWebpEncoderOptions(SKWebpEncoderCompression.Lossless, 100))!;
            var image = still.ToArray().AsSpan(12).ToArray(); // the VP8L chunk, without the RIFF header
            riff.AddRange(Chunk("ANMF", new byte[6].Concat(Int24(width - 1)).Concat(Int24(height - 1)).Concat(Int24(durations[i]))
                .Append((byte)0x02).Concat(image).ToArray()));
        }
        return Chunk("RIFF", riff.ToArray());
    }
}
