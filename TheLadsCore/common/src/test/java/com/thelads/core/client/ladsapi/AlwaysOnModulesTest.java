package com.thelads.core.client.ladsapi;

import static org.junit.jupiter.api.Assertions.*;

import com.thelads.core.client.gui.ModuleGroups;
import com.thelads.core.config.Module;
import com.thelads.core.config.ModuleManager;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class AlwaysOnModulesTest {
    private static final List<String> NAMES = List.of("BorderlessFullscreen", "Clumps", "Instant Hotbar", "Crash Catcher", "Draggable Server List",
        "Input Optimizer", "Mace Optimizer", "Pearl Optimizer", "Sword Optimizer", "Particle Core", "Rentities", "ResourcePacks", "DisableNarrator", "Bed Wars Height Limit");

    @AfterEach void clear() { ServerPolicy.set(null); }

    private static Module module(String name) {
        for (Module m : ModuleManager.getInstance().getModules()) if (m.getName().equals(name)) return m;
        return null;
    }

    @Test void theyStayOnAndHiddenWhateverIsSaved() {
        for (String name : NAMES) {
            Module m = module(name);
            assertNotNull(m, name);
            assertTrue(m.isAlwaysOn(), name);
            assertTrue(ModuleManager.getInstance().isHiddenModule(name), name);
            m.setEnabled(false);
            assertTrue(m.isEnabled(), name + " was switched off");
        }
    }

    @Test void aServerRuleStillTurnsThemOff() {
        Map<String, ModuleState> blocked = new HashMap<>();
        for (String name : NAMES) blocked.put(name, ModuleState.BLOCK);
        ServerPolicy.set(new ServerPolicy("Test", ModuleState.INHERIT, blocked, null, 0, ""));
        for (String name : NAMES) {
            Module m = module(name);
            assertTrue(m.isBlockedByServer(), name);
            assertFalse(m.isEnabled(), name + " ignored the server rule");
        }
        ServerPolicy.set(null);
        for (String name : NAMES) assertTrue(module(name).isEnabled(), name + " did not come back");
    }

    @Test void blockToolsShareOneRowAndStayApartAsModules() {
        ModuleGroups.Bundle bundle = ModuleGroups.bundleOf("BlockInfo");
        assertNotNull(bundle);
        assertEquals(List.of("BlockInfo", "BlockAbove", "BlockCounter", "Light Overlay"), bundle.members());
        for (String name : bundle.members()) {
            assertNotNull(module(name), name);
            assertFalse(module(name).isAlwaysOn(), name);
            assertFalse(ModuleManager.getInstance().isHiddenModule(name), name);
        }
    }
}
