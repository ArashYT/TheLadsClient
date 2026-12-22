using System;
using Avalonia;
using Avalonia.Media;
using Avalonia.Media.Immutable;

namespace TheLadsLauncher.Controls.Scenes;

/// <summary>Blocks fly into a 3x3 crafting grid, the arrow fills, they merge into the result slot and a chest pops out.</summary>
public sealed class CraftingScene : StartupScene
{
    private const double Every = 0.3, Flight = 0.45, ArrowAt = 3.0, MergeAt = 3.65, Merge = 0.45, PopAt = 4.1, ClearAt = 5.85, Cycle = 6.4;
    private const double Slot = 56, Step = 58, GridX = 116, GridY = 20;
    private static readonly Rect Result = new(398, 63, 88, 88);
    private static readonly Point Target = Result.Center;
    private static readonly int[] Order = [0, 1, 2, 5, 8, 7, 6, 3, 4]; // round the edge, then the middle
    private static readonly Block[] Blocks =
        [Block.Planks, Block.Cobblestone, Block.RubyOre, Block.Grass, Block.Glowstone, Block.Log, Block.Obsidian, Block.Stone, Block.Tnt];
    private static readonly IBrush Face = Solid("#2B2D34"), Dark = Solid("#0E0F12"), Lit = Solid("#60636E"),
        Empty = Solid("#33353D"), Red = Solid("#E0525B"), RedLit = Solid("#FF8A91"), Gold = Solid("#FFD65A");
    private static readonly Color[] Burst = [Color.Parse("#FFD65A"), Color.Parse("#FFF3B0"), Color.Parse("#E0525B"), Color.Parse("#FF9AA0")];

    public override string Id => "crafting";
    public override double CycleSeconds => Cycle;
    public override double ReducedMotionTime => 4.75;

    public override void Draw(DrawingContext context, SceneFrame frame)
    {
        double local = frame.Local, clear = Ease.Span(local, ClearAt, ClearAt + 0.45);
        using var clip = context.PushClip(new Rect(0, 0, frame.Width, 216));

        for (int cell = 0; cell < 9; cell++)
            Well(context, new Rect(GridX + cell % 3 * Step, GridY + cell / 3 * Step, Slot, Slot));
        Well(context, Result);
        Arrow(context, Ease.Span(local, ArrowAt, MergeAt + Merge), 1 - clear);

        // Ingredients: each slot flashes as its block lands.
        double merge = Ease.In(Ease.Span(local, MergeAt, MergeAt + Merge));
        for (int n = 0; n < Order.Length; n++)
        {
            int cell = Order[n];
            double age = local - 0.05 - n * Every;
            if (age < 0 || merge >= 1) continue;
            var home = new Point(GridX + cell % 3 * Step + Slot / 2, GridY + cell / 3 * Step + Slot / 2);
            double s = Math.Min(1, age / Flight), eased = Ease.Out(s);
            // Alternately thrown in from the left and dropped from above.
            var from = n % 2 == 0 ? new Point(-30, home.Y + 30) : new Point(home.X - 90, -30);
            double x = from.X + (home.X - from.X) * eased, y = from.Y + (home.Y - from.Y) * eased - Math.Sin(Math.PI * s) * 34;
            double flash = 1 - (age - Flight) / 0.22;
            if (flash is > 0 and <= 1)
                using (context.PushOpacity(flash * 0.6))
                    context.FillRectangle(Brushes.White, new Rect(home.X - Slot / 2 + 3, home.Y - Slot / 2 + 3, Slot - 6, Slot - 6));
            double size = 21;
            if (merge > 0)
            {
                x += (Target.X - x) * merge; y += (Target.Y - y) * merge;
                size *= 1 - 0.6 * merge;
            }
            else if (flash > 0 && s >= 1) y -= Math.Sin((1 - flash) * Math.PI) * 5;
            PixelArt.DrawCube(context, new Point(x, y), size, Blocks[cell]);
        }

        double pop = local - PopAt;
        if (pop < 0) return;
        double scale = Ease.OutBack(Math.Min(1, pop / 0.4)) * (1 - Ease.In(clear));
        // Square sunburst turning behind the chest.
        for (int i = 0; i < 12; i++)
        {
            double a = i * Math.PI / 6 + pop * 0.9, r = (54 + (i % 2) * 8) * scale, size = i % 2 == 0 ? 8 : 5;
            using (context.PushOpacity(1 - clear))
                context.FillRectangle(Gold, new Rect(Math.Round(Target.X + Math.Cos(a) * r - size / 2), Math.Round(Target.Y + Math.Sin(a) * r - size / 2), size, size));
        }
        if (scale > 0.02)
            PixelArt.DrawCube(context, new Point(Target.X, Target.Y - Math.Round(Math.Sin(pop * 4) * 3)), 34 * scale, Block.Chest);
        PixelArt.Chips(context, Burst, frame.Loop * 7 + 3, pop, Target, 40, 75, spread: 5, lift: 0.4, liftRange: 2);
        // Twinkles while the chest is held up; the last one is out before the grid clears.
        for (int i = 0; i < 10; i++)
        {
            double a = (local - (PopAt + 0.25 + i * 0.13)) / 0.45;
            if (a is < 0 or >= 1) continue;
            double r = Math.Round(Math.Sin(a * Math.PI) * 8);
            double x = Math.Round(Target.X - 78 + PixelArt.Rand(i, 5, 1) * 156), y = Math.Round(Target.Y - 70 + PixelArt.Rand(i, 5, 2) * 130);
            context.FillRectangle(Brushes.White, new Rect(x - 1, y - r, 3, r * 2 + 1));
            context.FillRectangle(Brushes.White, new Rect(x - r, y - 1, r * 2 + 1, 3));
        }
    }

    // An inventory slot: sunk in, dark along the top and left, lit along the bottom and right.
    private static void Well(DrawingContext context, Rect r)
    {
        context.FillRectangle(Lit, r);
        context.FillRectangle(Dark, new Rect(r.X, r.Y, r.Width - 3, r.Height - 3));
        context.FillRectangle(Face, new Rect(r.X + 3, r.Y + 3, r.Width - 6, r.Height - 6));
    }

    private static void Arrow(DrawingContext context, double filled, double redness)
    {
        const double x = 302, y = Slot + GridY + 30 - 8;
        Shape(context, Empty, Empty);
        if (filled <= 0 || redness <= 0) return;
        using (context.PushClip(new Rect(x, y - 30, Math.Round(80 * filled / 4) * 4, 80)))
        using (context.PushOpacity(redness))
            Shape(context, Red, RedLit);

        static void Shape(DrawingContext context, IBrush body, IBrush edge)
        {
            context.FillRectangle(body, new Rect(x, y, 48, 16));
            context.FillRectangle(edge, new Rect(x, y, 48, 4));
            for (int i = 0; i < 8; i++) // the head, in 4 px columns
                context.FillRectangle(body, new Rect(x + 48 + i * 4, y - 20 + i * 3.5, 4, 56 - i * 7));
        }
    }

    private static IBrush Solid(string hex) => new ImmutableSolidColorBrush(Color.Parse(hex));
}
