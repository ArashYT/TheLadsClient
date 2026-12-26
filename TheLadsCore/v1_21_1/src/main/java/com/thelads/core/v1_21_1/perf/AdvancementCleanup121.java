package com.thelads.core.v1_21_1.perf;

import com.thelads.core.v1_21_1.game.misc.mixin.PlayerListAdvancementsAccessor121;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Vanilla removes a player's advancement triggers in PlayerList.remove; a mod's fake player is never removed, so the
 * static criterion triggers (Cobblemon's and the registry ones) kept its PlayerAdvancements and with it the whole closed
 * integrated server. Three mods' static maps did the same and are emptied here too, by reflection (no dependency on
 * them). Kill switch for all of it: -Dlads.advancementCleanup=false.
 */
public final class AdvancementCleanup121 {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore-1.21.1");

    private static final Set<String> WARNED = new java.util.HashSet<>(); // server thread only

    private AdvancementCleanup121() {}

    public static void register() {
        if ("false".equals(System.getProperty("lads.advancementCleanup"))) return;
        ServerLifecycleEvents.SERVER_STOPPED.register(AdvancementCleanup121::release);
    }

    private static void release(MinecraftServer server) {
        try {
            Map<UUID, PlayerAdvancements> left = ((PlayerListAdvancementsAccessor121) server.getPlayerList()).lads$advancements();
            int n = left.size();
            left.values().forEach(PlayerAdvancements::stopListening);
            left.clear();
            if (n > 0) LOGGER.info("[Lads] released {} leftover advancement trackers", n);
        } catch (Throwable t) { // shutdown must go on
            LOGGER.warn("[Lads] could not release leftover advancement trackers", t);
        }
        step(server, "Fabric API fake players", AdvancementCleanup121::fakePlayers);
        step(server, "Streams Reflowing level states", AdvancementCleanup121::streamsLevels);
        step(server, "Connectivity packet statistics", AdvancementCleanup121::packetStats);
    }

    private interface Step {
        int release(MinecraftServer server) throws Exception;
    }

    private static void step(MinecraftServer server, String what, Step step) {
        try {
            int n = step.release(server);
            if (n > 0) LOGGER.info("[Lads] released {} {}", n, what);
        } catch (ClassNotFoundException absent) { // mod not installed
        } catch (Throwable t) { // shutdown must go on
            if (WARNED.add(what)) LOGGER.warn("[Lads] could not release {}: {}", what, t.toString());
        }
    }

    private static Object staticField(String className, String name) throws Exception {
        Field field = Class.forName(className, false, AdvancementCleanup121.class.getClassLoader()).getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }

    private static int fakePlayers(MinecraftServer server) throws Exception {
        Map<?, ?> players = (Map<?, ?>) staticField("net.fabricmc.fabric.api.entity.FakePlayer", "FAKE_PLAYER_MAP");
        int before = players.size();
        // Weak values: iteration skips an entry whose player was already collected, yet its key still holds the level.
        // A write makes a map segment drop those, so touch every segment with keys that match nothing.
        for (int i = 0; i < 64; i++) players.remove(new Object());
        for (var keys = players.keySet().iterator(); keys.hasNext(); ) {
            Object key = keys.next();
            Method world = key.getClass().getDeclaredMethod("world");
            world.setAccessible(true);
            if (((ServerLevel) world.invoke(key)).getServer() == server) keys.remove();
        }
        return before - players.size();
    }

    private static int streamsLevels(MinecraftServer server) throws Exception {
        // Obfuscated names, seen in Streams Reflowing 2.17.5 (1.21.1 fabric).
        Map<?, ?> levels = (Map<?, ?>) staticField("streamsreflowing.proprietary.ProprietaryNiceJohn_008", "sourceGivenToAuthorizedOnly1");
        synchronized (levels) { // the mod locks the map itself
            int before = levels.size();
            levels.keySet().removeIf(level -> ((ServerLevel) level).getServer() == server);
            return before - levels.size();
        }
    }

    private static int packetStats(MinecraftServer server) throws Exception {
        // Debug numbers for /connectivity packets*, kept with the largest packet of each type. The maps are concurrent
        // (netty fills them), the list keeps its slots because Connectivity reads it by index.
        String gatherer = "com.connectivity.networkstats.NetworkStatGatherer";
        int n = clear((Map<?, ?>) staticField(gatherer, "connectionPacketData"));
        for (Object minute : (List<?>) staticField(gatherer, "minuteData")) {
            if (minute != null) n += clear((Map<?, ?>) minute);
        }
        return n;
    }

    private static int clear(Map<?, ?> map) {
        int n = map.size();
        map.clear();
        return n;
    }
}
