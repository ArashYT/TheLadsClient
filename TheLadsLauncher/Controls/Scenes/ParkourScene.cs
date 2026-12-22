using System;
using Avalonia;
using Avalonia.Media;
using Avalonia.Media.Immutable;

namespace TheLadsLauncher.Controls.Scenes;

/// <summary>The owner's skin hops along the progress blocks; with the bar full it runs the whole way to a flag and cheers.</summary>
public sealed class ParkourScene : StartupScene
{
    private const double Cycle = 5.5, Scale = 2;
    // Waiting at the fill edge: eight hops a loop over the last three blocks.
    private const double IdleHop = Cycle / 8, IdleContact = 0.16;
    private static readonly int[] IdlePath = [0, 1, 2, 1];
    // The finale: drop in, run, cheer, leap off.
    private const double Landed = 0.45, RunStart = 0.65, RunHop = 0.2, RunContact = 0.04;
    private const int RunHops = 18;
    private const double RunEnd = RunStart + RunHops * RunHop, CheerStart = RunEnd + 0.2, CheerEnd = CheerStart + 0.6,
        LeapStart = CheerEnd + 0.1;

    private static readonly IBrush Ground = Solid("#17181B"), Edge = Solid("#FF9AA0"), Outline = Solid("#101114"),
        Pole = Solid("#D5D8DE"), Cloth = Solid("#5CA83C"), ClothShade = Solid("#3F7D27"), Gold = Solid("#FFD65A"), Shine = Solid("#FFFFFF");
    private static readonly Color[] Dust = [Color.Parse("#FF9AA0"), Color.Parse("#E0525B"), Color.Parse("#FFFFFF")];

    public override string Id => "parkour";
    public override double CycleSeconds => Cycle;
    public override double ReducedMotionTime => IdleHop * 0.6; // mid hop

    public override void Draw(DrawingContext context, SceneFrame frame)
    {
        if (frame.Progress >= 1) Finale(context, frame);
        else Waiting(context, frame);
    }

    private static void Waiting(DrawingContext context, SceneFrame frame)
    {
        int edge = Math.Clamp((int)Math.Ceiling(frame.Progress * SceneFrame.BarBlocks) - 1, 0, SceneFrame.BarBlocks - 1);
        int first = Math.Max(0, edge - 2);
        double Centre(int hop) => frame.BarBlock(first + IdlePath[hop % IdlePath.Length]).Center.X;

        int now = (int)(frame.Local / IdleHop);
        double t = frame.Local - now * IdleHop, dip = 0;
        for (int hop = 0; hop < 8; hop++)
        {
            double age = (frame.Local - hop * IdleHop + Cycle) % Cycle;
            double sink = Landing(context, frame, first + IdlePath[hop % IdlePath.Length], age, hop);
            if (hop == now) dip = sink;
        }

        double from = Centre(now), to = Centre(now + 1);
        bool left = to < from;
        if (t < IdleContact)
        {
            double squash = 0.22 * Math.Sin(Math.PI * t / IdleContact);
            SkinFigure.Draw(context, new Point(from, frame.BarRect.Y + dip), Scale, new SkinPose(Squash: squash, FacingLeft: left));
            return;
        }
        double u = (t - IdleContact) / (IdleHop - IdleContact), air = Math.Sin(Math.PI * u);
        SkinFigure.Draw(context, new Point(from + (to - from) * u, frame.BarRect.Y - 50 * air), Scale,
            new SkinPose(ArmRaise: 90 * air, LegLift: (now % 2 == 0 ? 0.6 : -0.6) * air, Squash: -0.07 * air, FacingLeft: left));
    }

