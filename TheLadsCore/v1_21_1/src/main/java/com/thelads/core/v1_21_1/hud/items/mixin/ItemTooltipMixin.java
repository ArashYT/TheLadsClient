package com.thelads.core.v1_21_1.hud.items.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.thelads.core.v1_21_1.hud.items.Food121;
import com.thelads.core.v1_21_1.hud.items.ShulkerInventory121;
import com.thelads.core.v1_21_1.hud.items.Tooltips121;
import java.util.function.Consumer;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Item tooltips: Lads' lines after vanilla's (and after Forge's ItemTooltipEvent), the attribute block behind "Show Item
 * Attributes", and the tooltip image (shulker grid, else the AppleSkin food row) where the item has none of its own.
 */
@Mixin(ItemStack.class)
abstract class ItemTooltipMixin {
    @Inject(method = "getTooltipLines", at = @At("RETURN"), cancellable = true)
    private void lads$lines(Item.TooltipContext context, Player player, TooltipFlag flag, CallbackInfoReturnable<List<Component>> callback) {
        List<Component> lines = callback.getReturnValue(), result = Tooltips121.append((ItemStack) (Object) this, lines, flag);
        if (result != lines) lines = result;
        if (com.thelads.core.config.ModuleManager.getInstance().getModule("NumericalEnchantments") != null && com.thelads.core.config.ModuleManager.getInstance().getModule("NumericalEnchantments").isEnabled()) {
            java.util.ArrayList<Component> converted = new java.util.ArrayList<>(lines.size());
            for (Component c : lines) {
                String str = c.getString();
                if (!c.getSiblings().isEmpty()) {
                    List<Component> siblings = c.getSiblings();
                    int lastIdx = siblings.size() - 1;
                    Component last = siblings.get(lastIdx);
                    String lastStr = last.getString().trim();
                    int num = com.thelads.core.client.RomanNumerals.parseRoman(lastStr);
                    if (num > 0) {
                        net.minecraft.network.chat.MutableComponent copy = c.copy();
                        copy.getSiblings().set(lastIdx, Component.literal(String.valueOf(num)).withStyle(last.getStyle()));
                        converted.add(copy);
                        continue;
                    }
                }
                String arabic = com.thelads.core.client.RomanNumerals.convertTrailingRoman(str);
                if (!arabic.equals(str)) converted.add(Component.literal(arabic).withStyle(c.getStyle())); else converted.add(c);
            }
            callback.setReturnValue(converted);
        } else if (result != callback.getReturnValue()) {
            callback.setReturnValue(result);
        }
    }

    @WrapMethod(method = "addAttributeTooltips")
    private void lads$attributes(Consumer<Component> lines, Player player, Operation<Void> original) {
        if (Tooltips121.showAttributes()) original.call(lines, player);
    }

    @Inject(method = "getTooltipImage", at = @At("RETURN"), cancellable = true)
    private void lads$image(CallbackInfoReturnable<Optional<TooltipComponent>> callback) {
        if (callback.getReturnValue().isPresent()) return;
        ItemStack stack = (ItemStack) (Object) this;
        if (ShulkerInventory121.preview(stack))
            callback.setReturnValue(Optional.of(new ShulkerInventory121.Tooltip(ShulkerInventory121.contents(stack))));
        else {
            var food = Food121.tooltip(stack);
            if (food != null) callback.setReturnValue(Optional.of(food));
        }
    }
}
