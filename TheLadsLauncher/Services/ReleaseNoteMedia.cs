using System;
using System.Collections.Concurrent;
using System.IO;
using System.Linq;
using System.Net.Http;
using System.Threading;
using System.Threading.Tasks;
using SkiaSharp;

namespace TheLadsLauncher.Services;

/// <summary>The pictures and clips of the release notes: fetched from the patch-media branch once, then read from
/// &lt;data&gt;/cache/release-media/&lt;version&gt;/&lt;file&gt; (oldest looked at dropped past the budget).</summary>
public static class ReleaseNoteMedia
{
    private const long MaxFile = 20L << 20;
    private const long CacheBudget = 300L << 20;
    private static readonly HttpClient Http = CreateClient();
    private static readonly ConcurrentDictionary<string, Lazy<Task<string?>>> Downloads = new(StringComparer.Ordinal);

    private static HttpClient CreateClient()
    {
        var client = new HttpClient();
        client.DefaultRequestHeaders.UserAgent.ParseAdd(LauncherHttp.UserAgent);
        return client;
    }

    private static string Root => Path.Combine(PathService.Instance.BaseDirectory, "cache", "release-media");

    /// <summary>The local file of a release note picture, or null (offline, gone, too big, cancelled). Never throws.</summary>
    public static async Task<string?> GetAsync(string url, CancellationToken token)
    {
        if (!ReleaseNotes.IsMediaUrl(url)) return null;
        try
        {
            string root = Root;
            string file = Path.Combine(root, url[ReleaseNotes.MediaPrefix.Length..].Replace('/', Path.DirectorySeparatorChar));
            if (File.Exists(file))
            {
                try { File.SetLastAccessTimeUtc(file, DateTime.UtcNow); } catch (Exception e) when (e is IOException or UnauthorizedAccessException) { }
                return file;
            }
            // One download per picture, whoever asks; a caller giving up does not stop it (it lands in the cache).
            var download = Downloads.GetOrAdd(url, key => new Lazy<Task<string?>>(() => Task.Run(async () =>
            {
                try { return await DownloadAsync(key, root, file).ConfigureAwait(false); }
                finally { Downloads.TryRemove(key, out _); }
            })));
            return await download.Value.WaitAsync(token).ConfigureAwait(false);
        }
        catch (Exception e) when (e is OperationCanceledException or IOException or UnauthorizedAccessException or ArgumentException or NotSupportedException)
        {
            return null;
        }
    }

    private static async Task<string?> DownloadAsync(string url, string root, string file)
    {
        string part = file + ".part";
        try
        {
            using var timeout = new CancellationTokenSource(TimeSpan.FromMinutes(2));
            using var reply = await Http.GetAsync(url, HttpCompletionOption.ResponseHeadersRead, timeout.Token).ConfigureAwait(false);
            if (!reply.IsSuccessStatusCode || reply.Content.Headers.ContentLength > MaxFile) return null;
            Directory.CreateDirectory(Path.GetDirectoryName(file)!);
            await using (var stream = await reply.Content.ReadAsStreamAsync(timeout.Token).ConfigureAwait(false))
            await using (var output = File.Create(part))
            {
                var buffer = new byte[81920];
                int read;
                while ((read = await stream.ReadAsync(buffer, timeout.Token).ConfigureAwait(false)) > 0)
                {
                    if (output.Length + read > MaxFile) throw new IOException("too big");
                    await output.WriteAsync(buffer.AsMemory(0, read), timeout.Token).ConfigureAwait(false);
                }
            }
            File.Move(part, file, overwrite: true);
            Prune(root, file, CacheBudget);
            return file;
        }
        catch (Exception e) when (e is HttpRequestException or OperationCanceledException or IOException or UnauthorizedAccessException)
        {
            try { File.Delete(part); } catch (Exception x) when (x is IOException or UnauthorizedAccessException) { }
            return null;
        }
    }

    /// <summary>Deletes the longest unread files (never <paramref name="keep"/>) until the folder fits the budget.</summary>
    internal static void Prune(string root, string keep, long budget)
    {
        try
        {
            var files = new DirectoryInfo(root).GetFiles("*", SearchOption.AllDirectories);
            long total = files.Sum(f => f.Length);
            foreach (var file in files.OrderBy(f => f.LastAccessTimeUtc))
            {
                if (total <= budget) break;
                if (file.FullName.Equals(Path.GetFullPath(keep), StringComparison.OrdinalIgnoreCase)) continue;
                long length = file.Length;
                try { file.Delete(); total -= length; }
                catch (Exception e) when (e is IOException or UnauthorizedAccessException) { } // in use: next time
            }
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException) { }
    }
}