    private static void Finale(DrawingContext context, SceneFrame frame)
    {
        double local = frame.Local, floor = frame.BarRect.Y;
        double Centre(int block) => frame.BarBlock(block).Center.X;
        DrawFlag(context, frame.BarBlock(SceneFrame.BarBlocks - 1), local);

        double dip = Landing(context, frame, 0, (local - Landed + Cycle) % Cycle, 0);
        for (int i = 1; i <= RunHops; i++)
            dip = Math.Max(dip, Landing(context, frame, i, (local - RunStart - i * RunHop + Cycle) % Cycle, i));
        dip = Math.Max(dip, Landing(context, frame, RunHops, (local - CheerEnd + Cycle) % Cycle, 40));

        Point feet;
        SkinPose pose;
        if (local < Landed) // falls in from above the canvas
        {
            double u = local / Landed;
            feet = new Point(Centre(0), -8 + (floor + 8) * u * u);
            pose = new SkinPose(ArmRaise: 150, Squash: -0.08);
        }
        else if (local < RunStart)
        {
            double u = (local - Landed) / (RunStart - Landed);
            feet = new Point(Centre(0), floor + dip);
            pose = new SkinPose(Squash: 0.25 * (1 - u));
        }
        else if (local < RunEnd)
        {
            int hop = (int)((local - RunStart) / RunHop);
            double t = local - RunStart - hop * RunHop, side = hop % 2 == 0 ? 1 : -1;
            double u = Ease.Clamp01((t - RunContact) / (RunHop - RunContact)), air = Math.Sin(Math.PI * u);
            feet = new Point(Centre(hop) + (Centre(hop + 1) - Centre(hop)) * t / RunHop, floor - 16 * air + (u == 0 ? dip : 0));
            pose = new SkinPose(LegSwing: 30 * side, ArmSwing: 40 * side, Lean: 9, Squash: u == 0 ? 0.12 : 0);
        }
        else if (local < CheerStart)
        {
            feet = new Point(Centre(RunHops), floor + dip);
            pose = new SkinPose(Squash: 0.25 * Math.Sin(Math.PI * (local - RunEnd) / (CheerStart - RunEnd)));
        }
        else if (local < CheerEnd)
        {
            double u = (local - CheerStart) / (CheerEnd - CheerStart), air = 4 * u * (1 - u);
            feet = new Point(Centre(RunHops), floor - 58 * air);
            pose = new SkinPose(ArmRaise: 165 * Math.Min(1, air * 2), LegSwing: 18 * air, Squash: -0.06 * air);
            Sparkle(context, new Point(Centre(RunHops), floor - 66), u);
        }
        else if (local < LeapStart)
        {
            feet = new Point(Centre(RunHops), floor + dip);
            pose = new SkinPose(Squash: 0.2);
        }
        else // over the flag and out to the right
        {
            double u = (local - LeapStart) / (Cycle - LeapStart);
            feet = new Point(Centre(RunHops) + 95 * u, floor - 4 * 52 * u * (1 - u * 0.75));
            pose = new SkinPose(ArmRaise: 120, LegSwing: 25, Lean: 14, Squash: -0.05);
        }
        SkinFigure.Draw(context, feet, Scale, pose);
    }

    // The block gives under a landing and throws chips; returns how far it is down right now.
    private static double Landing(DrawingContext context, SceneFrame frame, int index, double age, int seed)
    {
        if (age > 0.9) return 0;
        var block = frame.BarBlock(index);
        double dip = age < 0.2 ? Math.Round(6 * Math.Sin(Math.PI * age / 0.2)) : 0;
        if (dip > 0)
        {
            context.FillRectangle(Ground, new Rect(block.X, block.Y - 0.5, block.Width, dip + 0.5));
            context.FillRectangle(Edge, new Rect(block.X, block.Y + dip, block.Width, 3));
        }
        PixelArt.Chips(context, Dust, seed * 17 + 3, age, new Point(block.Center.X, block.Y), 6, 30, lift: 0.5, liftRange: 1.1);
        return dip;
    }

    // Stands in the last block, low enough to leave the percentage readable.
    private static void DrawFlag(DrawingContext context, Rect block, double local)
    {
        double x = Math.Round(block.X) + 3, top = block.Y - 12;
        context.FillRectangle(Outline, new Rect(x - 1, top - 1, 5, 32));
        context.FillRectangle(Pole, new Rect(x, top, 3, 30));
        for (int i = 0; i < 6; i++) // the cloth ripples column by column
        {
            double wave = Math.Round(Math.Sin(local / Cycle * Math.PI * 16 - i * 1.1) * 1.6 * i / 5);
            context.FillRectangle(Outline, new Rect(x + 3 + i * 3, top + wave - 1, 3, 16));
            context.FillRectangle(i % 4 < 2 ? Cloth : ClothShade, new Rect(x + 3 + i * 3, top + wave, 3, 14));
        }
    }

    // Little pixel stars popping around the cheer.
    private static void Sparkle(DrawingContext context, Point centre, double u)
    {
        for (int i = 0; i < 8; i++)
        {
            double a = -Math.PI * (i + 0.5) / 8, r = 16 + 30 * Ease.Out(u);
            using (context.PushOpacity(1 - u))
                context.FillRectangle(i % 2 == 0 ? Gold : Shine,
                    new Rect(Math.Round(centre.X + Math.Cos(a) * r * 1.2) - 2, Math.Round(centre.Y + Math.Sin(a) * r) - 2, 5, 5));
        }
    }

    private static IBrush Solid(string hex) => new ImmutableSolidColorBrush(Color.Parse(hex));
}
