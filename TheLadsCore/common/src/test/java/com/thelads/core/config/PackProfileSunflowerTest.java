package com.thelads.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.thelads.core.client.SystemChatColors;
import com.thelads.core.client.SystemChatColors.Part;
import com.thelads.core.modules.HudModule;
import com.thelads.core.modules.RaisedModule;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The Sunflower MC pack's look: coordinates under the minimap, purple shadowed HUD at 60, raised hotbar, purple chat accents. */
class PackProfileSunflowerTest {
    @AfterEach void off() { PackProfile.setForTest(""); }

    @Test void anInstallWithTheEarlierDefaultsGetsTheNewLookAndKeepsItsHotbarAfterwards(@TempDir Path dir) throws Exception {
        PackProfile.setForTest("arash-ryleigh");
        Path config = dir.resolve("thelads_config.json");
        Files.writeString(config, "{\"modules\":{\"FPS\":{\"useGlobalColor\":false,\"customColor\":-1},"
            + "\"Scoreboard\":{\"enabled\":false,\"options\":{\"Background\":1,\"Text Shadow\":false}},\"VerticalBobbing\":{\"enabled\":false}},"
            + "\"hud\":{\"textShadow\":false,\"hudFpsCapEnabled\":false,\"hudFpsLimit\":240}}");
        for (String marker : new String[] {PackProfile.DEFAULTS_MARKER, PackProfile.ANIMATIONS_MARKER, PackProfile.KILL_BANNER_VOLUME_MARKER})
            Files.writeString(dir.resolve(marker), "applied\n");
        ConfigManager.setTestConfigFile(config.toFile());
        ModuleManager modules = ModuleManager.getInstance();
        HudSettings hud = HudSettings.getInstance();
        try {
            SliderOption hotbar = (SliderOption) modules.getModule(RaisedModule.NAME).getOption("Hotbar");
            ConfigManager.load();
            assertEquals(10.0, hotbar.getValue());
            assertTrue(modules.getModule(RaisedModule.NAME).isEnabledSetting());
            assertTrue(Files.exists(dir.resolve(PackProfile.RAISED_MARKER)));

            Module sidebar = modules.getModule("Scoreboard");
            assertTrue(PackProfile.allows("Scoreboard") && PackProfile.allows("VerticalBobbing"));
            assertTrue(sidebar.isEnabledSetting());
            assertEquals("Off", ((DropdownOption) sidebar.getOption("Background")).getValue());
            assertTrue(((BoolOption) sidebar.getOption("Text Shadow")).get());
            assertTrue(modules.getModule("VerticalBobbing").isEnabledSetting());
            assertTrue(Files.exists(dir.resolve(PackProfile.SIDEBAR_BOB_MARKER)));

            assertEquals(PackProfile.PURPLE, hud.getGlobalColor());
            assertTrue(hud.isTextShadow());
            assertTrue(hud.isHudFpsCapEnabled());
            assertEquals(60, hud.getHudFpsLimit());
            for (Module module : modules.getModules())
                if (module instanceof HudModule element) assertTrue(element.isUseGlobalColor(), module.getName());

            Module coordinates = modules.getModule("Coordinates");
            assertTrue(coordinates.isEnabledSetting());
            assertTrue(((BoolOption) coordinates.getOption("Show Biome")).get());
            assertTrue(((BoolOption) coordinates.getOption("Show Direction")).get());
            assertEquals("FPS", hud.getAnchor("Coordinates").to());

            hotbar.setValue(4); // the player's own change sticks
            ConfigManager.save();
            ConfigManager.load();
            assertEquals(4.0, hotbar.getValue());
        } finally {
            ConfigManager.setTestConfigFile(null);
            modules.resetToDefaults();
            hud.resetToDefaults();
        }
    }

    @Test void chatIsWhiteWithPurpleVariablesAndRedStaysRed() {
        int green = 0x55FF55, yellow = 0xFFFF55, grey = 0xAAAAAA, red = 0xFF5555, purple = SystemChatColors.PURPLE;
        assertEquals(SystemChatColors.WHITE, SystemChatColors.color(null, Part.ROOT));
        assertEquals(SystemChatColors.WHITE, SystemChatColors.color(yellow, Part.ROOT));
        assertEquals(purple, SystemChatColors.color(null, Part.VARIABLE));
        assertEquals(purple, SystemChatColors.color(green, Part.VARIABLE));
        assertEquals(purple, SystemChatColors.color(green, Part.TEXT));
        assertNull(SystemChatColors.color(null, Part.TEXT));
        assertNull(SystemChatColors.color(grey, Part.TEXT));
        for (Part part : Part.values()) assertEquals(red, SystemChatColors.color(red, part));
        assertTrue(SystemChatColors.rewrites("commands.gamemode.success.self"));
        assertTrue(SystemChatColors.rewrites("chat.type.advancement.task"));
        assertTrue(SystemChatColors.rewrites("%1$s has made the advancement %2$s%3$s%4$s"));
        for (String key : new String[] {"chat.type.text", "chat.type.emote", "chat.type.announcement", "chat.type.team.text",
                "commands.message.display.incoming"})
            assertFalse(SystemChatColors.rewrites(key), key);
    }
}
