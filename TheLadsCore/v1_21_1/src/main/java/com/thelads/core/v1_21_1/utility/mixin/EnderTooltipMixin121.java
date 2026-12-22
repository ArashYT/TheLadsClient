package com.thelads.core.v1_21_1.utility.mixin;

import com.thelads.core.client.EnderChestPeek;
import com.thelads.core.v1_21_1.hud.items.ShulkerInventory121;
import com.thelads.core.v1_21_1.utility.Utility121;
import java.util.Optional;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Ender Chest Peek: an ender chest item's tooltip gets the 9x3 grid (ShulkerBoxUtils' tooltip) of the last seen ender chest. */
@Mixin(ItemStack.class)
abstract class EnderTooltipMixin121 {
    @Inject(method = "getTooltipImage", at = @At("RETURN"), cancellable = true)
    private void lads$enderChest(CallbackInfoReturnable<Optional<TooltipComponent>> cir) {
        if (EnderChestPeek.on && Utility121.ender() != null && cir.getReturnValue().isEmpty() && ((ItemStack) (Object) this).is(Items.ENDER_CHEST))
            cir.setReturnValue(Optional.of(new ShulkerInventory121.Tooltip(Utility121.ender())));
    }
}
