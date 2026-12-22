using System;
using System.Collections.Generic;
using System.Linq;
using System.Runtime.InteropServices;
using Avalonia;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Media.Immutable;
using Avalonia.Platform;

namespace TheLadsLauncher.Controls.Scenes;

/// <summary>Texture names of the three faces an isometric block shows.</summary>
public sealed record Block(string Top, string Left, string Right)
{
    public static Block Of(string name) => new(name, name, name);
    public static readonly Block Grass = new("grass_top", "grass_side", "grass_side");
    public static readonly Block Stone = Of("stone");
    public static readonly Block Cobblestone = Of("cobblestone");
    public static readonly Block Planks = Of("oak_planks");
    public static readonly Block Dirt = Of("dirt");
    public static readonly Block Log = new("oak_log_top", "oak_log_side", "oak_log_side");
    public static readonly Block RubyOre = Of("ruby_ore");
    public static readonly Block Obsidian = Of("obsidian");
    public static readonly Block Tnt = new("tnt_top", "tnt_side", "tnt_side");
    public static readonly Block Furnace = new("furnace_top", "furnace_front", "furnace_side");
    public static readonly Block FurnaceLit = new("furnace_top", "furnace_front_lit", "furnace_side");
    public static readonly Block CraftingTable = new("crafting_table_top", "crafting_table_front", "crafting_table_side");
    public static readonly Block Chest = new("chest_top", "chest_front", "chest_side");
    public static readonly Block RedstoneLamp = Of("redstone_lamp");
    public static readonly Block RedstoneLampOn = Of("redstone_lamp_on");
    public static readonly Block Glowstone = Of("glowstone");
}

/// <summary>Easing curves; x is 0..1.</summary>
public static class Ease
{
    public static double Clamp01(double x) => Math.Clamp(x, 0, 1);
    /// <summary>0..1 position of <paramref name="t"/> between <paramref name="from"/> and <paramref name="to"/>, clamped.</summary>
    public static double Span(double t, double from, double to) => Clamp01((t - from) / (to - from));
    public static double In(double x) => x * x * x;
    public static double Out(double x) => 1 - Math.Pow(1 - x, 3);
    public static double InOut(double x) => x < 0.5 ? 4 * x * x * x : 1 - Math.Pow(-2 * x + 2, 3) / 2;
    public static double OutBack(double x)
    {
        const double c = 1.70158;
        return 1 + (c + 1) * Math.Pow(x - 1, 3) + c * Math.Pow(x - 1, 2);
    }
    public static double OutBounce(double x)
    {
        const double n = 7.5625, d = 2.75;
        if (x < 1 / d) return n * x * x;
        if (x < 2 / d) return n * (x -= 1.5 / d) * x + 0.75;
        if (x < 2.5 / d) return n * (x -= 2.25 / d) * x + 0.9375;
        return n * (x -= 2.625 / d) * x + 0.984375;
    }
}

/// <summary>Original 16x16 pixel art generated here (no game files), and the helpers that draw it.</summary>
public static class PixelArt
{
    private static readonly Dictionary<string, Func<Color[]>> Makers = BuildMakers();
    private static readonly Dictionary<string, Color[]> Texels = new();
    private static readonly Dictionary<string, WriteableBitmap> Textures = new();
    private static readonly Dictionary<(string Name, double Light, int Crack, int Seed), WriteableBitmap> FaceCache = new();
    private static readonly IPen Seam = new ImmutablePen(new ImmutableSolidColorBrush(Color.FromArgb(150, 12, 12, 14)), 1);

    public static IReadOnlyList<string> Names { get; } = Makers.Keys.ToArray();

    /// <summary>The 16x16 texture, cached.</summary>
    public static Bitmap Tex(string name)
    {
        if (!Textures.TryGetValue(name, out var bitmap)) Textures[name] = bitmap = ToBitmap(Pixels(name));
        return bitmap;
    }

    /// <summary>Opaque texels spread over the texture, for chips and particles.</summary>
    public static Color[] Palette(string name)
    {
        var solid = Pixels(name).Where(c => c.A != 0).ToArray();
        return new[] { 3, 40, 77, 130, 201, 250 }.Select(i => solid[i * solid.Length / 256]).ToArray();
    }

