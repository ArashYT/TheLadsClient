package com.thelads.core.v1_21_1.feature;

import com.mojang.blaze3d.platform.InputConstants;
import com.thelads.core.client.qa.QaAreaA;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Weekly-maintenance QA (area A) script verbs for 1.21.1: screenrow, screenverify, hudrow, hudcheck, hudoff, keyrow, keyverify. */
final class QaAreaA121 {
    private static KeyMapping pendingKey;
    private static InputConstants.Key pendingSpare, pendingOriginal;
    private static String pendingName;

    private QaAreaA121() {}

    private static <T> int duplicates(net.minecraft.core.Registry<T> registry) {
        int found = 0;
        for (int id = 0; id < registry.size(); id++) {
            T value = registry.byId(id);
            if (value != null && registry.getId(value) == id) continue;
            found++;
            org.slf4j.LoggerFactory.getLogger("lads-qa").info("Lads qa registry duplicate: {} id {} {} = {}", registry.key().location(), id,
                registry.getHolder(id).map(h -> h.key().location().toString()).orElse("(hole)"), value == null ? "null" : registry.getKey(value));
        }
        return found;
    }

    static void step(Minecraft mc, String[] s) throws Exception {
        switch (s[0].toLowerCase(java.util.Locale.ROOT)) {
            case "screenrow" -> { // screenrow <row> <class name>
                List<Object> samples = new ArrayList<>(List.of(mc, mc.options, Component.literal("QA")));
        samples.add(new Screen(Component.literal("QA blank")) { }); // what a Supplier<Screen> parameter hands back
                try { samples.add(new com.mojang.blaze3d.platform.NativeImage(16, 16, false)); } catch (Throwable ignored) { /* no sample */ }
                QaAreaA.openRow(s[1], s[2], Screen.class, samples, o -> mc.setScreen((Screen) o));
            }
            case "screenverify" -> QaAreaA.verifyRow(s[1], () -> mc.screen, ""); // screenverify <row>
            case "hudrow" -> QaAreaA.hudOn(s[1], rest(s, 2));
            case "hudcheck" -> QaAreaA.hudCheck(s[1], rest(s, 2));
            case "hudoff" -> QaAreaA.hudOff(rest(s, 1));
            case "chatlink" -> { // chatlink <row>: a real /lads:social link clicked through Screen.handleComponentClicked
                String tok = QaAreaA.chatLinkToken();
                var style = net.minecraft.network.chat.Style.EMPTY.withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, "/lads:social " + tok));
                new net.minecraft.client.gui.screens.ChatScreen("").handleComponentClicked(style);
                QaAreaA.chatLinkResult(s[1], tok, "Screen.handleComponentClicked");
            }
            case "regdup" -> { // regdup: registry objects held under two names (Fabric's sync leaves a hole, leaving a friend's world crashes)
                int found = 0;
                for (net.minecraft.core.Registry<?> registry : net.minecraft.core.registries.BuiltInRegistries.REGISTRY) found += duplicates(registry);
                org.slf4j.LoggerFactory.getLogger("lads-qa").info("Lads qa areaA {} registry.duplicates: {} found", found == 0 ? "PASS" : "FAIL", found);
            }
            case "keyrow" -> keyRow(mc, s); // keyrow <row> <suffix after key.theladscore.>
            case "uidlg" -> QaAreaA.uiDialog(s[1], mc.screen, s[2]);
            case "modrow" -> QaAreaA.moduleRow(s[1], rest(s, 2));
            case "pseudo" -> QaAreaA.pseudo(s[1], s[2]);
            case "uirow" -> QaAreaA.uiOpen(s[1], ((com.thelads.core.v1_21_1.gui.LadsSettingsScreen121) mc.screen).ui(), rest(s, 2));
            case "keyverify" -> keyVerify(mc, s); // keyverify <row> [screen=<Simple name part>]
            default -> throw new IllegalArgumentException("area A verb " + s[0]);
        }
    }

    private static String rest(String[] s, int from) {
        return String.join(" ", java.util.Arrays.copyOfRange(s, from, s.length));
    }

    private static KeyMapping find(Minecraft mc, String name) {
        for (KeyMapping k : mc.options.keyMappings) if (k.getName().equals(name)) return k;
        return null;
    }

    private static final java.util.Map<KeyMapping, InputConstants.Key> pendingClash = new java.util.LinkedHashMap<>();

    private static void keyRow(Minecraft mc, String[] s) {
        pendingKey = null;
        pendingName = s[2].startsWith("key.") ? s[2] : "key.theladscore." + s[2];
        KeyMapping k = find(mc, pendingName);
        if (k == null) { QaAreaA.log("FAIL", s[1], "no key binding " + pendingName + " is registered"); return; }
        pendingOriginal = k.isUnbound() ? InputConstants.UNKNOWN : InputConstants.getKey(k.saveString());
        pendingSpare = k.isUnbound() ? InputConstants.Type.KEYSYM.getOrCreate(302 + (Math.abs(pendingName.hashCode()) % 12)) : pendingOriginal; // F13..F24 when unbound
        if (k.isUnbound()) { k.setKey(pendingSpare); KeyMapping.resetMapping(); }
        pendingKey = k;
        pendingClash.clear(); // other mappings on the same key (a mod default): parked in memory for the press, restored in keyVerify
        for (KeyMapping o : mc.options.keyMappings) if (o != k && !o.isUnbound() && o.same(k)) pendingClash.put(o, InputConstants.getKey(o.saveString()));
        if (!pendingClash.isEmpty()) { pendingClash.keySet().forEach(o -> o.setKey(InputConstants.UNKNOWN)); KeyMapping.resetMapping(); }
        long win = mc.getWindow().getWindow();
        mc.keyboardHandler.keyPress(win, pendingSpare.getValue(), 0, 1, 0);
    }

    private static void keyVerify(Minecraft mc, String[] s) {
        if (pendingKey == null) return; // keyRow logged it
        KeyMapping k = pendingKey;
        boolean down = k.isDown();
        String scr = mc.screen == null ? "none" : mc.screen.getClass().getSimpleName();
        String want = s.length > 2 && s[2].startsWith("screen=") ? s[2].substring(7) : null;
        long win = mc.getWindow().getWindow();
        mc.keyboardHandler.keyPress(win, pendingSpare.getValue(), 0, 0, 0);
        String defKey = k.getDefaultKey().getName();
        boolean was = pendingOriginal == InputConstants.UNKNOWN;
        if (was) { k.setKey(InputConstants.UNKNOWN); KeyMapping.resetMapping(); }
        String clash = pendingClash.isEmpty() ? "" : "; same key held by " + pendingClash.keySet().stream().map(KeyMapping::getName).toList() + " (parked for the press, restored after)";
        if (!pendingClash.isEmpty()) { pendingClash.forEach(KeyMapping::setKey); KeyMapping.resetMapping(); pendingClash.clear(); }
        String how = (was ? "unbound by default, bound to " + pendingSpare.getName() + " for the test" : "default " + defKey) + "; real key press through the keyboard handler: isDown=" + down + " screen=" + scr + clash;
        if (want != null) {
            if (scr.contains(want)) QaAreaA.log("PASS", s[1], pendingName + " opened " + scr + " (" + how + ")");
            else QaAreaA.log("FAIL", s[1], pendingName + " did not open a '" + want + "' screen (" + how + ")");
            mc.setScreen(null);
        } else if (down) QaAreaA.log("PASS", s[1], pendingName + " registered and the press reached it (" + how + "); effect not separately observable");
        else QaAreaA.log("FAIL", s[1], pendingName + " press did not reach the binding (" + how + ")");
        pendingKey = null;
    }
}
