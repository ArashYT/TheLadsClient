using System;
using Avalonia;
using Avalonia.Media;
using Avalonia.Media.Immutable;

namespace TheLadsLauncher.Controls.Scenes;

/// <summary>The owner's skin does a parkour run over floating blocks to a green flag and cheers; all of it stays on the stage.</summary>
public sealed class ParkourScene : StartupScene
{
    private const double Cycle = 5.5, Scale = 2.25; // the figure is 72 tall
    private const double BlockSize = 32, Enter = 0.45, Contact = 0.2, Air = 0.45, Hop = Contact + Air;
    private const double Arrive = Enter + 5 * Hop, Cheer = Arrive + 0.15, Leave = 5.0;
    private const double ArcHeight = 28;

    // Left edge, top and texture of each platform; the last one is two blocks wide and holds the flag.
    private static readonly (double X, double Top, string Tex, int Blocks)[] Platforms =
    [
        (86, 160, "grass_side", 1), (154, 134, "stone", 1), (222, 164, "oak_planks", 1),
        (290, 138, "cobblestone", 1), (362, 116, "oak_log_side", 1), (450, 138, "grass_side", 2),
    ];

    private static readonly IBrush Outline = Solid("#0C0D10"), Pole = Solid("#D5D8DE"), Cloth = Solid("#5CC23C"),
        ClothShade = Solid("#3F8F27"), Gold = Solid("#FFD65A");
    private static readonly IBrush[] Confetti = [Solid("#E0525B"), Solid("#FFD65A"), Solid("#5CC23C"), Solid("#59B7FF"), Solid("#FFFFFF")];

    public override string Id => "parkour";
    public override double CycleSeconds => Cycle;
    public override double ReducedMotionTime => Cheer + 0.25; // top of the first cheer hop

    public override void Draw(DrawingContext context, SceneFrame frame)
    {
        double local = frame.Local;
        for (int i = 0; i < Platforms.Length; i++) Platform(context, i, Dip(i, local));
        Flag(context, local, Dip(Platforms.Length - 1, local));
        // More confetti the further the install is; behind him, so the skin stays clear.
        int count = 14 + (int)Math.Round(20 * frame.Progress);
        Burst(context, local - Cheer, 1, count);
        Burst(context, local - Cheer - 0.45, 2, count);
        Figure(context, local);
        for (int i = 0; i < Platforms.Length; i++)
        {
            var (_, top, tex, _) = Platforms[i];
            PixelArt.Chips(context, PixelArt.Palette(tex), i * 13 + 5, local - LandTime(i), new Point(LandX(i), top), 9, BlockSize,
                lift: 0.6, liftRange: 1.2, gravity: 5);
        }
    }

    private static double LandTime(int platform) => Enter + platform * Hop;
    private static double Centre(int platform) => Platforms[platform].X + Platforms[platform].Blocks * BlockSize / 2;
    private static double LandX(int platform) => platform == Platforms.Length - 1 ? Platforms[platform].X + 20 : Centre(platform) - 6;
    private static double TakeOffX(int platform) => Centre(platform) + 6;

    // A block gives a little under a landing.
    private static double Dip(int platform, double local)
    {
        double age = local - LandTime(platform);
        return age is > 0 and < 0.22 ? Math.Round(5 * Math.Sin(Math.PI * age / 0.22)) : 0;
    }

    private static void Platform(DrawingContext context, int index, double dip)
    {
        var (x, top, tex, blocks) = Platforms[index];
        context.FillRectangle(Outline, new Rect(x - 2, top + dip - 2, blocks * BlockSize + 4, BlockSize + 4));
        for (int b = 0; b < blocks; b++)
            PixelArt.Sprite(context, tex, new Rect(x + b * BlockSize, top + dip, BlockSize, BlockSize));
    }

