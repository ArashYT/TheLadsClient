package com.thelads.core.v1_21_11;

import com.thelads.core.client.bridge.LadsGameBridge;
import com.thelads.core.config.ConfigManager;
import com.thelads.core.config.ModuleSupport;
import com.thelads.core.v1_21_11.adapter.VanillaGameBridge12111;
import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class TheLadsCoreClient12111 implements ClientModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore-1.21.11");

    @Override
    public void onInitializeClient() {
        LOGGER.info("Initializing TheLadsCore for Minecraft 1.21.11...");
        LadsGameBridge.set(new VanillaGameBridge12111());
        com.thelads.core.client.social.SocialBridge.set(new com.thelads.core.v1_21_11.social.SocialBridge12111());
        com.thelads.core.v1_21_11.social.SocialBridge12111.registerToasts();
        com.thelads.core.v1_21_11.rentities.RentitiesRenderer.init();
        com.thelads.core.v1_21_11.social.HostPacks12111.init();
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            com.thelads.core.v1_21_11.social.SocialBridge12111.onWorldDisconnect();
        });
        net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.BEFORE_INIT.register((client, screen, width, height) -> {
            // A failed or cancelled server transfer leaves the old server's packs loaded: vanilla keeps them for the next server.
            if (client.level != null || client.getConnection() != null) return;
            if (screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen
                    || screen instanceof net.minecraft.client.gui.screens.TitleScreen
                    || screen instanceof net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen) {
                LadsGameBridge.get().clearServerResourcePacks();
            }
        });
        com.thelads.core.security.AntiInjectDetector.init();
        com.thelads.core.client.hud.ServerHudElement.registerModules(); // minigame API server HUD + run timer modules, before the config loads
        com.thelads.core.modules.ExtraModules.registerAll(com.thelads.core.config.ModuleManager.getInstance()); // 1.14.4 optimizer modules, before the config loads
        com.thelads.core.config.ModuleSupport.registerBuiltIn("Mace Optimizer", "Pearl Optimizer", "Sword Optimizer", "Low Latency", "Input Optimizer", "Audio Engine", "Rentities");
        ConfigManager.load();
        com.thelads.core.config.ModuleSupport.registerBuiltIn("Threads");
        ModuleSupport.registerBuiltIn(com.thelads.core.client.ServerListDrag.NAME);
        // These HUD controls are consumed by HudManager through the required native HUD mixin.
        // Other modules remain unavailable until their native behavior and options are connected.
        ModuleSupport.registerBuiltIn("FPS", "Coordinates", "PingHUD", "Memory", "Speed",
            "Day", "Time", "XP", "Potion Effects", "Zoom", com.thelads.core.modules.ToggleSprintModule.NAME,
            "Fullbright", "TitleScreen", "CPS", "Keystrokes",
            "Biome", "ArmorHUD", "Direction", "Health", "Hunger", "Scoreboard", "TexturePacks");
        com.thelads.core.v1_21_11.gui.ExternalModSettings.register();
        com.thelads.core.v1_21_11.feature.NativeQualityOfLife.register();
        com.thelads.core.v1_21_11.feature.NativeHypixel.initialize();
        com.thelads.core.v1_21_11.feature.NativeLadsApi.initialize();
        com.thelads.core.v1_21_11.feature.AddServerProbe.register();
        com.thelads.core.v1_21_11.ladsapi.minigame.world.MinigameWorld12111.register();
        com.thelads.core.v1_21_11.ladsapi.ui.LadsApiUi12111.register(); // minigame API input/2D half
        com.thelads.core.v1_21_11.feature.QaProbe12111.register();
        com.thelads.core.v1_21_11.embedded.EmbeddedMods.clientInit();


        com.thelads.core.v1_21_11.input.InputLatency12111.init();
        com.thelads.core.v1_21_11.input.InputProbe12111.register();
                com.thelads.core.v1_21_11.feature.fastquit.FastQuitProbe12111.initialize();
                com.thelads.core.v1_21_11.feature.ebe.BakedBlockEntities263.init();
        LOGGER.info("TheLadsCore 26.3 initialized successfully.");
        com.thelads.core.mods.NativeCatalogProbe.log();
        // The launcher lists Lads modules from this catalog; late registrations (Minimap) bump the revision on a later tick.
        com.thelads.core.perf.MemoryGuard.registerDefaults();
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
            com.thelads.core.perf.MemoryGuard.tick(client.level);
            com.thelads.core.client.bridge.LadsGameBridge.get().tickClient();
            com.thelads.core.client.Nicknames.tick();
            com.thelads.core.mods.CoreCatalogExporter.exportIfChanged();
            boolean loaded = client.isGameLoadFinished() && client.gui.overlay() == null;
            if (loaded) com.thelads.core.v1_21_11.feature.EnumValuesHook.reportOnce();
            com.thelads.core.shared.LogProbe.tick(loaded, client::stop);
        });
    }
}
