using System;
using Avalonia;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Media.Immutable;

namespace TheLadsLauncher.Controls.Scenes;

/// <summary>Ruby ore hops from a stack on the left into a burning furnace; red ingots pop out and pile up on the right.</summary>
public sealed class FurnaceScene : StartupScene
{
    private const double Cycle = 7, Every = 0.78, Flight = 0.72, Cook = 0.3, Out = 0.6, Leave = 6.0, Restock = 6.25, Floor = 184;
    private const double L = 56, Ore = 20, Px = 3.5;
    private static readonly Point Front = new(300, Floor - L);
    // The ore stack (front-top vertex of each cube), bottom row first; ore is taken from the end.
    private static readonly Point[] Ores =
    [
        new(116, Floor - Ore), new(151, Floor - Ore), new(186, Floor - Ore),
        new(133, Floor - 2 * Ore), new(168, Floor - 2 * Ore), new(151, Floor - 3 * Ore),
    ];
    // Where each ingot ends up: centre x and bottom y, bottom row first.
    private static readonly Point[] Ingots =
    [
        new(394, Floor), new(439, Floor), new(484, Floor),
        new(417, Floor - 17), new(462, Floor - 17), new(439, Floor - 34),
    ];
    private static readonly IBrush Fire = Solid("#E8701A"), Flame = Solid("#FFA726"), Core = Solid("#FFE35A"), Hole = Solid("#1E1E1E"), Glow = Solid("#FF9A3C");
    private static readonly Color[] Sparks = [Color.Parse("#FFE35A"), Color.Parse("#FFA726"), Color.Parse("#E8701A")];
    private static WriteableBitmap? _ingot, _puff;

    public override string Id => "furnace";
    public override double CycleSeconds => Cycle;
    public override double ReducedMotionTime => 3.55;

    public override void Draw(DrawingContext context, SceneFrame frame)
    {
        _ingot ??= PixelSprite.From(
        [
            "        ooooo ",
            "     oooWWWWlo",
            "  oooWWWllllLo",
            " oWWWllllLLLDo",
            " olLLLLLLLDDDo",
            " oLDlLLLDDDoo ",
            " oDDDDDDDoo   ",
            "  ooooooo     ",
        ], [('o', 0xFF4A0F16), ('W', 0xFFFFC2C6), ('l', 0xFFFF858D), ('L', 0xFFE0525B), ('D', 0xFFA12C36)]);
        _puff ??= PixelSprite.From(["  ll  ", " llllm", "llllmm", "llmmmm", " mmmm ", "  mm  "], [('l', 0xFFB9BBC2), ('m', 0xFF8A8D96)]);
        double local = frame.Local, u = local / Cycle;
        using var clip = context.PushClip(new Rect(0, 0, frame.Width, 214));
        using var nearest = PixelArt.Nearest(context);

        for (double x = 96; x < 504; x += 16)
            context.DrawImage(PixelArt.Tex("cobblestone"), new Rect(x, Floor, 16, 16));

        // Light on the floor in front of the fire.
        using (context.PushOpacity(0.16 + 0.05 * Math.Sin(2 * Math.PI * u * 17)))
            context.FillRectangle(Glow, new Rect(236, Floor, 80, 6));

        // Smoke: a puff every tenth of the loop, growing and thinning as it climbs.
        for (int i = 0; i < 10; i++)
        {
            double age = (u * 10 - i + 10) % 10 / 4; // lives for four tenths
            if (age >= 1) continue;
            double size = Math.Round(14 + age * 20);
            double x = Front.X + Math.Sin(i * 2.4 + age * 4) * 9 + age * 22, y = Front.Y - L * 0.5 - 8 - age * 88;
            using (context.PushOpacity(Math.Min(1, age * 6) * (1 - age)))
                context.DrawImage(_puff, new Rect(Math.Round(x - size / 2), Math.Round(y - size / 2), size, size));
        }

        // The furnace jumps a little each time it swallows an ore.
        double gulp = 0;
        for (int i = 0; i < Ores.Length; i++)
        {
            double since = local - (i * Every + Flight);
            if (since is >= 0 and < 0.2) gulp = Math.Sin(since / 0.2 * Math.PI);
        }
        var squash = Matrix.CreateTranslation(-Front.X, -Floor) * Matrix.CreateScale(1 + 0.05 * gulp, 1 - 0.05 * gulp) * Matrix.CreateTranslation(Front.X, Floor);
        using (context.PushTransform(squash))
        {
            PixelArt.DrawCube(context, Front, L, Block.FurnaceLit);
            Flames(context, u);
        }

        DrawOre(context, local, frame.Loop);
        DrawIngots(context, local, frame.Loop);

        // Embers drifting out of the mouth.
        for (int i = 0; i < 6; i++)
        {
            double a = (u * 9 + i / 6.0) % 1;
            double x = Front.X - 26 - a * (8 + 22 * PixelArt.Rand(i, 4, 7)), y = Front.Y + 26 - a * 44 + Math.Sin(a * 9 + i) * 3;
            using (context.PushOpacity(1 - a))
                context.FillRectangle(i % 2 == 0 ? Core : Flame, new Rect(Math.Round(x), Math.Round(y), 3, 3));
        }
    }

