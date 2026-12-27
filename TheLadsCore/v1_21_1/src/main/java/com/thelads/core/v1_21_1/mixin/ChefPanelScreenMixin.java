package com.thelads.core.v1_21_1.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** The same as ChefPanelLayoutMixin for the oven and steamer screen, which fills from an instance method. */
@Pseudo
@Mixin(targets = "me.tamkungz.chefworkbench.client.SlotCookingScreen", remap = false)
public class ChefPanelScreenMixin {
    @ModifyConstant(method = "method_2389", constant = @Constant(intValue = 0xFFC6C6C6), require = 0)
    private int lads$purplePanel(int grey) {
        return 0xFFC0A2EC;
    }
}
