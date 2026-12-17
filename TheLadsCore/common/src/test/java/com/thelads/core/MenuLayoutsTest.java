package com.thelads.core;

import com.thelads.core.client.HypixelSafetyManager;
import com.thelads.core.client.bridge.DefaultGameBridge;
import com.thelads.core.client.bridge.LadsGameBridge;
import com.thelads.core.client.gui.LadsSettingsScreen;
import com.thelads.core.client.gui.MenuLayout;
import com.thelads.core.client.gui.ModuleGroups;
import com.thelads.core.config.*;
import com.thelads.core.config.Module;
import com.google.gson.JsonObject;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

/** The switchable modules-menu layouts (Tiles default, Quiet List), the eight tabs and the More popup. */
class MenuLayoutsTest {
    @TempDir Path temporary;
    private ModsMenuTest.OwnershipFixture ownership;
    private final Map<Module, boolean[]> was = new LinkedHashMap<>();
    private LadsGameBridge previousBridge;
    private Bridge bridge;

    private static final class Bridge extends DefaultGameBridge {
        volatile boolean ingame;
        volatile String address = "Singleplayer";
        @Override public boolean isIngame() { return ingame; }
        @Override public String getServerAddress() { return address; }
    }

    private static final List<String> BUILT_IN = List.of("FPS", "Coordinates", "CPS", "Keystrokes", "PingHUD", "Memory", "ArmorHUD", "Speed", "Day", "Time",
        "XP", "Potion Effects", "Direction", "Biome", "Health", "Hunger", "Minimap", "Zoom", "Fullbright", "Hit Color", "Damage Tint", "Damage Tilt");
    /** Every id the old header and side bar had, now in More (lads-network only shows when the network button is on). */
    private static final List<String> MORE_IDS = List.of("layout:tiles", "layout:list", "global-colors", "global-backgrounds", "global-text-shadow",
        "global-hud-fps", "cat-hud-scale", "installed-mods", "packs", "video", "client-import", "show-all", "favorites");

    @BeforeEach void isolate() throws Exception {
        ConfigManager.setTestConfigFile(temporary.resolve("config.json").toFile());
        ownership = new ModsMenuTest.OwnershipFixture();
        for (Module m : ModuleManager.getInstance().getModules()) {
            was.put(m, new boolean[] {m.isEnabled(), m.isFavorite()});
            ModuleSupport.registerUnavailable(m.getName(), "Test fixture has no integration");
        }
        ModuleSupport.registerBuiltIn(BUILT_IN.toArray(String[]::new));
        previousBridge = LadsGameBridge.get();
        bridge = new Bridge();
        LadsGameBridge.set(bridge);
        HypixelSafetyManager.qaOverride = false;
        HypixelSafetyManager.qaAddress = null;
        HypixelSafetyManager.setBypassFile(new File(temporary.toFile(), "server_bypasses.json"));
        MenuLayout.set(MenuLayout.TILES);
    }

    @AfterEach void restore() throws Exception {
        HypixelSafetyManager.setBypassFile(null);
        LadsGameBridge.set(previousBridge);
        was.forEach((m, s) -> { m.setEnabled(s[0]); m.setFavorite(s[1]); });
        ownership.close();
        MenuLayout.set(MenuLayout.TILES);
        ConfigManager.setTestConfigFile(null);
    }

    private static ModsMenuTest.Graphics graphics(int w, int h) { var g = new ModsMenuTest.Graphics(); g.width = w; g.height = h; return g; }

    private static void click(LadsSettingsScreen menu, String id, int button) {
        var r = menu.controlBounds(id); assertNotNull(r, "missing control " + id + " in " + menu.controlIds());
        menu.mouseClicked(r.x() + r.width() / 2.0, r.y() + r.height() / 2.0, button);
    }

