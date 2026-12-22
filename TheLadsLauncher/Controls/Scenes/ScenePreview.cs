using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Linq;
using Avalonia;
using Avalonia.Media;
using Avalonia.Media.Imaging;

namespace TheLadsLauncher.Controls.Scenes;

/// <summary>"--preview-scenes &lt;dir&gt; [--scene &lt;id&gt;]": renders the scenes off-screen (no window) over a copy of the startup chrome.</summary>
internal static class ScenePreview
{
    public const string Arg = "--preview-scenes";
    private const double PageWidth = 640, PageHeight = 360, OriginX = 20, OriginY = 16;
    private static readonly IBrush Ground = new SolidColorBrush(Color.Parse("#17181B"));
    private static readonly IBrush Track = new SolidColorBrush(Color.Parse("#26282F"));
    private static readonly IBrush Fill = new SolidColorBrush(Color.Parse("#E0525B"));
    private static readonly IBrush Text = new SolidColorBrush(Color.Parse("#F2F3F5"));

    /// <summary>The process exit code.</summary>
    public static int Run(string[] args)
    {
        int at = Array.IndexOf(args, Arg), one = Array.IndexOf(args, "--scene");
        if (at + 1 >= args.Length) { Console.Error.WriteLine($"{Arg} <outputDir> [--scene <id>]"); return 2; }
        string output = Path.GetFullPath(args[at + 1]);
        var scenes = SceneRegistry.All;
        if (one >= 0)
        {
            if (one + 1 >= args.Length || SceneRegistry.Find(args[one + 1]) is not { } scene)
            {
                Console.Error.WriteLine($"Unknown scene. Known: {string.Join(", ", SceneRegistry.All.Select(s => s.Id))}");
                return 2;
            }
            scenes = [scene];
        }
        Directory.CreateDirectory(output);
        foreach (var scene in scenes)
        {
            Sheet(scene, Path.Combine(output, $"{scene.Id}-sheet.png"), 0.5);
            Sheet(scene, Path.Combine(output, $"{scene.Id}-p100-sheet.png"), 1);
            string frames = Path.Combine(output, $"{scene.Id}.frames");
            Directory.CreateDirectory(frames);
            foreach (string old in Directory.GetFiles(frames, "*.png")) File.Delete(old);
            int count = (int)Math.Round(scene.CycleSeconds * 60);
            for (int i = 0; i < count; i++)
            {
                using var page = new RenderTargetBitmap(new PixelSize((int)PageWidth, (int)PageHeight), new Vector(96, 96));
                using (var context = page.CreateDrawingContext())
                    Page(context, scene, scene.CycleSeconds * i / count, Math.Min(1, i / (count * 0.8)));
                page.Save(Path.Combine(frames, $"{i:0000}.png"));
            }
            Console.WriteLine($"{scene.Id}: sheets and {count} frames in {output}");
        }
        Textures(Path.Combine(output, "textures.png"));
        Skins(Path.Combine(output, "skin.png"));
        return 0;
    }

    private static void Sheet(StartupScene scene, string path, double progress)
    {
        using var sheet = new RenderTargetBitmap(new PixelSize((int)PageWidth * 3, (int)PageHeight * 4), new Vector(96, 96));
        using (var context = sheet.CreateDrawingContext())
            for (int i = 0; i < 12; i++)
            {
                double t = scene.CycleSeconds * i / 12;
                using (context.PushTransform(Matrix.CreateTranslation(i % 3 * PageWidth, i / 3 * PageHeight)))
                {
                    Page(context, scene, t, progress);
                    Label(context, $"{scene.Id}  {t:0.00} s", new Point(6, 2), 12);
                    context.DrawRectangle(new Pen(Track, 1), new Rect(0, 0, PageWidth, PageHeight));
                }
            }
        sheet.Save(path);
    }

