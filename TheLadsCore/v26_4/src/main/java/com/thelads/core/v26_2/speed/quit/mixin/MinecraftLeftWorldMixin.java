package com.thelads.core.v26_2.speed.quit.mixin;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads. Vanilla only marks the left world's renderer data for release and does
 * it when the next world is drawn, so the menus keep the built sections and through them the world. Done here once no world
 * has been loaded for a second; the later vanilla release then finds nothing to do.
 */
@SpeedMixin(feature = "quit.leftWorld")
@Mixin(Minecraft.class)
abstract class MinecraftLeftWorldMixin {
    @Unique private static final int lads$speed$quit$TICKS = 20;

    @Shadow public ClientLevel level;
    @Shadow @Final public LevelRenderer levelRenderer;
    @Shadow @Final public GameRenderer gameRenderer;
    /** Ticks without a world since the last one; -1 when there is nothing to release. */
    @Unique private int lads$speed$quit$gone = -1;

    @Inject(method = "tick()V", at = @At("TAIL"))
    private void lads$speed$quit$releaseLeftWorld(CallbackInfo ci) {
        if (level != null) {
            lads$speed$quit$gone = 0;
        } else if (lads$speed$quit$gone >= 0 && ++lads$speed$quit$gone > lads$speed$quit$TICKS) {
            lads$speed$quit$gone = -1;
            if (!SpeedFeature.QUIT_LEFT_WORLD.on()) return;
            try {
                levelRenderer.resetLevelRenderData();
                gameRenderer.gameRenderState().levelRenderState.reset();
            } catch (Throwable t) {
                SpeedFeature.fail(SpeedFeature.QUIT_LEFT_WORLD, t);
            }
        }
    }
}
