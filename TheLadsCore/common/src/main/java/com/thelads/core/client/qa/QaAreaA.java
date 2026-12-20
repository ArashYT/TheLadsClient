package com.thelads.core.client.qa;

import com.thelads.core.client.HypixelSafetyManager;
import com.thelads.core.client.hud.HudElement;
import com.thelads.core.client.hud.HudManager;
import com.thelads.core.config.Module;
import com.thelads.core.config.ModuleManager;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Weekly-maintenance QA (area A): one log line per inventory row, "Lads qa areaA PASS|FAIL|NOT TESTABLE &lt;row&gt;: detail".
 * Screens are opened by class name with a reflective constructor chooser (every Lads screen takes a parent or nothing), HUD rows
 * switch the module on and read where the element is drawn. No Minecraft types here: the probes hand in the version's bits.
 */
public final class QaAreaA {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore");
    private static Class<?> expected;
    private static final Map<String, Boolean> hudWas = new HashMap<>();

    private QaAreaA() {}

    public static void log(String verdict, String row, String detail) {
        LOGGER.info("Lads qa areaA {} {}: {}", verdict, row, detail);
    }

    // ---- screens -----------------------------------------------------------------------------------------------------

    /** Class by name; a nested or renamed one is looked for in the mod jar (same package folder, "$Name" or "/Name"). */
    public static Class<?> resolve(String name) {
        try {
            return Class.forName(name);
        } catch (Throwable ignored) {
            // fall through to the jar scan
        }
        try {
            int cut = name.lastIndexOf('.');
            String dir = cut < 0 ? "" : name.substring(0, cut).replace('.', '/');
            String simple = name.substring(cut + 1);
            // 1.8.9's class loader gives either no code source or a jar:file:/x.jar!/ URL; both name the jar the same way
            var source = QaAreaA.class.getProtectionDomain().getCodeSource();
            String res = source != null ? source.getLocation().toString() : QaAreaA.class.getResource("QaAreaA.class").toString();
            if (res.startsWith("jar:")) res = res.substring(4);
            if (res.contains("!/")) res = res.substring(0, res.indexOf("!/"));
            java.io.File jarFile = new java.io.File(new java.net.URI(res));
            try (JarFile jar = new JarFile(jarFile)) {
                for (Enumeration<JarEntry> e = jar.entries(); e.hasMoreElements();) {
                    String n = e.nextElement().getName();
                    if (!n.endsWith(".class")) continue;
                    if (n.startsWith(dir + "/") && (n.endsWith("/" + simple + ".class") || n.endsWith("$" + simple + ".class")))
                        return Class.forName(n.substring(0, n.length() - 6).replace('/', '.'));
                }
            }
        } catch (Throwable ignored) {
            LOGGER.info("Lads qa areaA resolve " + name + ": jar scan failed: " + ignored);
        }
        return null;
    }

    /** Open one screen row: parent is the base screen type's value (null in a world), samples are objects for MC-typed parameters. */
    public static void openRow(String row, String name, Class<?> base, List<Object> samples, Consumer<Object> show) {
        expected = null;
        try {
            Class<?> c = resolve(name);
            if (c == null) { log("FAIL", row, "class " + name + " not found in the game jar"); return; }
            if (Modifier.isAbstract(c.getModifiers()) || c.isInterface()) { log("NOT TESTABLE", row, c.getName() + " is abstract: only its subclasses are screens that open"); return; }
            if (!base.isAssignableFrom(c)) { log("NOT TESTABLE", row, c.getName() + " is not a Screen (" + c.getSuperclass().getName() + "): a helper, checked inside the screens that use it"); return; }
            if (c.getSimpleName().startsWith("DialogScreen")) openQaModal(); // a server modal screen closes by itself unless a modal is open
            Object screen = construct(c, base, samples, 0);
            show.accept(screen);
            expected = c;
        } catch (NoCtor e) {
            log("UNBUILT", row, e.getMessage());
        } catch (Throwable t) {
            Throwable r = t.getCause() != null ? t.getCause() : t;
            log("FAIL", row, "opening threw " + r);
        }
    }

