using System;
using Avalonia;
using Avalonia.Media;
using Avalonia.Media.Immutable;

namespace TheLadsLauncher.Controls.Scenes;

/// <summary>A TNT block drops in, sits, swells and flashes, blows apart, and the next one drops; a fuse spark burns along the bar.</summary>
public sealed class TntScene : StartupScene
{
    private const double Cycle = 5, Drop = 0.8, Light = 2.6, Boom = 3.6, Size = 52;
    private static readonly IBrush White = Solid("#FFFFFF"), Cream = Solid("#FFF3C4"), Yellow = Solid("#FFD65A"),
        Orange = Solid("#FF8C32"), Red = Solid("#E0525B"), DeepRed = Solid("#A62A1E");
    private static readonly IBrush[] Fire = [Yellow, Orange, Red, DeepRed, Cream];
    private static readonly IBrush[] Smoke = [Solid("#4A4B52"), Solid("#6A6B72"), Solid("#8C8D94")];

    public override string Id => "tnt";
    public override double CycleSeconds => Cycle;
    public override double ReducedMotionTime => 1.6; // whole block sitting, fuse lit

    public override void Draw(DrawingContext context, SceneFrame frame)
    {
        var stage = frame.StageRect;
        var centre = new Point(stage.Center.X, stage.Y + 132);
        double local = frame.Local;
        DrawShadow(context, centre, local);
        if (local < Boom) DrawBlock(context, frame, centre);
        else DrawExplosion(context, frame, centre, local - Boom);
        if (frame.Progress < 1) DrawBarSpark(context, frame);
    }

    private static void DrawShadow(DrawingContext context, Point centre, double local)
    {
        if (local >= Boom) return;
        double landed = Ease.Span(local, 0, Drop * 0.4);
        using (context.PushOpacity(0.35 * landed))
            context.DrawEllipse(Brushes.Black, null, new Point(centre.X, centre.Y + Size * 1.04), Size * (0.5 + 0.45 * landed), Size * 0.18);
    }

    private static void DrawBlock(DrawingContext context, SceneFrame frame, Point centre)
    {
        double local = frame.Local, swell = Ease.Span(local, Light, Boom);
        double dropY = local < Drop ? -(1 - Ease.OutBounce(local / Drop)) * 200 : 0;
        // Gentle breathing while it waits, then a quick swell with a shiver.
        double scale = 1 + 0.025 * Math.Sin(local * Math.PI * 4) * Ease.Span(local, Drop, Drop + 0.3) + 0.32 * swell * swell;
        double shake = Math.Round(Math.Sin(local * 75) * 3 * swell);
        var at = new Point(centre.X + shake, centre.Y + dropY);
        var place = Matrix.CreateTranslation(-at.X, -at.Y) * Matrix.CreateScale(scale, scale) * Matrix.CreateTranslation(at.X, at.Y);
        using (context.PushTransform(place))
        {
            PixelArt.DrawCube(context, at, Size, Block.Tnt);
            if (swell > 0 && (int)((local - Light) * (6 + 10 * swell)) % 2 == 0)
                using (context.PushOpacity(0.35 + 0.55 * swell))
                    context.DrawGeometry(White, null, Silhouette(at, Size));
            if (local >= Drop)
            {
                // Fuse: a short pixel string with a spark on its tip.
                var top = new Point(at.X, at.Y - Size * 0.5);
                context.FillRectangle(Smoke[2], new Rect(top.X - 2, top.Y - 12, 4, 12));
                context.FillRectangle(Smoke[2], new Rect(top.X + 2, top.Y - 17, 4, 5));
                Crackle(context, new Point(top.X + 5, top.Y - 18), local, 6, 6 + 9 * swell, 3);
            }
        }
    }

    private static StreamGeometry Silhouette(Point front, double size)
    {
        var geometry = new StreamGeometry();
        using var path = geometry.Open();
        path.BeginFigure(new Point(front.X, front.Y - size), true);
        path.LineTo(new Point(front.X + 0.866 * size, front.Y - 0.5 * size));
        path.LineTo(new Point(front.X + 0.866 * size, front.Y + 0.5 * size));
        path.LineTo(new Point(front.X, front.Y + size));
        path.LineTo(new Point(front.X - 0.866 * size, front.Y + 0.5 * size));
        path.LineTo(new Point(front.X - 0.866 * size, front.Y - 0.5 * size));
        path.EndFigure(true);
        return geometry;
    }

