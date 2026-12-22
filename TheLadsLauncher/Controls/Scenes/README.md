# Startup scenes

The animation on the startup / update screen. One scene per launch, picked from a shuffle bag.

## Add a scene

1. Add `MyScene.cs` here, deriving from `StartupScene`.
2. Add `new MyScene(),` to `SceneRegistry.All`.

```csharp
public sealed class TntScene : StartupScene
{
    public override string Id => "tnt";
    public override double CycleSeconds => 5;            // 3..8
    public override double ReducedMotionTime => 1.2;     // the single frame for reduced motion
    public override void Draw(DrawingContext context, SceneFrame frame)
    {
        var stage = frame.StageRect;
        PixelArt.DrawCube(context, new Point(stage.Center.X, stage.Center.Y), 48, Block.Tnt);
    }
}
```

Ids for the approved mockups: `ore-to-bar block-logo tnt minecart day-night furnace crafting portal redstone parkour`.

## Rules

- `Draw` is a pure function of `SceneFrame`: no fields that change, no `Random`, no clock. Use `PixelArt.Rand(a, b, c)`.
- Animate from `Local` (0..CycleSeconds), `Loop` (seed for variety) and `Progress`. Do not animate from `T`:
  the bridge plays one loop over and over, so anything not periodic in `CycleSeconds` jumps.
- The last frame of a loop must lead into the first.
- Any `Progress` must look right, above all a constant 1: the screen sits there during the install, and the bridge's
  frames are rendered with `Progress = 1`.
- The canvas is 600x290, transparent, clipped, and lies over the title row and the bar. Keep `TitleRect` clear.
  Drawing on the bar is fine. Nothing outside the canvas is visible (the logo area is not part of it).

## SceneFrame

`Width 600, Height 290, T, Local, Loop, Progress, BarRect (0,268,600,22), TitleRect (0,224,600,30),
StageRect (80,0,440,200)`, plus `FillX` (right edge of the fill) and `BarBlock(0..19)`.

## Helpers

```csharp
// PixelArt: 16x16 textures (names in PixelArt.Names), drawn nearest-neighbour
Bitmap  PixelArt.Tex(string name);
Color[] PixelArt.Palette(string name);                 // 6 colours for particles
void PixelArt.Sprite(ctx, string name, Rect dest, double opacity = 1, bool flipX = false);
void PixelArt.Sprite(ctx, string name, Point pivot, Point texel, double pixel, double degrees = 0, double opacity = 1);
void PixelArt.DrawCube(ctx, Point frontTopVertex, double edge, Block block, int crack = 0, int crackSeed = 0, bool seams = true);
void PixelArt.Chips(ctx, Color[] palette, int seed, double age, Point from, int count, double unit,
                    double spread = 3.2, double lift = 0.8, double liftRange = 1.6, double gravity = 2.9);
double PixelArt.Rand(int a, int b, int c);             // [0,1)
DrawingContext.PushedState PixelArt.Nearest(ctx);      // for your own DrawImage calls

// Block: Block.Of("name"), or Grass Stone Cobblestone Planks Dirt Log RubyOre Obsidian Tnt Furnace FurnaceLit
//        CraftingTable Chest RedstoneLamp RedstoneLampOn Glowstone
// Ease:  Clamp01(x), Span(t, from, to), In, Out, InOut, OutBack, OutBounce
// Other textures: rail, ingot, pickaxe, redstone_dust, portal_0..portal_7

// SkinFigure: the owner's skin, 32 * scale tall
void SkinFigure.Draw(ctx, Point feet, double scale, SkinPose pose = default);
SkinPose(LegSwing, ArmSwing, ArmRaise, LegLift, Squash, Lean, FacingLeft)   // degrees; LegLift -1..1
```

Pickaxe sprite: grip at texel (2.5, 13.5), lower head tip at grip + (10.9, -2.1).

## Look at it

```
dotnet build TheLadsLauncher -c Debug
TheLadsLauncher\bin\Debug\net8.0-windows\TheLadsLauncher.exe --preview-scenes <dir> [--scene <id>]
ffmpeg -framerate 60 -i <dir>\<id>.frames\%04d.png -loop 0 -lossless 0 -q:v 80 <dir>\<id>.webp
```

Off-screen, no window. Writes `<id>-sheet.png` (12 frames, progress 0.5), `<id>-p100-sheet.png` (progress 1),
`<id>.frames\` (60 fps, progress 0 to 1 over the first 80%), `textures.png` and `skin.png`.

In the real launcher, `LADS_QA_SCENE=<id>` forces a scene.
