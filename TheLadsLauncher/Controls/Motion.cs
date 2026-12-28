using System;
using System.Diagnostics;
using System.Linq;
using System.Runtime.CompilerServices;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Controls.Presenters;
using Avalonia.Controls.Primitives;
using Avalonia.Data;
using Avalonia.Media;
using Avalonia.Media.Transformation;
using Avalonia.Threading;
using Avalonia.VisualTree;

namespace TheLadsLauncher.Controls;

/// <summary>
/// One-shot enter/leave animations (opacity and render transform only, no layout). Nothing runs while idle. The frames are set at
/// animation priority and removed at the end, so a control ends with exactly the values its styles give it and its own
/// Transitions are never replaced. Off under Settings → Reduce motion.
///
/// A control with the class "reveal" animates whenever it becomes visible; add "fade" (no movement), "pop" (scale only) or
/// "modal" (backdrop fades, its child scales in). Popups, dialog windows and tab contents are handled here too.
/// </summary>
public static class Motion
{
    public static bool Enabled { get; set; } = true;

    private static bool _installed;
    private static readonly ConditionalWeakTable<Control, Run> Runs = new();

    private sealed class Run
    {
        public IDisposable? Opacity, Transform, HitTest;
        public int Version;
    }

    /// <summary>Call once at startup, before the first window.</summary>
    public static void Install()
    {
        if (_installed) return;
        _installed = true;

        Visual.IsVisibleProperty.Changed.AddClassHandler<Control>((c, e) =>
        {
            if (e.NewValue is not true || !c.Classes.Contains("reveal")) return;
            if (c.Classes.Contains("pop")) Pop(c);
            else if (c.Classes.Contains("modal"))
            {
                Reveal(c, 0);
                if (c is Decorator { Child: { } card }) Reveal(card, 0, 0.97);
            }
            else Reveal(c, c.Classes.Contains("fade") ? 0 : 6);
        });

        // Combo box drop-downs, context menus, flyouts and tooltips live in their own top level: theme selectors cannot reach them.
        Popup.IsOpenProperty.Changed.AddClassHandler<Popup>((p, e) =>
        {
            // Posted: at this point the popup has not been put on screen yet.
            if (e.NewValue is true) Dispatcher.UIThread.Post(() => { if (p.IsOpen && p.Child is { } child) Reveal(child, -4, 1, 120); }, DispatcherPriority.Send);
        });

        Window.WindowOpenedEvent.AddClassHandler(typeof(Window), (sender, _) =>
        {
            if (sender is not Window window || window is MainWindow or Views.GameStartupSplash) return;
            window.Classes.Set("motion", Enabled);
            if (window.Content is Control root) Reveal(root, 0, 0.97, 140);
        });

        SelectingItemsControl.SelectionChangedEvent.AddClassHandler<TabControl>((tabs, e) =>
        {
            // Lists and combo boxes inside a tab raise the same event: only the tab strip's own counts.
            if (!ReferenceEquals(e.Source, tabs) || !tabs.IsLoaded) return;
            Dispatcher.UIThread.Post(() =>
            {
                var host = tabs.GetVisualDescendants().OfType<ContentPresenter>()
                    .FirstOrDefault(p => p.Name == "PART_SelectedContentHost" && ReferenceEquals(p.TemplatedParent, tabs));
                if (host != null) Reveal(host, 4, 1, 140);
            }, DispatcherPriority.Loaded);
        });
    }

    /// <summary>Fade in, rising <paramref name="fromY"/> pixels and/or growing from <paramref name="fromScale"/>.</summary>
    public static void Reveal(Control c, double fromY = 6, double fromScale = 1, int ms = 160) => Start(c, fromY, fromScale, ms, true);

    /// <summary>Small one-shot bounce-in for badges and stars.</summary>
    public static void Pop(Control c) => Start(c, 0, 0.85, 160, false);

    private static void Start(Control c, double fromY, double fromScale, int ms, bool fade)
    {
        var run = Stop(c);
        if (!Enabled || TopLevel.GetTopLevel(c) is not { } top) return;
        double opacity = c.Opacity;
        bool move = (fromY != 0 || fromScale != 1) && (c.RenderTransform is null || c.RenderTransform.Value.IsIdentity);
        Animate(top, run, ms, k =>
        {
            if (fade) Set(c, Visual.OpacityProperty, 0.01 + (opacity - 0.01) * k, ref run.Opacity);
            if (move) Set<ITransform?>(c, Visual.RenderTransformProperty, Transform(fromY * (1 - k), fromScale + (1 - fromScale) * k), ref run.Transform);
        }, () => Stop(c));
    }

    /// <summary>Fade a control out, then hide it. A <see cref="Reveal"/> or <see cref="Cancel"/> in between keeps it shown.</summary>
    public static void FadeOut(Control c, int ms = 140)
    {
        var run = Stop(c);
        if (!Enabled || !c.IsVisible || TopLevel.GetTopLevel(c) is not { } top) { c.IsVisible = false; return; }
        double opacity = c.Opacity;
        Set(c, Avalonia.Input.InputElement.IsHitTestVisibleProperty, false, ref run.HitTest);
        Animate(top, run, ms, k => Set(c, Visual.OpacityProperty, opacity * (1 - k), ref run.Opacity),
            () => { c.IsVisible = false; Stop(c); });
    }

    /// <summary>Ends a running animation at once: the control shows its own values again.</summary>
    public static void Cancel(Control c) => Stop(c);

    private static Run Stop(Control c)
    {
        var run = Runs.GetOrCreateValue(c);
        run.Version++;
        run.Opacity?.Dispose();
        run.Transform?.Dispose();
        run.HitTest?.Dispose();
        run.Opacity = run.Transform = run.HitTest = null;
        return run;
    }

    // The new value goes in before the old one is removed, so the base value never shows (or starts a transition) in between.
    private static void Set<T>(Control c, StyledProperty<T> property, T value, ref IDisposable? handle)
    {
        var next = c.SetValue(property, value, BindingPriority.Animation);
        handle?.Dispose();
        handle = next;
    }

    private static ITransform Transform(double y, double scale)
    {
        var builder = TransformOperations.CreateBuilder(2);
        builder.AppendTranslate(0, y);
        builder.AppendScale(scale, scale);
        return builder.Build();
    }

    private static void Animate(TopLevel top, Run run, int ms, Action<double> apply, Action done)
    {
        int version = run.Version;
        var clock = new Stopwatch();
        apply(0);
        void Frame(TimeSpan _)
        {
            if (run.Version != version) return;
            if (!clock.IsRunning) clock.Start(); // from the first frame: a slow first layout does not eat the animation
            double t = Math.Min(1, clock.Elapsed.TotalMilliseconds / ms);
            apply(1 - Math.Pow(1 - t, 3)); // ease-out cubic
            if (t >= 1) done();
            else top.RequestAnimationFrame(Frame);
        }
        top.RequestAnimationFrame(Frame);
        // A window that stops drawing (closing, minimized) must not leave the control half transparent.
        DispatcherTimer.RunOnce(() => { if (run.Version == version) done(); }, TimeSpan.FromMilliseconds(ms + 60));
    }
}
