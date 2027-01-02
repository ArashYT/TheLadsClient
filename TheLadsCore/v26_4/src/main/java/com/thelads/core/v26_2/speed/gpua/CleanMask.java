package com.thelads.core.v26_2.speed.gpua;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.thelads.core.perf.speed.SpeedFeature;
import java.lang.ref.WeakReference;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import org.joml.Vector4f;
import org.joml.Vector4fc;

/**
 * Remembers the boat water mask (the game's only R32_FLOAT target) while it still holds nothing but its clear colour, so the clear
 * of every frame can be left out. A resized mask is a new texture. Render thread only.
 *
 * <p>Writes are reported even while switched off. Nothing is left out before the hooks on clears and on render passes were seen
 * working, and nothing while an Iris shader pack is in use: it draws past the game's command encoder.
 */
public final class CleanMask {
    private static final boolean IRIS = FabricLoader.getInstance().isModLoaded("iris");
    private static final WeakReference<GpuTexture> NONE = new WeakReference<>(null);

    private static WeakReference<GpuTexture> clean = NONE;
    private static final Vector4f color = new Vector4f();
    private static boolean clearSeen, passSeen;

    private CleanMask() {}

    /** Whether clearing {@code texture} would change nothing. */
    public static boolean isClean(GpuTexture texture, Vector4fc clearColor) {
        if (texture == null || texture.getFormat() != GpuFormat.R32_FLOAT) return false;
        if (!SpeedFeature.GPU_CLEAN_MASK.on()) return false;
        try {
            if (shaderPackOn()) {
                clean = NONE;
                return false;
            }
            return clearSeen && passSeen && clean.get() == texture && color.equals(clearColor);
        } catch (Throwable t) {
            clean = NONE;
            SpeedFeature.fail(SpeedFeature.GPU_CLEAN_MASK, t);
            return false;
        }
    }

    /** The game just cleared {@code texture} as a whole. */
    public static void cleared(GpuTexture texture, Vector4fc clearColor) {
        if (texture == null || texture.getFormat() != GpuFormat.R32_FLOAT) return;
        try {
            if (shaderPackOn()) { // a pack may draw into the mask without telling us
                clean = NONE;
                return;
            }
            color.set(clearColor);
            clean = new WeakReference<>(texture);
        } catch (Throwable t) {
            clean = NONE;
            SpeedFeature.fail(SpeedFeature.GPU_CLEAN_MASK, t);
        }
    }

    private static boolean shaderPackOn() {
        return IRIS && net.irisshaders.iris.api.v0.IrisApi.getInstance().isShaderPackInUse();
    }

    /** A clear or copy is about to write into {@code texture}. */
    public static void written(GpuTexture texture) {
        clearSeen = true;
        if (clean != NONE && clean.get() == texture) clean = NONE;
    }

    /** A render pass is about to draw into these. */
    public static void drawn(List<RenderPassDescriptor.Attachment> attachments) {
        passSeen = true;
        if (clean == NONE) return;
        GpuTexture mask = clean.get();
        for (int i = 0; i < attachments.size(); i++) {
            if (attachments.get(i).textureView().texture() == mask) {
                clean = NONE;
                return;
            }
        }
    }
}