    @Test void tilesIsTheDefaultAndTheLayoutSavesAtTopLevel() {
        assertEquals(MenuLayout.TILES, MenuLayout.parse(null));
        assertEquals(MenuLayout.TILES, MenuLayout.parse("bogus"));
        assertEquals(MenuLayout.TILES, MenuLayout.parse("drawer"), "the live drawer is not offered yet");
        assertEquals(MenuLayout.LIST, MenuLayout.parse(" List "));
        assertEquals(MenuLayout.TILES, MenuLayout.current());

        MenuLayout.set(MenuLayout.LIST);
        JsonObject json = ConfigManager.toJson();
        assertEquals("list", json.get("menuLayout").getAsString());
        if (json.has("hud") && json.get("hud").isJsonObject()) assertFalse(json.getAsJsonObject("hud").has("menuLayout"), "not in the shared HUD block");
        MenuLayout.set(MenuLayout.TILES);
        ConfigManager.applyJson(json);
        assertEquals(MenuLayout.LIST, MenuLayout.current(), "loads back");

        json.addProperty("menuLayout", "sideways");
        ConfigManager.applyJson(json);
        assertEquals(MenuLayout.TILES, MenuLayout.current(), "a bad value opens Tiles");

        MenuLayout.set(MenuLayout.LIST);
        json.remove("menuLayout");
        ConfigManager.applyJson(json);
        assertEquals(MenuLayout.LIST, MenuLayout.current(), "a profile without the key keeps the current layout");
    }

    @Test void everyModuleIsInExactlyOneTabBesidesYours() {
        var menu = new LadsSettingsScreen(); var g = graphics(640, 360);
        menu.openModule("page:All"); g.render(menu);
        Set<String> all = new TreeSet<>(menu.visibleModuleNames());
        assertFalse(all.isEmpty());
        Map<String, String> home = new TreeMap<>();
        for (String tab : ModuleGroups.TABS) {
            if (tab.equals(ModuleGroups.YOURS)) continue;
            menu.openModule("page:" + tab); g.render(menu);
            assertEquals(tab, menu.getCurrentCategory());
            for (String name : menu.visibleModuleNames()) assertNull(home.put(name, tab), name + " is in two tabs");
        }
        assertEquals(all, home.keySet(), "every module has a tab");
        // Old category names still open their new tab (QA scripts and links use them).
        menu.openModule("page:Visuals"); assertEquals("World", menu.getCurrentCategory());
        menu.openModule("page:Hypixel"); assertEquals("Game", menu.getCurrentCategory());
        menu.openModule("page:Camera & Input"); assertEquals("Controls", menu.getCurrentCategory());
    }

    @Test void yoursShowsWhatIsOnWithFavoritesFirst() {
        for (Module m : ModuleManager.getInstance().getModules()) { m.setFavorite(false); m.setEnabled(false); }
        var menu = new LadsSettingsScreen(); var g = graphics(640, 360); g.render(menu);
        assertEquals(ModuleGroups.YOURS, menu.getCurrentCategory());
        assertTrue(g.drawCalls.stream().anyMatch(s -> s.contains("Nothing on yet")), "empty Yours says so");
        assertNotNull(menu.controlBounds("card:FPS"), "and offers popular modules");
        ModuleManager.getInstance().getModule("Speed").setEnabled(true);
        ModuleManager.getInstance().getModule("Memory").setFavorite(true);
        menu.refreshCatalog(); g.render(menu);
        assertEquals("Memory", menu.visibleModuleNames().get(0), "favorites first");
        assertTrue(menu.visibleModuleNames().contains("Speed"));
        assertFalse(menu.visibleModuleNames().contains("FPS"));
    }

