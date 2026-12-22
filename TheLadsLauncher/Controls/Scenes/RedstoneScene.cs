using System;
using Avalonia;
using Avalonia.Media;
using Avalonia.Media.Immutable;

namespace TheLadsLauncher.Controls.Scenes;

/// <summary>Four redstone lamps over a dust circuit: one lights per quarter of progress. Each loop a white-hot pulse leaves the
/// bar's fill edge, splits up the branches and makes every lit lamp flash as it arrives.</summary>
public sealed class RedstoneScene : StartupScene
{
    private const double Cycle = 3;
    private const double LampSize = 64, LampTop = 44, BusY = 168, FeedY = 212, Step = 12;
    private const double FeedX = 300, Trunk = FeedY - BusY, Rise = BusY - (LampTop + LampSize + 6);
    private const double Flight = 0.25, Speed = 200; // seconds from the bar to the feed, then DIPs a second along the dust
    private const double Tail = 40, Fizzle = 34;     // pulse length; how far it gets past the powered dust
    private static readonly double[] LampX = [135, 245, 355, 465];

    private static readonly IBrush Dead = Solid("#4C1818"), Live = Solid("#A8100A"), LiveCore = Solid("#DC2418"),
        Pulse = Solid("#FF5A3C"), Hot = Solid("#FFC9A8"), White = Solid("#FFFFFF"), Red = Solid("#FF2A14"),
        Glow = Solid("#FFBE50"), Shade = Solid("#000000"), Frame = Solid("#1B1009"), Mote = Solid("#FF4A32");

    public override string Id => "redstone";
    public override double CycleSeconds => Cycle;
    public override double ReducedMotionTime => Arrival(0) + 0.1;

    public override void Draw(DrawingContext context, SceneFrame frame)
    {
        double local = frame.Local, p = frame.Progress;

        // The trunk fills with the first bit of progress, then each branch over the quarter before its lamp lights.
        double trunk = Ease.Clamp01(p * 12 + 0.35) * Trunk;
        Span<double> powered = stackalloc double[4];
        for (int i = 0; i < 4; i++)
            powered[i] = trunk < Trunk ? trunk : Trunk + Ease.Clamp01(p * 4 - i) * (Along(i) + Rise);

        for (int i = 0; i < 4; i++) Wire(context, i, powered[i], live: false);
        for (int i = 0; i < 4; i++) Wire(context, i, powered[i], live: true);
        for (int i = 0; i < 4; i++) Travel(context, i, powered[i], (local - Flight) * Speed);
        for (int i = 0; i < 4; i++) Lamp(context, i, p >= (i + 1) * 0.25, local);
        Launch(context, frame);
    }

    private static double Along(int lamp) => Math.Abs(LampX[lamp] - FeedX);
    private static double Arrival(int lamp) => Flight + (Trunk + Along(lamp) + Rise) / Speed;

    // The point d DIPs from the feed on the way to a lamp.
    private static Point At(int lamp, double d)
    {
        double along = Along(lamp);
        if (d <= Trunk) return new Point(FeedX, FeedY - d);
        if (d <= Trunk + along) return new Point(FeedX + Math.Sign(LampX[lamp] - FeedX) * (d - Trunk), BusY);
        return new Point(LampX[lamp], BusY - (d - Trunk - along));
    }

    private static void Wire(DrawingContext context, int lamp, double powered, bool live)
    {
        double length = Trunk + Along(lamp) + Rise;
        for (double d = 0; d <= length; d += Step)
        {
            if (live && (powered <= 0 || d > powered + 0.01)) break;
            var at = At(lamp, d);
            Square(context, live ? Live : Dead, at, 10);
            if (live) Square(context, LiveCore, at, 4);
        }
    }

    // The pulse: red glow, then a white-hot head with a cooling tail. It dies a little way past the powered dust.
    private static void Travel(DrawingContext context, int lamp, double powered, double head)
    {
        double length = Trunk + Along(lamp) + Rise;
        // The dust shared with the branch nearer the start of the list is drawn once.
        double from = lamp == 0 || lamp == 2 ? (lamp == 2 ? Trunk : 0) : Trunk + 55;
        for (int pass = 0; pass < 2; pass++)
            for (double back = Tail; back >= 0; back -= 4)
            {
                double d = head - back;
                if (d <= from && !(lamp == 0 && d >= 0) || d > length) continue;
                double alive = Ease.Clamp01(1 - (d - powered) / Fizzle), heat = 1 - back / Tail;
                if (alive <= 0) continue;
                var at = At(lamp, d);
                if (pass == 0)
                {
                    if ((int)back % 8 != 0) continue;
                    using (context.PushOpacity(alive * (0.1 + 0.16 * heat)))
                        Square(context, Red, at, Math.Round(16 + 14 * heat));
                }
                else
                    using (context.PushOpacity(alive))
                    {
                        Square(context, back < 14 ? Hot : Pulse, at, Math.Round(6 + 7 * heat));
                        if (back < 6) Square(context, White, at, 8);
                    }
            }
    }

