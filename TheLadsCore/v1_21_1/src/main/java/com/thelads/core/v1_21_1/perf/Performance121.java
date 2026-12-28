package com.thelads.core.v1_21_1.perf;

import com.thelads.core.config.ModuleSupport;
import com.thelads.core.v1_21_1.compat.ModPresence121;
import com.thelads.core.v1_21_1.perf.borderless.BorderlessController121;
import com.thelads.core.v1_21_1.perf.connection.ConnectionTweaks121;
import com.thelads.core.v1_21_1.perf.dynamicfps.util.HudInfoRenderer;
import com.thelads.core.v1_21_1.perf.dynamicfps.util.KeyMappingHandler;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Performance, system and integration features of the 1.21.1 client. {@link #register()} is the one call the client
 * initializer makes, after its own module list: it settles which modules are Lads' own and which belong to an installed
 * original mod (plain Fabric jar or Forge jar under Connector).
 */
public final class Performance121 {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore-Perf");

    private Performance121() {}

    public static void register() {
        dynamicFps();
        borderless();
        jasione();
        integrations();
        com.thelads.core.v1_21_1.feature.clumps.NativeClumps121.register();
        ConnectionTweaks121.register();
        DiscordScreenNames121.register();
        PerfProbe121.register();
        com.thelads.core.v1_21_1.embedded.EmbeddedMods121.clientInit();
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            BorderlessController121.tick();
            if (client.getOverlay() == null) EnumValuesHook121.reportOnce();
        });
    }

    private static void dynamicFps() {
        if (ModPresence121.loaded("dynamic_fps")) {
            ModuleSupport.registerExternal("DynamicFPS", "Dynamic FPS", "dynamic_fps", true);
            LOGGER.info("DynamicFPS: the Dynamic FPS jar is installed, Lads stands down");
        } else {
            ModuleSupport.registerBuiltIn("DynamicFPS");
            KeyMappingHandler.register();
            // Fabric API draws this on both loaders (Forgified Fabric API maps it onto Forge overlays; Forge's own Gui class never runs vanilla Gui.render).
            HudRenderCallback.EVENT.register((graphics, tickDelta) -> HudInfoRenderer.renderInfo(graphics));
            LOGGER.info("DynamicFPS: Lads' own background profiles are active");
        }
    }

    private static void borderless() {
        if (ModPresence121.loaded("borderlesswindow")) {
            ModuleSupport.registerExternal("BorderlessFullscreen", "Borderless Window", "borderlesswindow", true);
            LOGGER.info("BorderlessFullscreen: the Borderless Window jar is installed, Lads stands down");
        } else {
            ModuleSupport.registerBuiltIn("BorderlessFullscreen");
            LOGGER.info("BorderlessFullscreen: Lads' own borderless window is active");
        }
    }

    /**
     * Engines Lads wraps instead of replacing. ExternalModSettings121 registered them with Fabric-only detection; this settles
     * them again with Forge-aware detection, so Zero SMP (Embeddium, Forge jars) shows the right status.
     */
    private static void integrations() {
        com.thelads.core.modules.PerformanceManagerModule.register(com.thelads.core.modules.PerformanceManagerModule.TEXT_WIDTH_CACHING,
            com.thelads.core.modules.PerformanceManagerModule.ASYNC_CHAT,
            com.thelads.core.modules.PerformanceManagerModule.CHUNK_PRIORITY);
        ModuleSupport.registerExternal("JEI (Just Enough Items)", "Just Enough Items", "jei", ModPresence121.loaded("jei"));
        ModuleSupport.registerExternal("XaeroWorldmap", "Xaero's World Map", "xaeroworldmap", ModPresence121.loaded("xaeroworldmap"));
        ModuleSupport.registerExternal("FerriteCore", "FerriteCore", "ferritecore", ModPresence121.loaded("ferritecore"));
        // Jade is registered by hud/jade/JadeFeatures121 (native overlay, stands down to the real mod); not here.
        // Wrapper cards with no Lads engine on 1.21.1 (same as 26.3's ExternalModSettings): the entrypoint's built-in list runs after
        // ExternalModSettings121.register() and had turned them into "Built in" switches that do nothing.
        ModuleSupport.registerExternal("BetterStats", "Better Statistics Screen", "betterstats", ModPresence121.loaded("betterstats"));
        ModuleSupport.registerExternal("Resourcify", "Resourcify", "resourcify", ModPresence121.loaded("resourcify"));
        ModuleSupport.registerExternal("ModernAdvancements", "Modern Advancements", "modern-advancements", ModPresence121.loaded("modern-advancements", "modernadvancements"));
        ModuleSupport.registerExternal("ScalableLux", "ScalableLux", "scalablelux", ModPresence121.loaded("scalablelux"));
        ModuleSupport.registerExternal("Lithium", "Lithium", "lithium", ModPresence121.loaded("lithium"));
        // The Entity Culling switch drives the embedded culling (embedded/entityculling), which stands down to the original mod
        // when that is installed (then its status page is shown).
        if (ModPresence121.loaded("entityculling")) {
            ModuleSupport.registerExternal("EntityCulling", "Entity Culling", "entityculling", true);
        } else {
            ModuleSupport.registerBuiltIn("EntityCulling");
        }
        // Async ticks entities on the integrated server (26.x only by design: it rewrites 26.x's entity ticking). Not ported:
        // 1.21.1 modpacks run many mods whose entities and block entities are not thread safe.
        ModuleSupport.registerUnavailable("Async", "Parallel entity ticking is only available on Minecraft 26.x.");
        // Flashback Settings (replay folder, export switches) is only ported to newer versions; Flashback's own settings apply here.
        ModuleSupport.registerUnavailable("Flashback Settings", "Change Flashback's settings in Flashback's own menu on Minecraft 1.21.1.");
        // Like 26.3: no Lads engine for Exordium; the module is only there while the mod is.
        if (ModPresence121.loaded("exordium")) {
            ModuleSupport.registerExternal("Exordium", "Exordium", "exordium", true);
        } else {
            ModuleSupport.registerUnavailable("Exordium", "Lads has no HUD caching engine for Minecraft 1.21.1 yet. Install the Exordium mod to use it.");
        }
    }

    private static void jasione() {
        if (ModPresence121.onForge()) {
            ModuleSupport.registerUnavailable("Jasione", "Under Forge the class loader is not Fabric's Knot; the Enum#values() rewrite is not available here.");
        } else if (ModPresence121.loaded("jasione")) {
            ModuleSupport.registerExternal("Jasione", "Jasione", "jasione", true);
        } else if (ModPresence121.loaded("extensibleenums")) {
            ModuleSupport.registerUnavailable("Jasione", "Disabled while ExtensibleEnums is installed so runtime-extended enums stay valid.");
        } else {
            ModuleSupport.registerBuiltInRestart("Jasione");
        }
    }
}
