package com.thelads.core.v1_21_1.hud;

import com.thelads.core.config.BoolOption;
import com.thelads.core.config.DropdownOption;
import com.thelads.core.config.Module;
import com.thelads.core.config.ModuleManager;
import com.thelads.core.config.ModuleSupport;
import com.thelads.core.config.SliderOption;
import com.thelads.core.modules.RaisedModule;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Entry point of the 1.8.5 HUD / chat / overlay / tooltip modules on 1.21.1 (plain Fabric and Zero SMP's Forge + Connector).
 * Every group registers itself from here; TheLadsCoreClient121 calls {@link #register()} once.
 */
public final class Hud121 {
    public static final Logger LOG = LoggerFactory.getLogger("TheLadsCore-1.21.1-hud");
    private static boolean registered;

    private Hud121() {}

    public static void register() {
        if (registered) return;
        registered = true;
        LOG.info("Lads mod presence: forge={} fabric-api={} appleskin={} jade={} chat_heads={} voicechat={} xaerominimap={} tabtweaks={} durabilitytooltip={} paperdoll={} custom-crosshair-mod={}",
            ForgeOverlays121.present(), Mods121.loaded("fabric-api"), Mods121.loaded("appleskin"), Mods121.loaded("jade"),
            Mods121.loaded("chat_heads"), Mods121.loaded("voicechat"), Mods121.loaded("xaerominimap"), Mods121.loaded("tabtweaks"),
            Mods121.loaded("durabilitytooltip"), Mods121.loaded("paperdoll"), Mods121.loaded("custom-crosshair-mod"));
        // Modules the entry point lists as built in that only work with another mod, or have an upstream mod installed.
        if (Mods121.loaded("raised")) ModuleSupport.registerExternal(RaisedModule.NAME, "Raised", "raised", true);
        for (String voice : new String[] {"Voice Chat", "Voice Chat Group"})
            if (VoiceChat121.loaded()) ModuleSupport.registerBuiltIn(voice);
            else ModuleSupport.registerUnavailable(voice, "Simple Voice Chat is not installed in this game.");
        if (!Mods121.loaded("xaerominimap")) ModuleSupport.registerUnavailable("Minimap", "Xaero's Minimap is not installed in this game.");
        NativeBetterF3_121.register();
        ForgeOverlays121.register();
        // One line per group; each group owns its class, package and mixin config.
        com.thelads.core.v1_21_1.hud.chat.ChatFeatures121.register();
        com.thelads.core.v1_21_1.hud.overlay.OverlayFeatures121.register();
        com.thelads.core.v1_21_1.hud.items.ItemFeatures121.register();
        com.thelads.core.v1_21_1.hud.jade.JadeFeatures121.register();
        ClientTickEvents.END_CLIENT_TICK.register(client -> tick(client));
    }

    private static void tick(net.minecraft.client.Minecraft client) {
        Minimap121.tick();
        HudQa121.tick(client);
    }

    private static final java.util.concurrent.ConcurrentHashMap<String, Module> MODULE_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    public static Module module(String name) {
        Module cached = MODULE_CACHE.get(name);
        if (cached != null) return cached;
        Module m = ModuleManager.getInstance().getModule(name);
        if (m != null) MODULE_CACHE.put(name, m);
        return m;
    }

    /** Module.getOption is already a hash lookup by name, so no "module/option" key is built per call (hot render paths call this every frame). */
    public static com.thelads.core.config.Option option(String modName, String optName) {
        Module m = module(modName);
        return m == null ? null : m.getOption(optName);
    }

    public static boolean enabled(String name) {
        Module module = module(name);
        return module != null && module.isEnabled();
    }

    public static boolean bool(String module, String option, boolean fallback) {
        return option(module, option) instanceof BoolOption setting ? setting.get() : fallback;
    }

    public static int choice(String module, String option, int fallback) {
        return option(module, option) instanceof DropdownOption setting ? setting.getIndex() : fallback;
    }

    public static double number(String module, String option, double fallback) {
        return option(module, option) instanceof SliderOption setting ? setting.getValue() : fallback;
    }

    public static String string(String module, String option, String fallback) {
        return option(module, option) instanceof com.thelads.core.config.StringOption setting ? setting.get() : fallback;
    }
}
