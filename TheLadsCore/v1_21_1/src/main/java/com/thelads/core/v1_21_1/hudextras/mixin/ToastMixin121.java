package com.thelads.core.v1_21_1.hudextras.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.client.gui.ToastPause;
import com.thelads.core.client.hud.HudExtras;
import com.thelads.core.config.PackProfile;
import com.thelads.core.modules.ToastControlModule;
import com.thelads.core.v1_21_1.hudextras.ToastSlot121;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.AdvancementToast;
import net.minecraft.client.gui.components.toasts.RecipeToast;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.client.gui.components.toasts.TutorialToast;
import net.minecraft.Util;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Toast Control: hidden kinds never queue; the toasts that show are drawn moved. */
@Mixin(ToastComponent.class)
public class ToastMixin121 {
    @Shadow @Final private List<?> visible;
    @Shadow @Final private BitSet occupiedSlots;

    /** A pack's toasts stay in the corner: one below a gap moves up (Cobblemon's starter toast, up for good, would hang half way down). */
    @Unique
    private void lads$compact() {
        int next = 0;
        for (ToastSlot121 toast : visible.stream().map(ToastSlot121.class::cast).sorted(Comparator.comparingInt(ToastSlot121::lads$slot)).toList()) {
            int slot = toast.lads$slot(), slots = toast.lads$slots();
            if (slot > next) {
                occupiedSlots.clear(slot, slot + slots);
                occupiedSlots.set(next, next + slots);
                toast.lads$setSlot(next);
            }
            next += slots;
        }
    }

    @Inject(method = "addToast(Lnet/minecraft/client/gui/components/toasts/Toast;)V", at = @At("HEAD"), cancellable = true)
    private void lads$hide(Toast toast, CallbackInfo ci) {
        int kind = toast instanceof RecipeToast ? ToastControlModule.RECIPE : toast instanceof TutorialToast ? ToastControlModule.TUTORIAL
            : toast instanceof AdvancementToast ? ToastControlModule.ADVANCEMENT : ToastControlModule.OTHER;
        if (HudExtras.TOASTS.hides(kind)) ci.cancel();
    }

    @WrapMethod(method = "render(Lnet/minecraft/client/gui/GuiGraphics;)V")
    private void lads$move(GuiGraphics graphics, Operation<Void> original) {
        if (ToastPause.hold(Minecraft.getInstance().screen, Util.getMillis())) return; // not over the Lads menu
        if (PackProfile.active()) lads$compact();
        ToastControlModule toasts = HudExtras.TOASTS;
        if (toasts.dx == 0 && toasts.dy == 0) {
            original.call(graphics);
            return;
        }
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(toasts.dx, toasts.dy, 0);
            original.call(graphics);
        } finally {
            graphics.pose().popPose();
        }
    }
}
