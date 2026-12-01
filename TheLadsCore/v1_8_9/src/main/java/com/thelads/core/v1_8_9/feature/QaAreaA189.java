package com.thelads.core.v1_8_9.feature;

import com.thelads.core.client.qa.QaAreaA;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.util.ChatComponentText;
import org.lwjgl.input.Keyboard;

/**
 * Weekly-maintenance QA (area A) script verbs for 1.8.9: screenrow, screenverify, hudrow, hudcheck, hudoff, keyrow, keyverify.
 * LWJGL 2 has no synthetic keyboard events, so a key press is what the game does with a real one: KeyBinding.setKeyBindState + onTick.
 */
final class QaAreaA189 {
    private static KeyBinding pendingKey;
    private static int pendingSpare, pendingOriginal;
    private static String pendingName;

    private QaAreaA189() {}

    static void step(Minecraft mc, String[] s) throws Exception {
        switch (s[0].toLowerCase(Locale.ROOT)) {
            case "screenrow": { // screenrow <row> <class name>
                List<Object> samples = new ArrayList<Object>();
                samples.add(mc);
                samples.add(mc.gameSettings);
                samples.add(new ChatComponentText("QA"));
                final Minecraft m = mc;
                QaAreaA.openRow(s[1], s[2], GuiScreen.class, samples, new java.util.function.Consumer<Object>() {
                    @Override public void accept(Object o) { m.displayGuiScreen((GuiScreen) o); }
                });
                break;
            }
            case "screenverify": { // screenverify <row>
                final Minecraft m = mc;
                QaAreaA.verifyRow(s[1], new java.util.function.Supplier<Object>() {
                    @Override public Object get() { return m.currentScreen; }
                }, "");
                break;
            }
            case "hudrow": QaAreaA.hudOn(s[1], rest(s, 2)); break;
            case "hudcheck": QaAreaA.hudCheck(s[1], rest(s, 2)); break;
            case "hudoff": QaAreaA.hudOff(rest(s, 1)); break;
            case "chatlink": { // chatlink <row>: a real /lads:social link clicked through GuiScreen.handleComponentClick
                String tok = QaAreaA.chatLinkToken();
                net.minecraft.util.ChatStyle style = new net.minecraft.util.ChatStyle().setChatClickEvent(new net.minecraft.event.ClickEvent(net.minecraft.event.ClickEvent.Action.RUN_COMMAND, "/lads:social " + tok));
                final net.minecraft.util.ChatStyle st = style;
                new net.minecraft.client.gui.GuiChat() { { handleComponentClick(new ChatComponentText("QA").setChatStyle(st)); } };
                QaAreaA.chatLinkResult(s[1], tok, "GuiScreen.handleComponentClick");
                break;
            }
            case "keyrow": keyRow(mc, s); break; // keyrow <row> <suffix after key.theladscore.>
            case "uidlg": QaAreaA.uiDialog(s[1], mc.currentScreen, s[2]); break;
            case "modrow": QaAreaA.moduleRow(s[1], rest(s, 2)); break;
            case "pseudo": QaAreaA.pseudo(s[1], s[2]); break;
            case "uirow": QaAreaA.uiOpen(s[1], ((com.thelads.core.v1_8_9.gui.LadsSettingsScreen189) mc.currentScreen).ui(), rest(s, 2)); break;
            case "keyverify": keyVerify(mc, s); break; // keyverify <row> [screen=<Simple name part>]
            default: throw new IllegalArgumentException("area A verb " + s[0]);
        }
    }

    private static String rest(String[] s, int from) {
        StringBuilder b = new StringBuilder();
        for (int i = from; i < s.length; i++) b.append(i > from ? " " : "").append(s[i]);
        return b.toString();
    }

    private static final java.util.Map<KeyBinding, Integer> pendingClash = new java.util.LinkedHashMap<>();

