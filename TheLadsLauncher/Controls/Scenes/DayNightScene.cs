using System;
using Avalonia;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Media.Immutable;

namespace TheLadsLauncher.Controls.Scenes;

/// <summary>A framed window onto a block landscape going dawn, day, dusk, night while a pickaxe mines a block on the grass.</summary>
public sealed class DayNightScene : StartupScene
{
    private const double Cycle = 7, Swing = Cycle / 10, Impact = 0.58, ImpactAngle = 20;
    private const int SkySteps = 168, Bands = 7, Tile = 32, Ground = 158;
    private static readonly Rect Outer = new(86, 2, 428, 196), View = new(94, 10, 412, 180);
    // Time of day (share of the loop), sky colour at the top, sky colour at the horizon.
    private static readonly (double At, string Top, string Low)[] Keys =
    [
        (0.00, "#4A4C88", "#FA9A66"), (0.15, "#4E8FE4", "#A9D8F8"), (0.40, "#4E8FE4", "#A9D8F8"),
        (0.53, "#453A7C", "#F0704E"), (0.66, "#0E1030", "#28305E"), (0.87, "#0E1030", "#28305E"), (1.00, "#4A4C88", "#FA9A66"),
    ];
    // Blocks stacked in each column of the skyline; the middle stays flat for the mining.
    private static readonly int[] Heights = [2, 2, 1, 1, 1, 1, 1, 1, 1, 1, 1, 2, 2];
    private static readonly ImmutableSolidColorBrush[] Shade = Ramp(Color.Parse("#0B0D2A"), 0.62);
    private static readonly IBrush Edge = Solid("#23180A"), Star = Brushes.White;
    private static readonly Color[] StoneChips = PixelArt.Palette("ruby_ore");
    private static IBrush[][]? _sky;
    private static WriteableBitmap? _sun, _moon, _cloud, _tree, _flower;

    public override string Id => "day-night";
    public override double CycleSeconds => Cycle;
    public override double ReducedMotionTime => 1.8;

    public override void Draw(DrawingContext context, SceneFrame frame)
    {
        Build();
        double local = frame.Local, u = local / Cycle;
        double night = Ease.Span(u, 0.50, 0.68) * (1 - Ease.Span(u, 0.87, 1.0));
        using var nearest = PixelArt.Nearest(context);

        context.FillRectangle(Edge, Outer);
        for (double x = Outer.X + 2; x < Outer.Right - 2; x += 16)
        {
            Plank(context, new Rect(x, Outer.Y + 2, Math.Min(16, Outer.Right - 2 - x), 6));
            Plank(context, new Rect(x, View.Bottom, Math.Min(16, Outer.Right - 2 - x), 6));
        }
        for (double y = View.Y; y < View.Bottom; y += 16)
        {
            Plank(context, new Rect(Outer.X + 2, y, 6, Math.Min(16, View.Bottom - y)));
            Plank(context, new Rect(View.Right, y, 6, Math.Min(16, View.Bottom - y)));
        }

        using var clip = context.PushClip(View);
        var sky = _sky![(int)(u * SkySteps) % SkySteps];
        for (int i = 0; i < Bands; i++)
            context.FillRectangle(sky[i], new Rect(View.X, View.Y + i * 22, View.Width, i == Bands - 1 ? View.Height : 22));

        if (night > 0)
            for (int i = 0; i < 40; i++)
            {
                double twinkle = 0.65 + 0.35 * Math.Sin(2 * Math.PI * (u * (5 + i % 4) + PixelArt.Rand(i, 3, 1)));
                double size = i % 7 == 0 ? 4 : 2;
                using (context.PushOpacity(night * twinkle))
                    context.FillRectangle(Star, new Rect(View.X + Math.Floor(PixelArt.Rand(i, 1, 1) * 206) * 2,
                        View.Y + Math.Floor(PixelArt.Rand(i, 2, 1) * 60) * 2, size, size));
            }

        // Sun by day, moon by night: each rises and sets behind the raised ends of the skyline.
        if (u < 0.58) Orbit(context, _sun!, u / 0.58, 36);
        if (u > 0.55) Orbit(context, _moon!, (u - 0.55) / 0.45, 32);

        // Two clouds that repeat every 230 DIPs and drift exactly one repeat per loop.
        using (context.PushOpacity(0.85 - 0.6 * night))
            for (double x = View.X - 230 + Math.Round(u * 230); x < View.Right; x += 230)
            {
                context.DrawImage(_cloud!, new Rect(x + 10, 26, 72, 24));
                context.DrawImage(_cloud!, new Rect(x + 135, 62, 48, 16));
            }

        var shade = Shade[(int)(night * (Shade.Length - 1))];
        for (int c = 0; c < Heights.Length; c++)
            for (int h = 0; h < Heights[c]; h++)
            {
                var block = new Rect(View.X - 2 + c * Tile, Ground - h * Tile, Tile, Tile);
                context.DrawImage(PixelArt.Tex(h == Heights[c] - 1 ? "grass_side" : "dirt"), block);
                context.FillRectangle(shade, block);
            }

        context.DrawImage(_tree!, new Rect(442, 126 - 56, 48, 56));
        using (context.PushOpacity(night * 0.62))
            context.FillRectangle(Shade[^1], new Rect(454, 74, 24, 24));

        // Flowers come up as the install goes on.
        int flowers = (int)Math.Round(frame.Progress * 7);
        int[] spots = [168, 410, 220, 378, 132, 432, 246];
        for (int i = 0; i < flowers; i++)
        {
            double sway = Math.Round(Math.Sin(2 * Math.PI * (u * 3 + i * 0.31)));
            double floor = spots[i] < View.X - 2 + 2 * Tile ? Ground - Tile : Ground;
            context.DrawImage(_flower!, new Rect(spots[i] + sway, floor - 12, 12, 12));
        }

        Mine(context, local, frame.Loop);
    }

