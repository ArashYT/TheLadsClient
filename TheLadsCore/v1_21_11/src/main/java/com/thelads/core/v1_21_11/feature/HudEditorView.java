package com.thelads.core.v1_21_11.feature;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.OptionalInt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.render.state.BlitRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;

/**
 * The HUD editor's game view. The GUI is extracted before the frame renders, when the main target still holds the last frame
 * (with the editor in it), so the editor only queues a blit of its own texture here; RenderScaleMixin fills that texture with this
 * frame's world after the world pass and before the GUI draws. The vanilla HUD is then extracted again, scaled into the box.
 */
public final class HudEditorView {
    /**
     * Vanilla's fullscreen copy, writing colour only into a pass cleared to opaque black: the world target's sky has alpha 0,
     * which every GUI texture shader discards.
     */
    private static final RenderPipeline COPY = RenderPipeline.builder()
        .withLocation(Identifier.fromNamespaceAndPath("thelads", "pipeline/hud_editor_view"))
        .withVertexShader("core/screenquad").withFragmentShader("core/blit_screen").withSampler("InSampler")
        .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false)
        .withColorWrite(true, false).withoutBlend()
        .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES).build();
    private static RenderTarget copy;
    private static boolean wanted;
    private HudEditorView() {}

    public static boolean draw(GuiGraphics g, int x, int y, int width, int height) {
        return draw(g, x, y, width, height, true);
    }

    /** {@code hud}: also the vanilla HUD, as the HUD editor shows it; without it, the world alone (Fullbright's preview). */
    public static boolean draw(GuiGraphics g, int x, int y, int width, int height, boolean hud) {
        var mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        if (mc.level == null || !NativeRenderScale.ready(main)) return false;
        if (!NativeRenderScale.ready(copy) || copy.width != main.width || copy.height != main.height) {
            release();
            copy = new TextureTarget("Lads HUD editor view", main.width, main.height, false);
        }
        wanted = true;
        // Render targets are bottom-up, hence v from 1 to 0. Added as a GUI element, so it sorts above the preview backdrop.
        g.guiRenderState.submitGuiElement(new BlitRenderState(RenderPipelines.GUI_OPAQUE_TEXTURED_BACKGROUND,
            TextureSetup.singleTexture(copy.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)),
            new Matrix3x2f(g.pose()), x, y, x + width, y + height, 0, 1, 1, 0, -1, null));
        if (!hud) return true;
        g.pose().pushMatrix();
        try {
            g.pose().translate(x, y);
            g.pose().scale(width / (float) g.guiWidth(), height / (float) g.guiHeight());
            mc.gui.render(g, mc.getDeltaTracker()); // the Lads HUD skips itself while the editor is open
        } finally {
            g.pose().popMatrix();
        }
        return true;
    }

    /** Render thread, after the world pass and before the GUI. */
    public static void copyWorld(RenderTarget main) {
        if (!wanted) return;
        wanted = false;
        if (!NativeRenderScale.ready(copy) || !NativeRenderScale.ready(main)) return;
        try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Lads HUD editor view",
                copy.getColorTextureView(), OptionalInt.of(0xFF000000))) {
            pass.setPipeline(COPY);
            RenderSystem.bindDefaultUniforms(pass);
            pass.bindTexture("InSampler", main.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.draw(0, 3);
        }
    }

    public static void release() {
        wanted = false;
        if (copy == null) return;
        copy.destroyBuffers();
        copy = null;
    }
}
