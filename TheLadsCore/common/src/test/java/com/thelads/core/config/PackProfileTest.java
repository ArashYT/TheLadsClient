package com.thelads.core.config;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thelads.core.modules.CloudHeightModule;
import com.thelads.core.modules.OldAnimationsModule;
import com.thelads.core.modules.ToggleSprintModule;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PackProfileTest {
    @AfterEach void off() { PackProfile.setForTest(""); }

    @Test void onlyListedModulesExistAndEveryListedNameIsReal() {
        PackProfile.setForTest("arash-ryleigh");
        ModuleManager manager = new ModuleManager();
        for (String name : PackProfile.modules()) assertTrue(manager.getModule(name) != null, "no module named " + name);
        for (Module module : manager.getModules()) {
            if (PackProfile.modules().contains(module.getName()) || module.isAlwaysOn() || module.getName().equals("Server Control")) continue;
            module.setEnabled(true);
            assertFalse(module.isEnabled(), module.getName());
            assertFalse(module.isEnabledSetting(), module.getName());
            assertTrue(manager.isHiddenModule(module.getName()), module.getName());
        }
        Module zoom = manager.getModule("Zoom");
        zoom.setEnabled(true);
        assertTrue(zoom.isEnabled());
    }

    @Test void packKillBannerSkinChangesAfterFiveMinutesWithoutAHitOrOnDeath() {
        PackProfile.setForTest("arash-ryleigh");
        var banner = new com.thelads.core.modules.KillBannerModule();
        long idle = com.thelads.core.modules.KillBannerModule.PACK_SKIN_IDLE_NANOS;
        var first = banner.next(0);
        banner.hit(idle - 1);
        assertEquals(first, banner.next(2 * idle - 2)); // the hit restarted the wait
        var second = banner.next(4 * idle);
        assertTrue(second.style() != first.style());
        banner.hit(6 * idle); // a hit after the wait ran out takes the new skin, then holds it
        var third = banner.next(7 * idle - 1);
        assertTrue(third.style() != second.style());
        assertTrue(banner.next(8 * idle).style() != third.style());

        var alive = banner.next(10 * idle);
        banner.death(11 * idle - 1);
        var reborn = banner.next(11 * idle);
        assertTrue(reborn.style() != alive.style()); // a death changes it at once
        banner.death(11 * idle); // the same death, seen again a tick later
        assertEquals(reborn, banner.next(12 * idle - 1)); // and the five minutes start over at the death
        banner.death(13 * idle);
        assertTrue(banner.next(13 * idle).style() != reborn.style());
    }

    @Test void packDefaultsApplyOnceWithABackup(@TempDir Path dir) throws Exception {
        PackProfile.setForTest("arash-ryleigh");
        Path config = dir.resolve("thelads_config.json");
        Files.writeString(config, "{\"modules\":{},\"hud\":{}}");
        ConfigManager.setTestConfigFile(config.toFile());
        ModuleManager modules = ModuleManager.getInstance();
        HudSettings hud = HudSettings.getInstance();
        try {
            SliderOption height = (SliderOption) modules.getModule(CloudHeightModule.NAME).getOption("Height");
            BoolOption sprintHud = (BoolOption) modules.getModule(ToggleSprintModule.NAME).getOption(ToggleSprintModule.SHOW_ON_HUD);
            height.setValue(100);
            sprintHud.set(true);
            hud.setPosition("FPS", 200, 100);
            ConfigManager.load();
            assertEquals(CloudHeightModule.MAX_VALUE, height.getValue());
            assertFalse(sprintHud.get());
            assertCorners(hud);
            assertTrue(Files.exists(dir.resolve("thelads_config.json" + PackProfile.DEFAULTS_BACKUP)));
            assertTrue(Files.exists(dir.resolve(PackProfile.DEFAULTS_MARKER)));
            Module animations = modules.getModule(OldAnimationsModule.NAME);
            assertTrue(animations.isEnabledSetting());

            // An install from before 1.7 Animations: only its own default is applied, then the player's choice stays.
            animations.setEnabled(false);
            height.setValue(100);
            ConfigManager.save();
            Files.delete(dir.resolve(PackProfile.ANIMATIONS_MARKER));
            ConfigManager.load();
            assertTrue(animations.isEnabledSetting());
            assertEquals(100.0, height.getValue());
            animations.setEnabled(false);
            ConfigManager.save();
            ConfigManager.load();
            assertFalse(animations.isEnabledSetting());

            height.setValue(152); // the player's own change
            sprintHud.set(true);
            ConfigManager.save();
            hud.resetToDefaults(); // the next start begins from the shipped layout and groups
            ConfigManager.load();
            assertCorners(hud);
            assertEquals(152.0, height.getValue());
            assertFalse(sprintHud.get()); // part of the locked HUD
        } finally {
            ConfigManager.setTestConfigFile(null);
            modules.resetToDefaults();
            hud.resetToDefaults();
        }
    }

    /** FPS alone on the left under the Paper Doll, the minimap on the right edge: saved, and in no group that would pull them away. */
    private static void assertCorners(HudSettings hud) {
        assertArrayEquals(new int[] {5, 74}, hud.getPosition("FPS"));
        assertEquals(null, hud.getAnchor("FPS").to());
        assertEquals(2, hud.getAnchor("Minimap").h().ref());
        assertEquals(null, hud.getGroupMembers("FPS"));
        assertEquals(null, hud.getGroupMembers("Minimap"));
    }

    @Test void theHudIsPutBackOnEveryStartAndSave(@TempDir Path dir) throws Exception {
        PackProfile.setForTest("arash-ryleigh");
        Path config = dir.resolve("thelads_config.json");
        ConfigManager.setTestConfigFile(config.toFile());
        ModuleManager modules = ModuleManager.getInstance();
        HudSettings hud = HudSettings.getInstance();
        try {
            // An edited file: FPS off and moved into a group, another HUD element on, a fixed HUD scale.
            Files.writeString(config, "{\"modules\":{\"FPS\":{\"enabled\":false},\"Toggle Sprint & Sneak\":{\"options\":{\"Show on HUD\":true}}},"
                + "\"hud\":{\"positions\":{\"FPS\":[300,200]},\"groups\":[[\"FPS\",\"PingHUD\",\"Coordinates\"]],\"hudScale\":3}}");
            ConfigManager.load();
            assertCorners(hud);
            assertTrue(Files.readString(config).replaceAll("\\s", "").contains("\"FPS\":[5,74]"), "the edited file is put back on start");
            assertTrue(modules.getModule("FPS").isEnabledSetting());
            assertEquals(0, hud.getHudScale());
            assertFalse(((BoolOption) modules.getModule(ToggleSprintModule.NAME).getOption(ToggleSprintModule.SHOW_ON_HUD)).get());

            // Changed while playing: moved, switched off, grouped. The next save writes the pack's HUD.
            hud.setPosition("FPS", 100, 100);
            hud.setHudScale(3);
            assertArrayEquals(new int[] {5, 74}, hud.getPosition("FPS"));
            assertEquals(0, hud.getHudScale());
            modules.getModule("FPS").setEnabled(false);
            hud.addGroup(java.util.Set.of("FPS", "Coordinates"));
            ConfigManager.save();
            assertCorners(hud);
            assertTrue(modules.getModule("FPS").isEnabledSetting());
            assertTrue(Files.readString(config).replaceAll("\\s", "").contains("\"FPS\":[5,74]"));

            // A new game's modules: FPS and the minimap cannot be switched off and are not listed; other HUD elements stay off.
            ModuleManager fresh = new ModuleManager();
            for (String name : new String[] {"FPS", "Minimap"}) {
                fresh.getModule(name).setEnabled(false);
                assertTrue(fresh.getModule(name).isEnabledSetting(), name);
                assertTrue(fresh.isHiddenModule(name), name);
            }
            fresh.getModule("PingHUD").setEnabled(true);
            assertFalse(fresh.getModule("PingHUD").isEnabled());
        } finally {
            ConfigManager.setTestConfigFile(null);
            modules.resetToDefaults();
            hud.resetToDefaults();
        }
    }

    @Test void withoutThePropertyNothingIsLocked() {
        Module fps = new ModuleManager().getModule("FPS");
        fps.setEnabled(true);
        assertEquals(true, fps.isEnabled());
    }
}