    // Drawn in the front face's own texels, over the mouth painted on the texture.
    private static void Flames(DrawingContext context, double u)
    {
        double k = 0.866 * L / 16, half = 0.5 * L / 16, unit = L / 16;
        using (context.PushTransform(new Matrix(k, half, 0, unit, Front.X - 0.866 * L, Front.Y - 0.5 * L)))
        {
            context.FillRectangle(Hole, new Rect(3, 9, 10, 5));
            for (int x = 3; x < 13; x++)
            {
                double wave = 0.5 + 0.3 * Math.Sin(2 * Math.PI * (u * 13 + x * 0.29)) + 0.2 * Math.Sin(2 * Math.PI * (u * 23 - x * 0.17));
                int h = 1 + (int)Math.Round(wave * (x is 3 or 12 ? 2 : 4));
                context.FillRectangle(Fire, new Rect(x, 14 - h, 1, h));
                if (h > 1) context.FillRectangle(Flame, new Rect(x, 14 - (h - 1), 1, h - 1));
                if (h > 3) context.FillRectangle(Core, new Rect(x, 14 - (h - 3), 1, h - 3));
            }
        }
    }

    private static void DrawOre(DrawingContext context, double local, int loop)
    {
        var mouth = new Point(Front.X - 0.433 * L, Front.Y + 0.43 * L);
        for (int k = 0; k < Ores.Length; k++) // k-th ore to go takes the k-th from the top of the stack
        {
            int slot = Ores.Length - 1 - k;
            var home = Ores[slot];
            double age = local - k * Every;
            if (age < 0) // still on the stack
                PixelArt.DrawCube(context, home, Ore, Block.RubyOre);
            else if (age < Flight)
            {
                double s = age / Flight, scale = 1 - 0.55 * Ease.Span(s, 0.6, 1);
                var to = new Point(mouth.X, mouth.Y);
                double x = home.X + (to.X - home.X) * s, y = home.Y + (to.Y - home.Y) * s - Math.Sin(Math.PI * s) * 66;
                PixelArt.DrawCube(context, new Point(x, y), Ore * scale, Block.RubyOre);
            }
            else
                PixelArt.Chips(context, Sparks, loop * 13 + k, age - Flight, mouth, 9, 34);

            // A new stack drops in once the ingots are gone, so the loop starts as it ends.
            double drop = local - Restock - slot * 0.05;
            if (drop > 0)
            {
                double fall = 1 - Ease.OutBounce(Math.Min(1, drop / 0.45));
                using (context.PushOpacity(Math.Min(1, drop / 0.12)))
                    PixelArt.DrawCube(context, new Point(home.X, home.Y - fall * 110), Ore, Block.RubyOre);
            }
        }
    }

    private static void DrawIngots(DrawingContext context, double local, int loop)
    {
        var door = new Point(Front.X + 0.6 * L, Front.Y + 0.2 * L);
        double leave = Ease.Span(local, Leave, Leave + 0.6);
        for (int k = 0; k < Ingots.Length; k++)
        {
            double age = local - (k * Every + Flight + Cook);
            if (age < 0 || leave >= 1) continue;
            var home = Ingots[k];
            double s = Math.Min(1, age / Out);
            double x = door.X + (home.X - door.X) * s, y = door.Y + (home.Y - door.Y) * s - Math.Sin(Math.PI * s) * 52;
            // Settles with a small squash, then the whole pile is carried off to the right.
            double land = age - Out, squash = land is >= 0 and < 0.18 ? Math.Sin(land / 0.18 * Math.PI) * 0.18 : 0;
            double scale = 0.5 + 0.5 * Math.Min(1, s * 2.5);
            double w = 14 * Px * scale * (1 + squash), h = 8 * Px * scale * (1 - squash);
            x += leave * leave * 90;
            y -= Math.Sin(Math.PI * leave) * 14;
            using (context.PushOpacity(1 - leave))
                context.DrawImage(_ingot!, new Rect(Math.Round(x - w / 2), Math.Round(y - h), Math.Round(w), Math.Round(h)));
            // A glint runs over the finished ingot.
            double glint = (land - 0.15) / 0.35;
            if (glint is >= 0 and < 1)
            {
                double r = Math.Round(Math.Sin(glint * Math.PI) * 7), gx = Math.Round(home.X + 8), gy = Math.Round(home.Y - 20);
                context.FillRectangle(Brushes.White, new Rect(gx - 1, gy - r, 2, r * 2));
                context.FillRectangle(Brushes.White, new Rect(gx - r, gy - 1, r * 2, 2));
            }
        }
    }

    private static IBrush Solid(string hex) => new ImmutableSolidColorBrush(Color.Parse(hex));
}
