package com.thelads.core.v1_21_1.hud.items.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.v1_21_1.hud.items.Food121;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Food121's hunger row on plain Fabric. It is renderFood, called by renderPlayerHealth
 * between the profiler's "food" and "air" sections (skipped while riding a mob with health), drawn at
 * (screenWidth / 2 + 91, screenHeight - 39). Forge + Connector draws it in ForgeGui.renderFood instead (FoodForgeGuiMixin), and
 * Connector rewrites Fabric mixins that reach into renderPlayerHealth, so under Forge this one is not registered at all
 * (HudMixinPlugin.getMixins) and its handlers keep no state of their own (Food121.row).
 */
@Mixin(Gui.class)
abstract class FoodRowMixin {
    @Inject(method = "renderPlayerHealth", at = @At(value = "INVOKE_STRING",
        target = "Lnet/minecraft/util/profiling/ProfilerFiller;popPush(Ljava/lang/String;)V", args = "ldc=food"))
    private void lads$beforeFood(GuiGraphics graphics, CallbackInfo callback) {
        Player player = Food121.cameraPlayer();
        if (player == null) return;
        Food121.row = true;
        Food121.beforeFood(graphics, player, graphics.guiHeight() - 39, graphics.guiWidth() / 2 + 91);
    }

    @WrapOperation(method = "renderFood", at = @At(value = "INVOKE", ordinal = 0,
        target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lnet/minecraft/resources/ResourceLocation;IIII)V"))
    private void lads$foodIcon(GuiGraphics graphics, ResourceLocation sprite, int x, int y, int width, int height, Operation<Void> original) {
        original.call(graphics, sprite, x, y, width, height);
        // The first sprite of each icon is its empty background.
        if (Food121.row) Food121.foodIcon(x, y);
    }

    @Inject(method = "renderPlayerHealth", at = @At(value = "INVOKE_STRING",
        target = "Lnet/minecraft/util/profiling/ProfilerFiller;popPush(Ljava/lang/String;)V", args = "ldc=air"))
    private void lads$afterFood(GuiGraphics graphics, CallbackInfo callback) {
        if (!Food121.row) return;
        Food121.row = false;
        Player player = Food121.cameraPlayer();
        if (player != null) Food121.afterFood(graphics, player, graphics.guiHeight() - 39, graphics.guiWidth() / 2 + 91);
    }
}