/// <summary>Steps through a picture's or clip's frames in one reused full-size buffer, so a clip of any length costs a
/// couple of frames of memory. Not thread safe: one caller at a time.</summary>
internal sealed class ReleaseClipStepper : IDisposable
{
    public const int MaxWidth = 1280;
    private readonly SKData _data;
    private readonly SKCodec _codec;
    private readonly SKCodecFrameInfo[] _frames;
    private readonly SKBitmap _buffer;
    private SKBitmap? _scaled, _saved;
    private int _held = -1, _savedIndex = -1;

    private ReleaseClipStepper(SKData data, SKCodec codec)
    {
        _data = data;
        _codec = codec;
        _frames = codec.FrameInfo;
        _buffer = new SKBitmap(new SKImageInfo(codec.Info.Width, codec.Info.Height, SKColorType.Bgra8888, SKAlphaType.Premul));
        // Stills only: shrinking a clip's frames here costs about as much as decoding them, the GPU does it for free.
        float k = _frames.Length > 1 ? 1f : Math.Min(1f, MaxWidth / (float)codec.Info.Width);
        Width = k < 1f ? MaxWidth : codec.Info.Width;
        Height = Math.Max(1, (int)Math.Round(codec.Info.Height * k));
    }

    /// <summary>Null when the file is no picture, or one too large to hold (over 4096 x 4096 pixels).</summary>
    public static ReleaseClipStepper? Open(string path)
    {
        SKData data;
        using (var file = File.OpenRead(path)) data = SKData.Create(file);
        if (data == null) return null;
        var codec = SKCodec.Create(data);
        if (codec == null || (long)codec.Info.Width * codec.Info.Height > 4096 * 4096)
        {
            codec?.Dispose();
            data.Dispose();
            return null;
        }
        return new ReleaseClipStepper(data, codec);
    }

    /// <summary>The size <see cref="Output"/> has: the picture's own; a still at most <see cref="MaxWidth"/> wide.</summary>
    public int Width { get; }
    public int Height { get; }
    public int FrameCount => Math.Max(1, _frames.Length);

    /// <summary>How long frame <paramref name="index"/> stays, in ms. Like browsers, 10 ms or less means 100.</summary>
    public int Duration(int index) => index < _frames.Length && _frames[index].Duration > 10 ? _frames[index].Duration : 100;

    /// <summary>Puts frame <paramref name="index"/> in the buffer; cheap when it follows the one already there.</summary>
    public bool Decode(int index)
    {
        int required = index < _frames.Length ? _frames[index].RequiredFrame : -1, prior = -1;
        if (required >= 0)
        {
            if (Usable(_held, required, index)) prior = _held;
            else if (_saved != null && Usable(_savedIndex, required, index))
            {
                _saved.GetPixelSpan().CopyTo(_buffer.GetPixelSpan());
                prior = _savedIndex;
            }
        }
        // Without a usable prior frame Skia rebuilds the required one itself (slower, still right).
        if (prior < 0) _buffer.Erase(SKColors.Transparent);
        else if (_frames[index].DisposalMethod == SKCodecAnimationDisposalMethod.RestorePrevious)
        {
            // A GIF frame that is undone afterwards: keep what it was drawn over.
            _saved ??= new SKBitmap(_buffer.Info);
            _buffer.GetPixelSpan().CopyTo(_saved.GetPixelSpan());
            _savedIndex = prior;
        }
        var result = _frames.Length == 0
            ? _codec.GetPixels(_buffer.Info, _buffer.GetPixels())
            : _codec.GetPixels(_buffer.Info, _buffer.GetPixels(), new SKCodecOptions(index, prior));
        bool ok = result is SKCodecResult.Success or SKCodecResult.IncompleteInput;
        _held = ok ? index : -1;
        return ok;
    }

    private bool Usable(int held, int required, int index) =>
        held >= required && held < index && _frames[held].DisposalMethod != SKCodecAnimationDisposalMethod.RestorePrevious;

    /// <summary>The decoded frame as presented (BGRA, premultiplied, <see cref="Width"/> x <see cref="Height"/>).</summary>
    public SKBitmap Output()
    {
        if (Width == _buffer.Width) return _buffer;
        _scaled ??= new SKBitmap(new SKImageInfo(Width, Height, SKColorType.Bgra8888, SKAlphaType.Premul));
        using var target = _scaled.PeekPixels();
        using var source = _buffer.PeekPixels();
        source.ScalePixels(target, new SKSamplingOptions(SKFilterMode.Linear, SKMipmapMode.Linear));
        return _scaled;
    }

    public void Dispose()
    {
        _codec.Dispose();
        _data.Dispose();
        _buffer.Dispose();
        _scaled?.Dispose();
        _saved?.Dispose();
    }
}
