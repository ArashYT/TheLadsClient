package com.thelads.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thelads.core.modules.CloudHeightModule;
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
            assertEquals(null, hud.getPosition("FPS"));
            assertTrue(Files.exists(dir.resolve("thelads_config.json" + PackProfile.DEFAULTS_BACKUP)));
            assertTrue(Files.exists(dir.resolve(PackProfile.DEFAULTS_MARKER)));

            height.setValue(152); // the player's own change
            sprintHud.set(true);
            ConfigManager.save();
            ConfigManager.load();
            assertEquals(152.0, height.getValue());
            assertTrue(sprintHud.get());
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