    /// <summary>Deterministic hash noise in [0, 1).</summary>
    public static double Rand(int a, int b, int c)
    {
        uint h = (uint)(a * 73856093) ^ (uint)(b * 19349663) ^ (uint)(c * 83492791);
        h ^= h >> 13; h *= 0x5bd1e995; h ^= h >> 15;
        return (h & 0xFFFFFF) / (double)0x1000000;
    }

    // ── Drawing ─────────────────────────────────────────────────────────────────

    public static DrawingContext.PushedState Nearest(DrawingContext context) =>
        context.PushRenderOptions(new RenderOptions { BitmapInterpolationMode = BitmapInterpolationMode.None });

    /// <summary>A texture or item sprite, flat, filling <paramref name="dest"/>.</summary>
    public static void Sprite(DrawingContext context, string name, Rect dest, double opacity = 1, bool flipX = false)
    {
        using (Nearest(context))
        using (context.PushOpacity(opacity))
        using (context.PushTransform(flipX ? new Matrix(-1, 0, 0, 1, 2 * dest.X + dest.Width, 0) : Matrix.Identity))
            context.DrawImage(Tex(name), new Rect(0, 0, 16, 16), dest);
    }

    /// <summary>A sprite held by one of its texels: <paramref name="texel"/> (in 0..16 units) lands on <paramref name="pivot"/>,
    /// one texel is <paramref name="pixel"/> DIPs and the sprite turns <paramref name="degrees"/> clockwise around the pivot.</summary>
    public static void Sprite(DrawingContext context, string name, Point pivot, Point texel, double pixel, double degrees = 0, double opacity = 1)
    {
        var pose = Matrix.CreateTranslation(-texel.X * pixel, -texel.Y * pixel) * Matrix.CreateRotation(degrees * Math.PI / 180)
            * Matrix.CreateTranslation(pivot.X, pivot.Y);
        using (Nearest(context))
        using (context.PushOpacity(opacity))
        using (context.PushTransform(pose))
            context.DrawImage(Tex(name), new Rect(0, 0, 16, 16), new Rect(0, 0, 16 * pixel, 16 * pixel));
    }

    /// <summary>An isometric block. <paramref name="front"/> is the front-top vertex and <paramref name="size"/> the edge: the block spans
    /// front.Y-size..front.Y+size and front.X±0.866·size. <paramref name="crack"/> is the break stage 0..8 (pattern from
    /// <paramref name="crackSeed"/>).</summary>
    public static void DrawCube(DrawingContext context, Point front, double size, Block block, int crack = 0, int crackSeed = 0, bool seams = true)
    {
        double k = 0.866 * size / 16, half = 0.5 * size / 16, unit = size / 16;
        var back = new Point(front.X, front.Y - size);
        var left = new Point(front.X - 0.866 * size, front.Y - 0.5 * size);
        var right = new Point(front.X + 0.866 * size, front.Y - 0.5 * size);
        using (Nearest(context))
        {
            Face(context, Shaded(block.Top, 1.0, crack, crackSeed), k, half, -k, half, back);
            Face(context, Shaded(block.Left, 0.8, crack, crackSeed), k, half, 0, unit, left);
            Face(context, Shaded(block.Right, 0.64, crack, crackSeed), k, -half, 0, unit, front);
        }
        if (!seams) return;
        // Dark seams hide anti-aliased gaps between faces and give the pixel-art outline.
        context.DrawLine(Seam, left, front); context.DrawLine(Seam, front, right); context.DrawLine(Seam, front, new Point(front.X, front.Y + size));
    }

    private static void Face(DrawingContext context, IImage texture, double ux, double uy, double vx, double vy, Point origin)
    {
        using (context.PushTransform(new Matrix(ux, uy, vx, vy, origin.X, origin.Y)))
            context.DrawImage(texture, new Rect(0, 0, 16, 16), new Rect(-0.03, -0.03, 16.06, 16.06));
    }

