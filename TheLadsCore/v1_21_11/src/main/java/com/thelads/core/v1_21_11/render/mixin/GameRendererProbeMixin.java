package com.thelads.core.v1_21_11.render.mixin;

import com.thelads.core.v1_21_11.render.RenderProbe12111;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** QA (1.8.5 render capture): each frame's render CPU time (1.21.11 has no separate extract phase) while RenderProbe12111 measures, and its finished frame. */
@Mixin(GameRenderer.class)
public abstract class GameRendererProbeMixin {
    @Shadow @Final private GuiRenderer guiRenderer;

    @Inject(method = "render", at = @At("HEAD"))
    private void lads$renderStart(CallbackInfo ci) {
        if (RenderProbe12111.invalidateGui) {
            RenderProbe12111.invalidateGui = false;
            ((GuiRendererProbeAccess) guiRenderer).lads$invalidateItemAtlas();
        }
        RenderProbe12111.phaseStart();
        com.thelads.core.v1_21_11.showcase.ShowcaseDirector12111.onRenderFrame();
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void lads$renderEnd(CallbackInfo ci) { RenderProbe12111.phaseEnd(true, Minecraft.getInstance().getMainRenderTarget()); }
}
