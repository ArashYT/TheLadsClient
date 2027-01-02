package com.thelads.core.v26_2.speed.enta;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.thelads.core.perf.speed.SpeedFeature;
import java.nio.ByteBuffer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.ARGB;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;

/**
 * render.modelFast: what {@link ModelPart.Cube#compile} does, with every corner placed once instead of once per face, and the
 * whole box written at once when it goes straight into an entity buffer. The same JOML calls on the same numbers, so the same
 * bytes; the first boxes of a session are compared with vanilla. Render thread only.
 */
public final class CubeWriter {
    private static final int CHECKS = 48;

    private static final Vector3f SCRATCH = new Vector3f();
    private static final float[] PLACED = new float[CubeShape.MAX_FACES * 4 * 3];
    private static final float[] TURNED = new float[CubeShape.MAX_FACES * 3];
    private static int checksLeft = CHECKS;
    private static boolean checking;

    private CubeWriter() {}

    /** Whether to try at all; while a check runs, vanilla must do its own work. */
    public static boolean ready() {
        return SpeedFeature.RENDER_MODEL_FAST.on() && RenderSystem.isOnRenderThread() && !checking;
    }

    /** The shape of a box with these faces, or null after an error. */
    public static CubeShape shape(ModelPart.Polygon[] polygons) {
        try {
            return CubeShape.of(polygons);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.RENDER_MODEL_FAST, t);
            return null;
        }
    }

    /** @return false when nothing was written and vanilla has to do it */
    public static boolean write(ModelPart.Cube cube, CubeShape shape, PoseStack.Pose pose, VertexConsumer out, int light, int overlay, int color) {
        if (shape.faces == 0) return false;
        try {
            if (checksLeft > 0) {
                checksLeft--;
                check(cube, shape, pose, light, overlay, color);
            }
            place(shape, pose);
            if (direct(shape, out, light, overlay, color)) return true;
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.RENDER_MODEL_FAST, t);
            return false;
        }
        // Outside the try: an error in here is the receiver's own, and it already has some of the vertices.
        each(shape, out, light, overlay, color);
        return true;
    }

    private static void place(CubeShape shape, PoseStack.Pose pose) {
        Matrix4f matrix = pose.pose();
        Vector3f scratch = SCRATCH;
        float[] corners = shape.corners;
        for (int i = 0; i < corners.length; i += 3) {
            matrix.transformPosition(corners[i], corners[i + 1], corners[i + 2], scratch);
            PLACED[i] = scratch.x;
            PLACED[i + 1] = scratch.y;
            PLACED[i + 2] = scratch.z;
        }
        for (int f = 0; f < shape.faces; f++) {
            Vector3f normal = pose.transformNormal(shape.normals[f], scratch);
            TURNED[f * 3] = normal.x();
            TURNED[f * 3 + 1] = normal.y();
            TURNED[f * 3 + 2] = normal.z();
        }
    }

    private static boolean direct(CubeShape shape, VertexConsumer out, int light, int overlay, int color) {
        if (out.getClass() != BufferBuilder.class || !(out instanceof CubeSink sink)) return false;
        long to = sink.lads$speed$enta$claim(shape.faces * 4);
        if (to == 0L) return false;
        int abgr = ARGB.toABGR(color);
        int[] cornerOf = shape.cornerOf;
        float[] uv = shape.uv;
        int v = 0;
        for (int f = 0; f < shape.faces; f++) {
            int normal = normalByte(TURNED[f * 3]) | normalByte(TURNED[f * 3 + 1]) << 8 | normalByte(TURNED[f * 3 + 2]) << 16;
            for (int end = v + 4; v < end; v++, to += CubeSink.VERTEX) {
                int c = cornerOf[v] * 3;
                MemoryUtil.memPutFloat(to, PLACED[c]);
                MemoryUtil.memPutFloat(to + 4L, PLACED[c + 1]);
                MemoryUtil.memPutFloat(to + 8L, PLACED[c + 2]);
                MemoryUtil.memPutInt(to + 12L, abgr);
                MemoryUtil.memPutFloat(to + 16L, uv[v * 2]);
                MemoryUtil.memPutFloat(to + 20L, uv[v * 2 + 1]);
                MemoryUtil.memPutInt(to + 24L, overlay);
                MemoryUtil.memPutInt(to + 28L, light);
                MemoryUtil.memPutInt(to + 32L, normal); // the fourth byte is padding, vanilla leaves it unset
            }
        }
        return true;
    }

    private static void each(CubeShape shape, VertexConsumer out, int light, int overlay, int color) {
        int v = 0;
        for (int f = 0; f < shape.faces; f++) {
            float nx = TURNED[f * 3];
            float ny = TURNED[f * 3 + 1];
            float nz = TURNED[f * 3 + 2];
            for (int end = v + 4; v < end; v++) {
                int c = shape.cornerOf[v] * 3;
                out.addVertex(PLACED[c], PLACED[c + 1], PLACED[c + 2], color, shape.uv[v * 2], shape.uv[v * 2 + 1], overlay, light, nx, ny, nz);
            }
        }
    }

    private static int normalByte(float c) {
        return (int) (Math.clamp(c, -1.0F, 1.0F) * 127.0F) & 0xFF;
    }

    /** Draws the box into two spare buffers, once like vanilla and once like this class, and throws on a difference. */
    private static void check(ModelPart.Cube cube, CubeShape shape, PoseStack.Pose pose, int light, int overlay, int color) {
        int size = shape.faces * 4 * CubeSink.VERTEX;
        checking = true;
        try (ByteBufferBuilder vanillaBytes = new ByteBufferBuilder(size); ByteBufferBuilder ourBytes = new ByteBufferBuilder(size)) {
            BufferBuilder vanilla = new BufferBuilder(vanillaBytes, PrimitiveTopology.QUADS, DefaultVertexFormat.ENTITY);
            BufferBuilder ours = new BufferBuilder(ourBytes, PrimitiveTopology.QUADS, DefaultVertexFormat.ENTITY);
            cube.compile(pose, vanilla, light, overlay, color);
            place(shape, pose);
            if (!direct(shape, ours, light, overlay, color)) each(shape, ours, light, overlay, color);
            try (MeshData expected = vanilla.buildOrThrow(); MeshData got = ours.buildOrThrow()) {
                ByteBuffer a = expected.vertexBuffer();
                ByteBuffer b = got.vertexBuffer();
                boolean same = a.remaining() == b.remaining();
                for (int i = 0; same && i < a.remaining(); i++) {
                    same = i % CubeSink.VERTEX == CubeSink.VERTEX - 1 || a.get(a.position() + i) == b.get(b.position() + i);
                }
                if (!same) throw new IllegalStateException("a model box came out different from vanilla's");
            }
        } finally {
            checking = false;
        }
    }
}