    @Test void tilesLeftClickTogglesAndRightClickOpensSettings() {
        Module fps = ModuleManager.getInstance().getModule("FPS"); fps.setEnabled(false);
        var menu = new LadsSettingsScreen(); var g = graphics(640, 360);
        menu.openModule("page:HUD"); g.render(menu);
        click(menu, "card:FPS", 0);
        assertTrue(fps.isEnabled(), "left click switches it on");
        g.render(menu); click(menu, "card:FPS", 0);
        assertFalse(fps.isEnabled(), "and off again");
        g.render(menu); click(menu, "card:FPS", 1);
        assertFalse(fps.isEnabled(), "right click does not switch");
        g.render(menu);
        assertNotNull(menu.controlBounds("back"), "right click opens the settings page");
        assertNotNull(menu.controlBounds("favorite:FPS"), "the star is on the settings page");
        assertTrue(menu.controlBounds("back") != null && g.drawCalls.stream().anyMatch(s -> s.contains("FPS")));
    }

    @Test void listSwitchTogglesAndTheRestOfTheRowOpensSettings() {
        MenuLayout.set(MenuLayout.LIST);
        Module fps = ModuleManager.getInstance().getModule("FPS"); fps.setEnabled(false);
        var menu = new LadsSettingsScreen(); var g = graphics(640, 360);
        menu.openModule("page:HUD"); g.render(menu);
        var sw = menu.controlBounds("card:FPS");
        var row = menu.controlBounds("detail:FPS");
        assertNotNull(sw); assertNotNull(row);
        assertTrue(sw.width() < row.width(), "the switch is a small part of the row");
        click(menu, "card:FPS", 0);
        assertTrue(fps.isEnabled(), "the switch toggles");
        assertNull(menu.controlBounds("back"));
        g.render(menu);
        row = menu.controlBounds("detail:FPS");
        menu.mouseClicked(row.x() + 6, row.y() + row.height() / 2.0, 0);
        assertTrue(fps.isEnabled(), "the row does not toggle");
        g.render(menu);
        assertNotNull(menu.controlBounds("back"), "the row opens the settings page");
    }

    @Test void aServerBlockedModuleOpensTheRedWarningAndStaysOffInBothLayouts() {
        Module minimap = ModuleManager.getInstance().getModule("Minimap");
        minimap.setEnabled(false);
        bridge.ingame = true;
        bridge.address = "mc.hypixel.net";
        assertTrue(minimap.isBlockedByServer(), "fixture: Hypixel bans Minimap");
        for (MenuLayout layout : MenuLayout.OFFERED) {
            MenuLayout.set(layout);
            var menu = new LadsSettingsScreen(); var g = graphics(640, 360);
            menu.setSearchQuery("Minimap"); g.render(menu);
            click(menu, "card:Minimap", 0);
            assertTrue(menu.confirmDialog().isOpen(), layout + ": the red use-at-your-own-risk warning opens");
            assertFalse(minimap.isEnabled(), layout + ": nothing switched on before confirming");
            assertTrue(menu.keyPressed(256, 0)); // Esc cancels
            assertFalse(menu.confirmDialog().isOpen());
            bridge.address = "Singleplayer";
            assertFalse(minimap.isEnabled(), layout + ": not silently switched on behind the warning");
            bridge.address = "mc.hypixel.net";
        }
    }

    @Test void everyOldButtonIsReachableThroughMoreAndTheLayoutSwitchSaves() {
        var menu = new LadsSettingsScreen();
        int[] overlaysWithCredit = {0};
        var g = new ModsMenuTest.Graphics() {
            int depth;
            @Override public void overlay(Runnable draw) { depth++; try { draw.run(); } finally { depth--; } }
            @Override public void drawText(String text, int x, int y, int color) {
                super.drawText(text, x, y, color);
                if (depth > 0 && text != null && text.contains("Flaticon")) overlaysWithCredit[0]++;
            }
        };
        g.width = 640; g.height = 360;
        g.render(menu);
        for (String id : MORE_IDS) assertNull(menu.controlBounds(id), id + " is not on the main screen any more");
        click(menu, "more", 0); g.render(menu);
        assertTrue(menu.isMoreOpen());
        assertTrue(overlaysWithCredit[0] > 0, "More renders inside LadsGraphics.overlay so 1.20.1 depth-tested text does not bleed through");
        for (String id : MORE_IDS) assertNotNull(menu.controlBounds(id), id + " is in More");
        assertTrue(g.drawCalls.stream().anyMatch(s -> s.contains("Flaticon")), "the icon credit is readable in More");
        assertNull(menu.controlBounds("card:FPS"), "the menu underneath does not take clicks");
        click(menu, "layout:list", 0);
        assertEquals(MenuLayout.LIST, MenuLayout.current());
        assertFalse(menu.isMoreOpen());
        assertTrue(Files.exists(temporary.resolve("config.json")), "the switch saves");
        g.render(menu); click(menu, "more", 0); g.render(menu);
        click(menu, "installed-mods", 0);
        assertTrue(menu.isModsViewOpen(), "Installed mods opens from More");
        menu = new LadsSettingsScreen(); g.render(menu); menu.openMore(); g.render(menu);
        click(menu, "client-import", 0);
        assertTrue(menu.isClientImportOpen(), "Import from client opens from More");
        menu = new LadsSettingsScreen(); g.render(menu); menu.openMore(); g.render(menu);
        assertTrue(menu.keyPressed(256, 0)); assertFalse(menu.isMoreOpen(), "Esc closes More");
    }