    private static void keyRow(Minecraft mc, String[] s) {
        pendingKey = null;
        pendingName = s[2].startsWith("key.") ? s[2] : "key.theladscore." + s[2];
        KeyBinding k = null;
        for (KeyBinding c : mc.gameSettings.keyBindings) if (c.getKeyDescription().equals(pendingName)) { k = c; break; }
        if (k == null) { QaAreaA.log("FAIL", s[1], "no key binding " + pendingName + " is registered"); return; }
        pendingOriginal = k.getKeyCode();
        pendingSpare = pendingOriginal == Keyboard.KEY_NONE ? Keyboard.KEY_F13 + (Math.abs(pendingName.hashCode()) % 3) : pendingOriginal;
        if (pendingOriginal == Keyboard.KEY_NONE) { k.setKeyCode(pendingSpare); KeyBinding.resetKeyBindingArrayAndHash(); }
        pendingKey = k;
        pendingClash.clear(); // other bindings on the same key (a mod default): parked in memory for the press, restored in keyVerify
        for (KeyBinding o : mc.gameSettings.keyBindings) if (o != k && o.getKeyCode() == pendingSpare && pendingSpare != Keyboard.KEY_NONE) pendingClash.put(o, o.getKeyCode());
        if (!pendingClash.isEmpty()) { pendingClash.keySet().forEach(o -> o.setKeyCode(Keyboard.KEY_NONE)); KeyBinding.resetKeyBindingArrayAndHash(); }
        KeyBinding.setKeyBindState(pendingSpare, true);
        KeyBinding.onTick(pendingSpare);
    }

    /**
     * Some 1.8.9 key handlers run only on the event Forge posts for a real LWJGL key event (Friends: InputEvent.KeyInputEvent;
     * the Lads menu key reads Keyboard.getEventKey inside NativeMenuKey.route). LWJGL 2 cannot synthesize one, so the harness
     * posts the same Forge event, or calls route with the key, once the binding is held.
     */
    private static void deliverKeyEvent(KeyBinding k) {
        try {
            if (k == NativeMenuKey.MODULES) {
                java.lang.reflect.Method route = NativeMenuKey.class.getDeclaredMethod("route", int.class, com.thelads.core.client.MenuKeyController.Action.class, boolean.class);
                route.setAccessible(true);
                for (com.thelads.core.client.MenuKeyController.Action a : new com.thelads.core.client.MenuKeyController.Action[] {com.thelads.core.client.MenuKeyController.Action.PRESS, com.thelads.core.client.MenuKeyController.Action.RELEASE})
                    route.invoke(null, k.getKeyCode(), a, false);
            } else {
                net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new net.minecraftforge.fml.common.gameevent.InputEvent.KeyInputEvent());
            }
        } catch (ReflectiveOperationException e) {
            QaAreaA.log("FAIL", pendingName, "the harness could not deliver the key event: " + e);
        }
    }

    private static void keyVerify(Minecraft mc, String[] s) {
        if (pendingKey == null) return; // keyRow logged it
        KeyBinding k = pendingKey;
        boolean down = k.isKeyDown();
        String want = s.length > 2 && s[2].startsWith("screen=") ? s[2].substring(7) : null;
        if (want != null && mc.currentScreen == null) deliverKeyEvent(k);
        String scr = mc.currentScreen == null ? "none" : mc.currentScreen.getClass().getSimpleName();
        KeyBinding.setKeyBindState(pendingSpare, false);
        boolean was = pendingOriginal == Keyboard.KEY_NONE;
        if (was) { k.setKeyCode(Keyboard.KEY_NONE); KeyBinding.resetKeyBindingArrayAndHash(); }
        String clash = pendingClash.isEmpty() ? "" : "; same key held by " + pendingClash.keySet().stream().map(KeyBinding::getKeyDescription).collect(java.util.stream.Collectors.toList()) + " (parked for the press, restored after)";
        if (!pendingClash.isEmpty()) { pendingClash.forEach(KeyBinding::setKeyCode); KeyBinding.resetKeyBindingArrayAndHash(); pendingClash.clear(); }
        String how = (was ? "unbound by default, bound to " + Keyboard.getKeyName(pendingSpare) + " for the test" : "default " + Keyboard.getKeyName(k.getKeyCodeDefault()))
            + "; press as the game delivers it (setKeyBindState + onTick): isDown=" + down + " screen=" + scr + clash;
        if (want != null) {
            if (scr.contains(want)) QaAreaA.log("PASS", s[1], pendingName + " opened " + scr + " (" + how + ")");
            else QaAreaA.log("FAIL", s[1], pendingName + " did not open a '" + want + "' screen (" + how + ")");
            mc.displayGuiScreen(null);
        } else if (down) QaAreaA.log("PASS", s[1], pendingName + " registered and the press reached it (" + how + "); effect not separately observable");
        else QaAreaA.log("FAIL", s[1], pendingName + " press did not reach the binding (" + how + ")");
        pendingKey = null;
    }
}
