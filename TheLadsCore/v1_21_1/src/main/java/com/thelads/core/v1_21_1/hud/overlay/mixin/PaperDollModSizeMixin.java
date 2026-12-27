package com.thelads.core.v1_21_1.hud.overlay.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * The Paper Doll mod (Sunflower MC) draws at its Scale x 5 GUI pixels per block: tiny, and another size on every GUI Scale.
 * Give it Minecraft console edition's size instead, as the Lads paper doll (PaperdollHudElement): a twentieth of the screen height.
 */
@Pseudo
@Mixin(targets = "fuzs.paperdoll.client.handler.PaperDollHandler", remap = false)
public class PaperDollModSizeMixin {
    @ModifyVariable(method = "onRenderGui", at = @At("STORE"), ordinal = 0, require = 0, remap = false)
    private static int lads$consoleSize(int size) {
        return Math.round(Minecraft.getInstance().getWindow().getGuiScaledHeight() / 20f);
    }
}