    private static void Figure(DrawingContext context, double local)
    {
        Point feet;
        SkinPose pose;
        double opacity = 1;
        int last = Platforms.Length - 1;
        if (local < Enter) // leaps in from the left
        {
            double u = local / Enter, x0 = Platforms[0].X - 40, y0 = Platforms[0].Top + 10;
            feet = Arc(new Point(x0, y0), new Point(LandX(0), Platforms[0].Top), u);
            pose = Jumping(u);
            opacity = Ease.Clamp01(u * 2.5);
        }
        else if (local < Arrive)
        {
            int i = (int)((local - Enter) / Hop);
            double t = local - LandTime(i), top = Platforms[i].Top;
            if (t < Contact) // lands, squashes and takes a running step to the edge
            {
                double u = t / Contact, step = Math.Sin(u * Math.PI * 2);
                feet = new Point(LandX(i) + (TakeOffX(i) - LandX(i)) * u, top + Dip(i, local));
                pose = new SkinPose(LegSwing: 30 * step, ArmSwing: -35 * step, Lean: 8, Squash: 0.24 * Math.Max(0, 1 - u * 1.8));
            }
            else
            {
                double u = (t - Contact) / Air;
                feet = Arc(new Point(TakeOffX(i), top), new Point(LandX(i + 1), Platforms[i + 1].Top), u);
                pose = Jumping(u);
            }
        }
        else
        {
            double top = Platforms[last].Top + Dip(last, local), x = LandX(last);
            if (local < Cheer)
            {
                feet = new Point(x, top);
                pose = new SkinPose(Squash: 0.24 * (1 - (local - Arrive) / (Cheer - Arrive)));
            }
            else if (local < Leave) // two cheering hops, arms up
            {
                double u = (local - Cheer) / ((Leave - Cheer) / 2) % 1, air = 4 * u * (1 - u);
                feet = new Point(x, top - 24 * air);
                pose = new SkinPose(ArmRaise: 145 + 20 * air, LegSwing: 16 * air, Squash: 0.14 * Math.Max(0, 1 - air * 3));
            }
            else // one more jump and he fades away, to come back in from the left
            {
                double u = (local - Leave) / (Cycle - Leave);
                feet = new Point(x, top - 34 * Ease.Out(u));
                pose = new SkinPose(ArmRaise: 165, Squash: -0.08);
                opacity = 1 - Ease.Clamp01(u * 1.15);
            }
        }
        if (opacity <= 0) return;
        using (context.PushOpacity(opacity))
            SkinFigure.Draw(context, feet, Scale, pose);
    }

    private static Point Arc(Point from, Point to, double u) =>
        new(from.X + (to.X - from.X) * u, from.Y + (to.Y - from.Y) * u - ArcHeight * 4 * u * (1 - u));

    private static SkinPose Jumping(double u)
    {
        double air = Math.Sin(Math.PI * u);
        return new SkinPose(LegSwing: 32 * air, ArmSwing: -20 * air, ArmRaise: 75 * air, LegLift: 0.6 * air, Lean: 7, Squash: -0.09 * air);
    }

    private static void Flag(DrawingContext context, double local, double dip)
    {
        var (x, top, _, blocks) = Platforms[^1];
        double pole = x + blocks * BlockSize - 12, head = top - 62 + dip;
        context.FillRectangle(Outline, new Rect(pole - 2, head - 2, 8, 64));
        context.FillRectangle(Pole, new Rect(pole, head, 4, 62));
        context.FillRectangle(Gold, new Rect(pole - 1, head - 5, 6, 6));
        for (int i = 0; i < 7; i++) // the cloth ripples column by column
        {
            double wave = Math.Round(Math.Sin(local / Cycle * Math.PI * 16 - i * 0.9) * 3 * i / 6);
            context.FillRectangle(Outline, new Rect(pole + 4 + i * 4, head + wave, 4, 24));
            context.FillRectangle(i % 4 < 2 ? Cloth : ClothShade, new Rect(pole + 4 + i * 4, head + 2 + wave, 4, 20));
        }
    }

    private static void Burst(DrawingContext context, double age, int seed, int count)
    {
        const double Life = 0.95;
        if (age < 0 || age > Life) return;
        var from = new Point(Centre(Platforms.Length - 1), Platforms[^1].Top - 76);
        using (context.PushOpacity(Math.Min(1, (Life - age) / 0.3)))
            for (int i = 0; i < count; i++)
            {
                double vx = (PixelArt.Rand(seed, i, 1) - 0.5) * 170, vy = -20 - PixelArt.Rand(seed, i, 2) * 110;
                context.FillRectangle(Confetti[i % Confetti.Length], new Rect(
                    Math.Round(from.X + vx * age), Math.Round(from.Y + vy * age + 140 * age * age), 5, 5));
            }
    }

    private static IBrush Solid(string hex) => new ImmutableSolidColorBrush(Color.Parse(hex));
}