    private static void Mine(DrawingContext context, double local, int loop)
    {
        const double L = 28, Ps = 3.6;
        var front = new Point(318, Ground - L);
        int swings = (int)(local / Swing);
        double ph = local / Swing - swings;
        int hits = (swings + (ph >= Impact ? 1 : 0)) % 5; // five strikes break a block
        // After the fifth strike the block is gone for a moment, then the next one pops up.
        bool broken = swings % 5 == 4 && ph >= Impact;
        double pop = swings % 5 == 0 && ph < 0.3 ? Ease.OutBack(ph / 0.3) : 1;
        if (!broken && pop > 0.05)
        {
            var grow = Matrix.CreateTranslation(-front.X, -Ground) * Matrix.CreateScale(pop, pop) * Matrix.CreateTranslation(front.X, Ground);
            using (context.PushTransform(grow))
                PixelArt.DrawCube(context, front, L, Block.RubyOre, hits * 2, 7);
        }

        var impact = new Point(front.X - 0.25 * L, front.Y - 0.55 * L);
        double a = ImpactAngle * Math.PI / 180, tx = 10.9 * Ps, ty = -2.1 * Ps;
        var grip = new Point(impact.X - (tx * Math.Cos(a) - ty * Math.Sin(a)), impact.Y - (tx * Math.Sin(a) + ty * Math.Cos(a)));
        double deg = ph < 0.4 ? ImpactAngle - (ImpactAngle + 40) * Ease.InOut(ph / 0.4)
            : ph < Impact ? -40 + (ImpactAngle + 40) * Math.Pow((ph - 0.4) / (Impact - 0.4), 2)
            : ImpactAngle;
        PixelArt.Sprite(context, "pickaxe", grip, new Point(2.5, 13.5), Ps, deg);

        for (int back = 0; back < 2; back++)
        {
            int k = (swings - back + 10) % 10; // the last strike of the loop is still flying when the next one starts
            double age = (ph + back - Impact) * Swing;
            PixelArt.Chips(context, StoneChips, loop * 31 + k, age, k % 5 == 4 ? front : impact, k % 5 == 4 ? 18 : 5, L * 1.6);
        }
    }

