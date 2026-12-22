using System;
using Avalonia;
using Avalonia.Media;
using Avalonia.Media.Immutable;

namespace TheLadsLauncher.Controls.Scenes;

/// <summary>A pickaxe mines a ruby ore block; every strike throws rubies that arc down onto the progress bar.</summary>
public sealed class OreToBarScene : StartupScene
{
    private const int Hits = 6;
    private const double Drop = 0.55, Hit = 0.62, Impact = 0.36, Break = 0.45, Cycle = Drop + Hits * Hit + Break;
    private const double ImpactAngle = 20, Flight = 0.5, PopTime = 0.2;

    private static readonly IBrush Outline = Solid(0x5A, 0x0F, 0x1A), Dark = Solid(0x8E, 0x1F, 0x2A), Red = Solid(0xD1, 0x3A, 0x45),
        Light = Solid(0xFF, 0x9A, 0xA0), White = Solid(255, 255, 255);
    // o outline, D dark, R ruby, H glint
    private static readonly string[] Gem = [" oooo ", "oHHRRo", "oHRRRo", "oRRRDo", "oRDDDo", " oooo "];
    private static readonly Color[] Sparks = [Color.Parse("#FF9AA0"), Color.Parse("#D13A45"), Color.Parse("#FFFFFF"), Color.Parse("#E0525B")];

    public override string Id => "ore-to-bar";
    public override double CycleSeconds => Cycle;
    public override double ReducedMotionTime => Drop + 3 * Hit + Impact + 0.22; // a ruby in mid air

    public override void Draw(DrawingContext context, SceneFrame frame)
    {
        var stage = frame.StageRect;
        double L = 58, cx = stage.X + stage.Width * 0.55, cy = stage.Y + stage.Height * 0.56;
        var impactAt = new Point(cx - 0.25 * L, cy - 0.55 * L);
        DrawMine(context, frame, stage, cx, cy, L, impactAt);
        for (int k = 0; k < Hits; k++)
        {
            double since = frame.Local - (Drop + k * Hit + Impact);
            if (since < -Hit) since += Cycle; // the last strike is still landing when the loop restarts
            if (frame.Progress >= 1)
            {
                // The whole bar gets showered once per loop, left to right.
                int first = k * SceneFrame.BarBlocks / Hits, next = (k + 1) * SceneFrame.BarBlocks / Hits;
                for (int i = first; i < next; i++)
                    Throw(context, frame, impactAt, frame.BarBlock(i).Center.X, i, since - (i - first) * 0.045, 1);
            }
            else
            {
                double x = frame.BarBlock(Math.Min(SceneFrame.BarBlocks - 1, (int)(frame.Progress * SceneFrame.BarBlocks))).Center.X;
                Throw(context, frame, impactAt, x, frame.Loop * 7 + k, since, 1.25);
            }
        }
    }

    private static void Throw(DrawingContext context, SceneFrame frame, Point from, double toX, int seed, double age, double size)
    {
        if (age < 0 || age >= Flight + PopTime) return;
        var bar = frame.BarRect;
        if (age < Flight)
        {
            double arc = 45 + 35 * PixelArt.Rand(seed, 3, 1);
            Point At(double a)
            {
                double u = a / Flight;
                return new Point(from.X + (toX - from.X) * u, from.Y + (bar.Y - from.Y) * u * u - arc * 4 * u * (1 - u));
            }
            for (int i = 2; i >= 1; i--)
                if (age > i * 0.03)
                    using (context.PushOpacity(0.45 / i))
                        DrawGem(context, At(age - i * 0.03), 2.5 * size);
            DrawGem(context, At(age), 3 * size);
            return;
        }
        double t = (age - Flight) / PopTime;
        var block = frame.BarBlock(Math.Clamp((int)((toX - bar.X) / bar.Width * SceneFrame.BarBlocks), 0, SceneFrame.BarBlocks - 1));
        double grow = Math.Round(6 * Math.Sin(Math.PI * Math.Min(1, t * 1.4)));
        using (context.PushOpacity(1 - t))
            context.FillRectangle(White, new Rect(block.X - Math.Min(grow, 2), block.Y - grow, block.Width + 2 * Math.Min(grow, 2), block.Height + grow));
        PixelArt.Chips(context, Sparks, seed * 13 + 5, age - Flight, new Point(toX, bar.Y), 6, 36, lift: 0.9, liftRange: 1.2);
    }