    // A flash on the fill's edge and a spark up to the feed, passing behind the title row.
    private static void Launch(DrawingContext context, SceneFrame frame)
    {
        if (frame.Local >= Flight) return;
        var start = new Point(Math.Clamp(frame.FillX, 8, 520), frame.BarRect.Y + 5);
        double u = frame.Local / Flight;
        using (context.PushOpacity(1 - u))
        {
            Square(context, Red, start, Math.Round(14 + 12 * u));
            Square(context, White, start, 8);
        }
        for (int i = 4; i >= 0; i--)
        {
            double v = u - i * 0.05;
            if (v < 0) continue;
            var at = start + (new Point(FeedX, FeedY) - start) * v;
            if (at.Y > frame.TitleRect.Y - 6 && at.Y < frame.TitleRect.Bottom + 6) continue;
            Square(context, i == 0 ? White : i < 3 ? Hot : Pulse, at, 10 - i);
        }
    }

    private static void Lamp(DrawingContext context, int index, bool lit, double local)
    {
        double age = local - Arrival(index);
        // Grows fast, settles slowly.
        double flare = !lit || age < 0 || age > 0.8 ? 0 : age < 0.1 ? age / 0.1 : Math.Pow(1 - (age - 0.1) / 0.7, 2);
        // An unpowered lamp stutters faintly when the pulse dies on the way to it.
        double flicker = lit || age is < 0 or > 0.3 ? 0 : (int)(age / 0.06) % 2 == 0 ? 0.22 : 0.06;
        double grow = Math.Round(flare * 9);
        var box = new Rect(LampX[index] - LampSize / 2 - grow, LampTop - grow, LampSize + grow * 2, LampSize + grow * 2);
        if (lit)
            for (int ring = 3; ring >= 1; ring--)
                using (context.PushOpacity((4 - ring) * (0.022 + 0.07 * flare)))
                    Halo(context, box, ring * 7 + grow);
        context.FillRectangle(Frame, box.Inflate(3));
        PixelArt.Sprite(context, lit ? "redstone_lamp_on" : "redstone_lamp", box);
        if (flicker > 0) PixelArt.Sprite(context, "redstone_lamp_on", box, flicker);
        if (!lit) return;
        using (context.PushOpacity(0.28 * (1 - flare))) // dimmer at rest, so the flash reads
            context.FillRectangle(Shade, box);
        if (flare > 0)
            using (context.PushOpacity(0.6 * flare))
                context.FillRectangle(White, box);
        // Redstone motes drifting up off a powered lamp, two rounds a loop.
        for (int i = 0; i < 6; i++)
        {
            double rise = (local / (Cycle / 2) + PixelArt.Rand(index, i, 1)) % 1;
            double x = LampX[index] + (PixelArt.Rand(index, i, 2) - 0.5) * 70, y = LampTop + 6 - rise * 34;
            using (context.PushOpacity((1 - rise) * Math.Min(1, rise * 5)))
                context.FillRectangle(Mote, new Rect(Math.Round(x), Math.Round(y), 4, 4));
        }
    }

    // A rounded-off block of light: a cross of two rectangles.
    private static void Halo(DrawingContext context, Rect box, double reach)
    {
        context.FillRectangle(Glow, new Rect(box.X - reach, box.Y - reach / 2, box.Width + 2 * reach, box.Height + reach));
        context.FillRectangle(Glow, new Rect(box.X - reach / 2, box.Y - reach, box.Width + reach, reach / 2));
        context.FillRectangle(Glow, new Rect(box.X - reach / 2, box.Bottom + reach / 2, box.Width + reach, reach / 2));
    }

    private static void Square(DrawingContext context, IBrush brush, Point centre, double size) =>
        context.FillRectangle(brush, new Rect(Math.Round(centre.X - size / 2), Math.Round(centre.Y - size / 2), size, size));

    private static IBrush Solid(string hex) => new ImmutableSolidColorBrush(Color.Parse(hex));
}
