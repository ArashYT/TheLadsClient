using System;
using System.Collections.Generic;
using System.Linq;
using System.Runtime.InteropServices;
using Avalonia;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Platform;

namespace TheLadsLauncher.Controls.Scenes;

/// <summary>Small red blocks drop in one by one and spell LADS, a white shine sweeps over it, then the letters fall apart.</summary>
public sealed class BlockLogoScene : StartupScene
{
    private const double S = 18, First = 0.05, Stagger = 2.95, FallIn = 0.5, ShineAt = 3.7, ShineFor = 0.9, LeaveAt = 4.85, Cycle = 6;

    // In drop order: bottom row first, shuffled within a row.
    private static readonly (int X, int Y)[] Cells = Layout();
    private static readonly string[] BlockArt =
    [
        "hhhhhhhh",
        "hmmmmmmm",
        "mmmlmmmm",
        "mmmmmmdm",
        "mdmmmmmm",
        "mmmmmlmm",
        "mmmmmmmm",
        "kkkkkkkk",
    ];
    private static readonly (char, uint)[] Reds =
        [('h', 0xFFFF8A91), ('l', 0xFFEB6A72), ('m', 0xFFE0525B), ('d', 0xFFC8424C), ('k', 0xFF8C222C)];
    private static WriteableBitmap? _block, _white;
    private static readonly Color[] Debris = [Color.Parse("#E0525B"), Color.Parse("#FF8A91"), Color.Parse("#8C222C")];

    public override string Id => "block-logo";
    public override double CycleSeconds => Cycle;
    public override double ReducedMotionTime => 3.62;

    public override void Draw(DrawingContext context, SceneFrame frame)
    {
        _block ??= PixelSprite.From(BlockArt, Reds);
        _white ??= PixelSprite.From(["w"], [('w', 0xFFFFFFFF)]);
        double local = frame.Local, left = Math.Round(frame.StageRect.Center.X - 23 * S / 2), top = 70;
        using var clip = context.PushClip(new Rect(0, 0, frame.Width, 219));
        using var nearest = PixelArt.Nearest(context);
        for (int k = 0; k < Cells.Length; k++)
        {
            var (cx, cy) = Cells[k];
            double born = First + Stagger * k / Cells.Length, age = local - born;
            if (age < 0) continue;
            double x = left + cx * S, y = top + cy * S, opacity = 1;
            if (age < FallIn) y -= Math.Round((1 - Ease.OutBounce(age / FallIn)) * (y + S));
            // Falls apart from left to right: a little hop, then gravity.
            double gone = local - LeaveAt - cx * 0.018 - (4 - cy) * 0.025;
            if (gone > 0)
            {
                x += Math.Round((PixelArt.Rand(frame.Loop, k, 3) - 0.5) * 90 * gone);
                y += Math.Round(-130 * gone + 900 * gone * gone);
                opacity = 1 - Ease.Span(gone, 0.2, 0.5);
                if (opacity <= 0) continue;
            }
            // The shine is a diagonal band; blocks under it hop up a pixel or two.
            double band = -6 + 39 * Ease.Span(local, ShineAt, ShineAt + ShineFor);
            double shine = local is > ShineAt and < ShineAt + ShineFor ? Math.Max(0, 1 - Math.Abs(cx + cy - band) / 3.5) : 0;
            y -= Math.Round(shine * 4);
            using (context.PushOpacity(opacity))
            {
                using (context.PushOpacity(0.45))
                    context.FillRectangle(Brushes.Black, new Rect(x + 4, y + 5, S - 1, S - 1));
                context.DrawImage(_block, new Rect(x, y, S - 1, S - 1));
                if (shine > 0)
                    using (context.PushOpacity(shine * 0.9))
                        context.DrawImage(_white, new Rect(x, y, S - 1, S - 1));
            }
            // Dust where a block first lands (the bounce touches down at 1/2.75 of the fall).
            PixelArt.Chips(context, Debris, frame.Loop * 101 + k, age - FallIn / 2.75, new Point(left + cx * S + S / 2, top + cy * S + S), 2, 40);
        }
        // Glints around the finished word: more of them the further the install is.
        int glints = 3 + (int)(frame.Progress * 5);
        for (int i = 0; i < glints; i++)
        {
            double at = 3.5 + PixelArt.Rand(frame.Loop, i, 11) * 0.95, a = (local - at) / 0.4;
            if (a is < 0 or >= 1) continue;
            double x = left - 14 + PixelArt.Rand(frame.Loop, i, 12) * (23 * S + 28), y = top - 18 + PixelArt.Rand(frame.Loop, i, 13) * (5 * S + 36);
            Sparkle(context, new Point(Math.Round(x), Math.Round(y)), a < 0.5 ? a * 2 : 2 - a * 2);
        }
    }

    private static void Sparkle(DrawingContext context, Point at, double size)
    {
        double r = Math.Round(3 + size * 6);
        context.FillRectangle(Brushes.White, new Rect(at.X - 1, at.Y - r, 3, r * 2 + 1));
        context.FillRectangle(Brushes.White, new Rect(at.X - r, at.Y - 1, r * 2 + 1, 3));
    }

    private static (int, int)[] Layout()
    {
        string[][] glyphs =
        [
            ["X....", "X....", "X....", "X....", "XXXXX"], // L
            [".XXX.", "X...X", "XXXXX", "X...X", "X...X"], // A
            ["XXXX.", "X...X", "X...X", "X...X", "XXXX."], // D
            [".XXXX", "X....", ".XXX.", "....X", "XXXX."], // S
        ];
        var cells = new List<(int X, int Y)>();
        for (int g = 0; g < glyphs.Length; g++)
            for (int y = 0; y < 5; y++)
                for (int x = 0; x < 5; x++)
                    if (glyphs[g][y][x] == 'X') cells.Add((g * 6 + x, y));
        return cells.OrderByDescending(c => c.Y).ThenBy(c => PixelArt.Rand(c.X, c.Y, 2)).ToArray();
    }
}

/// <summary>Small sprites the scenes draw from rows of characters; a character with no colour is clear. Make once and keep.</summary>
internal static class PixelSprite
{
    public static WriteableBitmap From(string[] rows, (char Key, uint Argb)[] colors)
    {
        int w = rows[0].Length, h = rows.Length;
        var bitmap = new WriteableBitmap(new PixelSize(w, h), new Vector(96, 96), PixelFormat.Bgra8888, AlphaFormat.Premul);
        var line = new int[w];
        using var buffer = bitmap.Lock();
        for (int y = 0; y < h; y++)
        {
            for (int x = 0; x < w; x++) // every colour is opaque, so premultiplied equals straight
                line[x] = unchecked((int)Array.Find(colors, c => c.Key == rows[y][x]).Argb);
            Marshal.Copy(line, 0, buffer.Address + y * buffer.RowBytes, w);
        }
        return bitmap;
    }
}
