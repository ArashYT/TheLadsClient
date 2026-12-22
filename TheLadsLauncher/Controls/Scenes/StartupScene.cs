using System;
using Avalonia;
using Avalonia.Media;

namespace TheLadsLauncher.Controls.Scenes;

/// <summary>One moment of a scene: everything <see cref="StartupScene.Draw"/> may depend on. Coordinates are canvas DIPs.</summary>
/// <param name="Width">Scene canvas width (600, the progress bar's).</param>
/// <param name="Height">Scene canvas height (290: top of the stage down to the bottom of the bar).</param>
/// <param name="T">Seconds on the shared clock. Not periodic when the loop is pinned: animate from Local and Loop.</param>
/// <param name="Local">T mod the scene's CycleSeconds.</param>
/// <param name="Loop">Loop number (seeded variety); stays fixed while pinned.</param>
/// <param name="Progress">0..1, what the bar shows.</param>
/// <param name="BarRect">The segmented progress bar (drawn underneath the scene).</param>
/// <param name="TitleRect">The title and percent row; keep it clear.</param>
/// <param name="StageRect">The free 440x200 area above the title row.</param>
public readonly record struct SceneFrame(double Width, double Height, double T, double Local, int Loop, double Progress,
    Rect BarRect, Rect TitleRect, Rect StageRect)
{
    public const double CanvasWidth = 600, CanvasHeight = 290;
    public static readonly Rect Stage = new(80, 0, 440, 200);
    public static readonly Rect Title = new(0, 224, 600, 30);
    public static readonly Rect Bar = new(0, 268, 600, 22);
    /// <summary>The bar has 20 blocks with 4 px gaps between them.</summary>
    public const int BarBlocks = 20;
    public const double BarGap = 4;

    /// <summary>Block <paramref name="index"/> (0..19) of the bar.</summary>
    public Rect BarBlock(int index)
    {
        double width = (BarRect.Width - (BarBlocks - 1) * BarGap) / BarBlocks;
        return new Rect(BarRect.X + index * (width + BarGap), BarRect.Y, width, BarRect.Height);
    }

    /// <summary>X of the fill's right edge.</summary>
    public double FillX => BarRect.X + BarRect.Width * Progress;
}

/// <summary>One startup/update animation. A pure function of <see cref="SceneFrame"/>: no state, loops seamlessly, right at any progress.</summary>
public abstract class StartupScene
{
    // Wall-clock time since a fixed epoch: the launcher, the update bridge and the relaunched launcher all show the same moment of the scene.
    public static readonly DateTime Epoch = new(2026, 1, 1, 0, 0, 0, DateTimeKind.Utc);

    /// <summary>Seconds on the shared clock (see <see cref="Epoch"/>).</summary>
    public static double Now => (DateTime.UtcNow - Epoch).TotalSeconds;

    /// <summary>Stable name: saved in the shuffle bag and passed to the relaunched launcher.</summary>
    public abstract string Id { get; }

    /// <summary>Loop length, 3 to 8 seconds.</summary>
    public abstract double CycleSeconds { get; }

    /// <summary>The one frame shown with reduced motion (seconds into the loop).</summary>
    public virtual double ReducedMotionTime => 0;

    public abstract void Draw(DrawingContext context, SceneFrame frame);

    /// <summary>The frame at shared-clock time <paramref name="t"/>; a pinned loop keeps its seed for every repeat.</summary>
    public SceneFrame FrameAt(double t, int? pinnedLoop, double progress)
    {
        double whole = Math.Floor(t / CycleSeconds);
        return new SceneFrame(SceneFrame.CanvasWidth, SceneFrame.CanvasHeight, t, t - whole * CycleSeconds, pinnedLoop ?? (int)whole,
            Math.Clamp(progress, 0, 1), SceneFrame.Bar, SceneFrame.Title, SceneFrame.Stage);
    }

    /// <summary>Draws one frame clipped to the canvas, whose top-left is the context's origin.</summary>
    public void Paint(DrawingContext context, double t, int? pinnedLoop, double progress)
    {
        var frame = FrameAt(t, pinnedLoop, progress);
        using (context.PushClip(new Rect(0, 0, frame.Width, frame.Height)))
        using (context.PushRenderOptions(new RenderOptions { BitmapInterpolationMode = Avalonia.Media.Imaging.BitmapInterpolationMode.None }))
            Draw(context, frame);
    }
}