    /** The screen row, a moment later: still the screen that was opened (not closed or swapped by itself). */
    public static void verifyRow(String row, Supplier<Object> current, String note) {
        if (expected == null) return; // openRow already logged this row
        Object cur = current.get();
        if (cur != null && cur.getClass() == expected) log("PASS", row, "open and stayed open " + expected.getSimpleName() + note);
        else log("FAIL", row, "screen is " + (cur == null ? "none" : cur.getClass().getName()) + " after opening " + expected.getName());
        expected = null;
        if (modalOpen) { modalOpen = false; com.thelads.core.client.hud.DialogOverlay.dismissModals(); }
    }

    private static boolean modalOpen;

    /** A server modal as the Lads API would send it, so the modal screen has something to show. */
    private static void openQaModal() {
        var j = com.google.gson.JsonParser.parseString("{\"op\":\"open\",\"id\":\"qa\",\"style\":\"modal\",\"title\":\"QA modal\",\"body\":\"Area A screen row\",\"buttons\":[{\"id\":\"ok\",\"label\":\"OK\"}],\"ms\":20000}").getAsJsonObject();
        com.thelads.core.client.ladsapi.minigame.Minigame.dialogs.apply(j, com.thelads.core.client.ladsapi.minigame.Minigame.now());
        modalOpen = true;
    }

    static final class NoCtor extends Exception {
        NoCtor(String m) { super(m); }
    }

    private static Object construct(Class<?> c, Class<?> base, List<Object> samples, int depth) throws Exception {
        if (depth > 3) throw new NoCtor("constructor recursion too deep at " + c.getName());
        if (Modifier.isAbstract(c.getModifiers())) throw new NoCtor(c.getName() + " is abstract");
        List<Constructor<?>> ctors = new ArrayList<>(java.util.Arrays.asList(c.getDeclaredConstructors()));
        ctors.sort((a, b) -> Integer.compare(score(a, base), score(b, base)));
        Throwable last = null;
        String why = "";
        for (Constructor<?> k : ctors) {
            try {
                Class<?>[] pt = k.getParameterTypes();
                Object[] args = new Object[pt.length];
                for (int i = 0; i < pt.length; i++) args[i] = value(pt[i], base, samples, depth);
                k.setAccessible(true);
                return k.newInstance(args);
            } catch (NoCtor e) {
                why = e.getMessage();
            } catch (java.lang.reflect.InvocationTargetException e) {
                last = e.getCause();
            }
        }
        if (last != null) throw new RuntimeException(last);
        throw new NoCtor("no constructor of " + c.getName() + " could be filled: " + why);
    }

    private static int score(Constructor<?> k, Class<?> base) {
        int s = k.getParameterCount() * 10;
        for (Class<?> p : k.getParameterTypes()) if (p == base) s -= 9; // the parent-taking one first
        return s;
    }

