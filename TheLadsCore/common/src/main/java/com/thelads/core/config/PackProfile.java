package com.thelads.core.config;

import com.thelads.core.modules.CloudHeightModule;
import com.thelads.core.modules.ToggleSprintModule;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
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
        "Audio Engine", "Flashback Settings", "Schematic Visualizer", "XaeroWorldmap",
        "FPS", "Minimap");
    /** Beside the pack's config once the defaults below were applied; the player's own changes stick from then on. */
    static final String DEFAULTS_MARKER = "pack-defaults-1", DEFAULTS_BACKUP = ".before-pack-defaults";

    private static volatile String id = System.getProperty("lads.packProfile", "");

    private PackProfile() { }

    public static boolean active() { return ARASH_RYLEIGH.equals(id); }

    /** Whether the module exists in this game: every module outside a pack profile. */
    public static boolean allows(String module) { return !active() || ARASH_RYLEIGH_MODULES.contains(module); }

    public static Set<String> modules() { return ARASH_RYLEIGH_MODULES; }

    /** Where the pack keeps {@code fileName}; the game runs in its own folder. */
    public static Path file(String fileName) { return Path.of("config", "thelads-pack", fileName).toAbsolutePath(); }

    /**
     * The pack's HUD (FPS top left, minimap top right, nothing else) and clouds at the top, once per install: new ones and ones
     * from before this, whose config is copied beside it first.
     */
    static void applyDefaultsOnce(Path config) {
        if (!active()) return;
        Path marker = config.resolveSibling(DEFAULTS_MARKER);
        if (Files.exists(marker)) return;
        try {
            if (Files.exists(config)) {
                Files.copy(config, config.resolveSibling(config.getFileName() + DEFAULTS_BACKUP), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            System.err.println("[Lads] pack defaults wait for a backup of " + config + ": " + e);
            return;
        }
        ModuleManager modules = ModuleManager.getInstance();
        HudSettings hud = HudSettings.getInstance();
        for (String name : new String[] {"FPS", "Minimap", CloudHeightModule.NAME}) {
            modules.resetToDefaults(name);
            modules.getModule(name).setEnabled(true);
        }
        ((SliderOption) modules.getModule(CloudHeightModule.NAME).getOption("Height")).setValue(CloudHeightModule.MAX_VALUE);
        ((BoolOption) modules.getModule(ToggleSprintModule.NAME).getOption(ToggleSprintModule.SHOW_ON_HUD)).set(false);
        hud.clearPosition("FPS"); // back to HudDefaults, which puts both in their corners
        hud.clearPosition("Minimap");
        hud.setHudScale(0);
        hud.setBackgrounds(true);
        hud.setGlobalBackground(0x80000000);
        ConfigManager.save();
        try {
            Files.createDirectories(marker.getParent());
            Files.writeString(marker, "applied\n");
        } catch (IOException e) {
            System.err.println("[Lads] could not mark the pack defaults as applied: " + e);
        }
    }

    static void setForTest(String value) { id = value; }
}
