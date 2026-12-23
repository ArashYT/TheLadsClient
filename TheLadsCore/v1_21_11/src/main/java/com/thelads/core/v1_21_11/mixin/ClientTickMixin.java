package com.thelads.core.v1_21_11.mixin;
import com.thelads.core.v1_21_11.feature.NativeFeatures;
import com.thelads.core.v1_21_11.feature.NativeMenuKey;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class ClientTickMixin {
    @Inject(method = "tick()V", at = @At("HEAD"), require = 1)
    private void ladsTickFeatures(CallbackInfo ci) {
        NativeMenuKey.tick();
        NativeFeatures.tick();
        com.thelads.core.v1_21_11.feature.NativeQualityOfLife.tick();
        com.thelads.core.mods.CoreCatalogExporter.exportIfChanged();
    }

    // Closing the game while resources reload (the first load, or the reload that drops a server's pack on disconnect): worker
    // threads still compile render pipelines while close() destroys what they use, and the graphics driver crashes the JVM
    // (hs_err_pid*.log: nvoglv64.dll under vkCreateGraphicsPipelines, so a non-zero exit code). The workers finish first.
    // require 0: only tidies the exit, never worth failing the game's start.
    @Inject(method = "close()V", at = @At("HEAD"), require = 0)
    private void ladsQuietWorkersBeforeClose(CallbackInfo ci) {
        if (net.minecraft.util.Util.backgroundExecutor().service() instanceof java.util.concurrent.ForkJoinPool pool)
            pool.awaitQuiescence(10, java.util.concurrent.TimeUnit.SECONDS);
    }

    /** 1.7 Animations: an attack click consumed while an item is in use still swings (Blockhitting, Swing while using items). */
    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "handleKeybinds",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;consumeClick()Z"), require = 1)
    private boolean lads$swingWhileUsing(net.minecraft.client.KeyMapping key, com.llamalad7.mixinextras.injector.wrapoperation.Operation<Boolean> original) {
        boolean click = original.call(key);
        Minecraft mc = (Minecraft) (Object) this;
        if (click && key == mc.options.keyAttack && mc.player != null && mc.player.isUsingItem())
            com.thelads.core.v1_21_11.feature.NativeOldAnimations.attackClicked(mc.player);
        return click;
    }

    /** Legacy vertical bob and 1.7 Animations' Hold to swing (drawn only), as on 26.x. */
    @Inject(method = "tick()V", at = @At("TAIL"), require = 1)
    private void ladsOldAnimationsTick(CallbackInfo ci) {
        com.thelads.core.v1_21_11.feature.NativeVerticalBob.tick();
        com.thelads.core.v1_21_11.feature.NativeOldAnimations.tick(((Minecraft) (Object) this).player);
    }

    /** 1.7 Animations: the use key blocks, draws a bow or eats while the attack key mines a block, as in 1.7 (vanilla waits). */
    @com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "startUseItem", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;isDestroying()Z"), require = 1)
    private boolean lads$useWhileMining(boolean destroying) {
        return destroying && !com.thelads.core.v1_21_11.feature.NativeOldAnimations.useWhileMining(((Minecraft) (Object) this).player);
    }
}
