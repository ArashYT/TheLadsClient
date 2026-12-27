package com.thelads.core.v1_21_1.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.item.ItemColors;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.FoliageColor;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * A mod's item colour handler that throws must not take the game down (Macaw hedges: AddonsLib asks Fabric for the
 * block colour provider after it is gone). Such an item is drawn with its block's colour, or untinted.
 */
@Mixin(ItemColors.class)
public abstract class ItemColorGuardMixin121 {
    @Unique
    private static final Set<Item> LADS_BROKEN = ConcurrentHashMap.newKeySet();

    @WrapMethod(method = "getColor(Lnet/minecraft/world/item/ItemStack;I)I")
    private int lads$guardColor(ItemStack stack, int tintIndex, Operation<Integer> original) {
        Item item = stack.getItem();
        if (!LADS_BROKEN.contains(item)) {
            try {
                return original.call(stack, tintIndex);
            } catch (RuntimeException e) {
                if (LADS_BROKEN.add(item)) {
                    LoggerFactory.getLogger("TheLadsCore").warn("[Lads] skipped broken item colour handler of {}",
                            BuiltInRegistries.ITEM.getKey(item), e);
                }
            }
        }
        if (!(item instanceof BlockItem block)) {
            return -1;
        }
        try {
            int color = Minecraft.getInstance().getBlockColors()
                    .getColor(block.getBlock().defaultBlockState(), null, null, tintIndex);
            // -1: no colour without a world position. Only leaf-like items end up here, so leaf green, not grey.
            return (color == -1 ? FoliageColor.getDefaultColor() : color) | 0xFF000000;
        } catch (RuntimeException e) {
            return -1;
        }
    }
}
