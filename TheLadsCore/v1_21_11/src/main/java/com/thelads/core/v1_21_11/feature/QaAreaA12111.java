package com.thelads.core.v1_21_11.feature;

import com.mojang.blaze3d.platform.InputConstants;
import com.thelads.core.client.qa.QaAreaA;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** Weekly-maintenance QA (area A) script verbs for 26.3: screenrow, screenverify, hudrow, hudcheck, hudoff, keyrow, keyverify. */
final class QaAreaA12111 {
    private static KeyMapping pendingKey;
    private static InputConstants.Key pendingSpare, pendingOriginal;
    private static final java.util.Map<KeyMapping, InputConstants.Key> pendingClash = new java.util.LinkedHashMap<>();
    private static String pendingName;

    private QaAreaA12111() {}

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
            case "chatlink" -> { // chatlink <row>: a real /lads:social link clicked through Screen.clickCommandAction
                String tok = QaAreaA.chatLinkToken();
                var m = QaReflect12111.method(Screen.class, "method_71844", void.class, net.minecraft.client.player.LocalPlayer.class, String.class, Screen.class);
                m.invoke(null, mc.player, "/lads:social " + tok, null);
                QaAreaA.chatLinkResult(s[1], tok, "Screen.clickCommandAction");
            }
            case "keyrow" -> keyRow(mc, s); // keyrow <row> <suffix after key.theladscore.>
            case "uidlg" -> QaAreaA.uiDialog(s[1], mc.screen, s[2]);
            case "modrow" -> QaAreaA.moduleRow(s[1], rest(s, 2));
            case "pseudo" -> QaAreaA.pseudo(s[1], s[2]);
            case "uirow" -> QaAreaA.uiOpen(s[1], ((com.thelads.core.v1_21_11.gui.LadsSettingsScreen12111) mc.screen).ui(), rest(s, 2)); // uirow <row> <page:X|search:X|@mods|module name>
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

    private static void keyRow(Minecraft mc, String[] s) {
        pendingKey = null;
        pendingName = s[2].startsWith("key.") ? s[2] : "key.theladscore." + s[2];
        KeyMapping k = find(mc, pendingName);
        if (k == null) { QaAreaA.log("FAIL", s[1], "no key binding " + pendingName + " is registered"); return; }
        pendingOriginal = k.isUnbound() ? InputConstants.UNKNOWN : InputConstants.getKey(k.saveString());
        pendingSpare = k.isUnbound() ? InputConstants.Type.KEYSYM.getOrCreate(302 + (Math.abs(pendingName.hashCode()) % 12)) : pendingOriginal; // F13..F24 when unbound
        if (k.isUnbound()) { k.setKey(pendingSpare); KeyMapping.resetMapping(); }
        pendingKey = k;
        pendingClash.clear(); // other mappings on the same key (e.g. a mod default on B): parked in memory for the press, restored in keyVerify
        for (KeyMapping o : mc.options.keyMappings) if (o != k && !o.isUnbound() && o.same(k)) pendingClash.put(o, InputConstants.getKey(o.saveString()));
        if (!pendingClash.isEmpty()) { pendingClash.keySet().forEach(o -> o.setKey(InputConstants.UNKNOWN)); KeyMapping.resetMapping(); }
        NativeWorldVerification.syntheticInput(true); // the Lads keys only act in the focused window; a second QA game may hold the focus
        long win = mc.getWindow().handle();
        ((com.thelads.core.v1_21_11.feature.qa.mixin.KeyboardHandlerQaInvoker) mc.keyboardHandler).ladsQaKeyPress(win, 1, new KeyEvent(pendingSpare.getValue(), 0, 0));
    }

    private static void keyVerify(Minecraft mc, String[] s) {
        if (pendingKey == null) return; // keyRow logged it
        KeyMapping k = pendingKey;
        boolean down = k.isDown();
        String scr = mc.screen == null ? "none" : mc.screen.getClass().getSimpleName();
        String want = s.length > 2 && s[2].startsWith("screen=") ? s[2].substring(7) : null;
        long win = mc.getWindow().handle();
        ((com.thelads.core.v1_21_11.feature.qa.mixin.KeyboardHandlerQaInvoker) mc.keyboardHandler).ladsQaKeyPress(win, 0, new KeyEvent(pendingSpare.getValue(), 0, 0));
        NativeWorldVerification.syntheticInput(false);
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
