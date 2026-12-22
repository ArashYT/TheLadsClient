package com.thelads.core.v1_21_1.hud.items;

import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.component.ItemContainerContents;
import com.thelads.core.v1_21_1.hud.Hud121;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.ItemStack;

/**
 * A bounded copy of a shulker box's 27 storage slots (26.3 ShulkerSummary). On 1.21.1 a box item holds them as a component,
 * a placed box's saved data as {@code Items} with slot numbers. Empty slots keep their positions.
 */
public record ShulkerSummary121(List<ItemStack> slots, ItemStack first, int occupied, long count, boolean uniform) {
    public static final ShulkerSummary121 EMPTY = of(List.of());
    private static final Map<CompoundTag, ShulkerSummary121> CACHE = Collections.synchronizedMap(new WeakHashMap<>());

    /** From a box item's {@code minecraft:container} component. */
    public static ShulkerSummary121 of(ItemContainerContents contents) {
        NonNullList<ItemStack> items = NonNullList.withSize(27, ItemStack.EMPTY);
        contents.copyInto(items);
        return of(items);
    }

    /** From a placed box's saved data ({@code Items}); null data is an empty box. */
    public static ShulkerSummary121 of(CompoundTag data, HolderLookup.Provider registries) {
        if (data == null || !data.contains("Items", 9)) return EMPTY;
        return CACHE.computeIfAbsent(data, tag -> {
            NonNullList<ItemStack> items = NonNullList.withSize(27, ItemStack.EMPTY);
            ContainerHelper.loadAllItems(tag, items, registries);
            return of(items);
        });
    }

    public static ShulkerSummary121 of(List<ItemStack> items) {
        var slots = new ArrayList<ItemStack>(27);
        ItemStack first = ItemStack.EMPTY;
        int occupied = 0;
        long count = 0;
        boolean uniform = true;
        for (int index = 0; index < 27; index++) {
            ItemStack stack = index < items.size() ? items.get(index).copy() : ItemStack.EMPTY;
            slots.add(stack);
            if (stack.isEmpty()) continue;
            occupied++;
            count += stack.getCount();
            if (first.isEmpty()) first = stack;
            else if (!ItemStack.isSameItem(first, stack)) uniform = false;
        }
        return new ShulkerSummary121(List.copyOf(slots), first, occupied, count, uniform);
    }

    public int freeBarWidth() { return Math.max(1, Math.round(13f * (27 - occupied) / 27)); }
    public int freeBarColor() { return 0xff000000 | Mth.hsvToRgb((27 - occupied) / 81f, 1, 1); }
    public boolean badgeVisible() { return !first.isEmpty() && (Hud121.choice("ShulkerBoxUtils", "Display Mode", 0) == 0 || uniform); }
}