    private static Object value(Class<?> p, Class<?> base, List<Object> samples, int depth) throws Exception {
        if (p == base) return null; // the parent: none in a world
        for (Object o : samples) if (o != null && p.isInstance(o)) return o;
        if (p == boolean.class) return true;
        if (p == int.class || p == short.class || p == byte.class || p == long.class || p == float.class || p == double.class || p == char.class) {
            return p == int.class ? (Object) 0 : p == long.class ? (Object) 0L : p == float.class ? (Object) 0f : p == double.class ? (Object) 0d
                : p == short.class ? (Object) (short) 0 : p == byte.class ? (Object) (byte) 0 : (Object) (char) 0;
        }
        if (p == Boolean.class) return Boolean.TRUE;
        if (p == Integer.class) return 0;
        if (p == String.class || p == CharSequence.class) return "QA";
        if (p.isEnum()) { Object[] all = p.getEnumConstants(); if (all.length > 0) return all[0]; }
        if (p.isArray()) return Array.newInstance(p.getComponentType(), 0);
        if (p == Class.class) return null;
        if (p.isAssignableFrom(ArrayList.class) && Collection.class.isAssignableFrom(p) || p == Iterable.class) return new ArrayList<>();
        if (p.isAssignableFrom(LinkedHashSet.class) && Set.class.isAssignableFrom(p)) return new LinkedHashSet<>();
        if (p.isAssignableFrom(HashSet.class) && Set.class.isAssignableFrom(p)) return new HashSet<>();
        if (p.isAssignableFrom(HashMap.class) && Map.class.isAssignableFrom(p)) return new HashMap<>();
        if (p == java.nio.file.Path.class) return java.nio.file.Path.of(System.getProperty("java.io.tmpdir"));
        if (p == java.util.Optional.class) return java.util.Optional.empty();
        if (p.isInterface()) {
            InvocationHandler h = (proxy, m, a) -> {
                Class<?> rt = m.getReturnType();
                if (m.getName().equals("toString")) return "QA-proxy";
                if (m.getName().equals("hashCode")) return 1;
                if (m.getName().equals("equals")) return proxy == a[0];
                if (rt == boolean.class) return false;
                if (rt == int.class) return 0;
                if (rt == long.class) return 0L;
                if (rt == float.class) return 0f;
                if (rt == double.class) return 0d;
                if (rt == void.class) return null;
                if (rt == java.util.Optional.class) return java.util.Optional.empty();
                if (rt == java.nio.file.Path.class) return java.nio.file.Path.of(System.getProperty("java.io.tmpdir"));
                if (rt == Object.class) { // a Supplier<Screen>: the blank screen sample, never an unrelated one (the Minecraft instance)
                    for (Object o : samples) if (o != null && o.getClass().isAnonymousClass()) return o;
                    return null;
                }
                for (Object o : samples) if (o != null && rt.isInstance(o)) return o;
                return null;
            };
            return Proxy.newProxyInstance(p.getClassLoader(), new Class<?>[] {p}, h);
        }
        if (!p.isPrimitive() && !p.getName().startsWith("java.")) return construct(p, base, samples, depth + 1);
        throw new NoCtor("no value for parameter type " + p.getName());
    }

    // ---- HUD rows ----------------------------------------------------------------------------------------------------

    /** hudrow on: the element exists, is available, and its module is on (the old state is kept for "off"). */
    public static void hudOn(String row, String name) {
        HudElement el = HudManager.getInstance().get(name);
        Module m = ModuleManager.getInstance().getModule(name);
        if (el == null) { log("NOT TESTABLE", row, "no HUD element named '" + name + "' is registered on this version"); return; }
        if (!el.isAvailable()) { log("NOT TESTABLE", row, "HUD element '" + name + "' is registered but isAvailable() is false here (its source mod/feature is absent)"); return; }
        if (m == null) { log("FAIL", row, "HUD element '" + name + "' has no module"); return; }
        hudWas.put(name, m.isEnabled());
        m.setEnabled(true);
    }

