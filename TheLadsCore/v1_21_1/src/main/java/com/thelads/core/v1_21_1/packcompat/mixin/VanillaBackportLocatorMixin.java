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
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/**
 * VanillaBackport's locator bar draws its dots (and a second copy of its background) from a HUD event after vanilla's hotbar
 * group, so Raised / Hovering Hotbar lifted the hotbar into them. Lift that pass the same way. The event also draws at depth 0,
 * behind the XP bar layer (HUD layers sit 200 apart), so raise it over that bar and keep it under the level number.
 * The copy it draws inside
 * renderExperienceBar is already lifted, so the background is wrapped at the event's call only.
 */
@Pseudo
@Mixin(targets = "com.blackgear.vanillabackport.client.api.modules.waypoints.LocatorBarRenderer", remap = false)
public abstract class VanillaBackportLocatorMixin {
    @WrapMethod(method = "renderWaypoints", require = 0)
    private void lads$liftDots(GuiGraphics graphics, Operation<Void> original) {
        lads$lifted(graphics, 500, () -> original.call(graphics));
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
