package com.thelads.core.v26_2.speed.part;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.thelads.core.client.ParticleCore;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.simb.Sample;
import com.thelads.core.v26_2.feature.NativeParticleCore;
import com.thelads.core.v26_2.speed.part.mixin.QuadBuilderAccessor;
import com.thelads.core.v26_2.speed.part.mixin.QuadStorageAccessor;
import java.nio.ByteOrder;
import java.util.function.Consumer;
import net.minecraft.util.ARGB;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;

/**
 * Writes a layer of flat particles straight into the vertex memory: room for all of them is taken once, and the four
 * corners are turned again only when a particle's rotation differs from the one before (most face the camera alike).
 * The turning itself is left to JOML, so the result is the game's whatever JOML was told to use. Render thread only.
 */
public final class QuadBlock {
    public static final Sample CHECK = new Sample(32, 1024);
    private static final int VERTEX = 28, QUAD = 4 * VERTEX, MOST_VERTICES = 0xFFFFFF;
    private static final boolean LAYOUT = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN
            && DefaultVertexFormat.PARTICLE.getVertexSize() == VERTEX
            && at("Position", 0) && at("UV0", 12) && at("Color", 20) && at("UV2", 24);
    private static final Quaternionf ROTATION = new Quaternionf();
    private static final Vector3f CORNER = new Vector3f();

    private QuadBlock() {}

    private static boolean at(String element, int offset) {
        VertexFormatElement found = DefaultVertexFormat.PARTICLE.getElement(element);
        return found != null && found.offset() == offset;
    }

    /** Everything that could go wrong is asked here: once {@link #write} has taken its room there is no way back. */
    public static boolean fits(Object storage, VertexConsumer out) {
        if (storage == null || !LAYOUT || out.getClass() != BufferBuilder.class || !RenderSystem.isOnRenderThread()) return false;
        QuadStorageAccessor particles = (QuadStorageAccessor) storage;
        QuadBuilderAccessor builder = (QuadBuilderAccessor) out;
        int count = particles.lads$speed$part$count();
        return count > 0 && particles.lads$speed$part$floats().length / 12 >= count && particles.lads$speed$part$ints().length / 2 >= count
                && builder.lads$speed$part$building() && builder.lads$speed$part$elementsToFill() == 0
                && builder.lads$speed$part$format() == DefaultVertexFormat.PARTICLE
                && builder.lads$speed$part$topology() == PrimitiveTopology.QUADS
                && count <= (MOST_VERTICES - builder.lads$speed$part$vertices()) / 4;
    }

    /** Only after {@link #fits}. */
    public static void write(Object storage, VertexConsumer out) {
        QuadStorageAccessor particles = (QuadStorageAccessor) storage;
        QuadBuilderAccessor builder = (QuadBuilderAccessor) out;
        float[] floats = particles.lads$speed$part$floats();
        int[] ints = particles.lads$speed$part$ints();
        int count = particles.lads$speed$part$count();
        int before = builder.lads$speed$part$vertices();

        int turnX = 0, turnY = 0, turnZ = 0, turnW = 0;
        float ax = 0, ay = 0, az = 0, bx = 0, by = 0, bz = 0, cx = 0, cy = 0, cz = 0, dx = 0, dy = 0, dz = 0;
        long p = builder.lads$speed$part$buffer().reserve(count * QUAD);
        for (int i = 0, f = 0, n = 0; i < count; i++, f += 12, n += 2, p += QUAD) {
            float qx = floats[f + 3], qy = floats[f + 4], qz = floats[f + 5], qw = floats[f + 6];
            int nowX = Float.floatToRawIntBits(qx), nowY = Float.floatToRawIntBits(qy);
            int nowZ = Float.floatToRawIntBits(qz), nowW = Float.floatToRawIntBits(qw);
            if (i == 0 || nowX != turnX || nowY != turnY || nowZ != turnZ || nowW != turnW) {
                turnX = nowX;
                turnY = nowY;
                turnZ = nowZ;
                turnW = nowW;
                ROTATION.set(qx, qy, qz, qw);
                CORNER.set(1.0F, -1.0F, 0.0F).rotate(ROTATION);
                ax = CORNER.x; ay = CORNER.y; az = CORNER.z;
                CORNER.set(1.0F, 1.0F, 0.0F).rotate(ROTATION);
                bx = CORNER.x; by = CORNER.y; bz = CORNER.z;
                CORNER.set(-1.0F, 1.0F, 0.0F).rotate(ROTATION);
                cx = CORNER.x; cy = CORNER.y; cz = CORNER.z;
                CORNER.set(-1.0F, -1.0F, 0.0F).rotate(ROTATION);
                dx = CORNER.x; dy = CORNER.y; dz = CORNER.z;
            }
            float x = floats[f], y = floats[f + 1], z = floats[f + 2], scale = floats[f + 7];
            float u0 = floats[f + 8], u1 = floats[f + 9], v0 = floats[f + 10], v1 = floats[f + 11];
            int color = ARGB.toABGR(ints[n]), light = ints[n + 1];
            vertex(p, ax * scale + x, ay * scale + y, az * scale + z, u1, v1, color, light);
            vertex(p + VERTEX, bx * scale + x, by * scale + y, bz * scale + z, u1, v0, color, light);
            vertex(p + 2 * VERTEX, cx * scale + x, cy * scale + y, cz * scale + z, u0, v0, color, light);
            vertex(p + 3 * VERTEX, dx * scale + x, dy * scale + y, dz * scale + z, u0, v1, color, light);
        }
        builder.lads$speed$part$vertices(before + count * 4);
        builder.lads$speed$part$vertexPointer(p - VERTEX);
    }

