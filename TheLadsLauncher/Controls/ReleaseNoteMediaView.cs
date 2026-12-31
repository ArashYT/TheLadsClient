using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Threading;
using System.Threading.Tasks;
using Avalonia;
using Avalonia.Automation;
using Avalonia.Controls;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Platform;
using Avalonia.Threading;
using Avalonia.VisualTree;
using TheLadsLauncher.Services;

namespace TheLadsLauncher.Controls;

/// <summary>
/// One release note picture or clip with its caption. Fetched when first seen. A clip is decoded frame by frame while it
/// is on screen (never held whole) and loops; it stops while hidden, scrolled away or minimized, and everything is let go
/// when the control leaves the window. Under Reduce motion it is its first frame.
/// </summary>
public sealed class ReleaseNoteMediaView : StackPanel
{
    private const double MaxPictureHeight = 420;
    private readonly string _url;
    private readonly Decorator _picture = new();
    private readonly TextBlock _problem = Muted("Picture needs an internet connection.");
    private readonly List<Visual> _watched = new();
    private Window? _window;
    private Rect? _viewport;
    private CancellationTokenSource? _load, _play;
    private Task _playing = Task.CompletedTask;
    private ReleaseClipStepper? _clip;
    private Bitmap? _bitmap;
    private Image? _image;
    private int _next;
    private bool _closed;

    /// <summary>Frames put on screen, for checks.</summary>
    internal int Presented { get; private set; }
    internal bool IsPlaying => _play != null;

    public ReleaseNoteMediaView(string url, string caption)
    {
        _url = url;
        Spacing = 4;
        Margin = new Thickness(0, 6);
        AutomationProperties.SetName(this, caption);
        Children.Add(_picture);
        if (caption.Length > 0) Children.Add(Muted(caption));
        _problem.IsVisible = false;
        Children.Add(_problem);
        _picture.Child = Placeholder();
        EffectiveViewportChanged += (_, e) => { _viewport = e.EffectiveViewport; Update(); };
    }

    private static TextBlock Muted(string text) => new() { Text = text, FontSize = 12, TextWrapping = TextWrapping.Wrap, Foreground = new SolidColorBrush(Color.Parse("#9B9EA9")) };

    private static Control Placeholder() => new Widescreen
    {
        Child = new Border { Background = new SolidColorBrush(Color.Parse("#1A1B21")), CornerRadius = new CornerRadius(8),
            Child = new TextBlock { Text = "Loading picture…", FontSize = 12, Foreground = new SolidColorBrush(Color.Parse("#9B9EA9")),
                HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center } },
    };

    /// <summary>Holds a 16:9 place as wide as there is, so little moves when the picture arrives.</summary>
    private sealed class Widescreen : Decorator
    {
        protected override Size MeasureOverride(Size available)
        {
            double width = double.IsInfinity(available.Width) ? 480 : available.Width;
            var size = new Size(width, Math.Min(MaxPictureHeight, width * 9 / 16));
            Child?.Measure(size);
            return size;
        }
    }

    protected override void OnAttachedToVisualTree(VisualTreeAttachmentEventArgs e)
    {
        base.OnAttachedToVisualTree(e);
        _closed = false;
        // No event says "effectively visible changed": watch IsVisible from here up to the window.
        for (Visual? v = this; v != null; v = v.GetVisualParent())
        {
            _watched.Add(v);
            v.PropertyChanged += Watched;
        }
        _window = TopLevel.GetTopLevel(this) as Window;
        if (_window != null)
        {
            if (!_watched.Contains(_window)) { _watched.Add(_window); _window.PropertyChanged += Watched; }
            _window.Closed += WindowClosed; // closing a window does not detach its content
        }
        Update();
    }

    protected override void OnDetachedFromVisualTree(VisualTreeAttachmentEventArgs e)
    {
        base.OnDetachedFromVisualTree(e);
        Unwatch();
        Release();
    }

    private void Unwatch()
    {
        foreach (var v in _watched) v.PropertyChanged -= Watched;
        _watched.Clear();
        if (_window != null) _window.Closed -= WindowClosed;
        _window = null;
        _viewport = null;
    }

    private void WindowClosed(object? sender, EventArgs e)
    {
        _closed = true;
        Unwatch();
        Release();
    }

    private void Watched(object? sender, AvaloniaPropertyChangedEventArgs e)
    {
        if (e.Property == IsVisibleProperty || e.Property == Window.WindowStateProperty || (sender == this && e.Property == BoundsProperty)) Update();
    }

    private bool Shown()
    {
        if (_closed || _watched.Count == 0 || _window?.WindowState == WindowState.Minimized) return false;
        foreach (var v in _watched) if (!v.IsVisible) return false;
        return true;
    }

    private void Update()
    {
        bool shown = Shown();
        if (shown && _load == null) _ = LoadAsync(_load = new CancellationTokenSource());
        bool play = shown && _clip != null && (_viewport is not { } view || view.Intersects(new Rect(Bounds.Size)));
        if (play && _play == null) Play();
        else if (!play) Pause();
    }

