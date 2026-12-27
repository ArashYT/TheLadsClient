package com.thelads.core.v1_21_1.packcompat.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.v1_21_1.embedded.hoveringhotbar.HoveringHotbar;
import com.thelads.core.v1_21_1.hud.HudParts121;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * VanillaBackport's locator bar draws its dots from a HUD event after vanilla's HUD: Raised / Hovering Hotbar lifted the hotbar
 * into them, and the XP bar's copy of the locator background (inside renderExperienceBar, already lifted) painted over them.
 * So the dots are also drawn right after every copy of the background, and the event pass is lifted like the hotbar.
 */
@Pseudo
@Mixin(targets = "com.blackgear.vanillabackport.client.api.modules.waypoints.LocatorBarRenderer", remap = false)
public abstract class VanillaBackportLocatorMixin {
    /** True while the dots are drawn after a background, whose pose is lifted already. */
    @Unique
    private static boolean lads$onBar;

    @Shadow
    public abstract void renderWaypoints(GuiGraphics graphics);

    @Inject(method = "renderBackground", require = 0, at = @At("TAIL"))
    private void lads$dotsOnBar(GuiGraphics graphics, CallbackInfo ci) {
        lads$onBar = true;
        try {
            renderWaypoints(graphics);
        } finally {
            lads$onBar = false;
        }
    }

    @WrapMethod(method = "renderWaypoints", require = 0)
    private void lads$liftDots(GuiGraphics graphics, Operation<Void> original) {
        if (lads$onBar) {
            original.call(graphics);
        } else {
            lads$lifted(graphics, 500, () -> original.call(graphics));
        }
    }

    @WrapOperation(method = "lambda$bootstrap$0", require = 0, at = @At(value = "INVOKE",
            target = "Lcom/blackgear/vanillabackport/client/api/modules/waypoints/LocatorBarRenderer;renderBackground(Lnet/minecraft/client/gui/GuiGraphics;)V"))
    private static void lads$liftBackground(@Coerce Object bar, GuiGraphics graphics, Operation<Void> original) {
        lads$lifted(graphics, 499, () -> original.call(bar, graphics));
    }

    private static void lads$lifted(GuiGraphics graphics, int depth, Runnable draw) {
        HudParts121.group(graphics, () -> {
            graphics.pose().pushPose();
            graphics.pose().translate(0, -HoveringHotbar.hotbarLift(), depth);
            draw.run();
            graphics.pose().popPose();
        });
    }
}