    @Test void nothingOverlapsOrLeavesTheScreenFromTinyToLarge() {
        int[][] sizes = {{320, 240}, {427, 240}, {640, 360}, {960, 540}};
        for (MenuLayout layout : MenuLayout.OFFERED) for (int[] size : sizes) {
            MenuLayout.set(layout);
            String where = layout + " " + size[0] + "x" + size[1];
            var menu = new LadsSettingsScreen(); var g = graphics(size[0], size[1]);
            menu.openModule("page:HUD"); g.render(menu);
            List<String> chrome = new ArrayList<>();
            for (String id : menu.controlIds()) {
                var r = menu.controlBounds(id);
                boolean content = id.startsWith("card:") || id.startsWith("detail:") || id.startsWith("result:");
                assertTrue(r.x() >= 0 && r.x() + r.width() <= size[0], where + ": " + id + " " + r + " is inside the screen's width");
                if (content) continue;
                assertTrue(r.y() >= 0 && r.y() + r.height() <= size[1], where + ": " + id + " " + r + " is inside the screen");
                chrome.add(id);
            }
            for (String id : List.of("search", "close", "hud", "more")) assertTrue(chrome.contains(id), where + ": " + id + " is drawn");
            for (String tab : ModuleGroups.TABS) assertTrue(chrome.contains("category:" + tab), where + ": tab " + tab + " is drawn");
            assertNoOverlap(menu, chrome, where);
            menu.openMore(); g.render(menu);
            List<String> items = new ArrayList<>(menu.controlIds());
            items.removeAll(List.of("more-panel", "more-close"));
            var panel = menu.controlBounds("more-panel");
            for (String id : items) {
                var r = menu.controlBounds(id);
                assertTrue(r.x() >= panel.x() && r.y() >= panel.y() && r.x() + r.width() <= panel.x() + panel.width() && r.y() + r.height() <= panel.y() + panel.height(),
                    where + " More: " + id + " " + r + " is inside the panel " + panel);
            }
            assertTrue(panel.x() >= 0 && panel.y() >= 0 && panel.x() + panel.width() <= size[0] && panel.y() + panel.height() <= size[1], where + ": More fits " + panel);
            assertNoOverlap(menu, items, where + " More");
        }
    }

    private static void assertNoOverlap(LadsSettingsScreen menu, List<String> ids, String where) {
        for (int i = 0; i < ids.size(); i++) for (int j = i + 1; j < ids.size(); j++) {
            var a = menu.controlBounds(ids.get(i)); var b = menu.controlBounds(ids.get(j));
            boolean overlap = a.x() < b.x() + b.width() && b.x() < a.x() + a.width() && a.y() < b.y() + b.height() && b.y() < a.y() + a.height();
            assertFalse(overlap, where + ": " + ids.get(i) + " " + a + " overlaps " + ids.get(j) + " " + b);
        }
    }
}
