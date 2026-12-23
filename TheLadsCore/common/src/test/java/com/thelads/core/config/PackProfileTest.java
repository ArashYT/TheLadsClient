package com.thelads.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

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

    @Test void withoutThePropertyNothingIsLocked() {
        Module fps = new ModuleManager().getModule("FPS");
        fps.setEnabled(true);
        assertEquals(true, fps.isEnabled());
    }
}