    /// <summary>Square bits thrown from a point under gravity, gone after under a second. Pure function of <paramref name="age"/>.</summary>
    /// <param name="unit">Scale in DIPs (a block's edge): speeds and sizes are multiples of it.</param>
    public static void Chips(DrawingContext context, Color[] palette, int seed, double age, Point from, int count, double unit,
        double spread = 3.2, double lift = 0.8, double liftRange = 1.6, double gravity = 2.9)
    {
        if (age < 0) return;
        for (int i = 0; i < count; i++)
        {
            double life = 0.45 + Rand(seed, i, 3) * 0.35;
            if (age > life) continue;
            double vx = (Rand(seed, i, 1) - 0.5) * spread * unit, vy = -(lift + Rand(seed, i, 2) * liftRange) * unit;
            double x = from.X + vx * age, y = from.Y + vy * age + gravity * unit * age * age;
            double alpha = age < life * 0.6 ? 1 : 1 - (age - life * 0.6) / (life * 0.4);
            double size = unit * (0.06 + Rand(seed, i, 4) * 0.05);
            using (context.PushOpacity(alpha))
                context.FillRectangle(new ImmutableSolidColorBrush(palette[(int)(Rand(seed, i, 5) * palette.Length)]),
                    new Rect(x - size / 2, y - size / 2, size, size));
        }
    }

    // ── Textures ────────────────────────────────────────────────────────────────

    private static Color[] Pixels(string name)
    {
        if (!Texels.TryGetValue(name, out var pixels)) Texels[name] = pixels = Makers[name]();
        return pixels;
    }

    private static WriteableBitmap Shaded(string name, double light, int crack, int seed)
    {
        crack = Math.Clamp(crack, 0, 8);
        if (crack == 0) seed = 0;
        if (FaceCache.TryGetValue((name, light, crack, seed), out var cached)) return cached;
        var pixels = (Color[])Pixels(name).Clone();
        var cracks = CrackOrder(seed);
        for (int i = 0, n = (int)Math.Round(cracks.Count * crack / 8.0); i < n; i++)
        {
            var (x, y) = cracks[i];
            pixels[y * 16 + x] = Shade(pixels[y * 16 + x], 0.3);
        }
        for (int i = 0; i < 256; i++) pixels[i] = Shade(pixels[i], light);
        return FaceCache[(name, light, crack, seed)] = ToBitmap(pixels);
    }

    /// <summary>Crack pixels radiating from the centre, nearest first: stage k shows the first k/8 of them.</summary>
    private static List<(int x, int y)> CrackOrder(int seed)
    {
        var order = new List<(int x, int y)>(); var seen = new HashSet<int>();
        for (int b = 0; b < 7; b++)
        {
            int x = 7 + (int)(Rand(seed, b, 1) * 3) - 1, y = 7 + (int)(Rand(seed, b, 2) * 3) - 1;
            double dir = Rand(seed, b, 3) * Math.PI * 2;
            for (int step = 0, len = 5 + (int)(Rand(seed, b, 4) * 6); step < len && x >= 0 && y >= 0 && x < 16 && y < 16; step++)
            {
                if (seen.Add(y * 16 + x)) order.Add((x, y));
                dir += (Rand(seed, b * 31 + step, 5) - 0.5) * 1.1;
                x += (int)Math.Round(Math.Cos(dir)); y += (int)Math.Round(Math.Sin(dir));
            }
        }
        order.Sort((a, c) => ((a.x - 7.5) * (a.x - 7.5) + (a.y - 7.5) * (a.y - 7.5)).CompareTo((c.x - 7.5) * (c.x - 7.5) + (c.y - 7.5) * (c.y - 7.5)));
        return order;
    }

    private static Color Shade(Color c, double f) => c.A == 0 ? c : Color.FromArgb(c.A, (byte)(c.R * f), (byte)(c.G * f), (byte)(c.B * f));

