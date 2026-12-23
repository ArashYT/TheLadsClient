package com.thelads.core.v1_21_11.feature;

import com.thelads.core.config.ActionOption;
import com.thelads.core.config.ModuleManager;
import com.thelads.core.config.ModuleSupport;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import org.slf4j.LoggerFactory;

/** Public API adapter (26.x MinimapIntegration). Xaero retains terrain, waypoints, server protocol and fair-play ownership. */
public final class MinimapIntegration {
    private static Object mod, map, manager, transform;
    private static Class<?> transformType;
    private static Boolean lastEnabled;
    private static int lastX = Integer.MIN_VALUE, lastY = Integer.MIN_VALUE;
    private static boolean attempted;
    /** Xaero's HUD element inside the Autohide scope, so the map fades and hides with the Lads HUD. Fabric resolves replacements
     *  when the HUD renders, so both stay null until the first in-world HUD frame; the wrapper is made once per element. */
    static HudElement xaero, faded;
    private MinimapIntegration() {}
    private static Object call(Object object, String method) throws ReflectiveOperationException { return object.getClass().getMethod(method).invoke(object); }
    public static boolean available() { return map != null; }
    public static void tick() {
        var mc = Minecraft.getInstance();
        if (!attempted) {
            attempted = true;
            if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("xaerominimap")) return;
            try {
                mod = Class.forName("xaero.common.HudMod").getField("INSTANCE").get(null);
                map = Class.forName("xaero.hud.minimap.BuiltInHudModules").getField("MINIMAP").get(null);
                manager = call(call(mod, "getHudConfigs"), "getClientConfigManager");
                transformType = Class.forName("xaero.hud.module.ModuleTransform");
                transform = call(map, "getConfirmedTransform");
                ((ActionOption) ModuleManager.getInstance().getModule("Minimap").getOption("Map and waypoint settings")).setAction(() -> {
                    try { @SuppressWarnings("unchecked") var factory = (Function<Screen, Screen>) call(map, "getConfigScreenFactory"); mc.setScreen(factory.apply(mc.screen)); }
                    catch (ReflectiveOperationException failure) { LoggerFactory.getLogger("TheLadsCore").warn("Cannot open Xaero settings", failure); }
                });
                ModuleSupport.registerBuiltIn("Minimap");
            } catch (ReflectiveOperationException | RuntimeException failure) { map = null; LoggerFactory.getLogger("TheLadsCore").warn("Xaero integration unavailable", failure); }
            try { // also when Xaero's API above failed: the server rules then still hide the map (fail closed)
                HudElementRegistry.replaceElement(Identifier.fromNamespaceAndPath("xaerohud", "hud"), element -> {
                    if (element != xaero) { xaero = element; faded = (graphics, delta) -> {
                        if (com.thelads.core.client.HypixelSafetyManager.isMinimapBanned()) return;
                        // Under the tab list or the debug text the map steps aside with the Lads HUD (HudCover).
                        if (com.thelads.core.client.hud.HudManager.getInstance().isCovered("Minimap")) return;
                        NativeAutohide.scoped(() -> element.render(graphics, delta));
                    }; }
                    return faded;
                });
            } catch (IllegalArgumentException missing) { LoggerFactory.getLogger("TheLadsCore").warn("Xaero's HUD element is not registered; the minimap does not fade with Autohide", missing); }
        }
        if (map == null) return;
        try {
            boolean enabled = ModuleManager.getInstance().getModule("Minimap").isEnabled();
            if (lastEnabled == null || lastEnabled != enabled) {
                map.getClass().getMethod("setActive", Class.forName("xaero.lib.client.config.ClientConfigManager"), boolean.class).invoke(map, manager, enabled); lastEnabled = enabled;
            }
            // Where the map goes is the Lads HUD layout's (XaeroMinimapHudElement.placed): anchored, docked and scaled like the rest.
        } catch (ReflectiveOperationException failure) { LoggerFactory.getLogger("TheLadsCore").warn("Xaero integration failed", failure); map = null; }
    }
    public static int[] size() {
        if (map != null) try {
            Object session = call(map, "getCurrentSession");
            if (session != null) {
                double scale = Minecraft.getInstance().getWindow().getGuiScale();
                int w = ((Number) session.getClass().getMethod("getWidth", double.class).invoke(session, scale)).intValue();
                int h = ((Number) session.getClass().getMethod("getHeight", double.class).invoke(session, scale)).intValue();
                return new int[] {Math.max(20, w), Math.max(20, h) + com.thelads.core.client.hud.XaeroMinimapHudElement.infoLinesHeight(mod)};
            }
        } catch (ReflectiveOperationException ignored) {}
        return new int[] {100, 100};
    }
    public static void position(int x, int y) {
        if (map == null || (x == lastX && y == lastY)) return;
        try {
            Object updated = call(transform, "copy");
            transformType.getField("x").setInt(updated, x); transformType.getField("y").setInt(updated, y);
            for (String name : new String[] {"centered", "fromRight", "fromBottom"}) transformType.getField(name).setBoolean(updated, false);
            map.getClass().getMethod("setTransform", transformType).invoke(map, updated);
            map.getClass().getMethod("confirmTransform").invoke(map);
            transform = updated; lastX = x; lastY = y;
        } catch (ReflectiveOperationException failure) { LoggerFactory.getLogger("TheLadsCore").warn("Cannot position Xaero map", failure); map = null; }
    }
}
