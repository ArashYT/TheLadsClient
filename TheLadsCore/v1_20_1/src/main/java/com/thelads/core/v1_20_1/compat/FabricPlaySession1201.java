package com.thelads.core.v1_20_1.compat;

import net.fabricmc.fabric.impl.networking.client.ClientNetworkingImpl;
import net.fabricmc.fabric.impl.networking.client.ClientPlayNetworkAddon;
import net.minecraft.client.multiplayer.ClientPacketListener;

/**
 * Leak fix (wk1208 mm10): Fabric API tracks every play connection's addon in {@code ClientNetworkingImpl.PLAY} and drops it only
 * from {@code onDisconnect}. Leaving through the pause menu never reaches onDisconnect on 1.20.1, so each old
 * ClientPacketListener (about 1.8 MB with its world data) stayed for the rest of the session. This ends only that tracking entry;
 * no event fires. Removing it twice is harmless, so a later onDisconnect still works as before.
 */
public final class FabricPlaySession1201 {
    private static boolean broken;

    private FabricPlaySession1201() {}

    public static void end(ClientPacketListener listener) {
        if (broken) return;
        try {
            ClientPlayNetworkAddon addon = ClientNetworkingImpl.getAddon(listener);
            if (addon != null) ClientNetworkingImpl.PLAY.endSession(addon);
        } catch (RuntimeException | LinkageError e) {
            broken = true; // Fabric's internals moved (or Forgified Fabric API under Connector): leave them alone
        }
    }
}