    private static void DrawExplosion(DrawingContext context, SceneFrame frame, Point centre, double age)
    {
        const double End = Cycle - Boom; // nothing may outlive this, the next block starts from an empty stage
        int seed = frame.Loop * 31;
        // Smoke puffs behind: blocky, drifting up and out.
        for (int i = 0; i < 22; i++)
        {
            double a = PixelArt.Rand(seed, i, 11) * Math.PI * 2, far = 20 + PixelArt.Rand(seed, i, 12) * 90;
            double u = age / (End * (0.7 + 0.3 * PixelArt.Rand(seed, i, 13)));
            if (u >= 1) continue;
            double out_ = Ease.Out(u), s = Math.Round((16 + PixelArt.Rand(seed, i, 14) * 22) * (0.5 + 0.7 * out_));
            double x = centre.X + Math.Cos(a) * far * out_ * 1.4, y = centre.Y + Math.Sin(a) * far * 0.7 * out_ - 45 * u;
            using (context.PushOpacity(0.8 * (1 - u)))
                Puff(context, Smoke[i % 3], x, y, s);
        }
        // Fireball.
        if (age < 0.3)
        {
            double u = age / 0.3;
            using (context.PushOpacity(1 - u * u))
            {
                Puff(context, Orange, centre.X, centre.Y, Math.Round(90 + 90 * Ease.Out(u)));
                Puff(context, Yellow, centre.X, centre.Y, Math.Round(70 + 60 * Ease.Out(u)));
                Puff(context, age < 0.1 ? White : Cream, centre.X, centre.Y, Math.Round(50 + 30 * Ease.Out(u)));
            }
        }
        // Debris.
        for (int i = 0; i < 90; i++)
        {
            double life = 0.6 + PixelArt.Rand(seed, i, 1) * (End - 0.6);
            if (age >= life) continue;
            double a = PixelArt.Rand(seed, i, 2) * Math.PI * 2, v = 90 + PixelArt.Rand(seed, i, 3) * 330;
            double x = centre.X + Math.Cos(a) * v * age, y = centre.Y + Math.Sin(a) * v * age - 80 * age + 420 * age * age;
            double s = Math.Round((5 + PixelArt.Rand(seed, i, 4) * 9) * (1 - 0.6 * age / life));
            using (context.PushOpacity(1 - Ease.Span(age, life * 0.65, life)))
                context.FillRectangle(Fire[i % Fire.Length], new Rect(Math.Round(x - s / 2), Math.Round(y - s / 2), s, s));
        }
    }

    // A round-ish blob of three rectangles.
    private static void Puff(DrawingContext context, IBrush brush, double x, double y, double s)
    {
        double q = Math.Round(s / 4);
        x = Math.Round(x - s / 2); y = Math.Round(y - s / 2);
        context.FillRectangle(brush, new Rect(x + q, y, s - 2 * q, q));
        context.FillRectangle(brush, new Rect(x, y + q, s, s - 2 * q));
        context.FillRectangle(brush, new Rect(x + q, y + s - q, s - 2 * q, q));
    }

    private static void DrawBarSpark(DrawingContext context, SceneFrame frame)
    {
        var at = new Point(Math.Clamp(frame.FillX, 6, frame.BarRect.Right - 6), frame.BarRect.Y + 2);
        Puff(context, Orange, at.X, at.Y, 14);
        Puff(context, Cream, at.X, at.Y, 8);
        Crackle(context, at, frame.Local, 12, 16, 4);
    }

    // Short-lived sparks around a point; 30 steps a second, so it repeats cleanly with the loop.
    private static void Crackle(DrawingContext context, Point at, double local, int count, double reach, double size)
    {
        int tick = (int)(local * 30);
        for (int i = 0; i < count; i++)
        {
            double a = -Math.PI * PixelArt.Rand(tick, i, 21) * 1.2 + 0.3, r = reach * (0.35 + 0.65 * PixelArt.Rand(tick, i, 22));
            context.FillRectangle(i % 2 == 0 ? Yellow : Orange,
                new Rect(Math.Round(at.X + Math.Cos(a) * r - size / 2), Math.Round(at.Y + Math.Sin(a) * r - size / 2), size, size));
        }
    }

    private static IBrush Solid(string hex) => new ImmutableSolidColorBrush(Color.Parse(hex));
}
