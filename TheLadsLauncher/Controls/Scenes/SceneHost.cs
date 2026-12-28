using System;
using System.Diagnostics;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Media;
using Avalonia.Threading;
using TheLadsLauncher.Controls.Scenes;

namespace TheLadsLauncher.Controls;

/// <summary>Shows one <see cref="StartupScene"/> on the shared clock: the frame loop, and freeze/resume/stop for previews and the bridge.</summary>
public sealed class SceneHost : Control
{
    private readonly DispatcherTimer _watchdog = new() { Interval = TimeSpan.FromMilliseconds(250) };
    private readonly Stopwatch _sinceFrame = Stopwatch.StartNew();
    private readonly Stopwatch _sincePaint = Stopwatch.StartNew();
    private double? _frozen;
    private double _progress;
    private bool _running;
    private int _loop; // bumped on every (re)start so a frame request left over from an earlier loop ends instead of doubling the rate

    public SceneHost()
    {
        ClipToBounds = true;
        _watchdog.Tick += (_, _) => { if (_running && _sinceFrame.ElapsedMilliseconds > 300 && OnScreen) StartLoop(); };
    }

    public StartupScene Scene { get; set; } = SceneRegistry.All[0];

    /// <summary>Keeps this loop (its seeded variety) for every repeat instead of moving on to the next one; the relaunched launcher
    /// uses it so the loop the bridge was playing is the loop it shows.</summary>
    public int? PinnedCycle { get; set; }

    /// <summary>Which loop of <see cref="Scene"/> the shared clock is on right now.</summary>
    public int CurrentCycle => (int)Math.Floor(StartupScene.Now / Scene.CycleSeconds);

    /// <summary>What the progress bar shows, 0..1.</summary>
    public double Progress
    {
        get => _progress;
        set { if (_progress == value) return; _progress = value; InvalidateVisual(); }
    }

    /// <summary>Shows one exact moment (previews, reduced motion) instead of the live clock.</summary>
    public void Freeze(double seconds) { _frozen = seconds; _running = false; _watchdog.Stop(); InvalidateVisual(); }
    public void Stop() { _running = false; _watchdog.Stop(); LogQaFps(); }

    // QA only (LADS_QA_SCENE set): frames this control really painted, appended to %TEMP%\lads-scene-fps.txt when the scene stops.
    private int _painted;
    private readonly System.Diagnostics.Stopwatch _paintedFor = new();
    private void LogQaFps()
    {
        if (_painted < 30 || Environment.GetEnvironmentVariable(SceneRegistry.ForceVariable) is not { Length: > 0 }) return;
        try { System.IO.File.AppendAllText(System.IO.Path.Combine(System.IO.Path.GetTempPath(), "lads-scene-fps.txt"), $"{Scene.Id} {(_painted - 1) / _paintedFor.Elapsed.TotalSeconds:0.0} fps over {_paintedFor.Elapsed.TotalSeconds:0.0} s\n"); } catch { }
        _painted = 0; _paintedFor.Reset();
    }

    /// <summary>Back to the live clock after <see cref="Freeze"/> (the launcher keeps animating if the bridge could not take over).</summary>
    public void Resume()
    {
        _frozen = null;
        if (VisualRoot != null) Start();
    }

    private void Start()
    {
        if (_frozen != null || _running) return;
        _running = true;
        _watchdog.Start();
        StartLoop();
    }

    private bool OnScreen => IsEffectivelyVisible && TopLevel.GetTopLevel(this) is not Window { WindowState: WindowState.Minimized };

    // A frame request can be dropped (window minimised or hidden, a surface being recreated); the watchdog restarts the chain then.
    private void StartLoop()
    {
        int loop = ++_loop;
        void Frame(TimeSpan _)
        {
            if (!_running || loop != _loop || !OnScreen) return; // off screen: the watchdog resumes it
            _sinceFrame.Restart();
            // 30 fps: the scene reads the wall clock, so fewer frames do not slow it. 28 ms so a 60 Hz clock lands on every 2nd frame.
            if (_sincePaint.ElapsedMilliseconds >= 28) { _sincePaint.Restart(); InvalidateVisual(); }
            TopLevel.GetTopLevel(this)?.RequestAnimationFrame(Frame);
        }
        TopLevel.GetTopLevel(this)?.RequestAnimationFrame(Frame);
    }

    protected override void OnAttachedToVisualTree(VisualTreeAttachmentEventArgs e)
    {
        base.OnAttachedToVisualTree(e);
        Start();
    }

    protected override void OnDetachedFromVisualTree(VisualTreeAttachmentEventArgs e) { Stop(); base.OnDetachedFromVisualTree(e); }

    public override void Render(DrawingContext context)
    {
        base.Render(context);
        if (Bounds.Width < 40 || Bounds.Height < 40) return;
        if (_running) { if (_painted++ == 0) _paintedFor.Restart(); }
        Scene.Paint(context, _frozen ?? StartupScene.Now, PinnedCycle, Progress);
    }
}