    private static void DrawGem(DrawingContext context, Point at, double px)
    {
        double x = Math.Round(at.X - 3 * px), y = Math.Round(at.Y - 3 * px);
        for (int row = 0; row < 6; row++)
            for (int col = 0; col < 6; col++)
            {
                var brush = Gem[row][col] switch { 'o' => Outline, 'D' => Dark, 'R' => Red, 'H' => Light, _ => null };
                if (brush != null) context.FillRectangle(brush, new Rect(x + col * px, y + row * px, px + 0.2, px + 0.2));
            }
    }

    private static void DrawMine(DrawingContext context, SceneFrame frame, Rect stageRect, double cx, double cy, double L, Point impactAt)
    {
        using var clip = context.PushClip(stageRect);
        double local = frame.Local, h = stageRect.Height, ps = L * 1.25 / 16;
        var block = Block.RubyOre;
        var palette = PixelArt.Palette(block.Left);
        double deg = -10 + 4 * Math.Sin(local * Math.PI * 4 / Cycle), dropY = 0, scale = 1, shake = 0, fade = 1, sinceImpact = double.MaxValue;
        int stage = 0, done = 0;
        if (local < Drop) dropY = -(1 - Ease.OutBounce(local / Drop)) * h * 0.8;
        else if (local < Drop + Hits * Hit)
        {
            double m = local - Drop, ph = m % Hit;
            done = (int)(m / Hit) + (ph >= Impact ? 1 : 0);
            stage = (int)Math.Round(done * 8.0 / Hits);
            deg = Swing(ph);
            if (done > 0) sinceImpact = m - ((done - 1) * Hit + Impact);
            if (sinceImpact < 0.14) shake = Math.Sin(sinceImpact * 90) * (1 - sinceImpact / 0.14) * L * 0.04;
        }
        else
        {
            double u = Math.Min(1, (local - Drop - Hits * Hit) / (Break * 0.7));
            stage = 8; scale = 1 - u * u; fade = 1 - u;
        }

        double lift = Math.Min(1, -dropY / (h * 0.8));
        using (context.PushOpacity(0.35 * (1 - lift) * fade))
            context.DrawEllipse(Brushes.Black, null, new Point(cx, cy + L * 1.02), 0.95 * L * scale * (1 - 0.5 * lift), 0.2 * L * scale);
        if (scale > 0.01)
        {
            var place = Matrix.CreateTranslation(-cx, -cy) * Matrix.CreateScale(scale, scale) * Matrix.CreateTranslation(cx + shake, cy + dropY);
            using (context.PushOpacity(fade))
            using (context.PushTransform(place))
                PixelArt.DrawCube(context, new Point(cx, cy), L, block, stage, 27);
        }
        for (int k = Math.Max(0, done - 2); k < done; k++)
            PixelArt.Chips(context, palette, frame.Loop * 37 + k, local - Drop - (k * Hit + Impact), impactAt, 7, L);
        if (local >= Drop + Hits * Hit)
            PixelArt.Chips(context, palette, frame.Loop * 37 + 91, local - Drop - Hits * Hit, new Point(cx, cy), 26, L, spread: 5.5, liftRange: 2.4);
        else if (local < Drop) // the tail of the previous break
            PixelArt.Chips(context, palette, frame.Loop * 37 + 91, local + Break, new Point(cx, cy), 26, L, spread: 5.5, liftRange: 2.4);

        var tip = Matrix.CreateRotation(ImpactAngle * Math.PI / 180).Transform(new Point(10.9 * ps, -2.1 * ps));
        var grip = new Point(impactAt.X - tip.X, impactAt.Y - tip.Y);
        var held = new Point(2.5, 13.5);
        if (local >= Drop && local < Drop + Hits * Hit)
        {
            double ph = (local - Drop) % Hit;
            if (ph >= 0.26 && ph < Impact) // motion trail on the fast downswing
            {
                PixelArt.Sprite(context, "pickaxe", grip, held, ps, Swing(ph - 0.035), 0.16);
                PixelArt.Sprite(context, "pickaxe", grip, held, ps, Swing(ph - 0.018), 0.3);
            }
        }
        PixelArt.Sprite(context, "pickaxe", grip, held, ps, deg);
    }

    // The same swing as MiningScene.
    private static double Swing(double ph)
    {
        if (ph < 0.26) return -38 * Ease.Out(ph / 0.26);
        if (ph < Impact) { double u = (ph - 0.26) / (Impact - 0.26); return -38 + (ImpactAngle + 38) * u * u; }
        if (ph < 0.40) return ImpactAngle;
        return ImpactAngle * (1 - Ease.OutBack((ph - 0.40) / (Hit - 0.40)));
    }

    private static IBrush Solid(byte r, byte g, byte b) => new ImmutableSolidColorBrush(Color.FromRgb(r, g, b));
}
