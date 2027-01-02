package com.thelads.core.v26_2.speed.gui;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.state.gui.ColoredRectangleRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2fc;
import org.jspecify.annotations.Nullable;

/**
 * The finished pictures and rectangles of the GUI, one per slot. Both are immutable records whose screen area follows from
 * their other parts, so one made from the same parts is the same piece: a hit needs every part to be equal, never just the
 * slot. A newer piece takes the slot of an older one, so there are never more than {@link #SLOTS} of each.
 */
public final class KeptPieces {
    private static final int SLOTS = 2048; // power of two
    private static final BlitRenderState[] PICTURES = new BlitRenderState[SLOTS];
    private static final ColoredRectangleRenderState[] RECTANGLES = new ColoredRectangleRenderState[SLOTS];
    /** Effect id to the name of its icon, as vanilla made it. */
    private static final Map<Identifier, Optional<Identifier>> EFFECT_ICONS = new ConcurrentHashMap<>();

    private KeptPieces() {}

    public static @Nullable BlitRenderState picture(
        GuiPipeline pipeline, TextureSetup textures, Matrix3x2fc pose, int x0, int y0, int x1, int y1,
        float u0, float u1, float v0, float v1, int color, @Nullable ScreenRectangle scissor
    ) {
        BlitRenderState kept = PICTURES[slot(x0, y0, x1, y1, color, Float.floatToIntBits(u0) + Float.floatToIntBits(v0), pose)];
        return kept != null && kept.x0() == x0 && kept.y0() == y0 && kept.x1() == x1 && kept.y1() == y1 && kept.color() == color
            && same(kept.u0(), u0) && same(kept.u1(), u1) && same(kept.v0(), v0) && same(kept.v1(), v1)
            && kept.pipeline() == pipeline && kept.textureSetup().equals(textures) && same(kept.scissorArea(), scissor)
            && pose.equals(kept.pose()) ? kept : null;
    }

    public static void keep(BlitRenderState made) {
        PICTURES[slot(made.x0(), made.y0(), made.x1(), made.y1(), made.color(),
            Float.floatToIntBits(made.u0()) + Float.floatToIntBits(made.v0()), made.pose())] = made;
    }

    public static @Nullable ColoredRectangleRenderState rectangle(
        GuiPipeline pipeline, TextureSetup textures, Matrix3x2fc pose, int x0, int y0, int x1, int y1,
        int top, int bottom, @Nullable ScreenRectangle scissor
    ) {
        ColoredRectangleRenderState kept = RECTANGLES[slot(x0, y0, x1, y1, top, bottom, pose)];
        return kept != null && kept.x0() == x0 && kept.y0() == y0 && kept.x1() == x1 && kept.y1() == y1
            && kept.col1() == top && kept.col2() == bottom
            && kept.pipeline() == pipeline && kept.textureSetup().equals(textures) && same(kept.scissorArea(), scissor)
            && pose.equals(kept.pose()) ? kept : null;
    }

    public static void keep(ColoredRectangleRenderState made) {
        RECTANGLES[slot(made.x0(), made.y0(), made.x1(), made.y1(), made.col1(), made.col2(), made.pose())] = made;
    }

    /** {@code id} is an effect's id; {@code naming} is only asked the first time it is seen. */
    public static Optional<Identifier> effectIcon(Identifier id, Function<Identifier, Optional<Identifier>> naming) {
        Optional<Identifier> kept = EFFECT_ICONS.get(id);
        if (kept == null) {
            kept = naming.apply(id);
            EFFECT_ICONS.put(id, kept);
        }
        return kept;
    }

    private static int slot(int x0, int y0, int x1, int y1, int a, int b, Matrix3x2fc pose) {
        int h = x0;
        h = h * 31 + y0;
        h = h * 31 + x1;
        h = h * 31 + y1;
        h = h * 31 + a;
        h = h * 31 + b;
        h = h * 31 + Float.floatToIntBits(pose.m20());
        h = h * 31 + Float.floatToIntBits(pose.m21());
        h *= 0x9E3779B9;
        return h >>> 21; // the top 11 bits: 0..SLOTS-1
    }

    private static boolean same(float a, float b) {
        return Float.floatToIntBits(a) == Float.floatToIntBits(b);
    }

    private static boolean same(@Nullable ScreenRectangle a, @Nullable ScreenRectangle b) {
        return a == b || a != null && a.equals(b);
    }
}