    // The startup screen's title row, bar and detail line, with the scene over them like in the launcher.
    private static void Page(DrawingContext context, StartupScene scene, double t, double progress)
    {
        context.FillRectangle(Ground, new Rect(0, 0, PageWidth, PageHeight));
        using (context.PushTransform(Matrix.CreateTranslation(OriginX, OriginY)))
        {
            var frame = scene.FrameAt(t, 0, progress);
            var bar = frame.BarRect;
            Label(context, "Installing update v1.16.2...", new Point(frame.TitleRect.X, frame.TitleRect.Y), 22);
            string percent = $"{(int)(progress * 100)}%";
            Label(context, percent, new Point(frame.TitleRect.Right - Format(percent, 22).Width, frame.TitleRect.Y), 22);
            context.FillRectangle(Track, bar);
            context.FillRectangle(Fill, bar.WithWidth(bar.Width * progress));
            for (int i = 1; i < SceneFrame.BarBlocks; i++)
                context.FillRectangle(Ground, new Rect(frame.BarBlock(i).X - SceneFrame.BarGap, bar.Y, SceneFrame.BarGap, bar.Height));
            Label(context, "Replacing the launcher files", new Point(0, bar.Bottom + 14), 18);
            scene.Paint(context, t, 0, progress);
        }
    }

    private static FormattedText Format(string text, double size) =>
        new(text, CultureInfo.InvariantCulture, FlowDirection.LeftToRight, new Typeface("Segoe UI", FontStyle.Normal, FontWeight.Bold), size, Text);

    private static void Label(DrawingContext context, string text, Point at, double size) => context.DrawText(Format(text, size), at);

    /// <summary>Every texture 8x, labelled, on a checker so clear texels show.</summary>
    private static void Textures(string path)
    {
        const int columns = 8, cellW = 150, cellH = 156;
        var names = PixelArt.Names;
        using var sheet = new RenderTargetBitmap(new PixelSize(columns * cellW, (names.Count + columns - 1) / columns * cellH), new Vector(96, 96));
        using (var context = sheet.CreateDrawingContext())
        {
            context.FillRectangle(Ground, new Rect(0, 0, sheet.PixelSize.Width, sheet.PixelSize.Height));
            for (int i = 0; i < names.Count; i++)
            {
                var at = new Point(i % columns * cellW + 11, i / columns * cellH + 6);
                for (int c = 0; c < 64; c++)
                    context.FillRectangle((c + c / 8) % 2 == 0 ? Track : Ground, new Rect(at.X + c % 8 * 16, at.Y + c / 8 * 16, 16, 16));
                PixelArt.Sprite(context, names[i], new Rect(at, new Size(128, 128)));
                Label(context, names[i], new Point(at.X, at.Y + 130), 12);
            }
        }
        sheet.Save(path);
    }

    private static void Skins(string path)
    {
        var poses = new (string Name, SkinPose Pose, double Lift)[]
        {
            ("stand", default, 0),
            ("crouch", new(Squash: 0.2), 0),
            ("mid-hop", new(ArmRaise: 140, LegLift: 0.6, Squash: -0.08), 6),
            ("run 1", new(LegSwing: 28, ArmSwing: 30, Lean: 8), 0),
            ("run 2", new(LegSwing: -28, ArmSwing: -30, LegLift: 0.7, Lean: 8), 1),
            ("run, left", new(LegSwing: 28, ArmSwing: 30, Lean: 8, FacingLeft: true), 0),
        };
        using var sheet = new RenderTargetBitmap(new PixelSize(poses.Length * 220, 480), new Vector(96, 96));
        using (var context = sheet.CreateDrawingContext())
        {
            context.FillRectangle(Ground, new Rect(0, 0, sheet.PixelSize.Width, sheet.PixelSize.Height));
            for (int i = 0; i < poses.Length; i++)
                foreach (var (scale, floor) in new[] { (7.0, 290.0), (3.0, 440.0) })
                {
                    double x = i * 220 + 110;
                    context.FillRectangle(Track, new Rect(x - 90, floor, 180, 3));
                    SkinFigure.Draw(context, new Point(x, floor - poses[i].Lift * scale), scale, poses[i].Pose);
                    Label(context, poses[i].Name, new Point(x - 40, 452), 14);
                }
        }
        sheet.Save(path);
    }
}
