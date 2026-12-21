package com.thelads.core;

import com.thelads.core.client.HypixelSafetyManager;
import com.thelads.core.client.bridge.DefaultGameBridge;
import com.thelads.core.client.bridge.LadsGameBridge;
import com.thelads.core.client.gui.DraggableHudScreen;
import com.thelads.core.client.hud.HudGroupLayout;
import com.thelads.core.client.gui.LadsSettingsScreen;
import com.thelads.core.client.gui.MenuLayout;
import com.thelads.core.client.gui.ModuleGroups;
import com.thelads.core.config.*;
import com.thelads.core.config.Module;
import com.google.gson.JsonObject;
import java.io.File;
import java.nio.file.*;
import java.lang.reflect.Field;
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
    private static final List<String> MORE_IDS = List.of("layout:tiles", "layout:list", "layout:drawer", "global-colors", "global-backgrounds", "global-text-shadow",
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
        assertEquals(MenuLayout.DRAWER, MenuLayout.parse("drawer"));
        assertEquals(List.of(MenuLayout.TILES, MenuLayout.LIST, MenuLayout.DRAWER), MenuLayout.OFFERED, "order: Tiles, Quiet List, Live Drawer");
        assertEquals("Live Drawer", MenuLayout.DRAWER.label());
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
            if (layout == MenuLayout.DRAWER) { drawerFits(menu, g, where, size); continue; }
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

    // ---- Live Drawer ----
    private static final class Hud extends com.thelads.core.client.hud.HudElement {
        Hud(String name) { width = 60; height = 20; setModuleName(name); }
        @Override public boolean isEnabled() { return true; }
        @Override public void render(com.thelads.core.client.bridge.LadsGraphics graphics) { graphics.fill(x, y, x + width, y + height, 0xffffffff); }
    }
    private List<com.thelads.core.client.hud.HudElement> hudBefore;
    private final Map<String, int[]> positionsBefore = new HashMap<>();
    private final Map<String, HudSettings.Anchor> anchorsBefore = new HashMap<>();
    private int saves;
    private boolean fpsWas;
    private int hudScaleWas;

    /** Where earlier test classes drew their HUDs: the drawer reads a HUD's box from there, so a left-over FPS would be dragged instead. */
    private static void forgetDrawn(com.thelads.core.client.hud.HudManager hm) {
        try {
            Field f = com.thelads.core.client.hud.HudManager.class.getDeclaredField("lastPlaced"); f.setAccessible(true);
            ((Map<?, ?>) f.get(hm)).clear();
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }
    private void hudFixture() {
        var hm = com.thelads.core.client.hud.HudManager.getInstance();
        forgetDrawn(hm);
        hudScaleWas = HudSettings.getInstance().getHudScale();
        HudSettings.getInstance().setHudScale(0);
        hudBefore = new ArrayList<>(hm.getElements());
        hm.getElements().clear();
        var el = new Hud("FPS"); el.setPosition(300, 100); hm.getElements().add(el);
        positionsBefore.putAll(HudSettings.getInstance().getPositions());
        anchorsBefore.putAll(HudSettings.getInstance().getAnchors());
        HudSettings.getInstance().clearPositions();
        HudSettings.getInstance().setPosition("FPS", 300, 100);
        HudSettings.getInstance().setLocked("FPS", false);
        fpsWas = ModuleManager.getInstance().getModule("FPS").isEnabled();
        ModuleManager.getInstance().getModule("FPS").setEnabled(true);
        saves = 0;
    }
    private void hudRestore() {
        var hm = com.thelads.core.client.hud.HudManager.getInstance();
        hm.releaseHeld();
        HudSettings.getInstance().setHudScale(hudScaleWas);
        if (hudBefore != null) { hm.getElements().clear(); hm.getElements().addAll(hudBefore); hudBefore = null; }
        HudSettings.getInstance().setLocked("FPS", false);
        HudSettings.getInstance().setAnchor("CPS", null);
        ModuleManager.getInstance().getModule("FPS").setEnabled(fpsWas);
        HudSettings.getInstance().clearPositions();
        HudSettings.getInstance().getPositions().putAll(positionsBefore);
        HudSettings.getInstance().getAnchors().putAll(anchorsBefore);
    }
    private static String where(String module) {
        return Arrays.toString(HudSettings.getInstance().getPosition(module)) + "/" + HudSettings.getInstance().getAnchor(module);
    }
    private LadsSettingsScreen drawer(boolean world, ModsMenuTest.Graphics g) {
        MenuLayout.set(MenuLayout.DRAWER);
        var menu = new LadsSettingsScreen();
        menu.setWorldLoaded(() -> world);
        menu.setHudSave(() -> saves++);
        g.render(menu);
        return menu;
    }
    /** Opens a module's settings under its row, found through the search (flat rows, so any module is on screen). */
    private static void openInline(LadsSettingsScreen menu, ModsMenuTest.Graphics g, String module) {
        menu.setSearchQuery(module); g.render(menu);
        click(menu, "detail:" + module, 0); g.render(menu);
    }
    private static boolean overlaps(LadsSettingsScreen.Rect a, LadsSettingsScreen.Rect b) {
        return a.x() < b.x() + b.width() && b.x() < a.x() + a.width() && a.y() < b.y() + b.height() && b.y() < a.y() + a.height();
    }

    private void drawerFits(LadsSettingsScreen menu, ModsMenuTest.Graphics g, String where, int[] size) {
        for (int pass = 0; pass < 3; pass++) {
            if (pass == 0) menu.openModule("page:HUD");
            if (pass == 1) openInline(menu, g, "FPS");
            if (pass == 2) { menu.setSearchQuery(""); g.render(menu); click(menu, "category:" + menu.getCurrentCategory(), 0); g.render(menu); click(menu, "category:Combat", 0); }
            g.render(menu);
            String w = where + " pass " + pass;
            List<String> fixed = new ArrayList<>(), content = new ArrayList<>();
            for (String id : menu.controlIds()) {
                var r = menu.controlBounds(id);
                assertTrue(r.x() >= 0 && r.y() >= 0 && r.x() + r.width() <= size[0] && r.y() + r.height() <= size[1], w + ": " + id + " " + r + " is inside the window");
                assertTrue(r.x() + r.width() <= size[0] / 2 + 100, w + ": " + id + " stays in the drawer, not over the game");
                if (id.startsWith("card:") || id.startsWith("detail:") || id.startsWith("result:")) continue;
                (List.of("search", "close", "hud", "more").contains(id) ? fixed : content).add(id);
            }
            for (String id : List.of("search", "close", "hud", "more")) assertTrue(fixed.contains(id), w + ": " + id + " is drawn");
            List<String> all = new ArrayList<>(fixed); all.addAll(content);
            assertNoOverlap(menu, all, w);
            // The switch sits inside its row, and no two switches overlap.
            List<String> cards = menu.controlIds().stream().filter(id -> id.startsWith("card:")).toList();
            assertNoOverlap(menu, cards, w + " switches");
            for (String id : cards) {
                var sw = menu.controlBounds(id); var row = menu.controlBounds("detail:" + id.substring(5));
                assertTrue(row != null && sw.x() >= row.x() && sw.x() + sw.width() <= row.x() + row.width(), w + ": switch " + id + " is inside its row");
            }
            var rows = menu.controlIds().stream().filter(id -> id.startsWith("detail:")).map(menu::controlBounds).toList();
            for (int i = 0; i < rows.size(); i++) for (int j = i + 1; j < rows.size(); j++) assertFalse(overlaps(rows.get(i), rows.get(j)), w + ": two rows overlap");
        }
        menu.openMore(); g.render(menu);
        for (String id : menu.controlIds()) {
            var r = menu.controlBounds(id);
            assertTrue(r.x() >= 0 && r.y() >= 0 && r.x() + r.width() <= size[0] && r.y() + r.height() <= size[1], where + " More: " + id + " " + r);
        }
    }

    @Test void theLiveDrawerSavesAndRestoresAsALayout() {
        MenuLayout.set(MenuLayout.DRAWER);
        JsonObject json = ConfigManager.toJson();
        assertEquals("drawer", json.get("menuLayout").getAsString());
        MenuLayout.set(MenuLayout.TILES);
        ConfigManager.applyJson(json);
        assertEquals(MenuLayout.DRAWER, MenuLayout.current());
        var menu = new LadsSettingsScreen(); var g = graphics(640, 360);
        menu.openMore(); g.render(menu);
        assertNotNull(menu.controlBounds("layout:drawer"), "More lists the Live Drawer");
        click(menu, "layout:list", 0);
        assertEquals(MenuLayout.LIST, MenuLayout.current());
    }

    @Test void theAccordionOpensOneTabAtATimeAndFoldsOnASecondClick() {
        // Your modules is the open tab: short, so the tab rows under it are on screen whatever other test classes switched on.
        for (Module m : ModuleManager.getInstance().getModules()) { m.setEnabled(false); m.setFavorite(false); }
        var g = graphics(640, 360); var menu = drawer(false, g);
        String open = menu.getCurrentCategory();
        click(menu, "category:" + open, 0); g.render(menu);
        for (String tab : ModuleGroups.TABS) assertNotNull(menu.controlBounds("category:" + tab), "tab row " + tab);
        click(menu, "category:" + open, 0); g.render(menu);
        click(menu, "category:Combat", 0); g.render(menu);
        assertEquals("Combat", menu.getCurrentCategory());
        assertNotEquals(open, "Combat");
        long rows = menu.controlIds().stream().filter(i -> i.startsWith("detail:")).count();
        click(menu, "category:Combat", 0); g.render(menu);
        assertEquals(0, menu.controlIds().stream().filter(i -> i.startsWith("detail:")).count(), "the open tab folds (had " + rows + " rows)");
        click(menu, "category:Combat", 0); g.render(menu);
        assertEquals(rows, menu.controlIds().stream().filter(i -> i.startsWith("detail:")).count(), "and opens again");
    }

    @Test void openingASectionBringsItsModulesIntoView() {
        for (Module m : ModuleManager.getInstance().getModules()) { m.setEnabled(false); m.setFavorite(false); }
        var tall = graphics(640, 3000); var all = drawer(false, tall);
        var g = graphics(640, 160); var menu = drawer(false, g);
        menu.setReducedMotion(true);
        int seen = 0;
        for (String tab : ModuleGroups.TABS) {
            all.openModule("page:" + tab); tall.render(all);
            if (all.controlIds().stream().noneMatch(i -> i.startsWith("detail:"))) continue;
            menu.openModule("page:" + tab);
            for (int i = 0; i < 3; i++) g.render(menu);
            assertNotNull(menu.controlBounds("category:" + tab), tab + ": its row stays on screen");
            assertTrue(menu.controlIds().stream().anyMatch(i -> i.startsWith("detail:")), tab + ": its modules show");
            seen++;
        }
        assertTrue(seen > 3, "sections with modules: " + seen);
    }

    @Test void aModulesSettingsOpenUnderItsRowOneAtATime() {
        var g = graphics(640, 360); var menu = drawer(false, g);
        openInline(menu, g, "FPS");
        assertEquals("FPS", menu.inline().getName());
        assertNotNull(menu.controlBounds("option:Size"), "the Size slider is inline");
        assertNotNull(menu.controlBounds("inline:all"), "All settings is the last row");
        var row = menu.controlBounds("detail:FPS"); var slider = menu.controlBounds("option:Size");
        assertTrue(slider.y() > row.y(), "the settings are under the row");
        menu.setSearchQuery("CPS"); g.render(menu);
        click(menu, "detail:CPS", 0); g.render(menu);
        assertEquals("CPS", menu.inline().getName(), "another row closes the first");
        click(menu, "detail:CPS", 0); g.render(menu);
        assertNull(menu.inline(), "a second click closes it");
        assertFalse(menu.isDetailOpen());
        openInline(menu, g, "FPS"); click(menu, "inline:all", 0); g.render(menu);
        assertTrue(menu.isDetailOpen(), "All settings opens the full page");
    }

    @Test void aChangedSliderAndSwitchLandInTheOption() {
        var g = graphics(640, 360); var menu = drawer(false, g);
        Module fps = ModuleManager.getInstance().getModule("FPS");
        var size = (SliderOption) fps.getOption("Size"); double sizeWas = size.getValue();
        try { size.setValue(size.getMin()); openInline(menu, g, "FPS");
        var track = menu.controlBounds("option:Size");
        menu.mouseClicked(track.x() + track.width() - 5, track.y() + track.height() / 2.0, 0);
        menu.mouseReleased(track.x() + track.width() - 5, track.y() + track.height() / 2.0, 0);
        assertTrue(size.getValue() > size.getMin(), "dragging the inline slider moved the option");
        } finally { size.setValue(sizeWas); }
        Option bool = null; Module owner = fps; menu.setSearchQuery("FPS"); g.render(menu);
        for (Option o : fps.getOptions()) if (o instanceof BoolOption && menu.controlBounds("option:" + o.getName()) != null) { bool = o; break; }
        assertNotNull(bool, "fixture: a module with an on/off option");
        String name = owner.getName(); boolean before = ((BoolOption) bool).get();
        assertNotNull(menu.inline(), "FPS settings still open");
        assertNotNull(menu.controlBounds("option:" + bool.getName()), "the inline switch is drawn for " + name + "/" + bool.getName() + " in " + menu.controlIds());
        click(menu, "option:" + bool.getName(), 0);
        assertEquals(!before, ((BoolOption) bool).get(), "the inline switch flipped " + name + "/" + bool.getName());
        ((BoolOption) bool).set(before);
    }

    @Test void aBlockedModuleGivesNoWorkingInlineSwitchAndTheKeyboardCannotTurnItOn() {
        Module minimap = ModuleManager.getInstance().getModule("Minimap");
        minimap.setEnabled(false);
        bridge.ingame = true; bridge.address = "mc.hypixel.net";
        assertTrue(minimap.isBlockedByServer());
        var g = graphics(640, 360); var menu = drawer(false, g);
        openInline(menu, g, "Minimap");
        assertNotNull(menu.controlBounds("inline:bypass"), "the first inline row is the bypass");
        Map<String, Boolean> bools = new LinkedHashMap<>();
        for (Option o : minimap.getOptions()) if (o instanceof BoolOption b) bools.put(o.getName(), b.get());
        for (var e : bools.entrySet()) if (menu.controlBounds("option:" + e.getKey()) != null) click(menu, "option:" + e.getKey(), 0);
        assertFalse(menu.confirmDialog().isOpen(), "a switch inside does not open anything");
        for (Option o : minimap.getOptions()) if (o instanceof BoolOption b) assertEquals(bools.get(o.getName()), b.get(), o.getName() + " did not move");
        assertFalse(minimap.isEnabled(), "clicking switched nothing on");
        // Keyboard: Tab through the drawer pressing Enter and the arrows; nothing may switch the module on or flip a bool inline.
        for (int i = 0; i < 60 && menu.inline() != null && !menu.isDetailOpen(); i++) {
            menu.keyPressed(258, 0); menu.keyPressed(262, 0); menu.keyPressed(263, 0);
            if (menu.inline() == null || menu.isDetailOpen()) break;
            menu.keyPressed(257, 0);
            if (menu.confirmDialog().isOpen()) menu.keyPressed(256, 0);
            g.render(menu);
            assertFalse(minimap.isEnabled(), "keyboard step " + i + " did not turn the blocked module on");
        }
        for (Option o : minimap.getOptions()) if (o instanceof BoolOption b && !menu.isDetailOpen()) assertEquals(bools.get(o.getName()), b.get(), o.getName() + " not flipped by keys");
        // The red warning still comes from the module's own switch.
        menu.setSearchQuery("Minimap"); g.render(menu);
        if (menu.isDetailOpen()) return;
        click(menu, "card:Minimap", 0);
        assertTrue(menu.confirmDialog().isOpen(), "the red warning opens from the switch");
        assertFalse(minimap.isEnabled());
    }

    @Test void leavingTheDrawerOrOpeningModsDropsTheInlineModule() {
        var g = graphics(640, 360); var menu = drawer(false, g);
        openInline(menu, g, "FPS");
        menu.openMore(); g.render(menu); click(menu, "layout:tiles", 0); g.render(menu);
        assertNull(menu.inline(), "Tiles: nothing stays open inline (layout " + MenuLayout.current() + ", more " + menu.isMoreOpen() + ")");
        MenuLayout.set(MenuLayout.DRAWER); menu = new LadsSettingsScreen(); g.render(menu);
        openInline(menu, g, "FPS"); menu.openMods(); g.render(menu);
        assertNull(menu.inline(), "the Mods view clears it");
    }

    @Test void draggingAHudBesideTheDrawerMovesItAndSavesOnceOnRelease() {
        hudFixture();
        try {
            var g = graphics(640, 360); var menu = drawer(true, g);
            String before = where("FPS");
            assertEquals("", menu.qaHud("press:FPS"));
            assertTrue(com.thelads.core.client.hud.HudManager.getInstance().isHeld("FPS"), "the game leaves the held HUD out while it is dragged");
            for (int i = 0; i < 6; i++) { assertEquals("", menu.qaHud("move:7:5")); g.render(menu); }
            assertEquals(0, saves, "nothing is saved while moving");
            menu.qaHud("release"); g.render(menu);
            assertEquals(1, saves, "saved once, on release");
            assertNotEquals(before, where("FPS"), "the position changed");
            assertFalse(com.thelads.core.client.hud.HudManager.getInstance().isHeld("FPS"), "nothing stays held");
            assertNull(menu.inline(), "a drag does not open the module");
        } finally { hudRestore(); }
    }

    @Test void closingTheMenuInTheMiddleOfADragEndsItCleanly() {
        hudFixture();
        try {
            var g = graphics(640, 360); var menu = drawer(true, g);
            assertEquals("", menu.qaHud("press:FPS")); menu.qaHud("move:20:10"); g.render(menu);
            menu.screenClosed();
            assertFalse(com.thelads.core.client.hud.HudManager.getInstance().isHeld("FPS"));
            assertEquals(1, saves, "the move was saved once");
            menu.qaHud("release");
            assertEquals(1, saves, "and not again");
            // A hold nobody refreshes lapses on its own (screen replaced, world left).
            com.thelads.core.client.hud.HudManager.getInstance().hold(List.of("FPS"));
            try { Thread.sleep(450); } catch (InterruptedException e) { fail(e); }
            assertFalse(com.thelads.core.client.hud.HudManager.getInstance().isHeld("FPS"));
        } finally { hudRestore(); }
    }

    @Test void aLockedHudDoesNotMoveAndAClickWithoutAMoveOpensTheModule() {
        hudFixture();
        try {
            var g = graphics(640, 360); var menu = drawer(true, g);
            HudSettings.getInstance().setLocked("FPS", true);
            String before = where("FPS");
            menu.qaHud("press:FPS"); menu.qaHud("move:30:30"); g.render(menu); menu.qaHud("release"); g.render(menu);
            assertEquals(before, where("FPS"), "locked: it did not move");
            assertEquals(0, saves);
            HudSettings.getInstance().setLocked("FPS", false);
            menu.qaHud("press:FPS"); menu.qaHud("release"); g.render(menu);
            assertEquals(0, saves, "a click without a move saves nothing");
            assertNotNull(menu.inline(), "and opens the module in the drawer");
            assertEquals("FPS", menu.inline().getName());
        } finally { hudRestore(); }
    }

    @Test void theDrawerWinsOverAHudUnderIt() {
        hudFixture();
        try {
            var g = graphics(640, 360); var menu = drawer(true, g);
            HudSettings.getInstance().setPosition("FPS", 0, 100); g.render(menu);
            for (int y = 60; y < 330; y += 3) { menu.mouseClicked(3, y, 0); menu.mouseReleased(3, y, 0); }
            assertFalse(com.thelads.core.client.hud.HudManager.getInstance().isHeld("FPS"), "no drag starts through the drawer");
            assertEquals(0, saves);
            // No world, no dragging at all.
            var idle = drawer(false, g);
            assertNotEquals("", idle.qaHud("press:FPS"));
        } finally { hudRestore(); }
    }

    /** CPS docked right under FPS (anchored to it), as a stack the editor makes. */
    private void dock() {
        var cps = new Hud("CPS"); cps.setPosition(300, 120);
        com.thelads.core.client.hud.HudManager.getInstance().getElements().add(cps);
        HudSettings.getInstance().setPosition("CPS", 300, 120);
        HudSettings.getInstance().setAnchor("CPS", new HudSettings.Anchor(300, 120, "FPS",
            new HudSettings.Axis(0, 0, 0, 60), new HudSettings.Axis(2, 0, 0, 20)));
    }

    @Test void aHudDockedToTheDraggedOneStaysWithItAfterTheDropAsInTheEditor() {
        hudFixture();
        try {
            dock();
            var g = graphics(640, 360);
            // Editor: the same drag, for the saved result to compare.
            var editor = new DraggableHudScreen(() -> {});
            editor.render(g, -1, -1);
            var fb = editor.boundsFor("FPS");
            editor.mouseClicked(editor.screenX(fb.x() + 1), editor.screenY(fb.y() + 1), 0, 0);
            editor.mouseDragged(editor.screenX(fb.x() + 1 + 40), editor.screenY(fb.y() + 1 + 25), 0);
            editor.render(g, -1, -1);
            editor.mouseReleased(editor.screenX(fb.x() + 1 + 40), editor.screenY(fb.y() + 1 + 25), 0, 0);
            editor.render(g, -1, -1);
            String editorFps = where("FPS"), editorCps = where("CPS");
            var editorCpsBox = editor.boundsFor("CPS");
            // Reset and do it through the drawer.
            for (var el : com.thelads.core.client.hud.HudManager.getInstance().getElements()) {
                boolean f = "FPS".equals(el.getModuleName()); int y = f ? 100 : 120;
                el.setPosition(300, y); HudSettings.getInstance().setPosition(el.getModuleName(), 300, y);
            }
            HudSettings.getInstance().setAnchor("FPS", null);
            HudSettings.getInstance().setAnchor("CPS", new HudSettings.Anchor(300, 120, "FPS",
                new HudSettings.Axis(0, 0, 0, 60), new HudSettings.Axis(2, 0, 0, 20)));
            var menu = drawer(true, g);
            assertEquals("", menu.qaHud("press:FPS"));
            HudGroupLayout.Rect last = null;
            for (int i = 0; i < 5; i++) { assertEquals("", menu.qaHud("move:8:5")); g.render(menu); last = menu.hudOverlay().boundsFor("CPS"); }
            assertNotNull(last);
            var fpsNow = menu.hudOverlay().boundsFor("FPS");
            assertEquals(fpsNow.bottom(), last.y(), "the follower is docked under the dragged HUD during the drag");
            menu.qaHud("release"); g.render(menu);
            var after = menu.hudOverlay().boundsFor("CPS");
            assertEquals(last.x(), after.x(), "dropped where it showed (x)");
            assertEquals(last.y(), after.y(), "dropped where it showed (y)");
            assertEquals("FPS", HudSettings.getInstance().getAnchor("CPS").to(), "still anchored to the dragged HUD");
            assertEquals(editorFps, where("FPS"), "the same saved place as the editor");
            assertEquals(editorCps, where("CPS"), "the follower saved like the editor's");
        } finally { hudRestore(); }
    }

    @Test void noOutlineForAHudFullyUnderTheDrawerAndNoneForTheOpenModuleWhileSearching() {
        hudFixture();
        try {
            var g = graphics(640, 360);
            var menu = drawer(true, g);
            HudSettings.getInstance().setPosition("FPS", 10, 100); com.thelads.core.client.hud.HudManager.getInstance().getElements().get(0).setPosition(10, 100);
            assertEquals("", menu.qaHud("inline:FPS")); g.render(menu);
            assertFalse(g.drawCalls.stream().anyMatch(c -> c.startsWith("text:Drag to move")), "box fully under the drawer: no label");
            HudSettings.getInstance().setPosition("FPS", 180, 100); com.thelads.core.client.hud.HudManager.getInstance().getElements().get(0).setPosition(180, 100);
            g.render(menu);
            assertTrue(g.drawCalls.stream().anyMatch(c -> c.startsWith("text:Drag to move")), "box partly out of the drawer: outline and label");
            HudSettings.getInstance().setPosition("FPS", 300, 100); com.thelads.core.client.hud.HudManager.getInstance().getElements().get(0).setPosition(300, 100);
            g.render(menu);
            assertTrue(g.drawCalls.stream().anyMatch(c -> c.startsWith("text:Drag to move")), "open module out in the game: outline");
            menu.setSearchQuery("zzz"); g.render(menu);
            assertFalse(g.drawCalls.stream().anyMatch(c -> c.startsWith("text:Drag to move")), "no open-module outline while the search has text");
        } finally { hudRestore(); }
    }

    private static void assertNoOverlap(LadsSettingsScreen menu, List<String> ids, String where) {
        for (int i = 0; i < ids.size(); i++) for (int j = i + 1; j < ids.size(); j++) {
            var a = menu.controlBounds(ids.get(i)); var b = menu.controlBounds(ids.get(j));
            boolean overlap = a.x() < b.x() + b.width() && b.x() < a.x() + a.width() && a.y() < b.y() + b.height() && b.y() < a.y() + a.height();
            assertFalse(overlap, where + ": " + ids.get(i) + " " + a + " overlaps " + ids.get(j) + " " + b);
        }
    }
}