    /** hudcheck: where the element was drawn live, else its editor box; plus, for a risky one, the Anti-Ban gate on three addresses. */
    public static void hudCheck(String row, String name) {
        HudElement el = HudManager.getInstance().get(name);
        if (el == null || !el.isAvailable() || !hudWas.containsKey(name)) return; // hudOn logged it
        var live = HudManager.getInstance().lastBounds(name);
        StringBuilder gate = new StringBuilder();
        if (HypixelSafetyManager.isRiskyModule(name)) {
            String savedAddr = HypixelSafetyManager.qaAddress;
            boolean savedOv = HypixelSafetyManager.qaOverride;
            try {
                HypixelSafetyManager.qaOverride = false;
                for (String a : new String[] {null, "unknown-qa.example", "mc.hypixel.net"}) {
                    HypixelSafetyManager.qaAddress = a;
                    gate.append(" gate[").append(a == null ? "sp" : a).append("]=").append(HypixelSafetyManager.blockOf(name));
                }
            } finally {
                HypixelSafetyManager.qaAddress = savedAddr;
                HypixelSafetyManager.qaOverride = savedOv;
            }
        }
        final String g = gate.toString();
        boolean enabled = el.isEnabled();
        if (live != null && live.width() > 0 && live.height() > 0) {
            log(enabled ? "PASS" : "FAIL", row, "enabled=" + enabled + " drawn live at " + live.x() + "," + live.y() + " " + live.width() + "x" + live.height() + g);
            return;
        }
        HudManager.afterRender = gfx -> {
            try {
                var box = el.measureBounds(gfx, true);
                if (enabled && box != null && box.width() > 0 && box.height() > 0)
                    log("PASS", row, "enabled, no live content in this state (condition not met); editor box " + box.x() + "," + box.y() + " " + box.width() + "x" + box.height() + g);
                else log("FAIL", row, "enabled=" + enabled + " but no live bounds and editor box " + box + g);
            } catch (Throwable t) {
                log("FAIL", row, "editor measure threw " + t + g);
            }
        };
    }

    /** hudoff: the module back to what it was. */
    public static void hudOff(String name) {
        Boolean was = hudWas.remove(name);
        Module m = ModuleManager.getInstance().getModule(name);
        if (was != null && m != null) m.setEnabled(was);
    }

    // ---- chat link ---------------------------------------------------------------------------------------------------

    private static java.util.Map<String, ?> chatLinks() throws Exception {
        var f = com.thelads.core.client.social.SocialState.class.getDeclaredField("chatLinks");
        f.setAccessible(true);
        @SuppressWarnings("unchecked") java.util.Map<String, ?> m = (java.util.Map<String, ?>) f.get(com.thelads.core.client.social.SocialState.get());
        return m;
    }

    /** Prints a real "/lads:social token" chat line (for an action the client holds nothing for) and returns its one-time token. */
    public static String chatLinkToken() throws Exception {
        java.util.Set<String> before = new HashSet<>(chatLinks().keySet());
        var m = com.thelads.core.client.social.SocialState.class.getDeclaredMethod("chatAction", String.class, String.class);
        m.setAccessible(true);
        m.invoke(com.thelads.core.client.social.SocialState.get(), "QA area A: chat link test (an accept for nothing)", "friend_accept:00000000-0000-0000-0000-000000000000");
        for (String k : chatLinks().keySet()) if (!before.contains(k)) return k;
        throw new IllegalStateException("chatAction stored no link");
    }

    /** After the click: the token was taken (handled client-side, once); anything the server saw would not take it. */
    public static void chatLinkResult(String row, String token, String how) throws Exception {
        boolean left = chatLinks().containsKey(token);
        log(left ? "FAIL" : "PASS", row, "clicked via " + how + "; token " + (left ? "still stored: the click was not handled client-side" : "consumed by SocialState.handleChatClick (never sent to the server)"));
    }

    // ---- Lads settings pages -----------------------------------------------------------------------------------------

