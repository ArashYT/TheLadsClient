using System;
using Avalonia;
using Avalonia.Media;
using Avalonia.Media.Immutable;

namespace TheLadsLauncher.Controls.Scenes;

/// <summary>Obsidian places itself into a nether portal frame, the portal lights from the bottom up, then it all comes apart.</summary>
public sealed class PortalScene : StartupScene
{
    private const double Every = 0.15, Drop = 0.16, LitAt = 2.4, RowEvery = 0.2, OutAt = 4.7, GoneAt = 5.2,
        BreakAt = 5.25, BreakEvery = 0.04, Cycle = 6.2;
    private const double Tile = 38, Left = 224, Top = 6;

    // Frame cells (column, row) in the order they are placed: floor, the two sides, then the lintel.
    private static readonly (int X, int Y)[] Cells =
        [(0, 4), (1, 4), (2, 4), (3, 4), (0, 3), (3, 3), (0, 2), (3, 2), (0, 1), (3, 1), (0, 0), (1, 0), (2, 0), (3, 0)];
    private static readonly string[] Plasma =
        ["portal_0", "portal_1", "portal_2", "portal_3", "portal_4", "portal_5", "portal_6", "portal_7"];
    private static readonly IBrush Flash = Solid("#B768FF"), Glow = Solid("#7A2BD0"), Edge = Solid("#4B3A6E");
    private static readonly IBrush[] Motes = [Solid("#B768FF"), Solid("#D9A6FF"), Solid("#7A2BD0")];

    public override string Id => "portal";
    public override double CycleSeconds => Cycle;
    public override double ReducedMotionTime => 3.9;

    public override void Draw(DrawingContext context, SceneFrame frame)
    {
        double local = frame.Local;
        using var clip = context.PushClip(new Rect(0, 0, frame.Width, 216));

        // How much of the portal is burning: rises with the rows, stutters in steps on the way out.
        double power = Ease.Span(local, LitAt, LitAt + RowEvery * 3);
        if (local >= OutAt)
        {
            int step = (int)((local - OutAt) / 0.07);
            power = local >= GoneAt || PixelArt.Rand(step, 8, 1) < Ease.Span(local, OutAt, GoneAt) ? 0 : 0.85;
        }

        if (power > 0)
        {
            // Two stepped halos around the frame, breathing in whole pixels.
            double beat = Math.Round(Math.Sin(local * 5) * 3);
            using (context.PushOpacity(0.10 * power))
                context.FillRectangle(Glow, new Rect(Left - 16 - beat, Top - 6, Tile * 4 + 32 + beat * 2, Tile * 5 + 12));
            using (context.PushOpacity(0.16 * power))
                context.FillRectangle(Glow, new Rect(Left - 8, Top - 4, Tile * 4 + 16, Tile * 5 + 8));
        }

        // Interior, two tiles wide, lit one row at a time from the floor.
        if (power > 0)
        {
            string plasma = Plasma[(int)(local * 14) % 8];
            for (int row = 3; row >= 1; row--)
            {
                double lit = Ease.Span(local, LitAt + (3 - row) * RowEvery, LitAt + (3 - row) * RowEvery + 0.18);
                if (lit <= 0) continue;
                double height = Math.Round(Tile * lit);
                using var band = context.PushClip(new Rect(Left + Tile, Top + (row + 1) * Tile - height, Tile * 2, height));
                using (context.PushOpacity(local >= OutAt ? power : 1))
                    for (int column = 1; column <= 2; column++)
                        PixelArt.Sprite(context, plasma, new Rect(Left + column * Tile, Top + row * Tile, Tile, Tile));
            }
        }

        for (int i = 0; i < Cells.Length; i++)
        {
            double age = local - 0.08 - i * Every;
            double gone = Ease.Span(local, BreakAt + (Cells.Length - 1 - i) * BreakEvery, BreakAt + (Cells.Length - 1 - i) * BreakEvery + 0.22);
            if (age < 0 || gone >= 1) continue;
            var home = new Rect(Left + Cells[i].X * Tile, Top + Cells[i].Y * Tile, Tile, Tile);
            double fall = 1 - Ease.In(Math.Min(1, age / Drop));
            var tile = home.Translate(new Vector(0, -Math.Round(fall * 40)));
            if (gone > 0) tile = home.Deflate(Math.Round(gone * Tile / 2));
            using (context.PushOpacity(Math.Min(1, age / 0.08)))
            {
                PixelArt.Sprite(context, "obsidian", tile);
                // Obsidian is nearly the colour of the backdrop: a lit top and left edge keeps the blocks apart.
                context.FillRectangle(Edge, new Rect(tile.X, tile.Y, tile.Width, 2));
                context.FillRectangle(Edge, new Rect(tile.X, tile.Y + 2, 2, Math.Max(0, tile.Height - 2)));
            }
            double flash = 1 - (age - Drop) / 0.3;
            if (flash is > 0 and <= 1)
                using (context.PushOpacity(flash))
                    Outline(context, home);
        }

        // Crumbs thrown off as the frame comes apart; faded out before the loop restarts.
        using (context.PushOpacity(1 - Ease.Span(local, 5.9, 6.15)))
            for (int i = 0; i < Cells.Length; i++)
            {
                double age = local - (BreakAt + (Cells.Length - 1 - i) * BreakEvery + 0.08);
                if (age < 0) continue;
                var at = new Point(Left + (Cells[i].X + 0.5) * Tile, Top + (Cells[i].Y + 0.5) * Tile);
                PixelArt.Chips(context, PixelArt.Palette("obsidian"), frame.Loop * 31 + i, age, at, 4, 45, spread: 2);
            }

        if (local < LitAt || power <= 0) return;
        // Purple motes drifting in towards the portal; a few more as the install gets further.
        var centre = new Point(Left + Tile * 2, Top + Tile * 2.5);
        int count = 22 + (int)Math.Round(frame.Progress * 10);
        double shown = Ease.Span(local, LitAt, LitAt + 0.5);
        for (int i = 0; i < count; i++)
        {
            double life = (local * (0.55 + PixelArt.Rand(i, 3, 1) * 0.4) + PixelArt.Rand(i, 3, 2)) % 1;
            double a = PixelArt.Rand(i, 3, 3) * Math.PI * 2, far = 1 - Ease.In(life);
            double x = centre.X + Math.Cos(a) * (30 + far * (90 + PixelArt.Rand(i, 3, 4) * 110));
            double y = centre.Y + Math.Sin(a) * (30 + far * 90);
            double size = i % 3 == 0 ? 6 : 4;
            using (context.PushOpacity(shown * power * Math.Min(1, Math.Sin(life * Math.PI) * 2)))
                context.FillRectangle(Motes[i % 3], new Rect(Math.Round(x / 2) * 2, Math.Round(y / 2) * 2, size, size));
        }
    }

    private static void Outline(DrawingContext context, Rect r)
    {
        context.FillRectangle(Flash, new Rect(r.X - 2, r.Y - 2, r.Width + 4, 4));
        context.FillRectangle(Flash, new Rect(r.X - 2, r.Bottom - 2, r.Width + 4, 4));
        context.FillRectangle(Flash, new Rect(r.X - 2, r.Y + 2, 4, r.Height - 4));
        context.FillRectangle(Flash, new Rect(r.Right - 2, r.Y + 2, 4, r.Height - 4));
    }

    private static IBrush Solid(string hex) => new ImmutableSolidColorBrush(Color.Parse(hex));
}
