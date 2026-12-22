using System;
using Avalonia;
using Avalonia.Media;
using Avalonia.Media.Immutable;

namespace TheLadsLauncher.Controls.Scenes;

/// <summary>A pixel pickaxe winds up, strikes and recoils until the isometric block breaks, then the next one drops in.</summary>
public sealed class MiningScene : StartupScene
{
    private const int Hits = 6;
    private const double Drop = 0.55, Hit = 0.62, Impact = 0.36, Break = 0.45, Cycle = Drop + Hits * Hit + Break;
    private const double ImpactAngle = 20; // degrees; 0 rests just above the block, negative winds up
    private static readonly Block[] Materials = [Block.Grass, Block.Stone, Block.RubyOre, Block.Log];

    public override string Id => "mining";
    public override double CycleSeconds => Cycle;
    public override double ReducedMotionTime => 0.81; // intact block, pickaxe winding up, no break particles

    public override void Draw(DrawingContext context, SceneFrame frame)
    {
        var stageRect = frame.StageRect;
        using (context.PushTransform(Matrix.CreateTranslation(stageRect.X, stageRect.Y)))
        using (context.PushClip(new Rect(stageRect.Size))) // the falling block and flying chips stay above the title row
            DrawStage(context, stageRect.Width, stageRect.Height, frame.Local, frame.Loop);
    }

    private static void DrawStage(DrawingContext context, double w, double h, double local, int cycle)
    {
        int material = ((cycle % Materials.Length) + Materials.Length) % Materials.Length;
        var block = Materials[material];
        var palette = PixelArt.Palette(block.Left);
        // F is the cube's front-top vertex; the cube spans cy-L..cy+L vertically and cx±0.866L horizontally.
        // Wind-up lifts the head ~1.47L above cy, so the scene sits low enough to never leave the stage.
        double L = Math.Min(h * 0.3, w * 0.2), cx = w * 0.55, cy = h * 0.56, ps = L * 1.25 / 16;
        var impactAt = new Point(cx - 0.25 * L, cy - 0.55 * L);
        double idle = -10 + 4 * Math.Sin(local * Math.PI * 4 / Cycle); // two whole sways per loop
        double deg = idle, dropY = 0, scale = 1, shake = 0, fade = 1, sinceImpact = double.MaxValue;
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

        // Ground shadow shrinks while the block falls in and while it breaks.
        double lift = Math.Min(1, -dropY / (h * 0.8));
        using (context.PushOpacity(0.35 * (1 - lift) * fade))
            context.DrawEllipse(Brushes.Black, null, new Point(cx, cy + L * 1.02), 0.95 * L * scale * (1 - 0.5 * lift), 0.2 * L * scale);
        if (scale > 0.01)
        {
            var place = Matrix.CreateTranslation(-cx, -cy) * Matrix.CreateScale(scale, scale) * Matrix.CreateTranslation(cx + shake, cy + dropY);
            using (context.PushOpacity(fade))
            using (context.PushTransform(place))
                PixelArt.DrawCube(context, new Point(cx, cy), L, block, stage, material * 11 + 5);
        }
        for (int k = Math.Max(0, done - 2); k < done; k++)
            PixelArt.Chips(context, palette, cycle * 37 + k, local - Drop - (k * Hit + Impact), impactAt, 7, L);
        if (local >= Drop + Hits * Hit)
            PixelArt.Chips(context, palette, cycle * 37 + 91, local - Drop - Hits * Hit, new Point(cx, cy), 26, L, spread: 5.5, liftRange: 2.4);

        // The grip sits where a strike at ImpactAngle puts the lower tip of the head exactly on the impact point.
        var tip = Rotate(new Vector(10.9 * ps, -2.1 * ps), ImpactAngle);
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
        if (sinceImpact < 0.09) // impact sparkle
        {
            double a = 1 - sinceImpact / 0.09, s = L * (0.05 + 0.1 * (1 - a));
            var brush = new ImmutableSolidColorBrush(Color.FromArgb((byte)(230 * a), 255, 248, 225));
            foreach (var (dx, dy) in new[] { (-1.4, 0.0), (1.4, 0.0), (0.0, -1.4), (0.0, 1.4) })
                context.FillRectangle(brush, new Rect(impactAt.X + dx * s - L * 0.03, impactAt.Y + dy * s - L * 0.03, L * 0.06, L * 0.06));
        }
    }

    private static double Swing(double ph)
    {
        if (ph < 0.26) return -38 * Ease.Out(ph / 0.26);                                    // wind-up, easing out
        if (ph < Impact) { double u = (ph - 0.26) / (Impact - 0.26); return -38 + (ImpactAngle + 38) * u * u; } // strike, accelerating
        if (ph < 0.40) return ImpactAngle;                                                  // contact
        return ImpactAngle * (1 - Ease.OutBack((ph - 0.40) / (Hit - 0.40)));               // recoil, lifting slightly past rest
    }

    private static Vector Rotate(Vector v, double deg)
    {
        double a = deg * Math.PI / 180, c = Math.Cos(a), s = Math.Sin(a);
        return new Vector(v.X * c - v.Y * s, v.X * s + v.Y * c);
    }
}
