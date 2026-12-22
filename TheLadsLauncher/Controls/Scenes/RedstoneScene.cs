using System;
using Avalonia;
using Avalonia.Media;
using Avalonia.Media.Immutable;

namespace TheLadsLauncher.Controls.Scenes;

/// <summary>Four redstone lamps over a dust circuit: one lights per quarter of progress, pulses run up the wires.</summary>
public sealed class RedstoneScene : StartupScene
{
    private const double Cycle = 4;
    private const double LampSize = 64, LampTop = 44, BusY = 168, FeedY = 212, Step = 12;
    private const double PulseSpacing = 90; // DIPs between pulses; they move one spacing a second
    private static readonly double[] LampX = [135, 245, 355, 465];
    private const double FeedX = 300;

    private static readonly IBrush Dead = Solid("#4C1818"), DeadCore = Solid("#6E2020"), Live = Solid("#C8140C"),
        LiveCore = Solid("#FF3A26"), Hot = Solid("#FF9A86"), White = Solid("#FFFFFF"), Glow = Solid("#FFBE50"),
        Frame = Solid("#1B1009"), Mote = Solid("#FF4A32");

    public override string Id => "redstone";
    public override double CycleSeconds => Cycle;
    public override double ReducedMotionTime => 1.3;

    public override void Draw(DrawingContext context, SceneFrame frame)
    {
        double local = frame.Local, p = frame.Progress;

        // The trunk fills with the first bit of progress, then each branch over the quarter before its lamp lights.
        Wire(context, new Point(FeedX, FeedY), new Point(FeedX, BusY), 0, Ease.Clamp01(p * 12 + 0.35), local);
        for (int i = 0; i < 4; i++)
        {
            double charge = Ease.Clamp01(p * 4 - i);
            double along = Math.Abs(LampX[i] - FeedX), up = BusY - (LampTop + LampSize + 6);
            double run = charge * (along + up);
            Wire(context, new Point(FeedX, BusY), new Point(LampX[i], BusY), FeedY - BusY, Ease.Clamp01(run / along), local);
            Wire(context, new Point(LampX[i], BusY), new Point(LampX[i], BusY - up), FeedY - BusY + along, Ease.Clamp01((run - along) / up), local);
        }

        for (int i = 0; i < 4; i++) Lamp(context, i, p >= (i + 1) * 0.25, local, p >= 1);
    }

    // Dust dots from a to b; "from" is the distance already travelled from the source, so pulses carry on round corners.
    private static void Wire(DrawingContext context, Point a, Point b, double from, double powered, double local)
    {
        double length = Math.Abs(b.X - a.X) + Math.Abs(b.Y - a.Y);
        for (double d = 0; d <= length; d += Step)
        {
            double x = Math.Round(a.X + (b.X - a.X) * d / length), y = Math.Round(a.Y + (b.Y - a.Y) * d / length);
            bool live = powered > 0 && d <= powered * length + 0.01;
            double phase = ((from + d) / PulseSpacing - local) % 1;
            if (phase < 0) phase += 1;
            bool pulse = phase > 0.72;
            double size = live && pulse ? 12 : 10;
            context.FillRectangle(live ? (pulse ? LiveCore : Live) : (pulse ? DeadCore : Dead),
                new Rect(x - size / 2, y - size / 2, size, size));
            if (live) context.FillRectangle(pulse ? Hot : LiveCore, new Rect(x - 2, y - 2, 4, 4));
        }
    }

    private static void Lamp(DrawingContext context, int index, bool lit, double local, bool finale)
    {
        // The wave: once a loop a flare runs left to right across the finished row.
        double since = local - (1.2 + index * 0.22);
        double flare = finale && since > 0 && since < 0.7 ? Math.Sin(Math.PI * since / 0.7) : 0;
        double grow = Math.Round(flare * 5);
        var box = new Rect(LampX[index] - LampSize / 2 - grow, LampTop - grow * 2, LampSize + grow * 2, LampSize + grow * 2);
        if (lit)
        {
            double breathe = 1 + 0.25 * Math.Sin(local * Math.PI * 2 + index * 1.6);
            for (int ring = 3; ring >= 1; ring--)
                using (context.PushOpacity(Math.Min(1, (0.035 + 0.03 * (3 - ring)) * breathe + 0.08 * flare)))
                    Halo(context, box, ring * 8 + grow);
        }
        context.FillRectangle(Frame, box.Inflate(3));
        PixelArt.Sprite(context, lit ? "redstone_lamp_on" : "redstone_lamp", box);
        if (flare > 0)
            using (context.PushOpacity(0.6 * flare))
                context.FillRectangle(White, box);
        if (!lit) return;
        // Redstone motes drifting up off a powered lamp, two rounds a loop.
        for (int i = 0; i < 6; i++)
        {
            double age = (local / 2 + PixelArt.Rand(index, i, 1)) % 1;
            double x = LampX[index] + (PixelArt.Rand(index, i, 2) - 0.5) * 70, y = LampTop + 6 - age * 34;
            using (context.PushOpacity((1 - age) * Math.Min(1, age * 5)))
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

    private static IBrush Solid(string hex) => new ImmutableSolidColorBrush(Color.Parse(hex));
}
