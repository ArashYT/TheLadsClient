package com.thelads.core.v1_21_1.hud.items.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.v1_21_1.hud.items.ShulkerInventory121;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** While the grid shows a box's contents, vanilla's "Item xN ... and N more" list is skipped (its item component reads empty). */
@Mixin(ShulkerBoxBlock.class)
abstract class ShulkerHoverTextMixin {
    // 1.21.1 lists the items from the container component; an empty one lists nothing (the loot table's "???" line stays).
    @WrapOperation(method = "appendHoverText", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/item/ItemStack;getOrDefault(Lnet/minecraft/core/component/DataComponentType;Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object lads$items(ItemStack stack, DataComponentType<?> type, Object fallback, Operation<Object> original) {
        return ShulkerInventory121.preview(stack) ? fallback : original.call(stack, type, fallback);
    }
}
