package com.thelads.core.v1_21_1.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Sunflower MC: Chef's Workbench fills its panels with vanilla grey in code, out of reach of the purple textures. */
@Pseudo
@Mixin(targets = {
        "me.tamkungz.chefworkbench.client.PanUiLayout",
        "me.tamkungz.chefworkbench.client.PotUiLayout",
        "me.tamkungz.chefworkbench.client.SlotCookingUiLayout",
        "me.tamkungz.chefworkbench.client.StoveUiLayout"}, remap = false)
public class ChefPanelLayoutMixin {
    @ModifyConstant(method = {"draw", "drawBackground", "drawScreenBackground"}, constant = @Constant(intValue = 0xFFC6C6C6), require = 0)
    private static int lads$purplePanel(int grey) {
        return 0xFFC0A2EC; // the colour tools/purple-gui gives this grey
    }
}
