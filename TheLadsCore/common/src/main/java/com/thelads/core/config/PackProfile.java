package com.thelads.core.config;

import com.thelads.core.modules.CloudHeightModule;
import com.thelads.core.modules.HudModule;
import com.thelads.core.modules.OldAnimationsModule;
import com.thelads.core.modules.RaisedModule;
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
        "Async", "DynamicFPS", "EntityCulling", "Input Optimizer", "LogPruner", "Low Latency", "Particle Core", "Rentities", "Threads",
        "AppleSkin", "BetterF3", "BetterStats", "Chat", "Crosshair Tweaks", "Instant Hotbar", "TabList", "TitleScreen",
        "TitleTweaker", "ToastControl",
        "Clumps", "Cloud Height", "Raised", "SkinLayers", "Wavy Capes",
        "Toggle Sprint & Sneak", "Zoom", "AutoReconnect", "ConfirmDisconnect", "KillBanner",
        "Cosmetics", "DiscordRPC", "Lads Badge", "Link Preview", "PingView",
        "Audio Engine", "Flashback Settings", "Schematic Visualizer", "XaeroWorldmap",
        "FPS", "Minimap", "Coordinates", OldAnimationsModule.NAME,
        "Scoreboard", "VerticalBobbing");
    /** The pack's HUD elements that are on: the player cannot switch, move or set them (every other HUD element is left out above). */
    private static final Set<String> HUD_ON = Set.of("FPS", "Minimap", "Coordinates");
    /** The pack's purple: HUD text and the accents of game messages in chat. */
    public static final int PURPLE = 0xFFC79BFF;
    /** What the menu says where it would offer the HUD editor. */
    public static final String HUD_LOCKED = "HUD locked in pack";
    /** Beside the pack's config once the defaults below were applied; the player's own changes stick from then on. */
    static final String DEFAULTS_MARKER = "pack-defaults-1", DEFAULTS_BACKUP = ".before-pack-defaults";
    /** The same for 1.7 Animations, added later: installs that already have the first marker get it too. */
    static final String ANIMATIONS_MARKER = "pack-defaults-2";
    /** Kill Banner volume at 100% for the pack, added later the same way. */
    static final String KILL_BANNER_VOLUME_MARKER = "pack-defaults-3";
    /** The hotbar raised 10 pixels, added later the same way. */
    static final String RAISED_MARKER = "pack-defaults-4";
    /** The sidebar with no background and a text shadow, and the vertical view bob, added later the same way. */
    static final String SIDEBAR_BOB_MARKER = "pack-defaults-5";

    private static volatile String id = System.getProperty("lads.packProfile", "");

    private PackProfile() { }

    public static boolean active() { return ARASH_RYLEIGH.equals(id); }

    /** Whether the module exists in this game: every module outside a pack profile. */
    public static boolean allows(String module) { return !active() || ARASH_RYLEIGH_MODULES.contains(module); }

    public static Set<String> modules() { return ARASH_RYLEIGH_MODULES; }

    /** A HUD module the pack keeps on and takes out of the menu. */
    public static boolean pinsHud(String module) { return active() && module != null && HUD_ON.contains(module); }

    /**
     * The pack's HUD, put back: FPS top left under the Paper Doll with the coordinates under it, minimap top right, at the shipped options, all HUD
     * text purple with a shadow and drawn at most 60 times a second. Run on every config read and write, so neither an edited
     * file nor anything in the game changes it.
     */
    static void enforceHud() {
        if (!active()) return;
        ModuleManager modules = ModuleManager.getInstance();
        HudSettings hud = HudSettings.getInstance();
        for (String name : HUD_ON) {
            Module module = modules.getModule(name);
            module.getOptions().forEach(Option::reset);
            module.setEnabled(true);
        }
        ((BoolOption) modules.getModule("Coordinates").getOption("Show Biome")).set(true);
        for (Module module : modules.getModules())
            if (module instanceof HudModule element) element.setUseGlobalColor(true);
        hud.setGlobalColor(PURPLE);
        hud.setTextShadow(true);
        hud.setHudFpsCapEnabled(true);
        hud.setHudFpsLimit(60);
        ((BoolOption) modules.getModule(ToggleSprintModule.NAME).getOption(ToggleSprintModule.SHOW_ON_HUD)).set(false);
        // Saved outright: a HUD with no saved place gets the shipped one back on the next start (FPS in the left column's group).
        pin(hud, "FPS", 5, 74, 0); // 74: under the console-sized Paper Doll in the top-left corner (feet at y 67 at 1080p GUI 2)
        pin(hud, "Minimap", 819, 70, 2); // 70: two toasts and a plaque's ribbon fit above it at 1080p
        // Docked under FPS, left edges level.
        hud.getPositions().put("Coordinates", new int[] {5, 93});
        hud.setAnchor("Coordinates", new HudSettings.Anchor(5, 93, "FPS",
            new HudSettings.Axis(0, 0, 0, 0), new HudSettings.Axis(2, 0, 2, 0)));
        hud.replaceGroups(hud.getGroups().stream()
            .map(group -> group.stream().filter(name -> !HUD_ON.contains(name)).toList()).toList());
        hud.setHudScale(0);
    }

    /** Where the pack keeps {@code fileName}; the game runs in its own folder. */
    public static Path file(String fileName) { return Path.of("config", "thelads-pack", fileName).toAbsolutePath(); }

    /** Copies a config from before the pack's defaults beside itself, ahead of anything that saves over it; false if it couldn't. */
    static boolean backUp(Path config) {
        if (!active() || Files.exists(config.resolveSibling(DEFAULTS_MARKER)) || !Files.exists(config)) return true;
        try {
            Files.copy(config, config.resolveSibling(config.getFileName() + DEFAULTS_BACKUP), StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException e) {
            System.err.println("[Lads] pack defaults wait for a backup of " + config + ": " + e);
            return false;
        }
    }

    /** Clouds at the top, a readable FPS plate, 1.7 animations and the raised hotbar, once per install: the player's own changes stick from then on. */
    static void applyDefaultsOnce(Path config) {
        if (!active()) return;
        Path first = config.resolveSibling(DEFAULTS_MARKER), animations = config.resolveSibling(ANIMATIONS_MARKER);
        Path killVolume = config.resolveSibling(KILL_BANNER_VOLUME_MARKER);
        boolean needsFirst = !Files.exists(first), needsAnimations = !Files.exists(animations), needsKillVolume = !Files.exists(killVolume);
        Path raised = config.resolveSibling(RAISED_MARKER);
        boolean needsRaised = !Files.exists(raised);
        Path sidebarBob = config.resolveSibling(SIDEBAR_BOB_MARKER);
        boolean needsSidebarBob = !Files.exists(sidebarBob);
        if (!needsFirst && !needsAnimations && !needsKillVolume && !needsRaised && !needsSidebarBob) return;
        ModuleManager modules = ModuleManager.getInstance();
        if (needsKillVolume) ((SliderOption) modules.getModule("KillBanner").getOption("Volume")).setValue(1.0);
        if (needsFirst) {
            HudSettings hud = HudSettings.getInstance();
            modules.resetToDefaults(CloudHeightModule.NAME);
            modules.getModule(CloudHeightModule.NAME).setEnabled(true);
            ((SliderOption) modules.getModule(CloudHeightModule.NAME).getOption("Height")).setValue(CloudHeightModule.MAX_VALUE);
            hud.setBackgrounds(true);
            hud.setGlobalBackground(0x80000000);
        }
        if (needsAnimations) modules.getModule(OldAnimationsModule.NAME).setEnabled(true);
        if (needsRaised) {
            modules.getModule(RaisedModule.NAME).setEnabled(true);
            ((SliderOption) modules.getModule(RaisedModule.NAME).getOption("Hotbar")).setValue(10);
        }
        if (needsSidebarBob) {
            Module sidebar = modules.getModule("Scoreboard");
            sidebar.setEnabled(true);
            ((DropdownOption) sidebar.getOption("Background")).reset(); // Off
            ((BoolOption) sidebar.getOption("Text Shadow")).set(true);
            modules.getModule("VerticalBobbing").setEnabled(true);
        }
        ConfigManager.save();
        try {
            Files.createDirectories(first.getParent());
            if (needsFirst) Files.writeString(first, "applied\n");
            if (needsAnimations) Files.writeString(animations, "applied\n");
            if (needsKillVolume) Files.writeString(killVolume, "applied\n");
            if (needsRaised) Files.writeString(raised, "applied\n");
            if (needsSidebarBob) Files.writeString(sidebarBob, "applied\n");
        } catch (IOException e) {
            System.err.println("[Lads] could not mark the pack defaults as applied: " + e);
        }
    }

    /** {@code side} 0: from the left edge; 2: from the right edge, where {@code x} only has to match the saved position. */
    private static void pin(HudSettings hud, String name, int x, int y, int side) {
        hud.getPositions().put(name, new int[] {x, y}); // setPosition refuses the pinned elements
        hud.setAnchor(name, new HudSettings.Anchor(x, y, null,
            new HudSettings.Axis(side, side, side == 0 ? x : -5, 0), new HudSettings.Axis(0, 0, y, 0)));
    }

    static void setForTest(String value) { id = value; }
}
