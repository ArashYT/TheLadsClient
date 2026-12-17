package com.thelads.core.client.gui;

import static org.junit.jupiter.api.Assertions.*;

import com.thelads.core.client.bridge.IconAtlas;
import com.thelads.core.config.Module;
import com.thelads.core.config.ModuleManager;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ModuleIconsTest {
    /** A new module needs a line in tools/icons/modules.txt and a cell in modules.png; the how-to is at the top of that file. */
    @Test void everyListedModuleHasItsOwnIcon() {
        List<String> missing = new ArrayList<>();
        for (Module module : ModuleManager.getInstance().getModules())
            if (!ModuleManager.getInstance().isHiddenModule(module.getName()) && !IconAtlas.has("module:" + module.getName())) missing.add(module.getName());
        assertEquals(List.of(), missing);
    }

    /** Saved as "SkinLayers"; players know it, and look for it, as 3D Skin Layers. */
    @Test void skinLayersIsListedAndFoundAs3dSkinLayers() {
        assertEquals("3D Skin Layers", ModuleGroups.label("SkinLayers"));
        com.thelads.core.config.ModuleSupport.registerBuiltIn("SkinLayers");
        var menu = new LadsSettingsScreen(); menu.setSearchQuery("3D Skin");
        assertTrue(menu.getFilteredModules().stream().anyMatch(m -> m.getName().equals("SkinLayers")));
    }
}
