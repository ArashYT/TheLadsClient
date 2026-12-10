package com.thelads.core.v26_2.world;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.WorldGenLevel;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Ensures all B11 worldgen optimizations run exclusively inside the integrated server
 * (singleplayer / LAN host) and never activate on dedicated servers or remote multiplayer.
 */
public final class WorldGenGate {
    private static final AtomicInteger INTEGRATED_SERVERS = new AtomicInteger();
    private static volatile boolean registered;

    private WorldGenGate() {}

    public static void register() {
        if (registered) return;
        registered = true;
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            if (!server.isDedicatedServer()) {
                INTEGRATED_SERVERS.incrementAndGet();
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            if (!server.isDedicatedServer()) {
                INTEGRATED_SERVERS.updateAndGet(v -> Math.max(0, v - 1));
            }
        });
    }

    public static boolean isIntegratedServer(WorldGenLevel level) {
        if (level == null) return false;
        ServerLevel serverLevel = level.getLevel();
        if (serverLevel == null) return false;
        MinecraftServer server = serverLevel.getServer();
        return server != null && !server.isDedicatedServer();
    }

    public static boolean isIntegratedServerRunning() {
        return INTEGRATED_SERVERS.get() > 0;
    }
}