    private static void Orbit(DrawingContext context, IImage image, double s, double size)
    {
        double a = Math.PI * (1 - s);
        double x = 300 + Math.Cos(a) * 186, y = 164 - Math.Sin(a) * 128;
        context.DrawImage(image, new Rect(Math.Round(x - size / 2), Math.Round(y - size / 2), size, size));
    }

    private static void Plank(DrawingContext context, Rect dest) =>
        context.DrawImage(PixelArt.Tex("oak_planks"), new Rect(0, 0, dest.Width, dest.Height), dest);

    private static void Build()
    {
        if (_sky != null) return;
        _sun = PixelSprite.From(
            ["oooooooo", "oyyyyyyo", "oyYYYYyo", "oyYWWYyo", "oyYWWYyo", "oyYYYYyo", "oyyyyyyo", "oooooooo"],
            [('o', 0xFFF2A93B), ('y', 0xFFFFCF4A), ('Y', 0xFFFFE477), ('W', 0xFFFFF6C2)]);
        _moon = PixelSprite.From(
            ["ssssssss", "sLLLLLLs", "sLccLLLs", "sLccLLLs", "sLLLLLcs", "sLLcLLLs", "sLLLLLLs", "ssssssss"],
            [('s', 0xFFAEB4CC), ('L', 0xFFE2E6F4), ('c', 0xFFB7BDD4)]);
        _cloud = PixelSprite.From(["   wwww     ", " wwwwwwwww  ", "wwwwwwwwwwww", "gggggggggggg"], [('w', 0xFFFFFFFF), ('g', 0xFFD5DEEC)]);
        _tree = PixelSprite.From(
        [
            "   gGgg     ".PadRight(12), "  ggggGgg   ", " gGgdggggg  ", " ggggggGdg  ", "ggdgGgggggg ", "gggggggdgGg ", " gGggdggggg ",
            "  ggggGgg   ", "     tT     ", "     tT     ", "     tT     ", "     tT     ", "     tT     ", "     tT     ",
        ], [('g', 0xFF3F7A2C), ('G', 0xFF57983A), ('d', 0xFF2C5A20), ('t', 0xFF6D5533), ('T', 0xFF4C3A21)]);
        _flower = PixelSprite.From([" rr ", "ryyr", " rr ", " s  ", " ss ", " s  "], [('r', 0xFFE0525B), ('y', 0xFFFFE35A), ('s', 0xFF2F6A22)]);
        var sky = new IBrush[SkySteps][];
        for (int step = 0; step < SkySteps; step++)
        {
            double u = (double)step / SkySteps;
            int k = 0;
            while (u >= Keys[k + 1].At) k++;
            double f = (u - Keys[k].At) / (Keys[k + 1].At - Keys[k].At);
            var top = Mix(Color.Parse(Keys[k].Top), Color.Parse(Keys[k + 1].Top), f);
            var low = Mix(Color.Parse(Keys[k].Low), Color.Parse(Keys[k + 1].Low), f);
            sky[step] = new IBrush[Bands];
            for (int i = 0; i < Bands; i++) sky[step][i] = new ImmutableSolidColorBrush(Mix(top, low, i / (Bands - 1.0)));
        }
        _sky = sky;
    }

    private static Color Mix(Color a, Color b, double f) =>
        Color.FromRgb((byte)(a.R + (b.R - a.R) * f), (byte)(a.G + (b.G - a.G) * f), (byte)(a.B + (b.B - a.B) * f));

    private static ImmutableSolidColorBrush[] Ramp(Color color, double max)
    {
        var ramp = new ImmutableSolidColorBrush[32];
        for (int i = 0; i < ramp.Length; i++) ramp[i] = new ImmutableSolidColorBrush(Color.FromArgb((byte)(255 * max * i / (ramp.Length - 1)), color.R, color.G, color.B));
        return ramp;
    }

    private static IBrush Solid(string hex) => new ImmutableSolidColorBrush(Color.Parse(hex));
}
