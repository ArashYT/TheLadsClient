package com.thelads.core.v26_2.speed.ui;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.feature.Spectate26;
import com.thelads.core.v26_2.speed.ui.mixin.KeyClicksAccessor;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;

/**
 * The inventory, advancements, chat and command keys, handled before a frame is drawn instead of in the next tick. Runs only
 * where vanilla's key handling would, and only when no other key that handling consumes is waiting, so nothing overtakes
 * anything. The click is consumed as vanilla consumes it; the tick then finds nothing left.
 */
public final class InstantKeys {
    private InstantKeys() {}

    public static void beforeFrame(Minecraft mc) {
        if (!SpeedFeature.UI_INSTANT_KEYS.on()) return; // includes the server gate, asked every time
        try {
            LocalPlayer player = mc.player;
            if (player == null || mc.level == null || mc.gameMode == null || mc.gui.screen() != null || mc.gui.overlay() != null) return;
            Options o = mc.options;
            KeyMapping key = null;
            for (KeyMapping k : new KeyMapping[] {o.keyInventory, o.keyAdvancements, o.keyChat, o.keyCommand}) {
                if (!waiting(k)) continue;
                if (key != null) return; // two at once: vanilla's order decides, in the tick
                key = k;
            }
            if (key == null || otherClickWaiting(o) || Spectate26.locksInput()) return;
            if (key == o.keyInventory) {
                while (key.consumeClick()) {
                    if (mc.gameMode.isServerControlledInventory()) {
                        player.sendOpenInventory();
                    } else {
                        mc.getTutorial().onOpenInventory();
                        mc.gui.setScreen(player.hasInfiniteMaterials()
                            ? new CreativeModeInventoryScreen(player, player.connection.enabledFeatures(), o.operatorItemsTab().get())
                            : new InventoryScreen(player));
                    }
                }
            } else if (key == o.keyAdvancements) {
                while (key.consumeClick()) mc.gui.setScreen(new AdvancementsScreen(player.connection.getAdvancements()));
            } else if (key == o.keyChat) {
                while (key.consumeClick()) mc.gui.openChatScreen(ChatComponent.ChatMethod.MESSAGE);
            } else if (key.consumeClick()) {
                mc.gui.openChatScreen(ChatComponent.ChatMethod.COMMAND);
            }
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.UI_INSTANT_KEYS, t);
        }
    }

    /**
     * The other keys vanilla's handling takes clicks from. Keys that are only held (walking and so on) keep their clicks until
     * a screen opens, so asking every key there is would block this for good after the first step.
     */
    private static boolean otherClickWaiting(Options o) {
        for (KeyMapping k : new KeyMapping[] {o.keyTogglePerspective, o.keySmoothCamera, o.keyToggleGui, o.keyOtherPlayers,
            o.keyToggleSpectatorShaderEffects, o.keyQuickActions, o.keySwapOffhand, o.keyDrop, o.keyAttack, o.keyUse, o.keyPickItem,
            o.keySpectatorHotbar}) {
            if (waiting(k)) return true;
        }
        for (KeyMapping k : o.keyHotbarSlots) {
            if (waiting(k)) return true;
        }
        return false;
    }

    private static boolean waiting(KeyMapping key) {
        return ((KeyClicksAccessor) key).lads$speed$ui$clickCount() > 0;
    }
}
