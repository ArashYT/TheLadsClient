package com.thelads.core.v1_21_1.compat;

import com.thelads.core.client.HypixelSafetyManager;
import com.thelads.core.v1_21_1.mixin.ChatScreenInputAccessor;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.ChatScreen;

/**
 * Anti-ban gate for pack mods that change what a server receives (Faster Boats, Item Use Delay Fixer, Limitless Chat):
 * they work in singleplayer, LAN and on our own servers, and are vanilla everywhere else.
 */
public final class PackModGate {
    public static final boolean USE_DELAY = FabricLoader.getInstance().isModLoaded("itemusedelayfixer");
    private static final String BOATS = "com.victorfaurschou.fasterboats.FasterBoatsConfig";

    public static void register() {
        if (FabricLoader.getInstance().isModLoaded("faster-boats")) gateBoats();
        if (FabricLoader.getInstance().isModLoaded("limitless_chat")) {
            // 256 = vanilla: with nothing longer to type, the mod never splits one message into several packets
            ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
                if (screen instanceof ChatScreen && !HypixelSafetyManager.isTrustedServer()) {
                    ((ChatScreenInputAccessor) screen).lads$input().setMaxLength(256);
                    System.out.println("[TheLadsCore] Chat capped at 256 (untrusted server)");
                }
            });
        }
    }

    private static void gateBoats() {
        try {
            var enabled = Class.forName(BOATS).getField("enabled");
            boolean wanted = enabled.getBoolean(null); // the player's own setting, restored on trusted servers
            ClientTickEvents.START_CLIENT_TICK.register(client -> {
                try {
                    boolean on = wanted && HypixelSafetyManager.isTrustedServer();
                    if (on != enabled.getBoolean(null)) {
                        enabled.setBoolean(null, on);
                        System.out.println("[TheLadsCore] Faster Boats " + (on ? "on" : "off (untrusted server)"));
                    }
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException(e);
                }
            });
            System.out.println("[TheLadsCore] Faster Boats gated to trusted servers");
        } catch (ReflectiveOperationException e) {
            // Fail closed: an unknown build of the mod must not run ungated.
            throw new IllegalStateException("Faster Boats changed; its anti-ban gate no longer fits", e);
        }
    }

    private PackModGate() {}
}
