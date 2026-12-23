package com.thelads.core.v1_21_1.hud.items;

import com.thelads.core.config.ModuleSupport;
import com.thelads.core.v1_21_1.hud.Mods121;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

/**
 * hud-items group: AppleSkin (Food121), EnhancedTooltips and EnhancedToolbars' durability line (Tooltips121) and ShulkerBoxUtils
 * (ShulkerInventory121, ShulkerContents121). The drawing hooks are the mixins in theladscore.v1_21_1.hud.items.mixins.json.
 */
public final class ItemFeatures121 {
    private ItemFeatures121() {}

    public static void register() {
        Food121.register();
        // A loaded Durability Tooltip jar keeps the durability line (as on 26.3); the module card then shows that mod.
        if (Mods121.loaded("durabilitytooltip")) ModuleSupport.registerExternal("EnhancedToolbars", "Durability Tooltip", "durabilitytooltip", true);
        else ModuleSupport.registerBuiltIn("EnhancedToolbars");
        ModuleSupport.registerBuiltIn("EnhancedTooltips", "ShulkerBoxUtils");
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            ShulkerContents121.tick();
            ItemsProbe121.tick(client);
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> ShulkerObservations121.stopping());
    }
}
