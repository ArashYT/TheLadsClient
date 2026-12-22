package com.thelads.core.v1_21_11.mixin;

import com.thelads.core.client.DropConfirmationHelper;
import com.thelads.core.client.InventoryTweaks;
import com.thelads.core.config.Module;
import com.thelads.core.config.ModuleManager;
import com.thelads.core.modules.DropConfirmationModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Slot Lock and Drop Confirmation: every drop from the hand passes here before anything is sent. */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerDropMixin {
    @Inject(method = "drop(Z)Z", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$dropConfirm(boolean entireStack, CallbackInfoReturnable<Boolean> cir) {
        LocalPlayer player = (LocalPlayer) (Object) this;
        if (InventoryTweaks.locked(player.getInventory().getSelectedSlot())) { // Slot Lock: nothing dropped, nothing sent
            cir.setReturnValue(false);
            return;
        }
        ItemStack held = player.getMainHandItem();
        if (!held.isEmpty()) {
            Module m = ModuleManager.getInstance().getModule(DropConfirmationModule.NAME);
            if (m instanceof DropConfirmationModule dcm && dcm.isEnabled()) {
                boolean isEnchanted = held.isEnchanted();
                boolean isValuable = isEnchanted || (!dcm.isEnchantOnly() && DropConfirmationHelper.isValuableName(held.getItem().getDescriptionId()));
                if (!DropConfirmationHelper.checkCanDrop(System.currentTimeMillis(), dcm.getTimeoutMillis(), isValuable, true)) {
                    Minecraft.getInstance().gui.setOverlayMessage(Component.literal("\u00a7cPress drop key again to confirm!"), false);
                    cir.setReturnValue(false);
                }
            }
        }
    }
}