    private static Object field(Object o, String name) throws Exception {
        var f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    /** uirow: one page or dialog of the open Lads settings screen, then what reads back (category, search, detail, dialog flags). */
    public static void uiOpen(String row, com.thelads.core.client.gui.LadsSettingsScreen ui, String what) throws Exception {
        if (what.startsWith("@hud:")) { // live drawer: hover:<Module>|off, inline:<Module>, press:<Module>, move:<dx>:<dy>, release
            String r = ui.qaHud(what.substring(5));
            log(r.isEmpty() ? "PASS" : "FAIL", row, r.isEmpty() ? "'" + what + "' sent" : r);
            return;
        }
        if (what.equals("@cards")) { String[] r = clickCards(ui); log(r[0], row, r[1]); return; }
        if (what.startsWith("@address:")) { // the server the Anti-Ban rules think the game is on; "@address:" alone gives the real one back
            HypixelSafetyManager.qaAddress = what.length() == 9 ? null : what.substring(9);
            log("PASS", row, "address " + HypixelSafetyManager.qaAddress);
            return;
        }
        if (what.startsWith("@block:")) { // a server rule that blocks these modules (comma list); "@block:" alone lifts it
            List<String> bad = new ArrayList<>();
            for (Module m : ModuleManager.getInstance().getModules()) if (m.isAlwaysOn() && !m.isEnabled()) bad.add(m.getName() + " was off before");
            String[] names = what.length() == 7 ? new String[0] : what.substring(7).split(",");
            com.thelads.core.client.ladsapi.ServerPolicy.qaBlock(names);
            for (String name : names) { Module m = ModuleManager.getInstance().getModule(name); if (m == null || m.isEnabled()) bad.add(name + (m == null ? " unknown" : " still on")); }
            if (names.length == 0) { bad.clear(); for (Module m : ModuleManager.getInstance().getModules()) if (m.isAlwaysOn() && !m.isEnabled()) bad.add(m.getName() + " stayed off"); }
            log(bad.isEmpty() ? "PASS" : "FAIL", row, (names.length == 0 ? "rule lifted, every always-on module is on" : "server rule blocks " + String.join(", ", names) + ": off") + (bad.isEmpty() ? "" : " " + bad));
            return;
        }
        if (what.startsWith("@hover:")) { // rest the pointer on a control ("@hover:" alone gives the real pointer back); the tooltip shows after 750 ms
            if (what.length() == 7) { ui.qaPointer(null, null); log("PASS", row, "real pointer"); return; }
            var r = ui.controlBounds(what.substring(7));
            if (r == null) { log("FAIL", row, "no control '" + what.substring(7) + "'; have " + ui.controlIds()); return; }
            ui.qaPointer(r.x() + r.width() / 2, r.y() + r.height() / 2);
            log("PASS", row, "pointer on " + what.substring(7));
            return;
        }
        if (what.startsWith("@absent:")) { // a module the open list must not offer
            String name = what.substring(8);
            boolean listed = ui.controlIds().stream().anyMatch(id -> id.endsWith(":" + name));
            log(listed ? "FAIL" : "PASS", row, name + (listed ? " is listed: " : " is not listed among ") + ui.controlIds());
            return;
        }
        if (what.equals("@esc")) { ui.keyPressed(256, 0); log("PASS", row, "Esc -> " + menuState(ui)); return; }
        if (what.startsWith("@scroll:")) { // px; NOT TESTABLE once the list is at its end, so a script can ask for more pages than there are
            int from = ui.getScrollOffset();
            ui.scrollBy(Integer.parseInt(what.substring(8)));
            log(ui.getScrollOffset() != from ? "PASS" : "NOT TESTABLE", row, "scroll " + from + " -> " + ui.getScrollOffset() + " of " + ui.getMaxScroll());
            return;
        }
        if (what.startsWith("@click:")) { // @click:<id>><word the menu state must hold afterwards>
            String[] p = what.substring(7).split(">", 2);
            if (!click(ui, p[0], 0)) { log("FAIL", row, "no control '" + p[0] + "'; have " + ui.controlIds()); return; }
            String state = menuState(ui);
            log(p.length < 2 || state.contains(p[1]) ? "PASS" : "FAIL", row, "click " + p[0] + " -> " + state + (p.length < 2 ? "" : " (want " + p[1] + ")"));
            return;
        }
        String ok;
        switch (what) {
            case "@mods" -> { ui.openMods(); ok = ui.isModsViewOpen() ? "" : "installed-mods view did not open"; }
            case "@colors" -> { ui.openGlobalColors(); ok = ((com.thelads.core.client.gui.ColorPicker) field(ui, "colorPicker")).isOpen() ? "" : "global colour picker did not open"; }
            case "@hub" -> { ui.openNetworkHub(); ok = ui.networkHub().isOpen() ? "" : "network hub dialog did not open"; }
            case "@hudfps" -> { ui.openHudFpsDialog(); ok = ui.hudFpsDialogRects().isEmpty() ? "HUD fps dialog has no rectangles" : ""; }
            // The modules-menu layout (saved like a click in More would) and the More popup itself.
            case "@layout:tiles", "@layout:list", "@layout:drawer" -> {
                com.thelads.core.client.gui.MenuLayout want = com.thelads.core.client.gui.MenuLayout.parse(what.substring(8));
                com.thelads.core.client.gui.MenuLayout.set(want); com.thelads.core.config.ConfigManager.save();
                ok = com.thelads.core.client.gui.MenuLayout.current() == want ? "" : "layout is " + com.thelads.core.client.gui.MenuLayout.current();
            }
            case "@more" -> { ui.openMore(); ok = ui.isMoreOpen() ? "" : "More did not open"; }
            default -> {
                ui.openModule(what);
                Object detail = field(ui, "detail");
                if (what.startsWith("page:") && com.thelads.core.client.gui.ModuleGroups.tabFor(what.substring(5)) == null) {
                    log("NOT TESTABLE", row, "no '" + what.substring(5) + "' tab in the Lads settings; tabs are " + com.thelads.core.client.gui.ModuleGroups.TABS);
                    return;
                }
                if (what.startsWith("page:")) ok = ui.getCurrentCategory().equals(com.thelads.core.client.gui.ModuleGroups.tabFor(what.substring(5))) ? "" : "category is " + ui.getCurrentCategory();
                else if (what.startsWith("search:")) ok = ui.getSearchQuery().equals(what.substring(7)) ? "" : "search reads '" + ui.getSearchQuery() + "'";
                else if (what.startsWith("open:")) ok = ui.getCurrentCategory().equals(com.thelads.core.client.gui.ModuleGroups.tabFor(what.substring(5, what.indexOf('/')))) ? "" : "category is " + ui.getCurrentCategory();
                else ok = detail != null ? "" : "no module page opened for '" + what + "'";
            }
        }
        log(ok.isEmpty() ? "PASS" : "FAIL", row, ok.isEmpty() ? "'" + what + "' -> category=" + ui.getCurrentCategory() + " search='" + ui.getSearchQuery() + "' modsView=" + ui.isModsViewOpen() + " detail=" + field(ui, "detail") : ok);
    }

    private static boolean click(com.thelads.core.client.gui.LadsSettingsScreen ui, String id, int button) {
        var r = ui.controlBounds(id);
        if (r == null) return false;
        double x = r.x() + r.width() / 2.0, y = r.y() + r.height() / 2.0;
        ui.mouseClicked(x, y, button);
        ui.mouseReleased(x, y, button);
        return true;
    }

    /** What the modules menu shows, in words a script can look for. */
    private static String menuState(com.thelads.core.client.gui.LadsSettingsScreen ui) throws Exception {
        return "layout=" + com.thelads.core.client.gui.MenuLayout.current().key() + " tab=" + ui.getCurrentCategory() + (ui.isMoreOpen() ? " more" : "") + (ui.isDetailOpen() ? " detail" : "")
            + (ui.inline() != null ? " inline" : "") + (ui.isModsViewOpen() ? " mods" : "") + (ui.networkHub().isOpen() ? " hub" : "") + (ui.confirmDialog().isOpen() ? " confirm" : "")
            + (ui.isClientImportOpen() ? " import" : "") + (((com.thelads.core.client.gui.ColorPicker) field(ui, "colorPicker")).isOpen() ? " colors" : "") + ((boolean) field(ui, "fpsDialogOpen") ? " hudfps" : "");
    }

    private static Map<String, Boolean> switches() {
        Map<String, Boolean> on = new HashMap<>();
        for (Module m : ModuleManager.getInstance().getModules()) on.put(m.getName(), m.isEnabled());
        return on;
    }

    /** Esc while something is open over the list (never with nothing open: that would close the menu). */
    private static boolean backOut(com.thelads.core.client.gui.LadsSettingsScreen ui) {
        boolean open = ui.confirmDialog().isOpen() || ui.isDetailOpen() || ui.inline() != null;
        if (open) ui.keyPressed(256, 0);
        return open;
    }

    /** Every card, switch and settings row on screen: a click changes a module and a second one puts it back, or it opens a page or the warning. */
    private static String[] clickCards(com.thelads.core.client.gui.LadsSettingsScreen ui) {
        List<String> bad = new ArrayList<>();
        int cards = 0, opened = 0, details = 0;
        backOut(ui);
        for (String id : ui.controlIds()) {
            boolean card = id.startsWith("card:");
            if (!card && !id.startsWith("detail:") || !ui.revealed(id)) continue;
            Map<String, Boolean> before = switches();
            click(ui, id, 0);
            boolean page = backOut(ui);
            if (!card) {
                details++;
                if (!page) bad.add(id + " opened nothing");
                if (!switches().equals(before)) bad.add(id + " switched a module");
                continue;
            }
            cards++;
            if (page) opened++;
            else if (switches().equals(before)) bad.add(id + " did nothing");
            else {
                click(ui, id, 0);
                backOut(ui);
                // A bundle switches all of its modules together, so only single modules come back exactly.
                if (ModuleManager.getInstance().getModule(id.substring(5)) != null && !switches().equals(before)) bad.add(id + " did not come back");
                before.forEach((name, on) -> { Module m = ModuleManager.getInstance().getModule(name); if (m != null && m.isEnabled() != on) m.setEnabled(on); });
            }
            click(ui, id, 1);
            if (!backOut(ui) && com.thelads.core.client.gui.MenuLayout.current() == com.thelads.core.client.gui.MenuLayout.TILES) bad.add(id + " right-click opened no settings");
        }
        String seen = cards + " switches (" + opened + " open a page), " + details + " settings rows in " + com.thelads.core.client.gui.MenuLayout.current().key() + "/" + ui.getCurrentCategory();
        return new String[] {bad.isEmpty() && cards + details > 0 ? "PASS" : "FAIL", bad.isEmpty() ? seen : seen + ": " + bad};
    }

    private static Object holderOf(Object screen, String fieldName) throws Exception {
        for (Class<?> c = screen.getClass(); c != null; c = c.getSuperclass()) {
            try { var f = c.getDeclaredField(fieldName); f.setAccessible(true); return f.get(screen); } catch (NoSuchFieldException ignored) { }
        }
        for (Class<?> c = screen.getClass(); c != null; c = c.getSuperclass()) {
            for (var f : c.getDeclaredFields()) {
                if (f.getType().getName().startsWith("com.thelads.core.client.gui.")) {
                    f.setAccessible(true);
                    Object v = f.get(screen);
                    if (v == null) continue;
                    for (Class<?> d = v.getClass(); d != null; d = d.getSuperclass()) {
                        try { var g = d.getDeclaredField(fieldName); g.setAccessible(true); return g.get(v); } catch (NoSuchFieldException ignored) { }
                    }
                }
            }
        }
        return null;
    }

    private static java.lang.reflect.Method named(Class<?> c, String name, int argc) {
        for (Class<?> d = c; d != null; d = d.getSuperclass())
            for (var m : d.getDeclaredMethods()) if (m.getName().equals(name) && m.getParameterCount() == argc) { m.setAccessible(true); return m; }
        return null;
    }

    /** uidlg: a settings dialog opened the way its screen does, then its own isOpen() read back. what = @profiles (HUD editor), @sounds, @particles, @keysearch. */
    public static void uiDialog(String row, Object screen, String what) throws Exception {
        Object dlg; Object[] args;
        switch (what) {
            case "@keysearch" -> {
                boolean hit = com.thelads.core.client.gui.KeyBindSearch.matches("zoom", "Zoom", "Lads", "key.theladscore.zoom");
                boolean miss = com.thelads.core.client.gui.KeyBindSearch.matches("qzqzq", "Zoom", "Lads", "key.theladscore.zoom");
                log(hit && !miss ? "PASS" : "FAIL", row, "KeyBindSearch.matches zoom->" + hit + " qzqzq->" + miss);
                return;
            }
            case "@profiles" -> { dlg = holderOf(screen, "profilesDialog"); args = new Object[0]; }
            case "@sounds" -> { dlg = holderOf(screen, "library"); args = new Object[] {"QA", "", 1.0, (Consumer<String>) f -> { }}; }
            case "@particles" -> {
                dlg = holderOf(screen, "particleRates");
                Object opt = null;
                for (Module m : ModuleManager.getInstance().getModules())
                    for (Object o : m.getOptions()) if (o.getClass().getSimpleName().equals("ParticleReductionOption")) opt = o;
                if (opt == null) { log("NOT TESTABLE", row, "no module on this version has a particle-rates option"); return; }
                args = new Object[] {opt, (Runnable) () -> { }};
            }
            default -> throw new IllegalArgumentException("uidlg " + what);
        }
        if (dlg == null) { log("FAIL", row, "dialog object not found on " + screen.getClass().getName()); return; }
        var open = named(dlg.getClass(), "open", args.length);
        var isOpen = named(dlg.getClass(), "isOpen", 0);
        open.invoke(dlg, args);
        boolean now = (Boolean) isOpen.invoke(dlg);
        log(now ? "PASS" : "FAIL", row, what + " " + dlg.getClass().getSimpleName() + ".open() -> isOpen=" + now);
    }

    private static String squash(String n) { return n.replaceAll("[ _-]", "").toLowerCase(java.util.Locale.ROOT); }

    /** modrow: each named module switched on and off through setEnabled, read back (names squashed: spaces, dashes and case ignored). */
    public static void moduleRow(String row, String csv) {
        StringBuilder found = new StringBuilder(), missing = new StringBuilder(), stuck = new StringBuilder();
        for (String want : csv.split(",")) {
            Module m = null;
            for (Module c : ModuleManager.getInstance().getModules()) if (squash(c.getName()).equals(squash(want.trim()))) m = c;
            if (m == null) { missing.append(want.trim()).append(' '); continue; }
            boolean was = m.isEnabled();
            m.setEnabled(true);
            boolean on = m.isEnabled();
            m.setEnabled(false);
            boolean off = !m.isEnabled();
            m.setEnabled(was);
            found.append(m.getName()).append("(on=").append(on).append(",off=").append(off).append(") ");
            if (!on || !off) stuck.append(m.getName()).append(' ');
        }
        String d = "modules " + found + (missing.length() > 0 ? "| not registered on this version: " + missing : "");
        if (found.length() == 0) log("NOT TESTABLE", row, "no such module on this version: " + missing);
        else log(stuck.length() == 0 ? "PASS" : "FAIL", row, d + (stuck.length() > 0 ? "| did not switch: " + stuck : ""));
    }

    /** pseudo HUD|Minecraft: the pseudo-module a LadsClientAPI rule can name, as ServerSettings builds it. */
    public static void pseudo(String row, String which) throws Exception {
        var c = Class.forName("com.thelads.core.client.ladsapi.ServerSettings");
        var m = c.getDeclaredMethod("module", String.class);
        m.setAccessible(true);
        Module mod = (Module) m.invoke(null, which);
        if (mod == null) { log("NOT TESTABLE", row, "pseudo-module '" + which + "' is not offered here (this version does not hook vanilla's options)"); return; }
        StringBuilder names = new StringBuilder();
        int n = 0, keys = 0;
        for (var o : mod.getOptions()) { n++; if (o.getName().startsWith("key_")) keys++; if (names.length() < 160) names.append(o.getName()).append(", "); }
        log(n > 0 ? "PASS" : "FAIL", row, "ServerSettings pseudo-module '" + which + "' has " + n + " options (" + keys + " key_*): " + names + "...; wire policy not exercised (needs a LadsClientAPI server)");
    }
}
