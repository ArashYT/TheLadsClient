package com.thelads.core.config;

import java.nio.file.Path;
import java.util.Set;

/**
 * A modpack's own Lads profile, chosen by the launcher with {@code -Dlads.packProfile=<id>}: its config and HUD profiles live in
 * the pack's game folder (never shared or mirrored), and only the modules on its list exist. Without the property nothing changes.
 */
public final class PackProfile {
    private static final String ARASH_RYLEIGH = "arash-ryleigh";

    private static final Set<String> ARASH_RYLEIGH_MODULES = Set.of(
        "Async", "DynamicFPS", "Input Optimizer", "LogPruner", "Low Latency", "Particle Core", "Rentities", "Threads",
        "AppleSkin", "BetterF3", "BetterStats", "Chat", "Crosshair Tweaks", "Instant Hotbar", "TabList", "TitleScreen",
        "TitleTweaker", "ToastControl",
        "Clumps", "Cloud Height", "1.7 Animations", "Raised", "SkinLayers", "Wavy Capes",
        "Toggle Sprint & Sneak", "Zoom", "AutoReconnect", "ConfirmDisconnect", "KillBanner",
        "Cosmetics", "DiscordRPC", "Lads Badge", "Link Preview", "PingView",
        "Audio Engine", "Flashback Settings", "Schematic Visualizer", "XaeroWorldmap");

    private static volatile String id = System.getProperty("lads.packProfile", "");

    private PackProfile() { }

    public static boolean active() { return ARASH_RYLEIGH.equals(id); }

    /** Whether the module exists in this game: every module outside a pack profile. */
    public static boolean allows(String module) { return !active() || ARASH_RYLEIGH_MODULES.contains(module); }

    public static Set<String> modules() { return ARASH_RYLEIGH_MODULES; }

    /** Where the pack keeps {@code fileName}; the game runs in its own folder. */
    public static Path file(String fileName) { return Path.of("config", "thelads-pack", fileName).toAbsolutePath(); }

    static void setForTest(String value) { id = value; }
}
