package com.thelads.core.v26_2.speed.ui;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.ui.mixin.CreativeTabsAccessor;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.SessionSearchTrees;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;

/** The creative tabs and item search, built while the loading screen is still up. */
public final class Prewarm {
    private Prewarm() {}

    /** Same work as the creative screen's first opening, which then finds the tabs built for these parameters. */
    public static void behindLoadingScreen() {
        if (!SpeedFeature.UI_PREWARM.on()) return;
        try {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            if (player == null || mc.level == null || !player.hasInfiniteMaterials()) return;
            HolderLookup.Provider holders = player.level().registryAccess();
            boolean operator = player.canUseGameMasterBlocks() && mc.options.operatorItemsTab().get();
            if (!CreativeModeTabs.tryRebuildTabContents(player.connection.enabledFeatures(), operator, holders)) return;
            // Vanilla refills the search only when the tabs were rebuilt, so it has to happen here too
            SessionSearchTrees search = player.connection.searchTrees();
            List<ItemStack> items = List.copyOf(CreativeModeTabs.searchTab().getDisplayItems());
            search.updateCreativeTooltips(holders, items);
            search.updateCreativeTags(items);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.UI_PREWARM, t);
            try {
                CreativeTabsAccessor.lads$speed$ui$setCachedParameters(null); // half built: the screen builds again
            } catch (Throwable reset) {
                SpeedFeature.fail(SpeedFeature.UI_PREWARM, reset);
            }
        }
    }
}
