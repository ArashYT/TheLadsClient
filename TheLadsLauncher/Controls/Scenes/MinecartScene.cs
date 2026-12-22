using System;
using Avalonia;
using Avalonia.Media;
using Avalonia.Media.Immutable;

namespace TheLadsLauncher.Controls.Scenes;

/// <summary>A minecart full of chests and crates rolls across a rail; the load grows with the progress.</summary>
public sealed class MinecartScene : StartupScene
{
    private const double Cycle = 5;
    private const double From = -130, To = 800;          // cart centre; fully outside the canvas (speed lines included) at both ends
    private const double RailTop = 188, WheelRadius = 16, Px = 5; // Px: DIPs per cart texel

    private static readonly IBrush Sleeper = Solid("#6E4C2C"), SleeperShade = Solid("#4F3A1E"), RailLight = Solid("#A9AEB6"),
        RailShade = Solid("#5E626B"), Line = Solid("#1E2024"), Rim = Solid("#B4BAC4"), Plate = Solid("#6B707C"),
        PlateLight = Solid("#858B98"), PlateShade = Solid("#4A4E58"), Hub = Solid("#2D2F36"), Speed = Solid("#8E909B"),
        Spark = Solid("#FFD65A");

    // Where each load sits: x from the cart centre, y of its bottom above the rim, in the order they are stacked.
    private static readonly (double X, double Y, string Texture)[] Load =
    [
        (-46, -16, "chest_front"), (46, -16, "oak_planks"), (0, -16, "oak_planks"), (-23, 28, "oak_planks"), (23, 28, "chest_front"),
    ];

    public override string Id => "minecart";
    public override double CycleSeconds => Cycle;
    public override double ReducedMotionTime => Cycle / 2; // cart in the middle

    public override void Draw(DrawingContext context, SceneFrame frame)
    {
        DrawTrack(context, frame.Width);

        double u = frame.Local / Cycle;
        // A little slower through the middle than at the edges.
        double x = Math.Round(From + (To - From) * (u + 0.07 * Math.Sin(2 * Math.PI * u)));
        double bounce = Math.Round(Math.Abs(Math.Sin(x / 37 * Math.PI)) * -3);
        double rim = RailTop - WheelRadius * 1.3 - 9 * Px + bounce;

        DrawSpeedLines(context, x, rim, frame.Local);

        int count = frame.Progress >= 1 ? Load.Length : 1 + (int)(frame.Progress * Load.Length);
        for (int i = 0; i < count; i++)
        {
            var (dx, dy, texture) = Load[i];
            // Upper boxes rattle a beat after the cart.
            double jig = dy > 0 ? Math.Round(Math.Abs(Math.Sin(x / 37 * Math.PI + 1.1)) * -3) : 0;
            var box = new Rect(x + dx - 22, rim - dy - 44 + jig, 44, 44);
            context.FillRectangle(Line, box.Inflate(2));
            PixelArt.Sprite(context, texture, box);
        }

        DrawCart(context, x, rim);
        double angle = x / WheelRadius;
        DrawWheel(context, new Point(x - 42, RailTop - WheelRadius), angle);
        DrawWheel(context, new Point(x + 42, RailTop - WheelRadius), angle);

        // The wheels strike sparks now and then.
        int tick = (int)(frame.Local * 20);
        if (tick % 5 < 2)
            for (int i = 0; i < 5; i++)
                context.FillRectangle(Spark, new Rect(x - 42 - 8 - PixelArt.Rand(tick, i, 1) * 24,
                    RailTop - 2 - PixelArt.Rand(tick, i, 2) * 12, 3, 3));
    }

    private static void DrawTrack(DrawingContext context, double width)
    {
        for (int i = 0; i * 30 < width; i++)
        {
            context.FillRectangle(Sleeper, new Rect(i * 30 + 6, RailTop + 3, 16, 9));
            context.FillRectangle(SleeperShade, new Rect(i * 30 + 6, RailTop + 9, 16, 3));
        }
        context.FillRectangle(RailLight, new Rect(0, RailTop, width, 3));
        context.FillRectangle(RailShade, new Rect(0, RailTop + 3, width, 3));
    }

    // A tub 28 texels wide at the rim and 9 deep, tapering towards the wheels.
    private static void DrawCart(DrawingContext context, double x, double rim)
    {
        for (int row = 0; row < 9; row++)
        {
            double half = (14 - (row < 2 ? 0 : (row - 1) / 2)) * Px, y = rim + row * Px;
            context.FillRectangle(Line, new Rect(x - half - Px * 0.6, y, half * 2 + Px * 1.2, Px));
            var fill = row == 0 ? Rim : row == 1 ? PlateShade : row == 8 ? PlateShade : row == 2 ? PlateLight : Plate;
            context.FillRectangle(fill, new Rect(x - half, y, half * 2, Px));
            if (row is > 1 and < 8)
            {
                context.FillRectangle(PlateLight, new Rect(x - half, y, Px, Px));
                context.FillRectangle(PlateShade, new Rect(x + half - Px, y, Px, Px));
            }
        }
        context.FillRectangle(Line, new Rect(x - 10 * Px, rim + 9 * Px, 20 * Px, Px * 0.8));
        foreach (double dx in new[] { -10.0, -3.5, 3.5, 10.0 }) // rivets
            context.FillRectangle(Rim, new Rect(x + dx * Px - 2, rim + 4 * Px, 5, 5));
    }

    private static void DrawWheel(DrawingContext context, Point centre, double angle)
    {
        const double cell = 4;
        double cx = Math.Round(centre.X), cy = Math.Round(centre.Y);
        for (int row = -4; row < 4; row++)
            for (int col = -4; col < 4; col++)
            {
                double d = Math.Sqrt((col + 0.5) * (col + 0.5) + (row + 0.5) * (row + 0.5));
                if (d > 4.1) continue;
                context.FillRectangle(d > 3.1 ? Line : d > 2.1 ? Rim : Hub, new Rect(cx + col * cell, cy + row * cell, cell, cell));
            }
        // Two spoke dots chasing round the hub show it turning.
        foreach (double turn in new[] { angle, angle + Math.PI })
            context.FillRectangle(Rim, new Rect(Math.Round(cx + Math.Cos(turn) * 6 - 2.5), Math.Round(cy + Math.Sin(turn) * 6 - 2.5), 5, 5));
        context.FillRectangle(RailLight, new Rect(cx - 2, cy - 2, 4, 4));
    }

    private static void DrawSpeedLines(DrawingContext context, double x, double rim, double local)
    {
        int tick = (int)(local * 15);
        for (int i = 0; i < 4; i++)
        {
            double length = 18 + PixelArt.Rand(tick, i, 2) * 26;
            double right = x - 82 - PixelArt.Rand(tick, i, 1) * 26;
            using (context.PushOpacity(0.75 - i * 0.1))
                context.FillRectangle(Speed, new Rect(Math.Round(right - length), Math.Round(rim + 2 + i * 13), Math.Round(length), 3));
        }
    }

    private static IBrush Solid(string hex) => new ImmutableSolidColorBrush(Color.Parse(hex));
}
