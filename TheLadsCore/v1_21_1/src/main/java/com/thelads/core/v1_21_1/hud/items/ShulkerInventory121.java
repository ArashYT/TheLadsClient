package com.thelads.core.v1_21_1.hud.items;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.ItemContainerContents;
import com.thelads.core.v1_21_1.hud.Hud121;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ShulkerBoxBlock;

/**
 * ShulkerBoxUtils for box items (26.3 ShulkerInventory + ShulkerTooltip): the 9x3 contents grid in tooltips, and the first-item
 * badge and free-slot bar over boxes in inventories and the hotbar. Contents are the item's {@code minecraft:container} component.
 */
public final class ShulkerInventory121 {
    private static final ThreadLocal<Boolean> DRAWING_BADGE = ThreadLocal.withInitial(() -> false);
    private ShulkerInventory121() {}

    /** A shulker box item whose contents its tooltip may show (a component can hide the additional tooltip, where they live). */
    public static boolean eligible(ItemStack item) {
        // Every GUI item passes here (creative and JEI lists): the type test comes first.
        if (item.isEmpty() || !(item.getItem() instanceof BlockItem block) || !(block.getBlock() instanceof ShulkerBoxBlock)
            || !Hud121.enabled("ShulkerBoxUtils")) return false;
        return !item.has(DataComponents.HIDE_ADDITIONAL_TOOLTIP) && !item.has(DataComponents.HIDE_TOOLTIP);
    }

    /** The grid replaces vanilla's item list; a box still waiting for its loot table keeps vanilla's "???????". */
    public static boolean preview(ItemStack stack) {
        if (!eligible(stack) || !Hud121.bool("ShulkerBoxUtils", "Contents Preview", true)) return false;
        return !stack.has(DataComponents.CONTAINER_LOOT);
    }

    public static ShulkerSummary121 contents(ItemStack stack) {
        return ShulkerSummary121.of(stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY));
    }

    /** GuiGraphics.renderItem TAIL (after the item model, before count and bar decorations). */
    public static void decorate(GuiGraphics graphics, ItemStack item, int x, int y) {
        if (DRAWING_BADGE.get() || !eligible(item)) return;
        boolean badge = Hud121.bool("ShulkerBoxUtils", "Inventory Badge", true);
        boolean bar = Hud121.bool("ShulkerBoxUtils", "Free Slot Bar", true);
        if (!badge && !bar) return;
                ShulkerSummary121 contents = contents(item);
        if (badge && contents.badgeVisible()) {
            var pose = graphics.pose();
            pose.pushPose();
            DRAWING_BADGE.set(true);
            try {
                // Half size over the box's centre; z +100 keeps the small model in front of the box model's depth.
                pose.translate(x + 4, y + 4, 100);
                pose.scale(.5f, .5f, .5f);
                graphics.renderItem(contents.first(), 0, 0);
            } finally {
                DRAWING_BADGE.set(false);
                pose.popPose();
            }
        }
        if (bar) {
            graphics.fill(RenderType.guiOverlay(), x + 2, y + 13, x + 15, y + 15, 0xff000000);
            graphics.fill(RenderType.guiOverlay(), x + 2, y + 13, x + 2 + contents.freeBarWidth(), y + 14, contents.freeBarColor());
        }
    }

    /** Lads-owned 9x3 preview with native stack-count decorations. */
    public record Tooltip(ShulkerSummary121 contents) implements TooltipComponent, ClientTooltipComponent {
        @Override public int getWidth(Font font) { return 174; }
        @Override public int getHeight() { return 76; }
        @Override public void renderImage(Font font, int x, int y, GuiGraphics graphics) {
            graphics.fill(x, y, x + 174, y + 73, 0xff151a21);
            graphics.fill(x, y, x + 174, y + 1, 0xff61d9b4);
            graphics.drawString(font, contents.occupied() + "/27 slots  ·  " + contents.count() + " items", x + 6, y + 4, 0xffb8c9d0, false);
            boolean counts = Hud121.bool("ShulkerBoxUtils", "Item Counts", true);
            for (int slot = 0; slot < 27; slot++) {
                int left = x + 6 + slot % 9 * 18, top = y + 16 + slot / 9 * 18;
                graphics.fill(left, top, left + 17, top + 17, 0xff252e39);
                ItemStack item = contents.slots().get(slot);
                if (item.isEmpty()) continue;
                graphics.renderItem(item, left, top);
                if (counts) graphics.renderItemDecorations(font, item, left, top);
            }
        }
    }
}
