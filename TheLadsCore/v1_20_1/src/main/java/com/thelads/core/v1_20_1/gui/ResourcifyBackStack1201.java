package com.thelads.core.v1_20_1.gui;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.screens.Screen;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

/**
 * Leak fix (wk1208 soak): Mod Menu's ModsScreen.init builds every mod's config screen once just to see if it has one.
 * Resourcify's settings page is a PaginatedScreen, whose constructor pushes the current screen (the ModsScreen) on its static
 * back stack; that probe page is thrown away, so the entry stays and keeps every Mods screen (and its parent chain) alive.
 * This puts both Resourcify stacks back the way they were before the probe. Nothing else changes: the page Mod Menu opens on
 * a click is built later and pushes its own entry as before.
 * The probe page also loads its icons. Their "ready" callbacks wait in a static queue that only runs while a Resourcify page is drawn,
 * so every probe page stayed alive in it (wk1215 heap dump, one page per Mods screen). The queue is run when the Mods screen closes,
 * the same work the first drawn Resourcify page would do.
 */
public final class ResourcifyBackStack1201 {
    private static List<Object> back, forward;
    private static List<Object> backBefore, forwardBefore;
    private static Queue<Object> renderOperations;
    private static Method invoke;
    private static boolean looked;

    private ResourcifyBackStack1201() {}

    public static void register() {
        if (!com.thelads.core.v1_20_1.compat.ModPresence1201.loaded("resourcify")) return;
        ScreenEvents.BEFORE_INIT.register((client, screen, w, h) -> {
            if (!isModsScreen(screen)) return;
            if (!looked) { looked = true; lists(); operations(); } // first Mods screen: the game is up, safe to load Resourcify's class
            if (back == null) return;
            backBefore = new ArrayList<>(back);
            forwardBefore = new ArrayList<>(forward);
        });
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!isModsScreen(screen)) return;
            if (renderOperations != null) ScreenEvents.remove(screen).register(closed -> runOperations());
            if (backBefore == null) return;
            restore(back, backBefore);
            restore(forward, forwardBefore);
            backBefore = forwardBefore = null;
        });
    }

    private static void restore(List<Object> list, List<Object> before) {
        if (list.equals(before)) return;
        list.clear();
        list.addAll(before);
    }

    private static boolean isModsScreen(Screen screen) {
        return screen != null && screen.getClass().getName().equals("com.terraformersmc.modmenu.gui.ModsScreen");
    }

    @SuppressWarnings("unchecked")
    private static boolean lists() {
        try {
            Class<?> c = Class.forName("dev.dediamondpro.resourcify.gui.PaginatedScreen", false, ResourcifyBackStack1201.class.getClassLoader());
            Field b = c.getDeclaredField("backScreens"), f = c.getDeclaredField("forwardScreens");
            b.setAccessible(true);
            f.setAccessible(true);
            back = (List<Object>) b.get(null);
            forward = (List<Object>) f.get(null);
            if (forward == null) back = null;
            return back != null;
        } catch (Throwable t) {
            back = forward = null;
            return false; // Resourcify not installed, or its stacks moved
        }
    }

    @SuppressWarnings("unchecked")
    private static void operations() {
        try {
            ClassLoader loader = ResourcifyBackStack1201.class.getClassLoader();
            invoke = Class.forName("kotlin.jvm.functions.Function0", false, loader).getMethod("invoke");
            Field queue = Class.forName("dev.dediamondpro.resourcify.libs.elementa.components.Window", true, loader).getDeclaredField("renderOperations");
            queue.setAccessible(true);
            renderOperations = (Queue<Object>) queue.get(null);
        } catch (Throwable t) {
            renderOperations = null; // Resourcify not installed, or its queue moved
        }
    }

    private static void runOperations() {
        for (Object op; (op = renderOperations.poll()) != null; ) {
            try {
                invoke.invoke(op);
            } catch (ReflectiveOperationException ignored) {
                // one icon did not upload; the others still do
            }
        }
    }
}