    private async Task LoadAsync(CancellationTokenSource load)
    {
        var token = load.Token;
        ReleaseClipStepper? clip = null;
        try
        {
            bool move = Motion.Enabled;
            string? file = await ReleaseNoteMedia.GetAsync(_url, token);
            if (file != null && !token.IsCancellationRequested)
                clip = await Task.Run(() =>
                {
                    var opened = ReleaseClipStepper.Open(file);
                    if (opened == null || opened.Decode(0)) { opened?.Output(); return opened; }
                    opened.Dispose();
                    return null;
                });
            if (token.IsCancellationRequested) return;
            if (clip == null) { Fail(); return; }
            var frame = clip.Output();
            var size = new PixelSize(clip.Width, clip.Height);
            var image = new Image { Stretch = Stretch.Uniform, StretchDirection = StretchDirection.DownOnly, MaxHeight = MaxPictureHeight };
            if (move && clip.FrameCount > 1)
            {
                var surface = new WriteableBitmap(size, new Vector(96, 96), PixelFormat.Bgra8888, AlphaFormat.Premul);
                Copy(frame, surface);
                _bitmap = surface;
                _clip = clip;
                clip = null; // ours until Release
                _next = 1;
            }
            else
            {
                _bitmap = new Bitmap(PixelFormat.Bgra8888, AlphaFormat.Premul, frame.GetPixels(), size, new Vector(96, 96), frame.RowBytes);
                RenderOptions.SetBitmapInterpolationMode(image, BitmapInterpolationMode.HighQuality);
            }
            image.Source = _bitmap;
            _image = image;
            Presented++;
            _picture.Child = new Border { CornerRadius = new CornerRadius(8), ClipToBounds = true, HorizontalAlignment = HorizontalAlignment.Left, Child = image };
            Update();
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException or ArgumentException or InvalidOperationException or OutOfMemoryException)
        {
            if (!token.IsCancellationRequested) Fail();
        }
        finally { clip?.Dispose(); }
    }

    private void Fail()
    {
        _picture.IsVisible = false;
        _problem.IsVisible = true;
    }

    private static void Copy(SkiaSharp.SKBitmap frame, WriteableBitmap surface)
    {
        using var locked = surface.Lock();
        using var source = frame.PeekPixels();
        source.ReadPixels(frame.Info, locked.Address, locked.RowBytes);
    }

    private void Play()
    {
        var play = _play = new CancellationTokenSource();
        var clip = _clip!;
        var before = _playing; // a paused run may still be inside the decoder
        _playing = Task.Run(async () =>
        {
            await before.ConfigureAwait(false);
            try { await Loop(clip, play.Token).ConfigureAwait(false); }
            catch (Exception e) when (e is OperationCanceledException or InvalidOperationException or ArgumentException) { }
        });
    }

    /// <summary>Each frame is shown at the sum of the durations before it. Late ones are shown at once; far behind, frames
    /// are decoded but not shown, so the clip keeps its speed.</summary>
    private async Task Loop(ReleaseClipStepper clip, CancellationToken token)
    {
        var clock = Stopwatch.StartNew();
        double due = 0, shown = 0;
        while (!token.IsCancellationRequested)
        {
            int index = _next % clip.FrameCount;
            int duration = clip.Duration(index);
            bool ok = clip.Decode(index);
            _next = ok ? index + 1 : 0; // a broken frame: start over
            if (!ok && index == 0) return;
            double now = clock.Elapsed.TotalMilliseconds;
            if (now - due > 500) due = now; // the PC stalled: do not race to catch up
            if (ok && (now - due < duration || now - shown > 100))
            {
                if (due - now >= 1) await Task.Delay(TimeSpan.FromMilliseconds(due - now), token).ConfigureAwait(false);
                var frame = clip.Output();
                await Dispatcher.UIThread.InvokeAsync(() =>
                {
                    if (token.IsCancellationRequested || _bitmap is not WriteableBitmap surface) return;
                    Copy(frame, surface);
                    _image?.InvalidateVisual();
                    Presented++;
                }, DispatcherPriority.Normal, token);
                shown = clock.Elapsed.TotalMilliseconds;
            }
            due += duration;
        }
    }

    private void Pause()
    {
        _play?.Cancel();
        _play = null;
    }

    private void Release()
    {
        Pause();
        _load?.Cancel();
        _load = null;
        if (_clip is { } clip)
        {
            _clip = null;
            _ = _playing.ContinueWith(_ => clip.Dispose(), TaskScheduler.Default);
        }
        if (_image != null) _image.Source = null;
        _image = null;
        _bitmap?.Dispose();
        _bitmap = null;
        _picture.Child = Placeholder();
        _picture.IsVisible = true;
        _problem.IsVisible = false;
    }
}
