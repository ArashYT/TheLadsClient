using System;
using System.Runtime.InteropServices;
using Avalonia;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Platform;

namespace TheLadsLauncher.Controls.Scenes;

/// <summary>How the figure stands. Angles in degrees; <c>default</c> is standing still.</summary>
/// <param name="LegSwing">Legs turn about the hips in opposite directions: positive apart, negative crossed (a run alternates).</param>
/// <param name="ArmSwing">Arms turn about the shoulders together, like a counter-swing.</param>
/// <param name="ArmRaise">Both arms lift outwards: 0 hanging, 90 level, 180 straight up.</param>
/// <param name="LegLift">-1..1: positive lifts the viewer-left leg, negative the viewer-right one (up to 3 texels).</param>
/// <param name="Squash">Positive squashes (shorter, wider), negative stretches; feet stay put.</param>
/// <param name="Lean">Turns the whole figure about its feet, positive towards where it faces.</param>
/// <param name="FacingLeft">Mirrors the figure.</param>
public readonly record struct SkinPose(double LegSwing = 0, double ArmSwing = 0, double ArmRaise = 0, double LegLift = 0,
    double Squash = 0, double Lean = 0, bool FacingLeft = false);

/// <summary>The owner's Minecraft skin (Arash_YT) as a flat front-view figure, 16x32 texels.</summary>
public static class SkinFigure
{
    private static Bitmap? _skin;
    private static bool? _slim;

    private static Bitmap Skin => _skin ??= new Bitmap(AssetLoader.Open(new Uri("avares://TheLadsLauncher/Assets/arash_yt_skin.png")));

    // A slim (3 px arm) skin leaves the classic arm's last column empty.
    private static bool Slim => _slim ??= AlphaAt(54, 20) == 0;

    /// <summary>Draws the figure standing on <paramref name="feet"/> (between the feet); it is 32 * <paramref name="scale"/> tall.</summary>
    public static void Draw(DrawingContext context, Point feet, double scale, SkinPose pose = default)
    {
        int arm = Slim ? 3 : 4;
        var body = Matrix.CreateScale(scale * (1 + pose.Squash * 0.5) * (pose.FacingLeft ? -1 : 1), scale * (1 - pose.Squash))
            * Matrix.CreateRotation(pose.Lean * Math.PI / 180 * (pose.FacingLeft ? -1 : 1))
            * Matrix.CreateTranslation(feet.X, feet.Y);
        using (PixelArt.Nearest(context))
        using (context.PushTransform(body))
        {
            // The skin's right limbs are on the viewer's left.
            Limb(context, new Point(-2, -12), pose.LegSwing, new Rect(-4, -12 - 3 * Math.Max(0, pose.LegLift), 4, 12), 4, 20, 4, 36);
            Limb(context, new Point(2, -12), -pose.LegSwing, new Rect(0, -12 - 3 * Math.Max(0, -pose.LegLift), 4, 12), 20, 52, 4, 52);
            Part(context, new Rect(-4, -24, 8, 12), 20, 20, 20, 36);
            Limb(context, new Point(-4 - arm / 2.0, -22), pose.ArmSwing + pose.ArmRaise, new Rect(-4 - arm, -24, arm, 12), 44, 20, 44, 36);
            Limb(context, new Point(4 + arm / 2.0, -22), pose.ArmSwing - pose.ArmRaise, new Rect(4, -24, arm, 12), 36, 52, 52, 52);
            Part(context, new Rect(-4, -32, 8, 8), 8, 8, 40, 8);
        }
    }

    private static void Limb(DrawingContext context, Point joint, double degrees, Rect dest, int u, int v, int overU, int overV)
    {
        var turn = Matrix.CreateTranslation(-joint.X, -joint.Y) * Matrix.CreateRotation(degrees * Math.PI / 180) * Matrix.CreateTranslation(joint.X, joint.Y);
        using (context.PushTransform(turn))
            Part(context, dest, u, v, overU, overV);
    }

    // Base layer, then the overlay (hat, jacket, sleeves, trousers) over it.
    private static void Part(DrawingContext context, Rect dest, int u, int v, int overU, int overV)
    {
        var skin = Skin;
        double px = skin.Size.Width / 64;
        foreach (var (x, y) in new[] { (u, v), (overU, overV) })
            context.DrawImage(skin, new Rect(x * px, y * px, dest.Width * px, dest.Height * px), dest);
    }

    private static byte AlphaAt(int x, int y)
    {
        var pixel = Marshal.AllocHGlobal(4);
        try
        {
            Skin.CopyPixels(new PixelRect(x, y, 1, 1), pixel, 4, 4);
            return Marshal.ReadByte(pixel, 3); // alpha is the fourth byte in both BGRA and RGBA
        }
        finally { Marshal.FreeHGlobal(pixel); }
    }
}