    private static void vertex(long p, float x, float y, float z, float u, float v, int color, int light) {
        MemoryUtil.memPutFloat(p, x);
        MemoryUtil.memPutFloat(p + 4, y);
        MemoryUtil.memPutFloat(p + 8, z);
        MemoryUtil.memPutFloat(p + 12, u);
        MemoryUtil.memPutFloat(p + 16, v);
        MemoryUtil.memPutInt(p + 20, color);
        MemoryUtil.memPutInt(p + 24, light);
    }

    /**
     * Writes the layer twice into memory of its own, our way and the game's, and compares every byte. Turns the feature off
     * when they differ. Particle Core's vertex code is right only to float rounding, so with it on the game's sums are done here.
     */
    public static boolean proves(Object storage, Consumer<VertexConsumer> game) {
        int bytes = ((QuadStorageAccessor) storage).lads$speed$part$count() * QUAD;
        boolean same;
        try (ByteBufferBuilder ourMemory = new ByteBufferBuilder(bytes); ByteBufferBuilder gameMemory = new ByteBufferBuilder(bytes)) {
            BufferBuilder ours = new BufferBuilder(ourMemory, PrimitiveTopology.QUADS, DefaultVertexFormat.PARTICLE);
            BufferBuilder games = new BufferBuilder(gameMemory, PrimitiveTopology.QUADS, DefaultVertexFormat.PARTICLE);
            write(storage, ours);
            if (ParticleCore.optimized() && !NativeParticleCore.deferVertices()) {
                slowly(storage, games);
            } else {
                game.accept(games);
            }
            try (MeshData a = ours.build(); MeshData b = games.build()) {
                same = a != null && b != null && a.drawState().equals(b.drawState()) && a.vertexBuffer().equals(b.vertexBuffer());
            }
        }
        if (!same) SpeedFeature.fail(SpeedFeature.RENDER_PARTICLE_FAST, new IllegalStateException("particle vertices differ from the game's"));
        return same;
    }

    /** Corner by corner through the builder, with the same JOML calls as the game. */
    private static void slowly(Object storage, VertexConsumer out) {
        QuadStorageAccessor particles = (QuadStorageAccessor) storage;
        float[] floats = particles.lads$speed$part$floats();
        int[] ints = particles.lads$speed$part$ints();
        for (int i = 0; i < particles.lads$speed$part$count(); i++) {
            int f = i * 12;
            Quaternionf rotation = new Quaternionf(floats[f + 3], floats[f + 4], floats[f + 5], floats[f + 6]);
            for (int corner = 0; corner < 4; corner++) {
                boolean right = corner < 2, top = corner == 1 || corner == 2;
                Vector3f at = new Vector3f(right ? 1.0F : -1.0F, top ? 1.0F : -1.0F, 0.0F)
                        .rotate(rotation).mul(floats[f + 7]).add(floats[f], floats[f + 1], floats[f + 2]);
                out.addVertex(at.x(), at.y(), at.z()).setUv(floats[right ? f + 9 : f + 8], floats[top ? f + 10 : f + 11])
                        .setColor(ints[i * 2]).setLight(ints[i * 2 + 1]);
            }
        }
    }
}
