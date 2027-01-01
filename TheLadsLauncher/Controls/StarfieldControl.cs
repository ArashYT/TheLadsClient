using System;
using System.Collections.Generic;
using Avalonia;
using Avalonia.Media;

namespace TheLadsLauncher.Controls;

/// <summary>Twinkling stars and a faint shooting star over the Play page's galaxy. Time only moves through Advance.</summary>
public class StarfieldControl : Avalonia.Controls.Control
{
    private const int StarCount = 110, AlphaBuckets = 24;
    private const double ShootPeriod = 6.5, ShootDuration = 0.9;

    private readonly record struct Star(double X, double Y, double Radius, double Alpha, double Speed, double Phase, bool Pink);

    private static readonly Star[] Stars = CreateStars();
    private static readonly Dictionary<int, SolidColorBrush> Brushes = new();

    private double _time;

    public bool Animated { get; set; } = true;

    public StarfieldControl() => IsHitTestVisible = false;

    public void Advance(double seconds)
    {
        _time += seconds;
        InvalidateVisual();
    }

    private static Star[] CreateStars()
    {
        var rng = new Random(7);
        var stars = new Star[StarCount];
        for (int i = 0; i < stars.Length; i++)
        {
            // Most stars sit in the right 60 %: the left side is under the dark gradient and the page text.
            double x = rng.NextDouble() < 0.8 ? 0.4 + rng.NextDouble() * 0.6 : rng.NextDouble() * 0.4;
            double radius = rng.NextDouble() < 0.06 ? 1.4 + rng.NextDouble() * 0.4 : 0.5 + rng.NextDouble() * 0.9;
            stars[i] = new Star(x, rng.NextDouble(), radius, 0.25 + rng.NextDouble() * 0.6,
                0.6 + rng.NextDouble() * 1.6, rng.NextDouble() * Math.PI * 2, rng.Next(5) == 0);
        }
        return stars;
    }

    private static SolidColorBrush BrushFor(bool pink, double alpha)
    {
        int bucket = (int)Math.Round(Math.Clamp(alpha, 0, 1) * (AlphaBuckets - 1));
        int key = (pink ? AlphaBuckets : 0) + bucket;
        if (!Brushes.TryGetValue(key, out var brush))
        {
            byte a = (byte)(bucket * 255 / (AlphaBuckets - 1));
            Brushes[key] = brush = new SolidColorBrush(pink ? Color.FromArgb(a, 0xFF, 0xC9, 0xCF) : Color.FromArgb(a, 0xFF, 0xFF, 0xFF));
        }
        return brush;
    }

    public override void Render(DrawingContext context)
    {
        double w = Bounds.Width, h = Bounds.Height;
        if (w <= 0 || h <= 0) return;

        using (context.PushClip(new Rect(Bounds.Size)))
        {
            foreach (var s in Stars)
            {
                double alpha = s.Alpha * (Animated ? 0.55 + 0.45 * Math.Sin(_time * s.Speed + s.Phase) : 0.8);
                context.DrawEllipse(BrushFor(s.Pink, alpha), null, new Point(s.X * w, s.Y * h), s.Radius, s.Radius);
            }
            if (Animated) DrawShootingStar(context, w, h);
        }
    }

    private void DrawShootingStar(DrawingContext context, double w, double h)
    {
        double age = _time % ShootPeriod;
        if (age >= ShootDuration) return;

        // Same period, same start point: a hash of the period index, not a stateful RNG.
        uint hash = unchecked((uint)(long)(_time / ShootPeriod) * 2654435761u);
        double t = age / ShootDuration, travel = w * 0.22;
        var direction = new Vector(-0.91, 0.41);
        var start = new Point(w * (0.65 + (hash >> 24) / 255.0 * 0.3), h * (0.06 + ((hash >> 16) & 0xFF) / 255.0 * 0.28));
        var head = start + direction * (travel * t);
        var tail = head - direction * Math.Min(travel * t, travel * 0.4);
        byte alpha = (byte)(255 * 0.55 * Math.Sin(Math.PI * t));

        var brush = new LinearGradientBrush
        {
            StartPoint = new RelativePoint(tail, RelativeUnit.Absolute),
            EndPoint = new RelativePoint(head, RelativeUnit.Absolute),
            GradientStops =
            {
                new GradientStop(Color.FromArgb(0, 0xFF, 0xFF, 0xFF), 0),
                new GradientStop(Color.FromArgb(alpha, 0xFF, 0xFF, 0xFF), 1),
            },
        };
        context.DrawLine(new Pen(brush, 1.2, lineCap: PenLineCap.Round), tail, head);
    }
}
