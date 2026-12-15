package com.thelads.core.v1_8_9.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Pauses title screen panorama rotation while the window is unfocused (Display.isActive() is false),
 * eliminating background scene updates while focused behavior remains pixel-identical. Vanilla also makes a new 256x256 backdrop
 * texture each time the title screen opens or resizes and never frees one; only the newest is kept.
 */
@Mixin(GuiMainMenu.class)
public abstract class GuiMainMenuMixin {
    @Unique private static ResourceLocation ladsBackdrop;
    @Shadow private ResourceLocation backgroundTexture;

    @Inject(method = "initGui", at = @At("RETURN"), require = 1)
    private void ladsFreeOldBackdrop(CallbackInfo ci) {
        if (ladsBackdrop != null && !ladsBackdrop.equals(backgroundTexture)) Minecraft.getMinecraft().getTextureManager().deleteTexture(ladsBackdrop);
        ladsBackdrop = backgroundTexture;
    }

    @ModifyConstant(method = "updateScreen", constant = @Constant(intValue = 1), require = 1)
    private int ladsPanoramaIncrement(int one) {
        return Display.isActive() ? 1 : 0;
    }
}