    private static WriteableBitmap ToBitmap(Color[] pixels)
    {
        var bitmap = new WriteableBitmap(new PixelSize(16, 16), new Vector(96, 96), PixelFormat.Bgra8888, AlphaFormat.Premul);
        var raw = new byte[16 * 16 * 4];
        for (int i = 0; i < 256; i++)
        {
            var c = pixels[i]; // premultiplied: every texel is fully opaque or fully transparent
            raw[i * 4] = c.A == 0 ? (byte)0 : c.B; raw[i * 4 + 1] = c.A == 0 ? (byte)0 : c.G; raw[i * 4 + 2] = c.A == 0 ? (byte)0 : c.R; raw[i * 4 + 3] = c.A;
        }
        using (var buffer = bitmap.Lock())
            for (int y = 0; y < 16; y++) Marshal.Copy(raw, y * 64, buffer.Address + y * buffer.RowBytes, 64);
        return bitmap;
    }

    // Building blocks of the makers: a texel function, or 16 rows of characters over a base ('.' keeps the base, space is clear).
    private static Color[] Paint(Func<int, int, Color> texel)
    {
        var pixels = new Color[256];
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) pixels[y * 16 + x] = texel(x, y);
        return pixels;
    }

    private static Color[] Map(Color[]? under, string key, params string[] rows)
    {
        var colors = key.Split(' ').ToDictionary(entry => entry[0], entry => Color.Parse(entry[2..]));
        return Paint((x, y) => colors.TryGetValue(rows[y][x], out var color) ? color : under?[y * 16 + x] ?? default);
    }

    private static Color C(string hex) => Color.Parse(hex);
    private static Color Pick(int seed, int x, int y, params string[] shades) => C(shades[(int)(Rand(seed, x, y) * shades.Length)]);

    /// <summary>Soft horizontal blotches on a flat base, wrapping at the edges (the way stone reads, not per-pixel noise).</summary>
    private static Color[] Blotches(int seed, string ground, int count, params string[] shades)
    {
        var pixels = Paint((_, _) => C(ground));
        for (int i = 0; i < count; i++)
        {
            int x = (int)(Rand(seed, i, 1) * 16), y = (int)(Rand(seed, i, 2) * 16), length = 2 + (int)(Rand(seed, i, 3) * 4);
            var color = C(shades[i % shades.Length]);
            for (int dx = 0; dx < length; dx++) pixels[y * 16 + (x + dx) % 16] = color;
            if (length > 3) for (int dx = 1; dx < length - 1; dx++) pixels[(y + 1) % 16 * 16 + (x + dx) % 16] = color;
        }
        return pixels;
    }

    private static Color[] Stone() => Blotches(11, "#7F7F7F", 30, "#747474", "#8F8F8F", "#6B6B6B", "#878787");

    /// <summary>Rounded stones (cells around fixed seeds, wrapping) with dark mortar, lit top-left.</summary>
    private static Color[] Cells((double x, double y)[] seeds, string mortar, double gap, string lit, string dark, params string[] shades)
    {
        (int cell, double first, double second) Nearest(double x, double y)
        {
            int cell = 0; double first = 99, second = 99;
            for (int i = 0; i < seeds.Length; i++)
            {
                double dx = Math.Abs(x - seeds[i].x), dy = Math.Abs(y - seeds[i].y);
                dx = Math.Min(dx, 16 - dx); dy = Math.Min(dy, 16 - dy);
                double d = Math.Sqrt(dx * dx + dy * dy);
                if (d < first) { second = first; first = d; cell = i; }
                else if (d < second) second = d;
            }
            return (cell, first, second);
        }
        bool Edge(int x, int y) { var n = Nearest((x + 16) % 16, (y + 16) % 16); return n.second - n.first < gap; }
        return Paint((x, y) =>
        {
            if (Edge(x, y)) return C(mortar);
            if (Edge(x - 1, y) || Edge(x, y - 1)) return C(lit);
            if (Edge(x + 1, y) || Edge(x, y + 1)) return C(dark);
            return C(shades[(Nearest(x, y).cell + (Rand(12, x, y) > 0.8 ? 1 : 0)) % shades.Length]);
        });
    }

    private static Color[] Cobblestone() => Cells([(2, 2), (8, 1), (13, 4), (5, 6.5), (10, 8), (1, 10), (15, 11.5), (6, 12), (11, 13.5)],
        "#4E4E4E", 0.95, "#A8A8A8", "#6C6C6C", "#8A8A8A", "#7C7C7C", "#959595");

    private static Color[] Planks()
    {
        int[] seam = [11, 3, 13, 6];
        return Paint((x, y) =>
        {
            int board = y / 4, row = y % 4;
            if (row == 3) return Pick(21, x / 3, board, "#67502C", "#6F5730");
            if (x == seam[board]) return C("#6F5730");
            if (row == 1 && (x == (seam[board] + 2) % 16 || x == (seam[board] + 14) % 16)) return C("#54401F"); // nails
            return Pick(22 + row, x / 4 + board * 5, row, "#B8945F", "#AF8F55", "#9F844D", "#C29D62", "#B8945F");
        });
    }

    private static Color[] Dirt() => Paint((x, y) =>
    {
        double n = Rand(31, x, y);
        return C(n < 0.04 ? "#6C6C6C" : n < 0.2 ? "#593D29" : n < 0.45 ? "#79553A" : n < 0.8 ? "#866043" : n < 0.95 ? "#966C4A" : "#B9855C");
    });

    private static Color[] GrassTop() => Paint((x, y) => Rand(41, (x + y / 3) / 2, y) > 0.5
        ? Pick(42, x, y, "#6FA83F", "#79B548", "#66A03A") : Pick(43, x, y, "#84BD52", "#5E9A34", "#73AE43", "#558E2E"));

    private static Color[] GrassSide()
    {
        var dirt = Dirt(); var grass = GrassTop();
        return Paint((x, y) => y < 3 + (Rand(44, x, 1) > 0.5 ? 1 : 0) + (Rand(45, x, 2) > 0.8 ? 1 : 0)
            ? Shade(grass[y * 16 + x], y < 2 ? 1 : 0.88) : dirt[y * 16 + x]);
    }

    private static Color[] LogSide()
    {
        // Vertical bark ridges with dark crevices, broken now and then.
        string[] columns = ["#6D5533", "#826843", "#4C3A21", "#6D5533", "#594527", "#826843", "#6D5533", "#3A2C18",
            "#6D5533", "#826843", "#594527", "#4C3A21", "#826843", "#6D5533", "#3A2C18", "#594527"];
        return Paint((x, y) => C(columns[(x + (Rand(51, x, (y + x * 3) / 5) > 0.7 ? 1 : 0)) % 16]));
    }

    private static Color[] LogTop() => Paint((x, y) =>
    {
        double ring = Math.Max(Math.Abs(x - 7.5), Math.Abs(y - 7.5));
        if (ring > 6.5) return Pick(52, x, y, "#6D5533", "#594527", "#4C3A21");
        return C((int)ring switch { 5 => "#9F844D", 3 => "#9F844D", 1 => "#9F844D", 0 => "#8A6F3E", _ => "#B8945F" });
    });

    // Gem clusters on stone, laid out like the game's ores.
    private static Color[] RubyOre() => Map(Stone(), "d=#59494A H=#FF9AA0 R=#D13A45 D=#8E1F2A",
        "................",
        "...dd.....ddd...",
        "..dRHd...dHRRd..",
        "..dRRDd...dRDd..",
        "...dDd.....dd...",
        "................",
        ".........dd.....",
        "....dd..dHRd....",
        "...dHRd.dRDd.dd.",
        "...dRDd..dd.dHRd",
        "....dd.......dRd",
        "..............d.",
        "..dd....dd......",
        ".dHRd..dRHd.....",
        ".dRDDd..dDd.....",
        "..ddd....d......");

    private static Color[] Obsidian()
    {
        var pixels = Blotches(61, "#140E1F", 28, "#1F1831", "#08050E", "#2A2042", "#100B19");
        for (int i = 0; i < 9; i++)
        {
            int x = (int)(Rand(62, i, 1) * 15), y = (int)(Rand(62, i, 2) * 16);
            pixels[y * 16 + x] = C(i % 3 == 0 ? "#6B4E99" : "#3B2A5C");
            pixels[y * 16 + x + 1] = C("#3B2A5C");
        }
        return pixels;
    }

    private static Color[] TntSide()
    {
        // Red sticks, then the white band with the letters.
        var sticks = Paint((x, y) => C((x % 4) switch { 0 => "#E4503C", 3 => "#8F2218", _ => y is 0 or 15 ? "#A62A1E" : "#CB3527" }));
        return Map(sticks, "w=#E9E9E9 g=#B9B9B9 k=#151515",
            "................",
            "................",
            "................",
            "................",
            "................",
            "wwwwwwwwwwwwwwww",
            "wkkkwkwwkwkkkwww",
            "wwkwwkkwkwwkwwww",
            "wwkwwkwkkwwkwwww",
            "wwkwwkwwkwwkwwww",
            "wwkwwkwwkwwkwwww",
            "gggggggggggggggg",
            "................",
            "................",
            "................",
            "................");
    }

    private static Color[] TntEnd(bool fuse)
    {
        string[] stick = [" rr ", "rWgr", "rgWr", " rr "];
        var end = Paint((x, y) => stick[y % 4][x % 4] switch
        {
            'r' => C(fuse ? "#CB3527" : "#A62A1E"),
            'W' => C(fuse ? "#D9CBAE" : "#A89A80"),
            'g' => C(fuse ? "#A8977A" : "#857660"),
            _ => C("#6E1A11"),
        });
        if (fuse) foreach (var (x, y) in new[] { (7, 7), (8, 7), (7, 8), (8, 8) }) end[y * 16 + x] = C(x == y ? "#1C1C1C" : "#4A4A4A");
        return end;
    }

    /// <summary>Smooth furnace stone: quiet greys, bevelled edge.</summary>
    private static Color[] FurnaceSide() => Paint((x, y) =>
        x == 15 || y == 15 ? C("#565656") : x == 0 || y == 0 ? C("#A2A2A2") : Pick(71, x / 2, y, "#7E7E7E", "#868686", "#757575", "#7E7E7E"));

    private static Color[] FurnaceTop()
    {
        var side = FurnaceSide();
        return Paint((x, y) => Math.Max(Math.Abs(x - 7.5), Math.Abs(y - 7.5)) is 5.5 ? Shade(side[y * 16 + x], 0.76) : side[y * 16 + x]);
    }

    private static Color[] FurnaceFront(bool lit) => Map(FurnaceSide(), lit
            ? "k=#4B4B4B K=#1E1E1E d=#4B4B4B o=#E8701A O=#FFA726 Y=#FFE35A"
            : "k=#4B4B4B K=#1E1E1E d=#4B4B4B o=#262626 O=#1E1E1E Y=#262626",
        "................",
        "................",
        "...kkkkkkkkkk...",
        "..kKKKKKKKKKKk..",
        "..kKKKKKKKKKKk..",
        "...kkkkkkkkkk...",
        "................",
        ".....dddddd.....",
        "...ddKKKKKKdd...",
        "...dKKKKKKKKd...",
        "..dKKKoKKoKKKd..",
        "..dKoKOoOOKoKd..",
        "..doOoOYOYOOOd..",
        "..dOYOYYYYOYOd..",
        "..dddddddddddd..",
        "................");

    private static Color[] CraftingTop() => Map(Planks(), "o=#3E2912 f=#8A6536 l=#C99A63 m=#A87A47 g=#5A3D1E",
        "oooooooooooooooo",
        "oflllllffllllfo.",
        "ofmmmmgmmgmmmmfo",
        "olmmmmgmmgmmmmlo",
        "olmmmmgmmgmmmmlo",
        "olggggggggggggfo",
        "ofmmmmgmmgmmmmfo",
        "ofmmmmgmmgmmmmlo",
        "olggggggggggggfo",
        "olmmmmgmmgmmmmfo",
        "olmmmmgmmgmmmmlo",
        "olmmmmgmmgmmmmlo",
        "ofmmmmgmmgmmmmfo",
        "ofllllfllfllllfo",
        "offfffffffffffof",
        "oooooooooooooooo");

    // A saw and a hammer hanging on the side.
    private static Color[] CraftingSide() => Map(Planks(), "o=#3E2912 f=#8A6536 s=#C9C9C9 S=#8C8C8C h=#6B4B26 H=#4A3319",
        "oooooooooooooooo",
        "offfffffffffffoo",
        "offfffffffffffoo",
        "o..............o",
        "o..hh..........o",
        "o.h..h...SSSSS.o",
        "o.hhhh...sssSS.o",
        "o..ss......h...o",
        "o..ss......h...o",
        "o..sS......h...o",
        "o..sS......h...o",
        "o..s.......H...o",
        "o..S.......H...o",
        "o..............o",
        "o..............o",
        "oooooooooooooooo");

    // Pliers and a chisel on the front.
    private static Color[] CraftingFront() => Map(Planks(), "o=#3E2912 f=#8A6536 s=#C9C9C9 S=#8C8C8C h=#6B4B26 H=#4A3319",
        "oooooooooooooooo",
        "offfffffffffffoo",
        "offfffffffffffoo",
        "o..............o",
        "o..s..s....HH..o",
        "o..s..s....hh..o",
        "o...SS.....hh..o",
        "o...SS.....hh..o",
        "o..h..h....SS..o",
        "o..h..h....ss..o",
        "o..h..h....ss..o",
        "o..H..H....ss..o",
        "o..........s...o",
        "o..............o",
        "o..............o",
        "oooooooooooooooo");

    private static Color[] ChestWood(bool seam) => Paint((x, y) =>
    {
        if (x is 0 or 15 || y is 0 or 15) return C("#2B1E0C");
        if (seam && y == 5) return C("#2B1E0C");
        if (x is 1 or 14 || y is 1 or 14) return C("#7A5420");
        return Pick(81, x / 5, y, "#A2742A", "#AB7D30", "#966B26", "#A2742A");
    });

    private static Color[] ChestFront() => Map(ChestWood(true), "k=#1C1C1C s=#D0D0D0 S=#8E8E8E",
        "................",
        "................",
        "................",
        "................",
        "......kkkk......",
        "......kssk......",
        "......ksSk......",
        "......ksSk......",
        "......kkkk......",
        "................",
        "................",
        "................",
        "................",
        "................",
        "................",
        "................");

    private static Color[] RedstoneLamp(bool on) => Cells([(0, 0), (8, 0), (4, 4), (12, 4), (0, 8), (8, 8), (4, 12), (12, 12)],
        on ? "#8A4B25" : "#2E1B0E", 1.0,
        on ? "#FFF1C4" : "#6E4426", on ? "#D98E45" : "#3E2616", on ? "#F8D58A" : "#573420", on ? "#FFE6A6" : "#4A2C1A");

    private static Color[] Rail() => Paint((x, y) =>
    {
        if (x is 3 or 12) return C(y % 4 == 1 ? "#6E6E6E" : "#C4C4C4");
        if (x is 4 or 13) return C("#6E6E6E");
        if (y % 4 is 1 or 2 && x is > 0 and < 15) return y % 4 == 1 ? Pick(91, x, y, "#8C6A3C", "#7A5B31") : C("#4F3A1E");
        return default;
    });

    private static Color[] Glowstone() => Cells([(2, 3), (7, 1), (12, 3), (4, 8), (9, 6), (14, 9), (1, 13), (8, 11), (12, 14), (5, 15)],
        "#8F6A36", 0.75, "#FFF3B0", "#CC8E45", "#FBDA74", "#E9B560", "#F5C96A");

    // Held like the game draws tools: head top right, handle down to the bottom left.
    private static Color[] Pickaxe() => Map(null, "o=#1F2124 W=#F2F5F7 l=#C3CBD2 L=#8A939C H=#B37B45",
        "                ",
        "    ooooooo     ",
        "   oWWWWWWWo    ",
        "    ooooollWoo  ",
        "         oLLHo  ",
        "        oHoLLo  ",
        "       oHHo oLo ",
        "      oHHo  oLo ",
        "     oHHo   oLo ",
        "    oHHo    oWo ",
        "   oHHo      o  ",
        "  oHHo          ",
        " oHHo           ",
        "oHHo            ",
        "oHo             ",
        " o              ");

    private static Color[] Ingot() => Map(null, "o=#2A2A2A W=#FFFFFF l=#E6E6E6 L=#C8C8C8 D=#8C8C8C",
        "                ",
        "                ",
        "                ",
        "                ",
        "         ooooo  ",
        "      oooWWWWlo ",
        "   oooWWWllllLo ",
        "  oWWWllllLLLDo ",
        "  olLLLLLLLDDDo ",
        "  oLDlLLLDDDoo  ",
        "  oDDDDDDDoo    ",
        "   ooooooo      ",
        "                ",
        "                ",
        "                ",
        "                ");

    private static Color[] RedstoneDust() => Map(null, "r=#B00C00 R=#FF2A14 d=#6E0000",
        "                ",
        "                ",
        "                ",
        "                ",
        "      d  r      ",
        "     rrRrr      ",
        "    drRRRRrd    ",
        "     RRRRRRr    ",
        "    rrRRRRrr    ",
        "    d rRRrr d   ",
        "       rr d     ",
        "      d         ",
        "                ",
        "                ",
        "                ",
        "                ");

    /// <summary>Frame 0..7 of the portal swirl: two vortices that tile.</summary>
    private static Color[] Portal(int frame) => Paint((x, y) =>
    {
        double Wrap(double d) => Math.Min(Math.Abs(d), 16 - Math.Abs(d));
        double Swirl(double cx, double cy, double turn) =>
            Math.Sin(2 * Math.PI * (Math.Sqrt(Wrap(x - cx) * Wrap(x - cx) + Wrap(y - cy) * Wrap(y - cy)) / 5.5 + turn));
        double v = Swirl(4, 5, -frame / 8.0) + Swirl(12, 11, -frame / 8.0 + 0.3) + Math.Sin(2 * Math.PI * (x + y) / 16.0 + 2 * Math.PI * frame / 8.0)
            + (Rand(95, x, y) - 0.5) * 1.2;
        string[] shades = ["#2A0454", "#45097F", "#5E0FA6", "#7A1FC4", "#A64BE0", "#D58BFF"];
        return C(shades[(int)Math.Clamp((v + 2.6) / 5.2 * shades.Length, 0, shades.Length - 1)]);
    });

    private static Dictionary<string, Func<Color[]>> BuildMakers()
    {
        var makers = new Dictionary<string, Func<Color[]>>
        {
            ["stone"] = Stone, ["cobblestone"] = Cobblestone, ["oak_planks"] = Planks, ["grass_top"] = GrassTop, ["grass_side"] = GrassSide,
            ["dirt"] = Dirt, ["oak_log_side"] = LogSide, ["oak_log_top"] = LogTop, ["ruby_ore"] = RubyOre, ["obsidian"] = Obsidian,
            ["tnt_side"] = TntSide, ["tnt_top"] = () => TntEnd(true), ["tnt_bottom"] = () => TntEnd(false),
            ["furnace_front"] = () => FurnaceFront(false), ["furnace_front_lit"] = () => FurnaceFront(true),
            ["furnace_side"] = FurnaceSide, ["furnace_top"] = FurnaceTop,
            ["crafting_table_top"] = CraftingTop, ["crafting_table_side"] = CraftingSide, ["crafting_table_front"] = CraftingFront,
            ["chest_front"] = ChestFront, ["chest_side"] = () => ChestWood(true), ["chest_top"] = () => ChestWood(false),
            ["redstone_lamp"] = () => RedstoneLamp(false), ["redstone_lamp_on"] = () => RedstoneLamp(true),
            ["rail"] = Rail, ["glowstone"] = Glowstone, ["pickaxe"] = Pickaxe, ["ingot"] = Ingot, ["redstone_dust"] = RedstoneDust,
        };
        for (int i = 0; i < 8; i++) { int frame = i; makers[$"portal_{frame}"] = () => Portal(frame); }
        return makers;
    }
}
